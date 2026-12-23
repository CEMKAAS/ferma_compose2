import json, hashlib, subprocess, sys
from pathlib import Path
here = Path(__file__).resolve().parent
old = here.parent / "stage3a/nlu"
def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()
def rows(p):
    return [json.loads(x) for x in p.read_text(encoding="utf-8").splitlines()]
def save(p, data):
    p.write_text(json.dumps(data, ensure_ascii=False, indent=2)+"\n", encoding="utf-8")
def baseline():
    # Keep historical paths read-only. Reuse the unchanged runner with a separate output directory.
    if (here/"candidate.json").exists():
        raise ValueError("Use a separate baseline checkout. The measurements have been sealed.")
    sys.path.insert(0,str(old))
    import run
    target = here / "before"
    sys.argv = ["run.py","--split","all"]
    class BaselinePaths:
        def __truediv__(self, name):
            return target if name == "all" else old / name
    run.HERE = BaselinePaths()
    run.main()
    def indexed(p):
        data = rows(p)
        for row in data:
            row.pop("timings_ms")
        assert len(data)==len(set(r['id'] for r in data))==180
        return {r['id']:r for r in data}
    actual = indexed(target/"raw.jsonl")
    historic = indexed(old/"all/raw.jsonl")
    assert actual.keys()==historic.keys()
    diff = [k for k in actual if historic[k]!=actual[k]]
    save(target/"comparison.json",dict(head=subprocess.check_output(["git","rev-parse","HEAD"],text=True).strip(),
        runner={n:sha(old/n) for n in ["Main.kt","run.py","normalize.py","all/raw.jsonl"]},
        excluded=["timings_ms"],matching=180-len(diff),differences=diff))
    print("Different observations",diff)
if __name__=="__main__":
    baseline()
