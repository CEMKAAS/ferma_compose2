"""Локальный текстовый классификатор. Модель не видит поля разметки."""
from environment import HERE, MODEL, RESULTS, check_lock, gpu, now, read, sha, write
from dataset import LABELS, load_split
from metrics import score
import hashlib
import json
import time

import torch
from torch.nn import functional as F
from accelerate import init_empty_weights
from safetensors import safe_open
from transformers import AutoTokenizer, Qwen3_5TextConfig, Qwen3_5TextModel


CODES = list(LABELS)
LETTERS = "ABCDEFGHIJKLMNO"
PROMPT = (HERE / "prompt.txt").read_text("utf8").strip()
EVAL_BATCH = 4


def render(tokenizer, history, last):
    data = json.dumps({"history": history, "last": last}, ensure_ascii=False, separators=(",", ":"))
    messages = [{"role": "user", "content": PROMPT + "\nДанные: " + data}]
    text = tokenizer.apply_chat_template(messages, tokenize=False, add_generation_prompt=True,
                                         enable_thinking=False)
    if not text.endswith("<|im_start|>assistant\n<think>\n\n</think>\n\n"):
        raise ValueError("Шаблон чата")
    return tokenizer.encode(text, add_special_tokens=False)


def memory():
    torch.cuda.synchronize()
    return dict(peak_allocated_MiB=round(torch.cuda.max_memory_allocated() / 2**20, 2),
                peak_reserved_MiB=round(torch.cuda.max_memory_reserved() / 2**20, 2),
                current_allocated_MiB=round(torch.cuda.memory_allocated() / 2**20, 2),
                device_snapshot=gpu())


class Classifier:
    def __init__(self):
        started = time.monotonic()
        check_lock()
        torch.set_num_threads(4)
        torch.manual_seed(1313)
        tok = self.tokenizer = AutoTokenizer.from_pretrained(MODEL, local_files_only=True)
        ids = [tok.encode(c, add_special_tokens=False) for c in LETTERS]
        if len(CODES) != len(ids) or any(len(x) != 1 for x in ids) or len(set(sum(ids, []))) != 15:
            raise ValueError("Буквы должны быть 15 разными одиночными токенами")
        self.ids = sum(ids, [])
        cfg = Qwen3_5TextConfig.from_pretrained(MODEL, local_files_only=True)
        cfg.use_cache = False
        cfg._attn_implementation = "sdpa"
        cfg._name_or_path = str(MODEL)
        with init_empty_weights(include_buffers=False):
            net = Qwen3_5TextModel(cfg)
        # Берём строго все текстовые веса. Визуальный энкодер и MTP не загружаются.
        prefix = "model.language_model."
        with safe_open(next(MODEL.glob("*.safetensors")), framework="pt", device="cpu") as f:
            state = {k.removeprefix(prefix): f.get_tensor(k).to(
                device="cpu" if k.endswith("embed_tokens.weight") else "cuda",
                dtype=torch.float16) for k in f.keys() if k.startswith(prefix)}
        net.load_state_dict(state, strict=True, assign=True)
        net.rotary_emb.cuda()
        net.requires_grad_(False)
        self.net = net.eval()
        # Замороженная таблица остаётся на CPU. Переносим только строки для входа и ответа.
        self.head = net.embed_tokens.weight[self.ids].cuda().float()
        self.base_parameters = sum(p.numel() for p in net.parameters())
        self.load_seconds = round(time.monotonic() - started, 3)
        print("Loaded", self.base_parameters, self.ids, self.load_seconds, flush=True)

    def inputs(self, rows):
        return [render(self.tokenizer, r["history"], r["last"]) for r in rows]

    def embed(self, tokens):
        ids = torch.nn.utils.rnn.pad_sequence([torch.tensor(t) for t in tokens],
                                             batch_first=True, padding_value=0)
        return self.net.get_input_embeddings()(ids).cuda()

    def classify(self, tokens):
        # Causal LM, дополнение только справа, выбор по последнему настоящему токену.
        hidden = self.net(inputs_embeds=self.embed(tokens), use_cache=False).last_hidden_state
        return self.project(hidden, list(map(len, tokens)))

    def project(self, hidden, lengths):
        idx = torch.tensor(lengths, device="cuda") - 1
        return F.linear(hidden[torch.arange(len(lengths), device="cuda"), idx].float(), self.head)

    @torch.no_grad()
    def predict(self, inputs):
        self.net.eval()
        return torch.cat([self.classify(inputs[i:i + EVAL_BATCH]).cpu()
                          for i in range(0, len(inputs), EVAL_BATCH)])


def predictions(path, rows, inputs, logits):
    if not torch.isfinite(logits).all() or logits.shape != (len(rows), len(CODES)):
        raise ValueError("Нечисловые или неполные логиты")
    answers = [CODES[i] for i in logits.argmax(1).tolist()]
    with path.open("x", encoding="utf8", newline="\n") as f:
        for r, x, y, z in zip(rows, inputs, answers, logits.tolist(), strict=True):
            token_hash = hashlib.sha256(json.dumps(x).encode()).hexdigest()
            entry = dict(id=r["id"], tokens=len(x), input_sha256=token_hash, predicted=y, logits=z)
            f.write(json.dumps(entry, allow_nan=False, separators=(",", ":")) + "\n")
    return answers


def dev(model, directory):
    rows = load_split("dev")
    inputs = model.inputs(rows)
    directory.mkdir(exist_ok=True, parents=True)
    torch.cuda.synchronize()
    start = time.monotonic()
    logits = model.predict(inputs)
    seconds = time.monotonic() - start
    path = directory / "dev.jsonl"
    pred = predictions(path, rows, inputs, logits)
    target = torch.tensor([CODES.index(r["intent"]) for r in rows])
    summary = score(rows, pred)
    result = dict(utc=now(), scores=summary, nll=F.cross_entropy(logits, target).item(),
                  batch_size=EVAL_BATCH, seconds=round(seconds, 3), memory=memory(),
                  predictions_sha256=sha(path))
    write(directory / "dev.json", result)
    print("dev", summary["correct"], summary["macro_f1"], summary["false_writes"],
          result["nll"], seconds, flush=True)
    return result


def baseline():
    if (RESULTS / "baseline/dev.json").exists():
        raise FileExistsError("Исходная линия уже измерена")
    before = gpu()
    model = Classifier()
    inputs = model.inputs(load_split("train"))
    result = dev(model, RESULTS / "baseline")
    lengths = list(map(len, inputs))
    write(RESULTS / "baseline/profile.json", dict(
        codes=CODES, letters=LETTERS, token_ids=model.ids,
        device_before=before, load_seconds=model.load_seconds, parameters=model.base_parameters,
        train_tokens=dict(min=min(lengths), max=max(lengths), total=sum(lengths)),
        model_code_sha256=sha(HERE / "model.py"), end_utc=result["utc"]))


if __name__ == "__main__":
    baseline()
