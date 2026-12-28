"""Разрешение извлечённых фрагментов по закрытым справочникам, без нечёткого поиска."""
import re
from collections import defaultdict
from normalize import DIR, Ask, clean, required, unit, D

# Перечень допустимых словоизменений — явный, близость написаний не используется.
PRODUCTS=defaultdict(list)
for origin,units in DIR["products"].items():
    for suffix,titles in units.items():
        for title in titles:
            PRODUCTS[title].append((origin,suffix))


def forms(title):
    t=clean(title)
    result={t}
    if " " in t:
        return result
    if t[-1:] in ("а","я"):
        result.update(t[:-1]+v for v in ("ы","и","у","е","ой","ю","ей","ам","ами","ах","ь",""))
    elif t.endswith("ь"):
        result.update(t[:-1]+v for v in ("я","ю","и","ем","ей","е","ов"))
    elif t.endswith("о"):
        result.update(t[:-1]+v for v in ("а","у","ом","е","и",""))
    elif t.endswith("и"):
        result.update(t[:-1]+v for v in ("ей","ам","ах","ами"))
    else:
        result.update(t+v for v in ("а","у","ы","и","е","ом","ов","ам","ами","ах"))
    return result


ALIASES={
    "яйцо":"яйца яиц яйцами яйцах яички яичка яичек яйцо яйцом яичко",
    "молоко":"молочка молока молочко молочку молочком молоке надоила надоил надоили надоено надой надоено надои надоить надоилась",
    "картофель":"картошка картошки картошку картошкой картохи картоха картоху",
    "томат":"помидор помидоры помидоров помидорами помидорам томатов томаты",
    "огурец":"огурцы огурца огурцов огурцами огурчика огурчики огурчиков",
    "перец":"перца перцев перцы перцем", "лук":"лука лучок лука-севка",
    "свёкла":"свеклу свеклы свекол свекла", "овёс":"овса овсом овсу",
    "морковь":"морковка морковки морковку моркови","кабачок":"кабачка кабачки кабачков",
    "чеснок":"чеснока","яблоко":"яблок яблоки яблоками яблочек",
    "масло":"масла маслом","сок":"сока","кролятина":"крольчатина крольчатины",
    "сливки":"сливок сливках","груша":"груш грушу груши","вишня":"вишни вишен",
    "отруби":"отрубей","семена":"семян семенами", "удобрение":"удобрений удобрения",
    "ведро":"ведер ведра","доска":"досок доски","банка":"банок банки","мешок":"мешка мешков мешки",
    "дизель":"солярка солярки солярку дизтопливо дизтоплива","бензин":"бензина",
    "сметана":"сметанки сметанку","творог":"творога творожка творожок",
    "грибы":"грибов", "салат":"салата", "комбикорм":"комбика комбик комбикорма комбикорму",
    "зелень":"зелени","сыр":"сыра сыров сыры","мёд":"меду меда медом медок",
    "шерсть":"шерсти","капуста":"капусты капусту", "зерно":"зерна зерном"}
# Только известная позиция может иметь словарный вариант.
BY_PRODUCT=defaultdict(set)
for title in PRODUCTS:
    for s in forms(title)|set(ALIASES.get(title,"").split()):
        BY_PRODUCT[s].add(title)


def by_name(s, choices, field):
    key=clean(s)
    options=[]
    for name in choices:
        names=clean(name).split()
        parts=key.split()
        if len(parts)<=len(names) and all(t in forms(n) for t,n in zip(parts,names)):
            options.append(name)
    if len(options)!=1:
        raise Ask(field,"ambiguous" if options else "unknown",options)
    return options[0]


def client(s,project,field):
    if s is None:
        return None
    return by_name(s,DIR["projects"][project].get("buyers",DIR["buyers"]),field)


def lookup_animal(s,project):
    if s is None:
        return None
    cfg=DIR["projects"][project]
    animals=cfg.get("animals",DIR["animals"])
    words=clean(s).split()
    if not 1<=len(words)<=2:
        raise Ask("animal","unknown")
    possible=[(i,name,t) for i,name,t,_ in animals if words[-1] in forms(name)
              and (len(words)==1 or words[0] in forms(t))]
    if len(possible)!=1:
        raise Ask("animal","ambiguous" if possible else "unknown",
                  [f"{n} ({t})" for _,n,t in possible])
    return cfg["offset"]+possible[0][0]


def lookup_list(s,project):
    if s is None:
        return None
    ref=clean(s).lstrip("№").strip()
    candidates=[i+DIR["projects"][project]["offset"] for i,n in DIR["lists"]
        if ref in forms(n) or ref==str(i+DIR["projects"][project]["offset"])]
    if len(candidates)!=1:
        raise Ask("list","unknown")
    return candidates[0]


def which_origin(s):
    if s is None:
        return None
    key=clean(s)
    if re.fullmatch(r"(сво[еиюйя]|собственн|наш|домашн|выращенн)[а-я]*(?: (?:производства|урожая))?",key):
        return "ADD"
    if re.fullmatch(r"(покупн|купленн|покупк|закуп[ак]|приобретенн|магазинн)[а-я]*",key):
        return "EXPENSES"
    raise Ask("origin","unknown")


def product(d,op,kind=None):
    raw=d.get("p")
    u=unit(d.get("u"))
    orig=which_origin(d.get("o"))
    if raw is None:
        if op!="F":
            raise Ask("product","missing")
        if u or orig:
            raise Ask("product","missing")
        return None,None,None
    key=clean(raw)
    names=BY_PRODUCT.get(key,set())
    if not names:
        if op=="C": # Услуги и новые покупки имеют буквальные названия.
            return raw.lower(),u,"EXPENSES"
        if op=="A" and u is not None:
            return raw.lower(),u,"ADD"
        raise Ask("product","unknown")
    if len(names)!=1:
        raise Ask("product","ambiguous",names)
    name=next(iter(names))
    options=PRODUCTS[name]
    if op=="A" or kind=="production":
        if orig and orig!="ADD":
            raise Ask("origin","conflict")
        orig="ADD"
    if op=="C" or kind=="expenses":
        if orig and orig!="EXPENSES":
            raise Ask("origin","conflict")
        orig="EXPENSES"
    origins={o for o,_ in options}
    if orig is None and len(origins)>1:
        raise Ask("origin","ambiguous",origins)
    orig=orig or next(iter(origins))
    if orig not in origins and op not in ("A","C"):
        raise Ask("origin","conflict",origins)
    units={v for o,v in options if o==orig} or {v for _,v in options}
    if u is None and len(units)>1:
        raise Ask("unit","ambiguous",units)
    if u is None:
        u=next(iter(units))
    if u not in units and not ((u=="GRAM" and "KILOGRAM" in units) or (
            u=="MILLILITRES" and "LITERS" in units) or (u=="TONS" and "KILOGRAM" in units)):
        raise Ask("unit","conflict",units)
    return name,u,orig


def canonical_unit(name,u):
    choices={v for _,v in PRODUCTS.get(name,[])}
    for initial,canonical,factor in [("GRAM","KILOGRAM","0.001"),("MILLILITRES","LITERS","0.001"),
                                       ("TONS","KILOGRAM","1000")]:
        if initial==u and canonical in choices:
            return canonical,D(factor)
    return u,D(1)


# species, тип отдельной особи, тип группы. Пол только из явного различения.
SPECIES={}
def species(code,individual,group,words,sex=None):
    for w in words.split():
        SPECIES[w]=(code,individual,group,sex)

species("COW","корова","коровы","корова корову коровы коров коровам коровой коровок коровку крс")
species("COW","бык","коровы","бык быка быков бычок бычка бычков бычки быки",True)
species("COW","тёлка","коровы","телка телку телки телок телочку телочек телочка",False)
species("COW","телёнок","коровы","теленок теленка телят телята теленочка")
species("GOAT","коза","козы","коза козу козы коз козочку козочек козочка")
species("GOAT","козёл","козы","козел козла козлов козлик козлика козликов",True)
species("GOAT","козлёнок","козы","козленок козленка козлят козлята козляток")
species("PIG","свинья","свиньи","свинья свинью свиней свиньи свиноматку свиноматок")
species("PIG","поросёнок","свиньи","поросенок поросенка поросят поросята поросеночка")
species("PIG","хряк","свиньи","хряк хряка хряков",True)
species("SHEEP","овца","овцы","овца овцу овец овцы овечек овечка овечку овцематку овцематок")
species("SHEEP","баран","овцы","баран барана баранов баранчика баранчиков барашков барашка",True)
species("SHEEP","ягнёнок","овцы","ягненок ягненка ягнята ягнят")
species("RABBIT","кролик","кролики","кролик кролика кроликов кролики крольчат крольчонка крольчата")
species("RABBIT","крольчиха","кролики","крольчиха крольчиху крольчих",False)
species("HORSE","лошадь","лошади","лошадь лошадей лошади лошадку лошадок")
species("HORSE","кобыла","лошади","кобыла кобылу кобылку кобыл",False)
species("HORSE","жеребец","лошади","жеребец жеребца жеребцов коня конь коней",True)
species("HORSE","жеребёнок","лошади","жеребенка жеребенок жеребят")
species("CHICKEN","курица","курицы","курица курицу курицы куры кур курочек курочка курочки курочку несушку несушка несушек несушки")
species("CHICKEN","цыплёнок","курицы","цыпленка цыпленок цыплят цыплята")
species("CHICKEN","петух","курицы","петуха петух петухов петушка петушков",True)
species("TURKEY","индюк","индюки","индюк индюка индюков индюшат индюшонка")
species("TURKEY","индейка","индюки","индейка индейку индеек индюшку индюшек",False)
species("DUCK","утка","утки","утка утку уток утки утята утят утенка утенок уточку уточек")
species("DUCK","селезень","утки","селезень селезня селезней",True)
species("GOOSE","гусь","гуси","гусь гуся гусей гуси гусят гусенка")
species("GOOSE","гусыня","гуси","гусыню гусыня гусынь",False)
species("QUAIL","перепел","перепела","перепел перепела перепелов перепелят")
species("QUAIL","перепёлка","перепела","перепелка перепелку перепелок перепелки",False)
species("PHEASANT","фазан","фазаны","фазан фазана фазанов")
species("MUSCOVY_DUCK","индоутка","индоутки","индоуток индоутку индоутка индоутки")


def animal_type(s):
    key=clean(required(s,"type"))
    key=re.sub(r"^(?:дойн|молочн|племенн|взросл|молод)[а-я]+ ","",key)
    if key not in SPECIES:
        raise Ask("type","unknown")
    return SPECIES[key]
