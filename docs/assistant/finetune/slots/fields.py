"""Синтаксис JSON, структурная схема и цитирование — три различные проверки."""
import json
import unicodedata
from shared import HERE, LABEL, require, save

# У полей только два источника: дословный фрагмент или закрытая смысловая категория.
ORDER = "k p e a q u o c r s v b cur w cat d t l n x z".split()
ENUM = {
    "k":"production sales expenses finance stock animals summary clients notes tasks events writeoffs".split(),
    "w":["own","waste","process"], "b":["rate","total"], "z":["items","conflict","unsupported"]
}
ALLOWED = {k:set(v.split()) for k,v in {
    "A":"p q u d a n z", "B":"p q u d c o r s v b cur n z", "C":"p q u d r s v b cur cat n z",
    "D":"p q u d o w n z", "E":"e a q d r s v b cur n z", "F":"k p e c u d o z",
    "G":"x n c z","H":"x l d t z","I":"x d t z"}.items()}
ALLOWED.update(J=set(ORDER),K=set(),L=set(),M=set(),N=set(),O=set())
LIMIT = {k:500 if k=="x" else 200 if k in {"p","n","l"} else 150 if k in {"a","c"} else 100 for k in ORDER}
ARG_KEYS = {k:v.split() for k,v in {
    "A":"product count unit date animal comment",
    "B":"product count unit date origin buyer rate total basis comment",
    "C":"product count unit date rate total basis category comment",
    "D":"product count unit date origin purpose comment",
    "E":"type species sex count name date rate total basis comment",
    "F":"kind product unit origin species client begin end",
    "G":"title text client", "H":"title list date", "I":"title date time"}.items()}


def schema():
    def prop(k):
        if k in ENUM:
            return dict(type="string",enum=ENUM[k])
        return dict(type="string",minLength=1,maxLength=LIMIT[k],
                    pattern=r"^(?!\s)(?!.*\s$)[^\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]+$")
    return {"$schema":"https://json-schema.org/draft/2020-12/schema",
            "title":"13.4. Изменения полей последней реплики",
            "description":"Профиль выбирается извне по фактически предсказанной букве. Использовать #/$defs/A … #/$defs/O.",
            "$defs":{c:dict(type="object",additionalProperties=False,properties={
                 k:prop(k) for k in ORDER if k in ALLOWED[c]}) for c in LABEL},
            "$ref":"#/$defs/J"}


def safe(s):
    return isinstance(s,str) and bool(s) and s==s.strip() and not any(
        unicodedata.category(c) in {"Cc","Cs"} or "\u202a"<=c<="\u202e" or "\u2066"<=c<="\u2069" for c in s)


def check(d,letter):
    require(type(d) is dict and letter in LABEL and d.keys()<=ALLOWED[letter],"keys")
    for k,v in d.items():
        require(safe(v) and len(v)<=LIMIT[k],f"type:{k}")
        require(k not in ENUM or v in ENUM[k],f"enum:{k}")


def ground(d,text):
    for k,v in d.items():
        require(k in ENUM or v in text,f"ungrounded:{k}")
    require(d.get("z")!="items" or len(d)==1,"items")
    require("v" not in d or not ({"r","s","b"} & d.keys()),"price")
    require("b" not in d or not ({"r","s"} & d.keys()),"basis")


def ordered(d):
    return {k:d[k] for k in ORDER if k in d}


def parse(raw,letter,text,ended=True):
    """Никакой починки, угадывания обрезанного окончания или выбора последнего дубликата."""
    duplicate=[]
    def unique(pairs):
        obj={}
        for k,v in pairs:
            if k in obj:
                duplicate.append(k)
            obj[k]=v
        return obj
    def invalid(_):
        raise ValueError("constant")
    status=dict(syntax=False,schema=False,contract=False,error=None)
    try:
        require(isinstance(raw,str) and len(raw.encode("utf-8"))<=8192,"size")
        delta=json.loads(raw,object_pairs_hook=unique,parse_constant=invalid)
        status["syntax"]=True
        require(not duplicate,"duplicate")
        check(delta,letter)
        status["schema"]=True
        require(ended,"truncated")
        ground(delta,text)
        status["contract"]=True
        return ordered(delta),status
    except (ValueError,TypeError,OverflowError,RecursionError) as err:
        status["error"]="syntax" if not status["syntax"] else str(err)
        return None,status


if __name__=="__main__":
    save(HERE/"extraction.schema.json",schema())
