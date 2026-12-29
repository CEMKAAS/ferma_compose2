"""Только уже извлечённые значения. Функции не получают полный текст или намерения."""
from datetime import date,timedelta,time
from decimal import Decimal, InvalidOperation, localcontext, Context, ROUND_HALF_EVEN
import re
import calendar
import unicodedata
from shared import HERE, read

DIR=read(HERE/"directory.json")
TODAY=date.fromisoformat(DIR["today"])
D=Decimal
MATH64=Context(prec=16,rounding=ROUND_HALF_EVEN)
ONE=D(1)


class Ask(Exception):
    def __init__(self,field,reason="invalid",candidates=()):
        self.question=dict(field=field,reason=reason,candidates=sorted(set(candidates)))
        super().__init__(field,reason)


def clean(s):
    return " ".join(unicodedata.normalize("NFC",s).strip(" .«»„“”\"").casefold().replace("ё","е").split())


def required(x,k):
    if x is None:
        raise Ask(k,"missing")
    return x


def decimal(x):
    v=format(x,"f")
    return v.rstrip("0").rstrip(".") if "." in v else v


def positive(x,field):
    s=x.normalize().as_tuple()
    if not x.is_finite() or x<=0 or len(s.digits)>15 or s.exponent < -9 or len(s.digits)+s.exponent>15:
        raise Ask(field)
    if D(str(float(x)))!=x:
        raise Ask(field)
    return x


NUM={}
for level,terms in enumerate([
    "ноль один два три четыре пять шесть семь восемь девять десять одиннадцать двенадцать тринадцать четырнадцать пятнадцать шестнадцать семнадцать восемнадцать девятнадцать",
    "_ _ двадцать тридцать сорок пятьдесят шестьдесят семьдесят восемьдесят девяносто",
    "_ сто двести триста четыреста пятьсот шестьсот семьсот восемьсот девятьсот"]):
    NUM.update({w:i*10**level for i,w in enumerate(terms.split()) if w!="_"})
NUM.update(одна=1,одну=1,одно=1,одной=1,две=2,двое=2,двух=2,пару=2,пара=2,трое=3,трех=3,
           четверо=4,четырех=4,пятеро=5,обе=2,оба=2,десяток=10,дюжина=12,дюжину=12,сотня=100,сотню=100)
FRACTIONS={"пол":"0.5","половина":"0.5","половину":"0.5","полтора":"1.5","полторы":"1.5",
           "полутора":"1.5","четверть":"0.25","четвертину":"0.25","три четверти":"0.75",
           "одна вторая":"0.5","одна четвертая":"0.25","½":"0.5","¼":"0.25","¾":"0.75"}
NUM.update(двоих=2,троих=3,четверых=4,пятерых=5,шестерых=6,семерых=7,восьмерых=8,девятерых=9,
           шестеро=6,семеро=7,восьмеро=8,девятеро=9,десятеро=10)


def integer(s):
    if re.fullmatch(r"\d+",s):
        return int(s)
    if re.fullmatch(r"\d{1,3}(?: \d{3})+",s):
        return int(s.replace(" ",""))
    words=s.split()
    if not words:
        raise ValueError()
    if len(words)>1 and words[-1] in ("десятков","десятка","дюжины","дюжин","сотни","сотен"):
        return integer(" ".join(words[:-1])) * (10 if words[-1].startswith("десят") else 12 if words[-1].startswith("дюж") else 100)
    for i,w in enumerate(words):
        if w in ("тысяча","тысячу","тысячи","тысяч","тыщи","тыща","тыщу","тыщ","тыс"):
            left=integer(" ".join(words[:i])) if i else 1
            right=integer(" ".join(words[i+1:])) if i<len(words)-1 else 0
            if left>999 or right>999:
                raise ValueError()
            return left*1000+right
    total=0
    prev=1000
    for w in words:
        n=NUM[w]
        if n>=prev or n==0 and len(words)>1:
            raise ValueError()
        prev=100 if n>=100 else 10 if n>=20 else 0
        total+=n
    return total


def number(s,field="count"):
    required(s,field)
    try:
        # Не убирать знаки минуса, десятичные точки с края и математические символы.
        s=" ".join(s.casefold().replace("ё","е").split())
        if sum(w in {"тысяча","тысячу","тысячи","тысяч","тыщи","тыща","тыщу","тыщ","тыс"}
               for w in s.split())>1:
            raise ValueError()
        if re.fullmatch(r"\d+(?:[,.]\d+)?",s):
            x=D(s.replace(",","."))
        elif s in FRACTIONS:
            x=D(FRACTIONS[s])
        elif m:=re.fullmatch(r"(?:(\d+) )?(\d+)\s*/\s*(\d+)",s):
            a,b,c=m.groups()
            x=D(a or "0")+D(b)/D(c)
        elif m:=re.fullmatch(r"(\d+)([½¼¾])",s):
            x=D(m[1])+D(FRACTIONS[m[2]])
        elif m:=re.fullmatch(r"(.+?) (?:с|и) (половиной|половина|пол|четвертью|четверть|три четверти)",s):
            x=D(integer(m[1]))+D("0.5" if m[2].startswith("пол") else "0.75" if m[2]=="три четверти" else "0.25")
        elif m:=re.fullmatch(r"(?:(.+?) (?:целых|целая|целые|запятая) )?(.+?) (десятых|десятая|сотых|сотая|тысячных|тысячная)",s):
            n=integer(m[2])
            scale=10 if m[3].startswith("дес") else 100 if m[3].startswith("сот") else 1000
            if n>=scale:
                raise ValueError()
            x=D(integer(m[1]) if m[1] else 0)+D(n)/scale
        elif m:=re.fullmatch(r"(.+?) (?:рублей|рубля|рубль|руб) (\d{1,2}) (?:копеек|копейки|копейка|коп)",s):
            x=D(integer(m[1]))+D(m[2])/100
        elif m:=re.fullmatch(r"(.+?) (?:тысячи|тысяч|тыс|тыщи|тыщ)",s):
            x=number(m[1],field)*1000
        else:
            x=D(integer(s))
        return positive(x,field)
    except (ValueError, KeyError, ArithmeticError, OverflowError):
        raise Ask(field) from None


UNITS={
    "KILOGRAM":"кг кило килограмм килограмма килограммов килограммы килограмме кила кил кэгэ",
    "GRAM":"г гр грамм грамма граммов граммы", "TONS":"т тонна тонны тонн тонну",
    "LITERS":"л литр литра литров литры лит литровый литровых", "MILLILITRES":"мл миллилитр миллилитров миллилитра",
    "PIECES":"шт штуки штук штуку штука штучки штучек штучку штучка поштучно штуках",
    "UNITS":"ед единица единицы единиц", "HEADS":"гол голов головы голову голова",
    "METERS":"м метр метра метров", "CUBIC_METERS":"м3 м³ куб куба кубов кубометр кубометров",
    "MILLIMETERS":"мм миллиметр миллиметров", "CENTIMETERS":"см сантиметр сантиметров"}
UNIT={w:k for k,v in UNITS.items() for w in v.split()}


def unit(s):
    if s is None:
        return None
    t=clean(s)
    if t not in UNIT:
        raise Ask("unit","unknown")
    return UNIT[t]


def time_value(s):
    if s is None:
        return None
    t=clean(s)
    if t in ("полдень","полудень","полдня","полудня","полудню"):
        return "12:00"
    if t=="полночь":
        return "00:00"
    try:
        parts=re.fullmatch(r"(.+?) (утра|вечера|ночи|дня)",t)
        if parts:
            t=parts[1]
        if m:=re.fullmatch(r"(\d{1,2})[:. ч-](\d{2})",t):
            h,minute=map(int,m.groups())
        elif m:=re.fullmatch(r"(?:половин[аыеу] |пол[ -]?)(первого|второго|третьего|четвертого|пятого|шестого|седьмого|восьмого|девятого|десятого|одиннадцатого|двенадцатого)",t):
            h="первого второго третьего четвертого пятого шестого седьмого восьмого девятого десятого одиннадцатого двенадцатого".split().index(m[1])
            minute=30
        else:
            t=re.sub(r" (?:часа|часов|час|ч|часам)$","",t)
            t={"час":"один","пяти":"пять","шести":"шесть","семи":"семь","восьми":"восемь","девяти":"девять",
               "десяти":"десять","одиннадцати":"одиннадцать","двенадцати":"двенадцать"}.get(t,t)
            try:
                h=integer(t)
                minute=0
            except (KeyError,ValueError):
                if " " not in t:
                    raise
                head,tail=t.split(" ",1)
                h,minute=integer(head),integer(tail)
        if parts:
            if not 1<=h<=12:
                raise ValueError()
            h=h%12 + (12 if parts[2] in ("вечера","дня") else 0)
        elif not re.match(r"\d",t) and 1<=h<8:
            raise Ask("time","ambiguous",[f"{h:02}:{minute:02}",f"{h+12:02}:{minute:02}"])
        return time(h,minute).strftime("%H:%M")
    except (ValueError,KeyError,OverflowError):
        raise Ask("time") from None


MONTH={}
for m,words in enumerate(("январь января январе","февраль февраля феврале","март марта марте",
    "апрель апреля апреле","май мая мае","июнь июня июне","июль июля июле","август августа августе",
    "сентябрь сентября сентябре","октябрь октября октябре","ноябрь ноября ноябре","декабрь декабря декабре"),1):
    MONTH.update({w:m for w in words.split()})
DAYS="понедельник вторник среда четверг пятница суббота воскресенье".split()
WEEKDAYS={d:i for i,d in enumerate(DAYS)}
WEEKDAYS.update(среду=2,пятницу=4,субботу=5,понедельника=0,вторника=1,среды=2,четверга=3,пятницы=4,субботы=5,воскресенья=6)
ORDINALS={d:i for i,d in enumerate(("первого второго третьего четвертого пятого шестого седьмого восьмого девятого десятого "
    "одиннадцатого двенадцатого тринадцатого четырнадцатого пятнадцатого шестнадцатого семнадцатого восемнадцатого "
    "девятнадцатого двадцатого").split(),1)}
ORDINALS.update({"двадцать "+s:i+20 for s,i in list(ORDINALS.items()) if i<10})
ORDINALS.update({"тридцатого":30,"тридцать первого":31})
ORDINALS.update({re.sub("ого$","ое",name).replace("третьего","третье"):i for name,i in list(ORDINALS.items())})
RELATIVE={"сегодня":0,"вчера":-1,"позавчера":-2,"завтра":1,"послезавтра":2,"ныне":0,
          "сегодняшний день":0,"вчерашний день":-1,"день назад":-1,"неделю назад":-7,"через неделю":7}


def shift(days):
    return TODAY+timedelta(days=days)


def day(s,future=False):
    if s in RELATIVE:
        return shift(RELATIVE[s])
    if s in ORDINALS:
        return TODAY.replace(day=ORDINALS[s])
    if m:=re.fullmatch(r"(\d{1,2})-?(?:го|е|ое)(?: число| числа)?",s):
        return TODAY.replace(day=int(m[1]))
    if m:=re.fullmatch(r"([а-я]+) через неделю",s):
        if m[1] in WEEKDAYS:
            return shift(7+WEEKDAYS[m[1]]-TODAY.weekday())
    if m:=re.fullmatch(r"(?:(через) )?(.+?) (?:день|дня|дней|суток|сутки)( назад)?",s):
        if bool(m[1])==bool(m[3]):
            raise ValueError()
        return shift(integer(m[2])*(1 if m[1] else -1))
    if m:=re.fullmatch(r"(\d{4})-(\d\d)-(\d\d)",s):
        return date.fromisoformat(s)
    if m:=re.fullmatch(r"(\d{1,2})[./](\d{1,2})(?:[./](\d{2}|\d{4}))?",s):
        y=int(m[3] or TODAY.year)
        return date(y+2000 if y<100 else y,int(m[2]),int(m[1]))
    if m:=re.fullmatch(r"(.+?)(?:-го)? ([а-я]+)(?: (\d{4})(?: года)?)?",s):
        if m[2] in MONTH:
            n=ORDINALS.get(m[1]) or integer(m[1])
            return date(int(m[3] or TODAY.year),MONTH[m[2]],n)
    if m:=re.fullmatch(r"(?:(прошл\w+|минувш\w+|ближайш\w+|следующ\w+|эт\w+) )?([а-я]+)",s):
        if m[2] in WEEKDAYS:
            diff=WEEKDAYS[m[2]]-TODAY.weekday()
            if m[1]:
                if m[1].startswith(("прош","минув")):
                    diff-=7
                elif m[1].startswith("следующ"):
                    diff+=7
                elif m[1].startswith("ближайш"):
                    diff=diff%7 or 7
            else:
                diff=diff%7 if future else -((-diff)%7)
            return shift(diff)
    raise ValueError()


def exact_date(s,allow_future=False):
    if s is None:
        return None
    try:
        value=day(clean(s),allow_future)
        if not allow_future and (value>TODAY or value.year<2000):
            raise ValueError()
        return value.isoformat()
    except (KeyError,ValueError,OverflowError):
        raise Ask("date") from None


def last_month(y,m):
    return date(y,m,1),date(y,m,calendar.monthrange(y,m)[1])


def interval(s,kind):
    if s is None:
        if kind in {"notes","clients","tasks","events","writeoffs"}:
            return None,None
        if kind in {"sales","expenses","production","finance"}:
            raise Ask("date","missing")
        return date(2000,1,1),TODAY
    t=re.sub(r"^за ","",clean(s))
    if t in {"все время","весь период","все годы","все сроки","всегда"}:
        return date(2000,1,1),TODAY
    if t in {"неделю","последнюю неделю","последние семь дней","последние 7 дней"}:
        return shift(-6),TODAY
    if t in {"эту неделю","эта неделя","текущую неделю","с начала недели","неделя"}:
        return shift(-TODAY.weekday()),TODAY
    if t in {"прошлую неделю","прошлая неделя","минувшую неделю","предыдущую неделю","прошлой неделе","прошлой недели"}:
        monday=shift(-7-TODAY.weekday())
        return monday,monday+timedelta(days=6)
    if t in {"месяц","этот месяц","текущий месяц","с начала месяца","этом месяце","нынешний месяц"}:
        return TODAY.replace(day=1),TODAY
    if t in {"прошлый месяц","прошлом месяце","предыдущий месяц","минувший месяц","прошлого месяца"}:
        last=TODAY.replace(day=1)-timedelta(days=1)
        return last.replace(day=1),last
    if t in {"этот год","год","текущий год","с начала года"}:
        return TODAY.replace(day=1,month=1),TODAY
    if t in ("весну","весна","лето","осень"):
        m={"весну":3,"весна":3,"лето":6,"осень":9}[t]
        return date(TODAY.year,m,1),min(TODAY,last_month(TODAY.year,m+2)[1])
    if m:=re.fullmatch(r"(первую|вторую|третью|четвертую) неделю ([а-я]+)",t):
        index=("первую","вторую","третью","четвертую").index(m[1])
        first=date(TODAY.year,MONTH[m[2]],index*7+1)
        return first,first+timedelta(days=6)
    if t in {"прошлый год","минувший год"}:
        return date(TODAY.year-1,1,1),date(TODAY.year-1,12,31)
    if m:=re.fullmatch(r"(?:последни[ех] |прошедшие )?(.+?) (день|дня|дней|суток|сутки|недели|недель)",t):
        n=integer(m[1])*(7 if m[2].startswith("недел") else 1)
        return shift(1-n),TODAY
    if m:=re.fullmatch(r"([а-я]+)(?: (\d{4})(?: года)?)?",t):
        if m[1] in MONTH:
            first,last=last_month(int(m[2] or TODAY.year),MONTH[m[1]])
            return first,min(last,TODAY)
    if m:=re.fullmatch(r"(?:с )?(.+?)(?: по | до | ?[–—] ?| - )(.+)",t):
        left,right=m.groups()
        if left.isdigit() and " " in right and right.split(" ")[1] in MONTH:
            left+=" "+right.split(" ",1)[1]
        return day(left),day(right)
    if t.startswith("с "):
        return day(t[2:]),TODAY
    if t in ("со вчера","со вчерашнего дня"):
        return shift(-1),TODAY
    d=day(t,kind in ("tasks","events"))
    return d,d


def period(s,kind):
    try:
        begin,end=interval(s,kind)
        if begin is None:
            return None,None
        if begin>end or kind not in {"tasks","events"} and end>TODAY:
            raise ValueError()
        return begin.isoformat(),end.isoformat()
    except (ValueError,KeyError,OverflowError):
        raise Ask("date") from None
