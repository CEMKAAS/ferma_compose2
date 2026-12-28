"""Температура и память во время загрузки и обработки. Управления картой нет."""
import csv
import subprocess
import threading
import time

import psutil

from study import now, require

FIELDS = ["temperature.gpu", "memory.used", "memory.free", "utilization.gpu", "power.draw"]
SAMPLE_MS = 400
PAUSE, RESUME = 80, 76
MIB = 2**20


def waiting(t, free, ram, loading=False, cooling=False):
    """Пороги остановки и гистерезис. Низкая память блокирует выдачу следующего пакета."""
    if cooling and t > RESUME or t >= PAUSE:
        return "temperature"
    if free < (3650 if loading else 256):
        return "vram"
    if ram < (1152 if loading else 128):
        return "ram"
    return None


class Monitor:
    def __init__(self, path):
        self.path = path
        self.proc = psutil.Process()
        self.latest = None
        self.fail = None
        self.phase = "init"
        self.pauses = []
        self.pending = threading.Event()
        self.stopping = False

    def _watch(self):
        try:
            with self.path.open("x", encoding="utf-8", newline="") as stream:
                out = csv.writer(stream, lineterminator="\n")
                out.writerow(["utc", "clock", "phase", "temp_C", "used_MiB", "free_MiB", "util_pct",
                              "power_W", "ram_available_MiB", "rss_MiB", "peak_wset_MiB"])
                for line in self.sensor.stdout:
                    tick = time.monotonic()
                    t, used, free, util, power = map(float, line.strip().split(","))
                    require(0 < t < 115 and used > 0 and free >= 0, "Датчик карты")
                    rss = self.proc.memory_info()
                    available = psutil.virtual_memory().available / MIB
                    out.writerow([now(), tick, self.phase, t, used, free, util, power, round(available, 2),
                                  round(rss.rss/MIB, 2), round(rss.peak_wset/MIB, 2)])
                    stream.flush()
                    self.latest = (tick, t, free, available)
                    self.pending.set()
            if not self.stopping:
                self.fail = "Остановлен датчик"
        except Exception as exc:
            self.fail = str(exc)
        finally:
            self.pending.set()

    def __enter__(self):
        self.sensor = subprocess.Popen(
            ["nvidia-smi", "--id=0", "--query-gpu=" + ",".join(FIELDS),
             "--format=csv,noheader,nounits", f"--loop-ms={SAMPLE_MS}"],
            text=True, stdout=subprocess.PIPE, creationflags=subprocess.CREATE_NO_WINDOW)
        self.thread = threading.Thread(target=self._watch, daemon=True)
        self.thread.start()
        try:
            require(self.pending.wait(12), "Нет первого показания")
            self.guard("startup", loading=True)
        except BaseException:
            self.__exit__(None, None, None)
            raise
        return self

    def guard(self, pos, loading=False):
        start = time.monotonic()
        reasons = []
        while True:
            require(self.fail is None and self.latest is not None, self.fail or "Нет показания")
            tick, t, free, ram = self.latest
            age = time.monotonic() - tick
            reason = waiting(t, free, ram, loading, cooling="temperature" in reasons)
            if age > 2.5:
                reason = "sensor"
            if reason is None:
                break
            if reason not in reasons:
                if not reasons:
                    first = self.latest
                reasons.append(reason)
            require(time.monotonic() - start < 180, "Ожидание датчика или ресурсов больше трёх минут")
            self.pending.clear()
            self.pending.wait(.6)
        if reasons:
            self.pauses.append(dict(phase=self.phase, at=pos, reasons=reasons, start_clock=start,
                                    initial=first, final=self.latest, seconds=time.monotonic()-start))

    def __exit__(self, exc_type, exc, tb):
        self.stopping = True
        if self.sensor.poll() is None:
            self.sensor.terminate()
        self.sensor.wait(timeout=10)
        self.thread.join(timeout=10)
        self.sensor.stdout.close()
        if exc_type is None:
            require(not self.thread.is_alive() and self.fail is None, self.fail or "Датчик не завершился")
