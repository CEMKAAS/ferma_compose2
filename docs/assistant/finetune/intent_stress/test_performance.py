"""Проверка расчётов на искусственных журналах без файлов ответов."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from performance import MODES, process
from study import MODELS, hashes, read, save, sha


def synthetic(root):
    cfg = dict(n=200, warmup=8, batch_sizes=[1, 4])
    save(root / "profile.json", dict(open=cfg))
    counts = dict(open=200, main=1000, no_history=401)
    save(root / "freeze.json", dict(counts=counts, sha256=hashes(root, [root / "profile.json"])))
    digest = sha(root / "freeze.json")
    run = root / "run"
    sequence = [[mode, name] for mode in MODES for name in MODELS]
    save(run / "start.json", dict(sequence=sequence, utc=0, freeze_sha256=digest))
    for i, (mode, name) in enumerate(sequence, 1):
        folder = run / mode / name
        save(folder / "start.json", dict(utc=i, name=name, mode=mode, pid=i, freeze_sha256=digest,
                                         parent_sha256=sha(run / "start.json")))
        path = folder / "resources.csv"
        path.write_text("temp_C,rss_MiB,peak_wset_MiB,ram_available_MiB,used_MiB,free_MiB\n"
                        "50,800,900,4500,5100,2900\n80,950,970,4300,5500,2500\n76,900,970,4400,5200,2800\n",
                        encoding="utf-8")
        samples = []
        n = counts[mode]
        for size in ([1, 4] if mode == "open" else [4]):
            batches = [dict(n=min(n-j, size), start=j, tokens=size*3, total_ms=1+j//size)
                       for j in range(0, n, size)]
            samples.append(dict(n=n, batch_size=size, batches=batches, wall_s=25,
                                paused_s=3 if size == 1 else 0, warmup=[dict(n=size)]*(8//size)))
        pauses = [dict(phase="load", seconds=2)]
        if mode == "open":
            pauses.append(dict(phase="open_b1", seconds=3))
        save(folder / "end.json", dict(utc=i, name=name, mode=mode, process=i, samples=samples,
                                       start_sha256=sha(folder / "start.json"), resources_sha256=sha(path),
                                       profile=dict(imports_s=4, load_base_s=5, attach_s=1, load_total_s=6),
                                       memory=dict(peak_allocated_MiB=3000, peak_reserved_MiB=3100),
                                       pauses=pauses))
    save(run / "end.json", dict(utc=10, freeze_sha256=digest,
                                sha256=hashes(run, (p for p in run.rglob("*") if p.is_file()))))
    save(root / "results/analysis.json", dict(sha256=hashes(root, [root / "freeze.json", run / "end.json"])))


class PerformanceTest(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        synthetic(self.root)

    def test_rates_and_peaks(self):
        process(self.root, True)
        process(self.root, False)
        result = read(self.root / "results/performance.json")
        for model in MODELS:
            first, second = result["open"][model]["series"]
            self.assertEqual((first["batches"], second["batches"]), (200, 50))
            self.assertEqual(first["p50_ms"], 100.5)
            self.assertAlmostEqual(second["p95_ms"], 47.55)
            self.assertAlmostEqual(first["p99_ms"], 198.01)
            self.assertEqual(first["wall"]["inputs_per_s"], 8)
            self.assertEqual(first["without_pauses"]["input_tokens_per_s"], 600/22)
            self.assertEqual(first["synchronized"]["seconds"], 20.1)
            self.assertEqual(second["pause_count"], 0)
            for mode in MODES:
                r = result["resources"][mode][model]
                self.assertEqual(r["paused_s"], 5 if mode == "open" else 2)
                self.assertEqual((r["initial_C"], r["peak_C"], r["final_C"]), (50, 80, 76))
                self.assertEqual((r["rss_max_MiB"], r["peak_wset_MiB"], r["ram_available_min_MiB"]),
                                 (950, 970, 4300))
                self.assertEqual((r["peak_allocated_MiB"], r["peak_reserved_MiB"],
                                  r["card_used_max_MiB"], r["card_free_min_MiB"]), (3000, 3100, 5500, 2500))

    def test_exclusive_and_verify(self):
        page = self.root / "results/PERFORMANCE.md"
        page.write_text("занято", encoding="utf-8")
        with self.assertRaises(ValueError):
            process(self.root, True)
        self.assertFalse((self.root / "results/performance.json").exists())
        page.unlink()
        process(self.root, True)
        with self.assertRaises(ValueError):
            process(self.root, True)
        page.write_text("изменено", encoding="utf-8")
        with self.assertRaises(ValueError):
            process(self.root, False)

    def test_guards(self):
        for rel in ("results/analysis.json", "run/end.json", "run/no_history/new/resources.csv"):
            path = self.root / rel
            original = path.read_bytes()
            path.unlink()
            with self.assertRaises((ValueError, FileNotFoundError)):
                process(self.root, True)
            path.write_bytes(original)
        (self.root / "run/main/base/resources.csv").write_bytes(b"changed")
        with self.assertRaises(ValueError):
            process(self.root, True)
        self.assertFalse((self.root / "results/performance.json").exists())


if __name__ == "__main__":
    unittest.main()
