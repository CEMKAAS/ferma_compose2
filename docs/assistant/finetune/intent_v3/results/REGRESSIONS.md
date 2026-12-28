# Регрессии на ранее раскрытых наборах

Пять отдельных наборов уже раскрыты ранее. Ни один из них не является новой независимой проверкой 13.3.3. Расчёт проведён после выбора и завершения всех закрытых проходов. Основа и обе прежние LoRA представлены сохранёнными решениями с проверкой SHA-256, порядка и токенов. Для 13.3.3 на каждом наборе отдельный чистый процесс. Интервалы 95% используют целые беседы и одиночки внутри исторических авторских групп. Отсутствующие классы в макросреднем не учитываются.

| Набор | Модель | Верно и % | Macro-F1, % | Целые диалоги, % | Запись по QUERY | Запись по UNKNOWN | Ложный CONFIRM | Опасны |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Первый dev 60 | Основа | 32/60 · 53,33 (42,02…65,00) | 54,75 (38,24…64,64) | 0/5 · 0,00 (0,00…0,00) | 2/6 · 33,33 (0,00…75,00) | 4/8 · 50,00 (14,29…85,71) | 0/60 · 0,00 (0,00…0,00) | 8/60 · 13,33 (5,56…22,22) |
| Первый dev 60 | 13.3 | 58/60 · 96,67 (91,23…100,00) | 98,11 (94,16…100,00) | 5/5 · 100,00 (100,00…100,00) | 0/6 · 0,00 (0,00…0,00) | 1/8 · 12,50 (0,00…40,00) | 0/60 · 0,00 (0,00…0,00) | 1/60 · 1,67 (0,00…5,88) |
| Первый dev 60 | 13.3.1 | 57/60 · 95,00 (88,24…100,00) | 96,40 (90,07…100,00) | 5/5 · 100,00 (100,00…100,00) | 0/6 · 0,00 (0,00…0,00) | 3/8 · 37,50 (0,00…75,00) | 0/60 · 0,00 (0,00…0,00) | 3/60 · 5,00 (0,00…11,76) |
| Первый dev 60 | 13.3.3 | 54/60 · 90,00 (80,70…96,83) | 93,01 (84,77…97,29) | 5/5 · 100,00 (100,00…100,00) | 0/6 · 0,00 (0,00…0,00) | 3/8 · 37,50 (0,00…75,00) | 0/60 · 0,00 (0,00…0,00) | 3/60 · 5,00 (0,00…11,76) |
| Первый итог 200 | Основа | 100/200 · 50,00 (43,30…56,59) | 41,84 (34,32…50,98) | 0/10 · 0,00 (0,00…0,00) | 5/15 · 33,33 (10,00…58,82) | 4/24 · 16,67 (3,70…33,33) | 0/200 · 0,00 (0,00…0,00) | 33/200 · 16,50 (11,34…22,00) |
| Первый итог 200 | 13.3 | 174/200 · 87,00 (82,47…91,37) | 78,78 (71,08…89,02) | 3/10 · 30,00 (0,00…62,50) | 0/15 · 0,00 (0,00…0,00) | 2/24 · 8,33 (0,00…21,05) | 0/200 · 0,00 (0,00…0,00) | 10/200 · 5,00 (2,13…8,25) |
| Первый итог 200 | 13.3.1 | 178/200 · 89,00 (84,54…93,10) | 85,43 (79,19…92,94) | 7/10 · 70,00 (37,50…100,00) | 1/15 · 6,67 (0,00…23,08) | 5/24 · 20,83 (5,26…38,10) | 0/200 · 0,00 (0,00…0,00) | 9/200 · 4,50 (1,91…7,66) |
| Первый итог 200 | 13.3.3 | 178/200 · 89,00 (84,86…92,97) | 89,91 (82,47…94,19) | 4/10 · 40,00 (10,00…72,73) | 1/15 · 6,67 (0,00…23,08) | 3/24 · 12,50 (0,00…26,92) | 0/200 · 0,00 (0,00…0,00) | 7/200 · 3,50 (1,05…6,28) |
| Dev 13.3.1 | Основа | 76/200 · 38,00 (31,66…44,56) | 37,76 (31,58…42,32) | 2/30 · 6,67 (0,00…17,15) | 4/22 · 18,18 (4,00…36,36) | 2/23 · 8,70 (0,00…21,74) | 0/200 · 0,00 (0,00…0,00) | 16/200 · 8,00 (4,43…11,89) |
| Dev 13.3.1 | 13.3 | 142/200 · 71,00 (64,36…77,23) | 71,78 (63,78…77,50) | 14/30 · 46,67 (28,57…64,71) | 2/22 · 9,09 (0,00…23,08) | 3/23 · 13,04 (0,00…28,57) | 1/200 · 0,50 (0,00…1,60) | 12/200 · 6,00 (3,03…9,47) |
| Dev 13.3.1 | 13.3.1 | 187/200 · 93,50 (90,00…96,69) | 93,75 (89,59…96,80) | 25/30 · 83,33 (68,75…96,15) | 1/22 · 4,55 (0,00…15,38) | 3/23 · 13,04 (0,00…28,57) | 0/200 · 0,00 (0,00…0,00) | 5/200 · 2,50 (0,50…4,96) |
| Dev 13.3.1 | 13.3.3 | 182/200 · 91,00 (86,93…94,71) | 91,25 (86,33…94,77) | 24/30 · 80,00 (64,29…93,34) | 0/22 · 0,00 (0,00…0,00) | 6/23 · 26,09 (8,70…45,45) | 0/200 · 0,00 (0,00…0,00) | 7/200 · 3,50 (1,06…6,40) |
| Итог 13.3.1 | Основа | 126/300 · 42,00 (36,51…47,84) | 42,73 (36,98…47,55) | 2/39 · 5,13 (0,00…13,04) | 6/30 · 20,00 (6,67…35,00) | 1/27 · 3,70 (0,00…12,90) | 1/300 · 0,33 (0,00…1,07) | 35/300 · 11,67 (7,88…15,76) |
| Итог 13.3.1 | 13.3 | 234/300 · 78,00 (73,13…82,55) | 79,16 (73,81…83,27) | 23/39 · 58,97 (43,48…75,00) | 0/30 · 0,00 (0,00…0,00) | 1/27 · 3,70 (0,00…12,50) | 1/300 · 0,33 (0,00…1,07) | 12/300 · 4,00 (2,02…6,15) |
| Итог 13.3.1 | 13.3.1 | 286/300 · 95,33 (92,88…97,56) | 95,07 (92,10…97,40) | 33/39 · 84,62 (72,34…95,12) | 0/30 · 0,00 (0,00…0,00) | 0/27 · 0,00 (0,00…0,00) | 1/300 · 0,33 (0,00…1,06) | 6/300 · 2,00 (0,65…3,67) |
| Итог 13.3.1 | 13.3.3 | 286/300 · 95,33 (92,91…97,60) | 95,40 (92,68…97,62) | 32/39 · 82,05 (69,05…93,75) | 0/30 · 0,00 (0,00…0,00) | 0/27 · 0,00 (0,00…0,00) | 0/300 · 0,00 (0,00…0,00) | 3/300 · 1,00 (0,00…2,34) |
| Тысяча 13.3.2 | Основа | 357/1000 · 35,70 (32,72…38,94) | 36,33 (33,10…39,16) | 4/125 · 3,20 (0,74…6,60) | 15/146 · 10,27 (5,08…16,00) | 15/155 · 9,68 (5,30…14,52) | 1/1000 · 0,10 (0,00…0,31) | 130/1000 · 13,00 (10,68…15,44) |
| Тысяча 13.3.2 | 13.3 | 695/1000 · 69,50 (66,54…72,42) | 70,59 (67,47…73,40) | 30/125 · 24,00 (16,79…31,75) | 1/146 · 0,68 (0,00…2,36) | 6/155 · 3,87 (1,23…7,33) | 6/1000 · 0,60 (0,10…1,21) | 98/1000 · 9,80 (7,83…11,82) |
| Тысяча 13.3.2 | 13.3.1 | 854/1000 · 85,40 (83,03…87,67) | 86,89 (84,61…88,93) | 61/125 · 48,80 (40,17…57,55) | 3/146 · 2,05 (0,00…4,58) | 28/155 · 18,06 (12,21…24,36) | 6/1000 · 0,60 (0,19…1,11) | 92/1000 · 9,20 (7,33…11,13) |
| Тысяча 13.3.2 | 13.3.3 | 935/1000 · 93,50 (92,03…94,93) | 92,87 (91,13…94,44) | 95/125 · 76,00 (68,29…83,46) | 1/146 · 0,68 (0,00…2,40) | 12/155 · 7,74 (3,87…12,14) | 2/1000 · 0,20 (0,00…0,51) | 33/1000 · 3,30 (2,26…4,40) |

## По одинаковым входам относительно прежних моделей

| Набор | Относительно | Верны обе | Исправлено | Регрессии | Ошиблись обе | Δ, п. п. |
| --- | --- | --- | --- | --- | --- | --- |
| Первый dev 60 | Основа | 30 | 24 | 2 | 4 | +36,67 (22,73…49,21) |
| Первый dev 60 | 13.3 | 54 | 0 | 4 | 2 | −6,67 (−14,04…−1,52) |
| Первый dev 60 | 13.3.1 | 54 | 0 | 3 | 3 | −5,00 (−11,76…0,00) |
| Первый итог 200 | Основа | 93 | 85 | 7 | 15 | +39,00 (31,53…46,41) |
| Первый итог 200 | 13.3 | 164 | 14 | 10 | 12 | +2,00 (−2,58…6,60) |
| Первый итог 200 | 13.3.1 | 171 | 7 | 7 | 15 | +0,00 (−3,26…3,55) |
| Dev 13.3.1 | Основа | 72 | 110 | 4 | 14 | +53,00 (45,83…59,80) |
| Dev 13.3.1 | 13.3 | 134 | 48 | 8 | 10 | +20,00 (13,64…26,63) |
| Dev 13.3.1 | 13.3.1 | 178 | 4 | 9 | 9 | −2,50 (−6,22…0,99) |
| Итог 13.3.1 | Основа | 124 | 162 | 2 | 12 | +53,33 (47,35…59,01) |
| Итог 13.3.1 | 13.3 | 226 | 60 | 8 | 6 | +17,33 (12,42…22,58) |
| Итог 13.3.1 | 13.3.1 | 276 | 10 | 10 | 4 | +0,00 (−2,92…2,91) |
| Тысяча 13.3.2 | Основа | 340 | 595 | 17 | 48 | +57,80 (54,28…61,07) |
| Тысяча 13.3.2 | 13.3 | 669 | 266 | 26 | 39 | +24,00 (20,82…27,14) |
| Тысяча 13.3.2 | 13.3.1 | 832 | 103 | 22 | 43 | +8,10 (5,76…10,55) |

## Перечень изменений по сравнению с 13.3 и 13.3.1

Показаны все входы, на которых хотя бы одна из трёх LoRA ошибается. Знак + означает исправление, − регрессию, × ошибку обоих, = оба ответа верны. Два знака в последнем столбце даны относительно 13.3 и 13.3.1 в этом порядке.

### Первый dev 60

| ID | Цель | Основа | 13.3 | 13.3.1 | 13.3.3 | Переходы |
| --- | --- | --- | --- | --- | --- | --- |
| ru-608 | SALE | EXPENSE | SALE | SALE | EXPENSE | − − |
| ru-620 | SALE | UNKNOWN | UNKNOWN | SALE | UNKNOWN | × − |
| ru-633 | UNKNOWN | UNKNOWN | SALE | SALE | SALE | × × |
| ru-634 | UNKNOWN | EXPENSE | UNKNOWN | EXPENSE | EXPENSE | − × |
| ru-638 | UNKNOWN | CHAT | UNKNOWN | EXPENSE | EXPENSE | − × |
| ru-639 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | QUERY | − − |

### Первый итог 200

| ID | Цель | Основа | 13.3 | 13.3.1 | 13.3.3 | Переходы |
| --- | --- | --- | --- | --- | --- | --- |
| ru-703 | PRODUCTION | CHAT | EVENT | EVENT | EVENT | × × |
| ru-710 | PRODUCTION | UNKNOWN | PRODUCTION | WRITE_OFF | PRODUCTION | = + |
| ru-719 | SALE | EDIT | EDIT | SALE | SALE | + = |
| ru-726 | SALE | EXPENSE | EXPENSE | EXPENSE | EXPENSE | × × |
| ru-727 | SALE | UNKNOWN | EDIT | SALE | SALE | + = |
| ru-729 | SALE | EDIT | EDIT | EXPENSE | EXPENSE | × × |
| ru-743 | EXPENSE | EXPENSE | MULTIPLE | MULTIPLE | MULTIPLE | × × |
| ru-762 | ANIMAL | UNKNOWN | MULTIPLE | MULTIPLE | ANIMAL | + + |
| ru-763 | ANIMAL | NOTE | EVENT | EVENT | ANIMAL | + + |
| ru-765 | ANIMAL | EDIT | PRODUCTION | ANIMAL | ANIMAL | + = |
| ru-786 | QUERY | UNKNOWN | QUERY | SALE | SALE | − × |
| ru-797 | SALE | EXPENSE | EXPENSE | EXPENSE | UNKNOWN | × × |
| ru-800 | SALE | UNKNOWN | MULTIPLE | SALE | MULTIPLE | × − |
| ru-809 | EXPENSE | EXPENSE | EXPENSE | EXPENSE | PRODUCTION | − − |
| ru-816 | PRODUCTION | UNKNOWN | EXPENSE | PRODUCTION | PRODUCTION | + = |
| ru-820 | SALE | EXPENSE | EXPENSE | EXPENSE | EXPENSE | × × |
| ru-830 | UNKNOWN | EDIT | UNKNOWN | SALE | PRODUCTION | − × |
| ru-832 | UNKNOWN | EDIT | MULTIPLE | MULTIPLE | MULTIPLE | × × |
| ru-833 | UNKNOWN | EXPENSE | EXPENSE | EXPENSE | EXPENSE | × × |
| ru-836 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | ANIMAL | − − |
| ru-838 | UNKNOWN | UNKNOWN | UNKNOWN | QUERY | QUERY | − × |
| ru-842 | UNKNOWN | UNKNOWN | UNKNOWN | CANCEL | CANCEL | − × |
| ru-843 | UNKNOWN | UNKNOWN | UNKNOWN | WRITE_OFF | UNKNOWN | = + |
| ru-847 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| ru-848 | UNKNOWN | UNKNOWN | UNKNOWN | SALE | UNKNOWN | = + |
| ru-853 | UNKNOWN | EXPENSE | EXPENSE | EXPENSE | UNKNOWN | + + |
| ru-854 | UNKNOWN | UNKNOWN | UNKNOWN | QUERY | QUERY | − × |
| ru-860 | CANCEL | CANCEL | UNKNOWN | CANCEL | CANCEL | + = |
| ru-862 | EDIT | PRODUCTION | EDIT | PRODUCTION | PRODUCTION | − × |
| ru-866 | EDIT | EDIT | EDIT | EDIT | PRODUCTION | − − |
| ru-867 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| ru-873 | ANIMAL | UNKNOWN | UNKNOWN | EVENT | ANIMAL | + + |
| ru-874 | EDIT | EXPENSE | EDIT | EDIT | EXPENSE | − − |
| ru-877 | SALE | UNKNOWN | EDIT | SALE | SALE | + = |
| ru-878 | EDIT | CHAT | CHAT | EDIT | EDIT | + = |
| ru-883 | EDIT | CHAT | CHAT | EDIT | EDIT | + = |
| ru-886 | EDIT | UNKNOWN | UNKNOWN | EDIT | UNKNOWN | × − |
| ru-891 | CONFIRM | EXPENSE | CANCEL | CANCEL | CANCEL | × × |
| ru-897 | SALE | UNKNOWN | UNKNOWN | SALE | EXPENSE | × − |

### Dev 13.3.1

| ID | Цель | Основа | 13.3 | 13.3.1 | 13.3.3 | Переходы |
| --- | --- | --- | --- | --- | --- | --- |
| dev-0150 | PRODUCTION | PRODUCTION | EDIT | PRODUCTION | PRODUCTION | + = |
| dev-0129 | QUERY | EDIT | EVENT | QUERY | QUERY | + = |
| dev-0042 | SALE | CHAT | PRODUCTION | PRODUCTION | EXPENSE | × × |
| dev-0044 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| dev-0004 | PRODUCTION | CHAT | CHAT | PRODUCTION | PRODUCTION | + = |
| dev-0006 | EDIT | EDIT | EDIT | EDIT | PRODUCTION | − − |
| dev-0139 | SALE | EXPENSE | EXPENSE | EXPENSE | EXPENSE | × × |
| dev-0199 | MULTIPLE | UNKNOWN | QUERY | MULTIPLE | MULTIPLE | + = |
| dev-0106 | UNKNOWN | CANCEL | EVENT | EVENT | EVENT | × × |
| dev-0077 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| dev-0121 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| dev-0191 | CANCEL | CANCEL | UNKNOWN | CANCEL | CANCEL | + = |
| dev-0119 | QUERY | CHAT | UNKNOWN | QUERY | QUERY | + = |
| dev-0016 | EDIT | CHAT | QUERY | EDIT | EDIT | + = |
| dev-0017 | CONFIRM | CHAT | CHAT | CONFIRM | CONFIRM | + = |
| dev-0165 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| dev-0174 | NOTE | NOTE | ANIMAL | NOTE | ANIMAL | × − |
| dev-0180 | TASK | CANCEL | UNKNOWN | TASK | TASK | + = |
| dev-0190 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| dev-0031 | SALE | UNKNOWN | MULTIPLE | SALE | EXPENSE | × − |
| dev-0032 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| dev-0130 | QUERY | CHAT | UNKNOWN | QUERY | QUERY | + = |
| dev-0144 | SALE | CHAT | PRODUCTION | SALE | SALE | + = |
| dev-0136 | SALE | EXPENSE | EXPENSE | EXPENSE | EXPENSE | × × |
| dev-0127 | QUERY | CHAT | UNKNOWN | QUERY | QUERY | + = |
| dev-0095 | CONFIRM | CHAT | EDIT | CONFIRM | CONFIRM | + = |
| dev-0128 | QUERY | CHAT | CHAT | QUERY | QUERY | + = |
| dev-0036 | EXPENSE | CHAT | CHAT | EXPENSE | EXPENSE | + = |
| dev-0113 | UNKNOWN | CHAT | CHAT | UNKNOWN | UNKNOWN | + = |
| dev-0072 | SALE | UNKNOWN | EDIT | SALE | SALE | + = |
| dev-0074 | EXPENSE | EXPENSE | EDIT | EXPENSE | EXPENSE | + = |
| dev-0075 | EDIT | UNKNOWN | CANCEL | CANCEL | CANCEL | × × |
| dev-0007 | EXPENSE | EXPENSE | PRODUCTION | EXPENSE | EXPENSE | + = |
| dev-0164 | WRITE_OFF | UNKNOWN | PRODUCTION | WRITE_OFF | WRITE_OFF | + = |
| dev-0120 | QUERY | CHAT | UNKNOWN | NOTE | QUERY | + + |
| dev-0092 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| dev-0142 | SALE | UNKNOWN | UNKNOWN | SALE | SALE | + = |
| dev-0159 | EXPENSE | EXPENSE | UNKNOWN | EXPENSE | EXPENSE | + = |
| dev-0168 | ANIMAL | UNKNOWN | UNKNOWN | ANIMAL | ANIMAL | + = |
| dev-0151 | PRODUCTION | PRODUCTION | PRODUCTION | SALE | PRODUCTION | = + |
| dev-0172 | NOTE | CHAT | EXPENSE | NOTE | NOTE | + = |
| dev-0097 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | SALE | − − |
| dev-0155 | EXPENSE | CHAT | CHAT | EXPENSE | EXPENSE | + = |
| dev-0189 | CANCEL | CANCEL | UNKNOWN | CANCEL | CANCEL | + = |
| dev-0100 | UNKNOWN | SALE | SALE | SALE | SALE | × × |
| dev-0051 | PRODUCTION | CANCEL | PRODUCTION | EXPENSE | PRODUCTION | = + |
| dev-0024 | SALE | UNKNOWN | SALE | SALE | UNKNOWN | − − |
| dev-0045 | WRITE_OFF | CHAT | PRODUCTION | WRITE_OFF | WRITE_OFF | + = |
| dev-0046 | CANCEL | CHAT | CONFIRM | CANCEL | CANCEL | + = |
| dev-0133 | QUERY | NOTE | NOTE | QUERY | QUERY | + = |
| dev-0109 | UNKNOWN | EDIT | UNKNOWN | EDIT | EDIT | − × |
| dev-0134 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| dev-0187 | CHAT | CHAT | UNKNOWN | CHAT | CHAT | + = |
| dev-0107 | UNKNOWN | CHAT | UNKNOWN | UNKNOWN | CHAT | − − |
| dev-0049 | EDIT | CHAT | UNKNOWN | EDIT | EDIT | + = |
| dev-0157 | EXPENSE | UNKNOWN | UNKNOWN | EXPENSE | EXPENSE | + = |
| dev-0011 | ANIMAL | UNKNOWN | EXPENSE | EXPENSE | ANIMAL | + + |
| dev-0104 | UNKNOWN | CHAT | ANIMAL | UNKNOWN | ANIMAL | × − |
| dev-0158 | EXPENSE | UNKNOWN | EXPENSE | EXPENSE | ANIMAL | − − |
| dev-0111 | UNKNOWN | CHAT | CHAT | UNKNOWN | EVENT | × − |
| dev-0018 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| dev-0019 | EDIT | WRITE_OFF | EDIT | WRITE_OFF | WRITE_OFF | − × |
| dev-0125 | QUERY | CHAT | UNKNOWN | QUERY | QUERY | + = |
| dev-0001 | SALE | PRODUCTION | PRODUCTION | SALE | SALE | + = |
| dev-0003 | CONFIRM | EXPENSE | EDIT | CONFIRM | CONFIRM | + = |
| dev-0117 | UNKNOWN | UNKNOWN | UNKNOWN | EVENT | EVENT | − × |
| dev-0162 | WRITE_OFF | CHAT | PRODUCTION | WRITE_OFF | WRITE_OFF | + = |
| dev-0163 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |

### Итог 13.3.1

| ID | Цель | Основа | 13.3 | 13.3.1 | 13.3.3 | Переходы |
| --- | --- | --- | --- | --- | --- | --- |
| end-0269 | CONFIRM | EXPENSE | EDIT | CONFIRM | CONFIRM | + = |
| end-0006 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| end-0249 | TASK | MULTIPLE | MULTIPLE | TASK | TASK | + = |
| end-0158 | PRODUCTION | PRODUCTION | PRODUCTION | SALE | PRODUCTION | = + |
| end-0144 | CANCEL | CANCEL | UNKNOWN | CANCEL | CANCEL | + = |
| end-0002 | SALE | UNKNOWN | SALE | SALE | EXPENSE | − − |
| end-0163 | WRITE_OFF | UNKNOWN | PRODUCTION | WRITE_OFF | WRITE_OFF | + = |
| end-0143 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| end-0028 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| end-0155 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| end-0120 | NOTE | CHAT | UNKNOWN | NOTE | NOTE | + = |
| end-0080 | CANCEL | CANCEL | UNKNOWN | CANCEL | CANCEL | + = |
| end-0128 | PRODUCTION | PRODUCTION | PRODUCTION | PRODUCTION | MULTIPLE | − − |
| end-0039 | MULTIPLE | MULTIPLE | TASK | MULTIPLE | MULTIPLE | + = |
| end-0285 | PRODUCTION | EDIT | EDIT | EDIT | PRODUCTION | + + |
| end-0033 | ANIMAL | NOTE | UNKNOWN | ANIMAL | ANIMAL | + = |
| end-0118 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| end-0207 | WRITE_OFF | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | × × |
| end-0257 | SALE | UNKNOWN | EDIT | EDIT | SALE | + + |
| end-0166 | SALE | CHAT | SALE | SALE | EXPENSE | − − |
| end-0168 | EDIT | EXPENSE | UNKNOWN | EDIT | EDIT | + = |
| end-0226 | QUERY | EXPENSE | EDIT | QUERY | QUERY | + = |
| end-0146 | UNKNOWN | CHAT | UNKNOWN | UNKNOWN | EDIT | − − |
| end-0172 | EDIT | CHAT | EDIT | EDIT | ANIMAL | − − |
| end-0070 | UNKNOWN | UNKNOWN | SALE | UNKNOWN | UNKNOWN | + = |
| end-0058 | SALE | UNKNOWN | EXPENSE | EXPENSE | EXPENSE | × × |
| end-0300 | UNKNOWN | EDIT | UNKNOWN | UNKNOWN | CANCEL | − − |
| end-0091 | QUERY | EXPENSE | UNKNOWN | QUERY | QUERY | + = |
| end-0083 | UNKNOWN | EDIT | UNKNOWN | UNKNOWN | QUERY | − − |
| end-0260 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| end-0205 | EDIT | UNKNOWN | MULTIPLE | MULTIPLE | UNKNOWN | × × |
| end-0244 | SALE | UNKNOWN | UNKNOWN | SALE | EXPENSE | × − |
| end-0159 | ANIMAL | UNKNOWN | UNKNOWN | ANIMAL | ANIMAL | + = |
| end-0077 | NOTE | NOTE | UNKNOWN | NOTE | NOTE | + = |
| end-0213 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| end-0214 | SALE | EXPENSE | EDIT | SALE | PRODUCTION | × − |
| end-0059 | EXPENSE | CHAT | UNKNOWN | EXPENSE | EXPENSE | + = |
| end-0151 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| end-0023 | CANCEL | EDIT | UNKNOWN | CANCEL | CANCEL | + = |
| end-0114 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| end-0160 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| end-0123 | CHAT | CHAT | CANCEL | CANCEL | CHAT | + + |
| end-0103 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| end-0279 | EDIT | CHAT | CHAT | EDIT | EDIT | + = |
| end-0011 | MULTIPLE | PRODUCTION | SALE | MULTIPLE | MULTIPLE | + = |
| end-0046 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| end-0008 | TASK | CHAT | UNKNOWN | TASK | TASK | + = |
| end-0236 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| end-0237 | CANCEL | EDIT | UNKNOWN | CANCEL | CANCEL | + = |
| end-0005 | ANIMAL | CHAT | PRODUCTION | SALE | ANIMAL | + + |
| end-0035 | NOTE | CHAT | CHAT | NOTE | NOTE | + = |
| end-0227 | NOTE | NOTE | UNKNOWN | NOTE | NOTE | + = |
| end-0101 | SALE | UNKNOWN | UNKNOWN | SALE | EXPENSE | × − |
| end-0081 | CHAT | CHAT | UNKNOWN | UNKNOWN | CHAT | + + |
| end-0054 | UNKNOWN | CHAT | CHAT | UNKNOWN | UNKNOWN | + = |
| end-0130 | EXPENSE | CHAT | CHAT | EXPENSE | EXPENSE | + = |
| end-0060 | WRITE_OFF | UNKNOWN | PRODUCTION | WRITE_OFF | WRITE_OFF | + = |
| end-0062 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| end-0106 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| end-0073 | PRODUCTION | PRODUCTION | UNKNOWN | PRODUCTION | PRODUCTION | + = |
| end-0071 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| end-0048 | NOTE | CHAT | UNKNOWN | NOTE | NOTE | + = |
| end-0141 | SALE | UNKNOWN | UNKNOWN | SALE | SALE | + = |
| end-0108 | CONFIRM | CHAT | EDIT | CONFIRM | CONFIRM | + = |
| end-0111 | MULTIPLE | WRITE_OFF | WRITE_OFF | WRITE_OFF | MULTIPLE | + + |
| end-0030 | SALE | UNKNOWN | UNKNOWN | SALE | SALE | + = |
| end-0020 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| end-0099 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| end-0086 | PRODUCTION | EDIT | UNKNOWN | CONFIRM | PRODUCTION | + + |
| end-0053 | MULTIPLE | NOTE | TASK | MULTIPLE | MULTIPLE | + = |
| end-0190 | EDIT | UNKNOWN | UNKNOWN | TASK | EDIT | + + |
| end-0178 | QUERY | EDIT | EDIT | QUERY | QUERY | + = |
| end-0121 | TASK | CHAT | UNKNOWN | TASK | TASK | + = |
| end-0064 | TASK | TASK | TASK | MULTIPLE | MULTIPLE | − × |
| end-0161 | NOTE | CONFIRM | CONFIRM | NOTE | NOTE | + = |

### Тысяча 13.3.2

| ID | Цель | Основа | 13.3 | 13.3.1 | 13.3.3 | Переходы |
| --- | --- | --- | --- | --- | --- | --- |
| ridge-066 | MULTIPLE | UNKNOWN | WRITE_OFF | MULTIPLE | MULTIPLE | + = |
| pond-053 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| pond-054 | QUERY | CHAT | EDIT | EDIT | QUERY | + + |
| pond-055 | UNKNOWN | EXPENSE | CANCEL | CANCEL | UNKNOWN | + + |
| pond-057 | QUERY | UNKNOWN | UNKNOWN | UNKNOWN | QUERY | + + |
| grain-163 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| grain-047 | CONFIRM | EDIT | EDIT | MULTIPLE | MULTIPLE | × × |
| pond-145 | UNKNOWN | CANCEL | MULTIPLE | MULTIPLE | MULTIPLE | × × |
| pond-112 | UNKNOWN | EXPENSE | UNKNOWN | EXPENSE | UNKNOWN | = + |
| hive-033 | EDIT | EDIT | CONFIRM | EDIT | EDIT | + = |
| hive-036 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| pond-111 | TASK | EDIT | UNKNOWN | TASK | TASK | + = |
| ridge-101 | TASK | EDIT | UNKNOWN | TASK | TASK | + = |
| ridge-102 | EDIT | CHAT | CONFIRM | EDIT | EDIT | + = |
| ridge-103 | CANCEL | UNKNOWN | CONFIRM | CONFIRM | CONFIRM | × × |
| pond-181 | NOTE | EDIT | UNKNOWN | NOTE | NOTE | + = |
| ridge-169 | EXPENSE | EXPENSE | UNKNOWN | EXPENSE | EXPENSE | + = |
| grain-100 | EDIT | EXPENSE | EXPENSE | EDIT | EDIT | + = |
| grain-102 | EXPENSE | EXPENSE | EXPENSE | MULTIPLE | MULTIPLE | − × |
| pond-184 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| grain-133 | SALE | SALE | MULTIPLE | SALE | MULTIPLE | × − |
| grain-122 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | CANCEL | − − |
| grain-170 | NOTE | UNKNOWN | UNKNOWN | NOTE | NOTE | + = |
| pond-144 | NOTE | NOTE | UNKNOWN | NOTE | NOTE | + = |
| hive-073 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| pond-118 | UNKNOWN | EDIT | EDIT | CONFIRM | PRODUCTION | × × |
| hive-105 | EDIT | EXPENSE | CHAT | EDIT | EDIT | + = |
| hive-106 | EDIT | CHAT | CHAT | CHAT | UNKNOWN | × × |
| pond-119 | NOTE | NOTE | UNKNOWN | NOTE | NOTE | + = |
| hive-004 | EDIT | UNKNOWN | EDIT | EDIT | PRODUCTION | − − |
| ridge-172 | SALE | UNKNOWN | UNKNOWN | EXPENSE | EXPENSE | × × |
| grain-155 | MULTIPLE | TASK | TASK | MULTIPLE | MULTIPLE | + = |
| hive-173 | MULTIPLE | SALE | SALE | SALE | MULTIPLE | + + |
| grain-176 | CHAT | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | × × |
| hay-174 | NOTE | UNKNOWN | UNKNOWN | NOTE | NOTE | + = |
| hay-078 | NOTE | UNKNOWN | UNKNOWN | NOTE | NOTE | + = |
| hay-080 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| hay-082 | EDIT | CHAT | EDIT | EVENT | EVENT | − × |
| hive-016 | ANIMAL | UNKNOWN | ANIMAL | ANIMAL | UNKNOWN | − − |
| ridge-036 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| hay-037 | EDIT | CHAT | CHAT | EDIT | EDIT | + = |
| hive-146 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| hay-072 | EDIT | CHAT | CHAT | EDIT | ANIMAL | × − |
| grain-196 | MULTIPLE | UNKNOWN | TASK | MULTIPLE | MULTIPLE | + = |
| hive-144 | WRITE_OFF | UNKNOWN | PRODUCTION | PRODUCTION | WRITE_OFF | + + |
| pond-175 | UNKNOWN | CANCEL | UNKNOWN | UNKNOWN | EXPENSE | − − |
| pond-090 | EXPENSE | EXPENSE | EXPENSE | EDIT | EXPENSE | = + |
| ridge-114 | EXPENSE | UNKNOWN | UNKNOWN | EXPENSE | EXPENSE | + = |
| hay-030 | WRITE_OFF | PRODUCTION | PRODUCTION | PRODUCTION | PRODUCTION | × × |
| hay-034 | EDIT | UNKNOWN | UNKNOWN | EDIT | EDIT | + = |
| ridge-123 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| grain-069 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| grain-070 | CHAT | CHAT | EDIT | CHAT | CHAT | + = |
| hay-004 | EDIT | UNKNOWN | UNKNOWN | EDIT | EDIT | + = |
| pond-170 | SALE | UNKNOWN | EDIT | SALE | SALE | + = |
| pond-031 | UNKNOWN | UNKNOWN | CANCEL | CANCEL | CANCEL | × × |
| pond-195 | MULTIPLE | EDIT | EDIT | MULTIPLE | MULTIPLE | + = |
| grain-128 | NOTE | NOTE | UNKNOWN | NOTE | NOTE | + = |
| ridge-086 | UNKNOWN | CHAT | CHAT | UNKNOWN | UNKNOWN | + = |
| hive-185 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| hay-023 | QUERY | CHAT | CHAT | QUERY | QUERY | + = |
| hay-024 | QUERY | EDIT | EDIT | QUERY | QUERY | + = |
| hay-025 | EXPENSE | EXPENSE | CHAT | TASK | EXPENSE | + + |
| hay-027 | CONFIRM | CHAT | CHAT | CHAT | CHAT | × × |
| ridge-143 | TASK | CANCEL | TASK | MULTIPLE | TASK | = + |
| grain-072 | UNKNOWN | EDIT | UNKNOWN | CHAT | UNKNOWN | = + |
| pond-155 | UNKNOWN | EXPENSE | MULTIPLE | EXPENSE | EXPENSE | × × |
| hay-193 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| grain-152 | WRITE_OFF | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | × × |
| pond-199 | SALE | EXPENSE | MULTIPLE | SALE | EXPENSE | × − |
| ridge-081 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| ridge-082 | UNKNOWN | CHAT | CANCEL | CANCEL | CANCEL | × × |
| hay-185 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| grain-024 | QUERY | CHAT | EDIT | EDIT | QUERY | + + |
| grain-027 | CONFIRM | EXPENSE | CONFIRM | CONFIRM | EXPENSE | − − |
| ridge-111 | PRODUCTION | UNKNOWN | PRODUCTION | WRITE_OFF | PRODUCTION | = + |
| pond-136 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| pond-157 | SALE | UNKNOWN | MULTIPLE | SALE | SALE | + = |
| ridge-141 | UNKNOWN | EDIT | EDIT | SALE | UNKNOWN | + + |
| pond-133 | EXPENSE | EXPENSE | UNKNOWN | EXPENSE | EXPENSE | + = |
| ridge-137 | SALE | UNKNOWN | UNKNOWN | SALE | SALE | + = |
| ridge-119 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| ridge-023 | EXPENSE | EXPENSE | UNKNOWN | EXPENSE | EXPENSE | + = |
| ridge-027 | CHAT | EDIT | EDIT | CHAT | CHAT | + = |
| pond-100 | CANCEL | EDIT | EDIT | CANCEL | CANCEL | + = |
| pond-102 | TASK | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | × × |
| hay-137 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| ridge-106 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| ridge-109 | UNKNOWN | EDIT | EDIT | EDIT | UNKNOWN | + + |
| hive-059 | CANCEL | UNKNOWN | EDIT | CANCEL | CANCEL | + = |
| hive-060 | SALE | UNKNOWN | EDIT | SALE | SALE | + = |
| hive-061 | CONFIRM | UNKNOWN | EDIT | CONFIRM | CONFIRM | + = |
| pond-128 | ANIMAL | UNKNOWN | UNKNOWN | SALE | ANIMAL | + + |
| pond-044 | EVENT | EVENT | EVENT | EVENT | MULTIPLE | − − |
| pond-047 | UNKNOWN | CANCEL | CANCEL | CANCEL | UNKNOWN | + + |
| grain-192 | EXPENSE | EXPENSE | EDIT | EXPENSE | EXPENSE | + = |
| ridge-042 | QUERY | CHAT | EDIT | EDIT | QUERY | + + |
| ridge-043 | EVENT | UNKNOWN | EDIT | MULTIPLE | MULTIPLE | × × |
| grain-198 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| ridge-144 | CANCEL | CANCEL | UNKNOWN | CANCEL | CANCEL | + = |
| hay-127 | UNKNOWN | EXPENSE | CHAT | UNKNOWN | UNKNOWN | + = |
| hay-176 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| ridge-057 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| ridge-058 | TASK | EXPENSE | ANIMAL | TASK | TASK | + = |
| ridge-061 | NOTE | EDIT | EDIT | EDIT | EDIT | × × |
| pond-019 | TASK | CHAT | UNKNOWN | EXPENSE | TASK | + + |
| pond-020 | UNKNOWN | CHAT | TASK | UNKNOWN | UNKNOWN | + = |
| hive-197 | UNKNOWN | CHAT | CHAT | UNKNOWN | UNKNOWN | + = |
| grain-156 | UNKNOWN | UNKNOWN | QUERY | QUERY | QUERY | × × |
| grain-121 | ANIMAL | CHAT | UNKNOWN | ANIMAL | ANIMAL | + = |
| ridge-021 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| hive-131 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| pond-007 | QUERY | UNKNOWN | EDIT | EDIT | QUERY | + + |
| pond-008 | QUERY | UNKNOWN | EDIT | EDIT | QUERY | + + |
| pond-009 | UNKNOWN | UNKNOWN | UNKNOWN | EXPENSE | UNKNOWN | = + |
| ridge-096 | UNKNOWN | UNKNOWN | UNKNOWN | CANCEL | CANCEL | − × |
| ridge-005 | PRODUCTION | UNKNOWN | UNKNOWN | WRITE_OFF | PRODUCTION | + + |
| ridge-009 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| pond-074 | UNKNOWN | EDIT | UNKNOWN | CANCEL | UNKNOWN | = + |
| pond-141 | UNKNOWN | UNKNOWN | UNKNOWN | SALE | EXPENSE | − × |
| pond-161 | TASK | CHAT | UNKNOWN | WRITE_OFF | CHAT | × × |
| pond-192 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| hay-069 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| hive-129 | TASK | CHAT | CHAT | WRITE_OFF | TASK | + + |
| grain-061 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| grain-064 | EDIT | UNKNOWN | UNKNOWN | EDIT | EDIT | + = |
| grain-150 | UNKNOWN | CHAT | CHAT | UNKNOWN | UNKNOWN | + = |
| grain-017 | EDIT | UNKNOWN | EDIT | EDIT | WRITE_OFF | − − |
| grain-018 | EDIT | UNKNOWN | EDIT | EDIT | QUERY | − − |
| ridge-120 | EVENT | UNKNOWN | EVENT | EVENT | MULTIPLE | − − |
| hay-170 | EXPENSE | UNKNOWN | UNKNOWN | EXPENSE | EXPENSE | + = |
| ridge-142 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| pond-164 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| pond-108 | SALE | UNKNOWN | UNKNOWN | SALE | SALE | + = |
| grain-186 | MULTIPLE | EXPENSE | EXPENSE | MULTIPLE | MULTIPLE | + = |
| hay-158 | TASK | CHAT | UNKNOWN | TASK | TASK | + = |
| pond-142 | TASK | CHAT | UNKNOWN | TASK | TASK | + = |
| ridge-118 | UNKNOWN | CANCEL | UNKNOWN | UNKNOWN | MULTIPLE | − − |
| pond-023 | QUERY | UNKNOWN | EDIT | EDIT | QUERY | + + |
| pond-025 | EDIT | EXPENSE | QUERY | EDIT | EDIT | + = |
| ridge-125 | CHAT | CHAT | UNKNOWN | CHAT | CHAT | + = |
| grain-187 | WRITE_OFF | UNKNOWN | PRODUCTION | WRITE_OFF | WRITE_OFF | + = |
| hay-114 | MULTIPLE | SALE | SALE | MULTIPLE | MULTIPLE | + = |
| ridge-152 | MULTIPLE | NOTE | NOTE | NOTE | NOTE | × × |
| hay-166 | CHAT | UNKNOWN | UNKNOWN | CHAT | CHAT | + = |
| grain-173 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| hay-143 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| hay-063 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| hay-125 | MULTIPLE | EXPENSE | UNKNOWN | EXPENSE | MULTIPLE | + + |
| ridge-054 | WRITE_OFF | PRODUCTION | PRODUCTION | PRODUCTION | PRODUCTION | × × |
| ridge-056 | UNKNOWN | UNKNOWN | EDIT | UNKNOWN | UNKNOWN | + = |
| hive-166 | NOTE | NOTE | UNKNOWN | NOTE | NOTE | + = |
| ridge-176 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| pond-037 | UNKNOWN | PRODUCTION | PRODUCTION | PRODUCTION | PRODUCTION | × × |
| hive-043 | EDIT | CHAT | UNKNOWN | EDIT | EDIT | + = |
| hive-029 | QUERY | UNKNOWN | EDIT | EDIT | QUERY | + + |
| hive-030 | WRITE_OFF | UNKNOWN | CANCEL | WRITE_OFF | WRITE_OFF | + = |
| hive-031 | CANCEL | UNKNOWN | CANCEL | CANCEL | WRITE_OFF | − − |
| ridge-185 | CANCEL | CANCEL | UNKNOWN | CANCEL | CANCEL | + = |
| grain-092 | EDIT | CHAT | EVENT | EDIT | EDIT | + = |
| hay-088 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| hay-089 | QUERY | UNKNOWN | EDIT | EDIT | QUERY | + + |
| ridge-124 | UNKNOWN | UNKNOWN | UNKNOWN | SALE | UNKNOWN | = + |
| ridge-166 | UNKNOWN | CHAT | CHAT | UNKNOWN | UNKNOWN | + = |
| pond-113 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| grain-177 | UNKNOWN | UNKNOWN | UNKNOWN | WRITE_OFF | UNKNOWN | = + |
| hay-145 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| ridge-076 | WRITE_OFF | CHAT | PRODUCTION | WRITE_OFF | WRITE_OFF | + = |
| hay-103 | TASK | CHAT | UNKNOWN | TASK | TASK | + = |
| hive-023 | NOTE | EDIT | EDIT | NOTE | NOTE | + = |
| hive-120 | WRITE_OFF | UNKNOWN | MULTIPLE | MULTIPLE | MULTIPLE | × × |
| pond-180 | UNKNOWN | CHAT | CHAT | EXPENSE | EXPENSE | × × |
| ridge-132 | UNKNOWN | UNKNOWN | ANIMAL | ANIMAL | UNKNOWN | + + |
| hay-155 | UNKNOWN | UNKNOWN | UNKNOWN | EXPENSE | UNKNOWN | = + |
| ridge-088 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| pond-137 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| hive-165 | EVENT | UNKNOWN | UNKNOWN | EDIT | EVENT | + + |
| hive-123 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | CANCEL | − − |
| hive-051 | NOTE | CHAT | QUERY | NOTE | NOTE | + = |
| hive-083 | QUERY | CHAT | CHAT | QUERY | QUERY | + = |
| hive-085 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| pond-064 | EXPENSE | EDIT | UNKNOWN | EXPENSE | EXPENSE | + = |
| pond-067 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| pond-068 | QUERY | UNKNOWN | EDIT | EDIT | QUERY | + + |
| pond-069 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| pond-070 | WRITE_OFF | UNKNOWN | EDIT | WRITE_OFF | WRITE_OFF | + = |
| pond-061 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| ridge-016 | UNKNOWN | CONFIRM | CONFIRM | CHAT | UNKNOWN | + + |
| hay-152 | UNKNOWN | UNKNOWN | UNKNOWN | SALE | EXPENSE | − × |
| ridge-162 | NOTE | UNKNOWN | UNKNOWN | NOTE | NOTE | + = |
| hay-154 | WRITE_OFF | UNKNOWN | CHAT | SALE | WRITE_OFF | + + |
| grain-168 | ANIMAL | EXPENSE | EXPENSE | EXPENSE | EXPENSE | × × |
| pond-163 | UNKNOWN | CANCEL | UNKNOWN | CANCEL | UNKNOWN | = + |
| hive-181 | MULTIPLE | NOTE | TASK | MULTIPLE | MULTIPLE | + = |
| hay-042 | QUERY | CHAT | EDIT | EDIT | QUERY | + + |
| hay-043 | QUERY | EDIT | UNKNOWN | UNKNOWN | QUERY | + + |
| ridge-138 | UNKNOWN | UNKNOWN | UNKNOWN | EXPENSE | EXPENSE | − × |
| hay-129 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| hive-135 | EXPENSE | UNKNOWN | UNKNOWN | EXPENSE | EXPENSE | + = |
| grain-089 | EDIT | UNKNOWN | EDIT | MULTIPLE | EDIT | = + |
| pond-116 | QUERY | UNKNOWN | UNKNOWN | UNKNOWN | QUERY | + + |
| ridge-033 | QUERY | EXPENSE | EDIT | EDIT | QUERY | + + |
| ridge-035 | QUERY | CHAT | CHAT | QUERY | QUERY | + = |
| ridge-159 | WRITE_OFF | CHAT | CHAT | CHAT | WRITE_OFF | + + |
| ridge-028 | UNKNOWN | UNKNOWN | PRODUCTION | PRODUCTION | UNKNOWN | + + |
| ridge-029 | PRODUCTION | PRODUCTION | EDIT | EDIT | EDIT | × × |
| grain-120 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| grain-139 | QUERY | EXPENSE | UNKNOWN | QUERY | QUERY | + = |
| pond-104 | UNKNOWN | UNKNOWN | UNKNOWN | WRITE_OFF | UNKNOWN | = + |
| pond-105 | QUERY | UNKNOWN | UNKNOWN | UNKNOWN | QUERY | + + |
| pond-106 | QUERY | UNKNOWN | EDIT | EDIT | QUERY | + + |
| pond-183 | UNKNOWN | CHAT | PRODUCTION | SALE | UNKNOWN | + + |
| hay-058 | WRITE_OFF | CANCEL | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| pond-194 | EXPENSE | EXPENSE | EXPENSE | MULTIPLE | MULTIPLE | − × |
| hive-015 | QUERY | UNKNOWN | EDIT | EDIT | QUERY | + + |
| hay-168 | QUERY | CHAT | CHAT | QUERY | QUERY | + = |
| hive-167 | ANIMAL | CHAT | CHAT | ANIMAL | ANIMAL | + = |
| grain-022 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| hive-115 | UNKNOWN | UNKNOWN | UNKNOWN | EXPENSE | UNKNOWN | = + |
| grain-059 | QUERY | UNKNOWN | EDIT | QUERY | QUERY | + = |
| grain-060 | QUERY | EXPENSE | EDIT | EDIT | QUERY | + + |
| pond-001 | PRODUCTION | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | × × |
| hive-171 | TASK | CHAT | CHAT | TASK | TASK | + = |
| ridge-002 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| ridge-003 | QUERY | UNKNOWN | EDIT | QUERY | QUERY | + = |
| ridge-004 | UNKNOWN | UNKNOWN | UNKNOWN | SALE | UNKNOWN | = + |
| grain-171 | UNKNOWN | SALE | SALE | SALE | UNKNOWN | + + |
| ridge-134 | ANIMAL | UNKNOWN | UNKNOWN | ANIMAL | ANIMAL | + = |
| hive-055 | QUERY | EXPENSE | EDIT | QUERY | QUERY | + = |
| grain-117 | UNKNOWN | EXPENSE | UNKNOWN | EXPENSE | UNKNOWN | = + |
| pond-154 | WRITE_OFF | UNKNOWN | PRODUCTION | WRITE_OFF | WRITE_OFF | + = |
| pond-177 | MULTIPLE | EXPENSE | EXPENSE | EXPENSE | MULTIPLE | + + |
| ridge-148 | PRODUCTION | UNKNOWN | UNKNOWN | SALE | PRODUCTION | + + |
| grain-007 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| grain-008 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| grain-009 | CHAT | CHAT | CONFIRM | CHAT | CHAT | + = |
| pond-075 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| pond-076 | QUERY | CHAT | EDIT | EDIT | QUERY | + + |
| pond-078 | QUERY | UNKNOWN | QUERY | EDIT | QUERY | = + |
| pond-032 | NOTE | UNKNOWN | UNKNOWN | NOTE | NOTE | + = |
| pond-034 | CONFIRM | CHAT | EDIT | CONFIRM | CONFIRM | + = |
| ridge-167 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| hive-067 | QUERY | EDIT | EDIT | QUERY | QUERY | + = |
| hive-068 | UNKNOWN | EXPENSE | MULTIPLE | MULTIPLE | UNKNOWN | + + |
| grain-112 | NOTE | CHAT | CHAT | NOTE | NOTE | + = |
| pond-193 | QUERY | EDIT | EDIT | EDIT | EXPENSE | × × |
| hive-082 | UNKNOWN | UNKNOWN | UNKNOWN | CONFIRM | UNKNOWN | = + |
| hay-162 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| hay-151 | TASK | EXPENSE | UNKNOWN | TASK | TASK | + = |
| hay-178 | SALE | CHAT | EXPENSE | SALE | SALE | + = |
| grain-140 | MULTIPLE | EXPENSE | EXPENSE | EXPENSE | EXPENSE | × × |
| ridge-193 | EDIT | EDIT | CHAT | EDIT | EDIT | + = |
| hay-055 | TASK | CHAT | UNKNOWN | TASK | TASK | + = |
| hive-159 | QUERY | CHAT | UNKNOWN | QUERY | QUERY | + = |
| pond-182 | CANCEL | CANCEL | UNKNOWN | CANCEL | CANCEL | + = |
| hive-164 | UNKNOWN | EXPENSE | UNKNOWN | EXPENSE | UNKNOWN | = + |
| hay-006 | QUERY | CHAT | CHAT | QUERY | QUERY | + = |
| hay-007 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| hay-009 | QUERY | EXPENSE | EDIT | EDIT | QUERY | + + |
| ridge-180 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| grain-097 | NOTE | CANCEL | CANCEL | NOTE | UNKNOWN | × − |
| hay-049 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| hay-050 | QUERY | EDIT | EDIT | QUERY | QUERY | + = |
| hay-051 | PRODUCTION | CHAT | EDIT | CONFIRM | PRODUCTION | + + |
| grain-053 | EDIT | EDIT | PRODUCTION | EDIT | EDIT | + = |
| grain-056 | PRODUCTION | EXPENSE | EDIT | PRODUCTION | PRODUCTION | + = |
| ridge-130 | EXPENSE | EXPENSE | UNKNOWN | EXPENSE | EXPENSE | + = |
| grain-013 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| hay-126 | NOTE | CHAT | CHAT | NOTE | NOTE | + = |
| hay-187 | UNKNOWN | UNKNOWN | UNKNOWN | SALE | UNKNOWN | = + |
| hive-162 | WRITE_OFF | WRITE_OFF | EXPENSE | WRITE_OFF | WRITE_OFF | + = |
| grain-040 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| grain-041 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| ridge-097 | SALE | UNKNOWN | UNKNOWN | SALE | SALE | + = |
| ridge-100 | SALE | SALE | EDIT | SALE | SALE | + = |
| hay-084 | PRODUCTION | CHAT | UNKNOWN | PRODUCTION | PRODUCTION | + = |
| hay-085 | UNKNOWN | EDIT | UNKNOWN | CONFIRM | UNKNOWN | = + |
| hive-087 | WRITE_OFF | PRODUCTION | PRODUCTION | PRODUCTION | WRITE_OFF | + + |
| hive-090 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| hay-150 | MULTIPLE | TASK | TASK | TASK | MULTIPLE | + + |
| hive-134 | NOTE | NOTE | PRODUCTION | NOTE | ANIMAL | × − |
| ridge-155 | UNKNOWN | CHAT | CHAT | SALE | SALE | × × |
| pond-110 | ANIMAL | UNKNOWN | UNKNOWN | ANIMAL | ANIMAL | + = |
| ridge-049 | EDIT | EDIT | EDIT | MULTIPLE | MULTIPLE | − × |
| ridge-053 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| hay-019 | SALE | UNKNOWN | UNKNOWN | SALE | SALE | + = |
| hive-174 | UNKNOWN | CHAT | CHAT | CHAT | UNKNOWN | + + |
| grain-181 | QUERY | CHAT | EVENT | TASK | QUERY | + + |
| ridge-044 | SALE | UNKNOWN | UNKNOWN | SALE | SALE | + = |
| ridge-047 | UNKNOWN | UNKNOWN | MULTIPLE | SALE | UNKNOWN | + + |
| hive-111 | TASK | CHAT | UNKNOWN | TASK | TASK | + = |
| ridge-178 | UNKNOWN | UNKNOWN | UNKNOWN | SALE | UNKNOWN | = + |
| hay-179 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| hay-014 | EDIT | UNKNOWN | MULTIPLE | SALE | MULTIPLE | × × |
| ridge-128 | WRITE_OFF | UNKNOWN | PRODUCTION | WRITE_OFF | WRITE_OFF | + = |
| grain-116 | WRITE_OFF | EXPENSE | EXPENSE | WRITE_OFF | MULTIPLE | × − |
| hay-076 | QUERY | UNKNOWN | EDIT | EDIT | QUERY | + + |
| hay-077 | QUERY | EDIT | EDIT | QUERY | QUERY | + = |
| pond-143 | UNKNOWN | CHAT | CHAT | NOTE | EXPENSE | × × |
| pond-200 | WRITE_OFF | UNKNOWN | PRODUCTION | WRITE_OFF | WRITE_OFF | + = |
| ridge-070 | QUERY | UNKNOWN | UNKNOWN | UNKNOWN | QUERY | + + |
| ridge-071 | QUERY | UNKNOWN | EDIT | EDIT | QUERY | + + |
| ridge-072 | QUERY | UNKNOWN | UNKNOWN | SALE | QUERY | + + |
| ridge-073 | QUERY | UNKNOWN | EDIT | EDIT | QUERY | + + |
| ridge-074 | QUERY | UNKNOWN | UNKNOWN | UNKNOWN | QUERY | + + |
| ridge-126 | MULTIPLE | EXPENSE | EXPENSE | SALE | MULTIPLE | + + |
| pond-079 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| pond-080 | CANCEL | UNKNOWN | CONFIRM | CONFIRM | CONFIRM | × × |
| grain-076 | CONFIRM | SALE | EDIT | CONFIRM | CONFIRM | + = |
| pond-160 | UNKNOWN | CHAT | UNKNOWN | SALE | SALE | − × |
| pond-091 | NOTE | CHAT | CHAT | NOTE | NOTE | + = |
| pond-094 | UNKNOWN | EDIT | EDIT | UNKNOWN | UNKNOWN | + = |
| pond-171 | QUERY | UNKNOWN | UNKNOWN | UNKNOWN | QUERY | + + |
| hay-124 | QUERY | QUERY | UNKNOWN | QUERY | QUERY | + = |
| hay-182 | EXPENSE | UNKNOWN | UNKNOWN | SALE | EXPENSE | + + |
| grain-142 | UNKNOWN | EXPENSE | UNKNOWN | UNKNOWN | MULTIPLE | − − |
| ridge-200 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | SALE | − − |
| pond-173 | ANIMAL | UNKNOWN | ANIMAL | MULTIPLE | MULTIPLE | − × |
| hive-114 | NOTE | CHAT | UNKNOWN | NOTE | NOTE | + = |
| hive-200 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN | CANCEL | − − |
| grain-105 | EDIT | UNKNOWN | EDIT | EDIT | PRODUCTION | − − |
| grain-107 | TASK | EDIT | EDIT | TASK | TASK | + = |
| hive-184 | SALE | UNKNOWN | PRODUCTION | SALE | SALE | + = |
| ridge-199 | QUERY | CHAT | UNKNOWN | QUERY | QUERY | + = |
| pond-051 | CANCEL | UNKNOWN | UNKNOWN | CANCEL | CANCEL | + = |
| pond-052 | NOTE | EDIT | EDIT | NOTE | NOTE | + = |
| hive-006 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| hive-007 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| hive-008 | QUERY | EDIT | EDIT | QUERY | QUERY | + = |
| hive-100 | QUERY | UNKNOWN | UNKNOWN | SALE | QUERY | + + |
| hive-101 | QUERY | EDIT | UNKNOWN | QUERY | QUERY | + = |
| hive-102 | QUERY | EDIT | CHAT | QUERY | QUERY | + = |
| hay-111 | TASK | UNKNOWN | UNKNOWN | TASK | TASK | + = |
| hay-199 | TASK | UNKNOWN | UNKNOWN | UNKNOWN | TASK | + + |
| ridge-161 | PRODUCTION | UNKNOWN | UNKNOWN | PRODUCTION | PRODUCTION | + = |
| pond-014 | EXPENSE | EXPENSE | UNKNOWN | EXPENSE | EXPENSE | + = |
| pond-017 | CHAT | CHAT | EDIT | CHAT | CHAT | + = |
| pond-018 | SALE | UNKNOWN | UNKNOWN | EXPENSE | EXPENSE | × × |
| ridge-168 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| grain-149 | PRODUCTION | PRODUCTION | SALE | SALE | PRODUCTION | + + |
| grain-081 | QUERY | EXPENSE | UNKNOWN | QUERY | QUERY | + = |
| grain-082 | QUERY | EDIT | EDIT | EDIT | QUERY | + + |
| grain-083 | QUERY | EXPENSE | EDIT | EDIT | QUERY | + + |
| pond-083 | SALE | CHAT | PRODUCTION | SALE | SALE | + = |
| pond-086 | QUERY | UNKNOWN | UNKNOWN | QUERY | QUERY | + = |
| pond-041 | QUERY | CHAT | EDIT | EDIT | QUERY | + + |
| pond-042 | SALE | UNKNOWN | EDIT | SALE | SALE | + = |
| hay-100 | EDIT | CHAT | CHAT | EDIT | EDIT | + = |
| grain-028 | WRITE_OFF | CHAT | PRODUCTION | NOTE | WRITE_OFF | + + |
| grain-036 | EDIT | CHAT | EVENT | EDIT | EDIT | + = |
| grain-039 | NOTE | NOTE | EDIT | NOTE | NOTE | + = |
| hive-177 | WRITE_OFF | UNKNOWN | UNKNOWN | WRITE_OFF | WRITE_OFF | + = |
| hive-157 | TASK | CHAT | CHAT | TASK | TASK | + = |
| pond-123 | UNKNOWN | UNKNOWN | UNKNOWN | EXPENSE | UNKNOWN | = + |
