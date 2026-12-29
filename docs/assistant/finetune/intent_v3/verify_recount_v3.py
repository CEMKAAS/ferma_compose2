"""Пересчитать оба отчёта аудитора без записи поверх независимого оригинала."""
import json
import compare_independent
import independent_v3


def main():
    for name, compute in (("independent", independent_v3.run),
                          ("recount", compare_independent.compare)):
        stored = independent_v3.read(independent_v3.RESULT / (name + ".json"))
        fresh = json.loads(json.dumps(compute(), ensure_ascii=False, allow_nan=False))
        if fresh != stored:
            raise ValueError(f"Расхождение с {name}.json")
        if name == "recount" and fresh["failures"] != 0:
            raise ValueError(fresh["examples"])
        print(name + ".json воспроизведён", flush=True)


if __name__ == "__main__":
    main()
