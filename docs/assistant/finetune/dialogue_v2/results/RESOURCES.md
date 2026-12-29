# Нагрузка на локальном ПК

Профиль nvidia-smi при инвентаризации `NVIDIA GeForce RTX 2060 SUPER, 621.14, 8192` (модель, драйвер, МиБ). ОЗУ 15,86 ГиБ. Одна очередь, без параллельной загрузки моделей. Монитор 13.4, опрос каждые 400 мс. Время процесса включает загрузку и ожидание. Использование и остаток видеопамяти относятся ко всей карте. Доступная ОЗУ системная. Рабочий набор — пиковый для процесса Python.

| Фаза и CSV | Секунд | Проб | Наиб. разрыв, с | Макс. °C | VRAM макс., МиБ | Остаток VRAM мин., МиБ | ОЗУ мин., МиБ | Раб. набор, МиБ | Паузы / с |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [development/train/intent](../development/train/intent/resources.csv) | 227,5 | 554 | 0,906 | 81,7 | 5398 | 2609 | 13,25 | 5223,6 | 76 / 53,1 |
| [development/train/previous](../development/train/previous/resources.csv) | 541,1 | 1319 | 1,437 | 80,7 | 7023 | 984 | 1730,87 | 1934,1 | 1 / 0,7 |
| [development/dev/intent](../development/dev/intent/resources.csv) | 75,7 | 185 | 0,766 | 68,7 | 5428 | 2579 | 47,63 | 4946,9 | 0 / 0,0 |
| [development/dev/previous](../development/dev/previous/resources.csv) | 190,6 | 464 | 1,188 | 70,6 | 6927 | 1080 | 813,95 | 1932,2 | 0 / 0,0 |
| [development/run0](../development/run0/resources.csv) | 171,1 | 418 | 1,844 | 73,6 | 6928 | 1079 | 1089,43 | 1912,5 | 0 / 0,0 |
| [development/run1](../development/run1/resources.csv) | 483,1 | 1179 | 1,531 | 83,2 | 6715 | 1292 | 559,42 | 3109,1 | н/д |
| [development/run2](../development/run2/resources.csv) | 1369,1 | 3335 | 1,141 | 83,4 | 6964 | 1043 | 596,09 | 3285,8 | 458 / 321,6 |
| [development/run3](../development/run3/resources.csv) | 1518,6 | 3705 | 1,828 | 83,4 | 7215 | 792 | 783,95 | 3005,0 | 659 / 482,2 |
| [development/reload/intent](../development/reload/intent/resources.csv) | 80,6 | 197 | 0,625 | 81,5 | 5510 | 2497 | 24,87 | 5307,1 | 14 / 9,0 |
| [development/reload/candidate](../development/reload/candidate/resources.csv) | 158,0 | 387 | 1,391 | 79,0 | 7021 | 986 | 2474,94 | 1933,0 | 0 / 0,0 |
| [results/closed/intent](../results/closed/intent/resources.csv) | 121,8 | 297 | 0,797 | 82,3 | 4787 | 3220 | 672,98 | 4928,8 | 23 / 14,1 |
| [results/closed/previous](../results/closed/previous/resources.csv) | 266,9 | 652 | 1,391 | 81,0 | 6423 | 1584 | 2860,88 | 1932,7 | 3 / 1,8 |
| [results/closed/candidate](../results/closed/candidate/resources.csv) | 270,8 | 662 | 1,469 | 80,5 | 6347 | 1660 | 3244,73 | 1934,0 | 4 / 2,2 |

## Выходы за пороги и реакции

| Фаза | Проб ≥80 °C | Проб VRAM <256 МиБ | Проб ОЗУ <128 МиБ по фазам | Причины ожидания | Загрузка GPU, %¹ |
| --- | ---: | ---: | ---: | ---: | ---: |
| [development/train/intent](../development/train/intent/resources.csv) | 152 | 0 | load × 6 | temperature × 76 | 58,5 |
| [development/train/previous](../development/train/previous/resources.csv) | 2 | 0 | 0 | temperature × 1 | 40,4 |
| [development/dev/intent](../development/dev/intent/resources.csv) | 0 | 0 | load × 3 | — | 45,4 |
| [development/dev/previous](../development/dev/previous/resources.csv) | 0 | 0 | 0 | — | 31,0 |
| [development/run0](../development/run0/resources.csv) | 0 | 0 | 0 | — | 34,3 |
| [development/run1](../development/run1/resources.csv) | 163 | 0 | 0 | — | 47,5 |
| [development/run2](../development/run2/resources.csv) | 914 | 0 | 0 | temperature × 458 | 49,4 |
| [development/run3](../development/run3/resources.csv) | 1308 | 0 | 0 | temperature × 659 | 47,4 |
| [development/reload/intent](../development/reload/intent/resources.csv) | 27 | 0 | load × 6 | temperature × 14 | 43,1 |
| [development/reload/candidate](../development/reload/candidate/resources.csv) | 0 | 0 | 0 | — | 37,7 |
| [results/closed/intent](../results/closed/intent/resources.csv) | 37 | 0 | 0 | temperature × 23 | 57,4 |
| [results/closed/previous](../results/closed/previous/resources.csv) | 6 | 0 | 0 | temperature × 3 | 41,2 |
| [results/closed/candidate](../results/closed/candidate/resources.csv) | 8 | 0 | 0 | temperature × 4 | 42,1 |

¹ Невзвешенное среднее по показаниям. Одна пауза может иметь несколько причин. Число проб за порогом и число фактических ожиданий различаются.

Перед загрузкой требуется свободная VRAM 4 000 МиБ для намерений и 4 928 для генерации, ОЗУ от 1 152 МиБ. В точках проверки между пакетами действуют минимумы 256/128 МиБ, пауза при 80 °C до 76 °C, возраст последнего показания до 2,5 с и ожидание до 180 с. Уже запущенная загрузка или вычисление завершается до новой проверки. Поэтому мгновенные значения могут выходить за пороги. Это ограничения стенда и риск нехватки памяти при повторном обучении.

Исключены из отбора — development/run1. У прерванного run1 длительность до последнего показания, число и время фактических пауз не сохранились. Снимки датчика сохранены. Эта таблица охватывает итоговую редакцию и все старты обучения. Предварительные технические пробы и диагностика по отозванной редакции в неё не входят.

Автономный Kotlin NLU на JVM без GPU потребовал 2,03 с на 500 ходов, 2,41 с на 1000 ходов для dev и пилота соответственно. На train диагностировали только связку 13.4. Профили Qwen в пилоте использовали общий первый проход распознавания намерения. Измерения относятся к пакетному эксперименту на ПК и не характеризуют телефон.

[Машиночитаемые результаты](resources.json) · [Инвентаризация](../inventory.json) · [Датчик](../../intent_stress/sensor.py) · [Контроль запуска](../../slots/hardware.py)
