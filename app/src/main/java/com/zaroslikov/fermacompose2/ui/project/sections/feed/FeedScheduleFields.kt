package com.zaroslikov.fermacompose2.ui.project.sections.feed

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

internal val weekdaysRu = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

internal val FeedScheduleDraft.summary: String
    get() {
        val frequency = when {
            byWeekday -> weekdays.sorted().joinToString { weekdaysRu[it - 1] }
            repeatLabel == "Свой интервал" -> "Интервал $interval дн."
            else -> repeatLabel
        }
        val format = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        return "$frequency с ${start.format(format)}" + end?.let { " до ${it.format(format)}" }.orEmpty()
    }

private val FeedScheduleDraft.repeatLabel: String
    get() = when {
        byWeekday -> "По дням недели"
        interval == "1" -> "Каждый день"
        interval == "2" -> "Через день"
        else -> "Свой интервал"
    }

@Composable
private fun Selector(label: String, value: String, icon: ImageVector, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(FeedFieldBg)
            .border(1.dp, FeedOutline, shape).clickable(onClick = onClick).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(icon, label, Modifier.size(18.dp), tint = FeedMuted)
        }
    }
}

@Composable
private fun DateChoice(label: String, date: LocalDate, change: (LocalDate) -> Unit) {
    val context = LocalContext.current
    Selector(label, date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru"))), Icons.Outlined.CalendarToday) {
        DatePickerDialog(context, { _, y, m, d -> change(LocalDate.of(y, m + 1, d)) },
            date.year, date.monthValue - 1, date.dayOfMonth).show()
    }
}

@Composable
private fun ScheduleChoice(label: String, selected: String, choices: List<String>, change: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Selector(label, selected, Icons.Outlined.KeyboardArrowDown) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            choices.forEachIndexed { index, text ->
                DropdownMenuItem(text = { Text(text, color = if (selected == text) FeedGreen else FeedInk) },
                    onClick = { open = false; change(index) })
            }
        }
    }
}

@Composable
private fun ScheduleToggle(text: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { change(!checked) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Checkbox(checked, null)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun FeedScheduleFields(
    draft: FeedScheduleDraft, serving: Double, remaining: Double, unit: String, heads: Int,
    change: (FeedScheduleDraft) -> Unit
) {
    val context = LocalContext.current
    val times = draft.times
    val other = draft.otherAmounts
    var customInterval by remember { mutableStateOf(draft.repeatLabel == "Свой интервал") }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1.45f)) {
            ScheduleChoice("Повторять", if (customInterval) "Свой интервал" else draft.repeatLabel,
                listOf("Каждый день", "Через день", "По дням недели", "Свой интервал")) {
                customInterval = it == 3
                change(draft.copy(byWeekday = it == 2, interval = when (it) {
                    0 -> "1"
                    1 -> "2"
                    2 -> draft.interval
                    else -> ""
                }))
            }
        }
        Box(Modifier.weight(1f)) {
            val counts = 1..maxOf(24, times.size + 1).coerceAtMost(24 * 60)
            ScheduleChoice("Раз в день", times.size.toString(), counts.map { it.toString() }) {
                val count = it + 1
                val result = times.take(count).toMutableList()
                while (result.size < count) {
                    var next = LocalTime.parse(result.last()).plusHours(if (result.size == 1) 10 else 4)
                    while (next.toString() in result) next = next.plusMinutes(1)
                    result.add(next.toString())
                }
                change(draft.copy(times = result, otherAmounts = if (other == null || count == 1) null
                    else List(count - 1) { i -> other.getOrNull(i) ?: serving.exact() }))
            }
        }
    }
    if (draft.byWeekday) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            weekdaysRu.forEachIndexed { index, day ->
                val d = index + 1
                val active = d in draft.weekdays
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (active) FeedGreen else FeedFieldBg).clickable {
                        change(draft.copy(weekdays = if (active) draft.weekdays - d else draft.weekdays + d))
                    }, contentAlignment = Alignment.Center) {
                    Text(day, color = if (active) androidx.compose.ui.graphics.Color.White else FeedInk)
                }
            }
        }
    } else if (customInterval) {
        FeedField("Интервал в днях", draft.interval, numeric = true) { change(draft.copy(interval = it)) }
    }
    times.indices.chunked(2).forEach { indices ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            indices.forEach { index ->
                Box(Modifier.weight(1f)) {
                    val label = when {
                        times.size == 1 -> "Время"
                        index == 0 -> "Первая порция"
                        index == 1 -> "Вторая порция"
                        index == 2 -> "Третья порция"
                        else -> "Порция ${index + 1}"
                    }
                    Selector(label, times[index], Icons.Outlined.Schedule) {
                        val time = LocalTime.parse(times[index])
                        TimePickerDialog(context, { _, h, m ->
                            change(draft.copy(times = times.toMutableList().apply { set(index, LocalTime.of(h, m).toString()) }))
                        }, time.hour, time.minute, true).show()
                    }
                }
            }
        }
    }
    if (times.size > 1) {
        ScheduleToggle("Разные размеры порций", other != null) {
            change(draft.copy(otherAmounts = if (it) List(times.size - 1) { serving.exact() } else null))
        }
        if (other != null) {
            FeedPair("Порция в ${times.first()}", "${serving.pretty()} $unit")
            other.forEachIndexed { i, amount ->
                FeedField("Порция в ${times[i + 1]}", amount, suffix = unit, numeric = true) {
                    change(draft.copy(otherAmounts = other.toMutableList().apply { set(i, it) }))
                }
            }
        }
    }
    DateChoice("Начать с", draft.start) { change(draft.copy(start = it)) }
    draft.end?.let { end ->
        Column {
            Text("Расписание действует до ${end.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))} включительно",
                style = MaterialTheme.typography.bodyMedium)
            FeedLink("Снять ограничение по дате") { change(draft.copy(end = null)) }
        }
    }
    Heading("Запас корма")
    ScheduleStock(draft, serving, remaining, unit, heads)
}

@Composable
internal fun rememberFeedForecast(
    draft: FeedScheduleDraft, serving: Double, remaining: Double
): FeedScheduleForecast? {
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = LocalDateTime.now()
        }
    }
    return remember(draft, serving, remaining, now) { draft.forecast(serving, remaining, now) }
}

internal fun Long.feedingDaysLabel() = "$this " + plural("день", "дня", "дней")

@Composable
private fun ScheduleStock(draft: FeedScheduleDraft, serving: Double, remaining: Double, unit: String, heads: Int) {
    val forecast = rememberFeedForecast(draft, serving, remaining)
    val slots = draft.slotsFor(serving)
    val daily = slots.sumOf { it.quantity }
    val days = forecast?.feedingDays
    val date = forecast?.let {
        it.lastDate.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) +
            it.partialDayUntil?.let { time -> " в $time" }.orEmpty()
    }
    val recurringDaily = !draft.byWeekday && draft.interval == "1"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StockMetric("Животных", heads.toString())
            StockMetric(if (recurringDaily) "Расход в день" else "В день кормления",
                if (daily.isFinite() && slots.all { it.quantity > 0 }) "${daily.pretty()} $unit/день" else "—")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StockMetric(if (recurringDaily) "Хватит на" else "Дней кормления",
                when {
                    days == null -> "—"
                    !recurringDaily -> days.toString()
                    else -> days.feedingDaysLabel()
                })
            StockMetric("Дата окончания", date ?: "—")
        }
        if (forecast != null) {
            val count = slots.size.toLong()
            val summary = if (draft.otherAmounts == null)
                "По ${serving.pretty()} $unit за раз  ·  $count " + count.plural("выдача", "выдачи", "выдач") + " в день"
            else slots.joinToString("  ·  ") { "${it.time} — ${it.quantity.pretty()} $unit" }
            FeedCard {
                Text(summary, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun RowScope.StockMetric(label: String, value: String) {
    FeedCard(Modifier.weight(1f), padding = 10.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = FeedMuted)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}
