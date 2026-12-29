"""Одинаковый ввод и вывод для всех моделей. Нет решений по содержимому реплики."""
import gc
import time

from common import (CODES, HERE, LOCAL, NAMES, OLD, PRIOR, RESULTS, check_lock, gpu, now, read,
                    records, require, sha, thermal, write)
from corpus import load_split
from model import Classifier, EVAL_BATCH, LETTERS, memory, predictions
from peft import PeftModel
import torch

from scoring import analyze_predictions, signature


def attach(model, folder):
    model.net = PeftModel.from_pretrained(
        model.net, str(folder), is_trainable=False, strict_adapter_check="error",
        local_files_only=True).eval()
    require(not any(p.requires_grad for p in model.net.parameters()), "Обучаемый слой при измерении")


@torch.no_grad()
def infer(model, inputs):
    require(model.net is not None and EVAL_BATCH == 4, "Режим оценки")
    model.net.eval()
    blocks, samples = [], []
    torch.cuda.synchronize()
    start = time.monotonic()
    for i in range(0, len(inputs), EVAL_BATCH):
        if i % 32 == 0:
            samples.append(thermal(i))
        blocks.append(model.predict(inputs[i:i + EVAL_BATCH]))
    torch.cuda.synchronize()
    wall = time.monotonic() - start
    return torch.cat(blocks), dict(seconds=wall - sum(t["seconds"] for t in samples),
                                   wall_seconds=wall, thermal=samples, memory=memory())


def evaluate_dev(model, directory):
    rows = load_split("dev")
    inputs = model.inputs(rows)
    directory.mkdir(parents=True, exist_ok=True)
    file = directory / "dev.jsonl"
    logits, stats = infer(model, inputs)
    predictions(file, rows, inputs, logits)
    outputs = records(file)
    reference = RESULTS / "baseline/base/dev.jsonl"
    require(signature(outputs) == signature(records(reference)), "Различие входов dev")
    summary, nll = analyze_predictions(rows, outputs)
    result = dict(utc=now(), scores=summary, nll=nll, batch_size=EVAL_BATCH,
                  predictions_sha256=sha(file), **stats)
    write(directory / "dev.json", result)
    print(directory.name, "dev", summary["correct"], "F1", round(summary["macro_f1"], 5),
          "ложные записи", summary["false_writes"],
          "TP", {k: summary["classes"][k]["tp"] for k in ("EDIT", "CANCEL", "QUERY")},
          "NLL", round(nll, 6), flush=True)
    return result


def release():
    gc.collect()
    torch.cuda.empty_cache()


def baseline():
    check_lock()
    folder = RESULTS / "baseline"
    require(not (RESULTS / "smoke").exists() and not (RESULTS / "selection.json").exists(),
            "Уже запущено обучение")
    folder.mkdir(exist_ok=False)
    before = gpu()
    started = time.monotonic()
    model = Classifier()
    inputs = model.inputs(load_split("train"))
    lengths = list(map(len, inputs))
    write(folder / "train_inputs.json", [dict(tokens=len(x), sha256=token_sha(x)) for x in inputs])
    result = evaluate_dev(model, folder / "base")
    profile = dict(codes=CODES, letters=LETTERS, token_ids=model.ids,
                   device_before=before, load_seconds=model.load_seconds,
                   parameters=model.base_parameters, base_utc=result["utc"],
                   train_tokens=dict(min=min(lengths), max=max(lengths), total=sum(lengths)),
                   train_inputs_sha256=sha(folder / "train_inputs.json"),
                   model_code_sha256=sha(OLD / "model.py"))
    original = read(OLD / "results/baseline/profile.json")
    for key in ("codes", "letters", "token_ids", "parameters", "model_code_sha256"):
        require(profile[key] == original[key], f"Изменён профиль {key}")
    attach(model, PRIOR)
    result = evaluate_dev(model, folder / "previous")
    write(folder / "profile.json", dict(**profile, end_utc=result["utc"],
                                       wall_seconds=time.monotonic() - started))


def token_sha(x):
    import hashlib
    import json
    return hashlib.sha256(json.dumps(x).encode()).hexdigest()


def compare_inference(folder, rows):
    """Сохранить ответы трёх независимых загрузок. Метрики считать только после всех трёх."""
    inputs = None
    stats = {}
    for key, adapter in zip(NAMES, (None, PRIOR, LOCAL / "best"), strict=True):
        torch.cuda.reset_peak_memory_stats(device=torch.cuda.current_device())
        started = time.monotonic()
        model = Classifier()
        if adapter:
            attach(model, adapter)
        if inputs is None:
            inputs = model.inputs(rows)
        else:
            require(model.inputs(rows) == inputs, "Токенизация различается")
        logits, profile = infer(model, inputs)
        path = folder / f"{key}.jsonl"
        predictions(path, rows, inputs, logits)
        stats[key] = dict(**profile, load_seconds=model.load_seconds,
                          total_seconds=time.monotonic() - started, sha256=sha(path))
        del model
        release()
        print("Сохранено", key, len(rows), flush=True)
    return stats


if __name__ == "__main__":
    baseline()
