package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.calendar.domain.CalendarEvent
import com.zaroslikov.calendar.ui.color
import com.zaroslikov.desing.theme.blue_4
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val calendarLocale = Locale.forLanguageTag("ru-RU")
private val shortDate = DateTimeFormatter.ofPattern("d MMM", calendarLocale)
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", calendarLocale)
private val dateInk: Color @Composable get() = fermaColors.pick(Color(0xFF191919), fermaColors.text)
private val dateRed = Color(0xFFD43A30)
private val taskBlue: Color @Composable get() = fermaColors.pick(Color(0xFF0879E6), fermaColors.foreground(blue_4))

@Composable
internal fun WarehouseCalendarPreviewCardContent(
    preview: WarehouseCalendarPreview?,
    size: WarehouseCardSize,
) {
    val day = preview?.today ?: WarehouseCalendarDay(LocalDate.now())
    val status = stringResource(
        when {
            preview == null -> R.string.warehouse_calendar_loading
            preview.loadFailed -> R.string.warehouse_calendar_load_failed
            else -> R.string.warehouse_calendar_no_entries_today
        }
    )
    val divider = fermaColors.pick(Color(0xFFE9EBED), fermaColors.border)
    val small = size == WarehouseCardSize.SMALL
    val inset = if (small) 10.dp else 14.dp
    val vertical = if (small) 4.dp else 10.dp
    BoxWithConstraints(
        Modifier.fillMaxWidth().heightIn(min = if (small) 60.dp else 134.dp)
            .padding(horizontal = inset, vertical = vertical),
        contentAlignment = Alignment.CenterStart,
    ) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        when {
            small -> CompactDate(day, status, stacked = maxWidth < 104.dp * scale)
            size == WarehouseCardSize.MEDIUM -> Today(day, status, medium = true)
            maxWidth < 282.dp * scale -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Today(day, status, medium = false)
                Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
                TomorrowOrMonth(day.date, preview?.tomorrowTasks.orEmpty())
            }
            else -> Row(
                Modifier.fillMaxWidth().drawBehind {
                    drawLine(divider, Offset(center.x, 0f), Offset(center.x, this.size.height), 1.dp.toPx())
                },
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Today(day, status, medium = false, modifier = Modifier.weight(1f))
                TomorrowOrMonth(day.date, preview?.tomorrowTasks.orEmpty(), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CompactDate(day: WarehouseCalendarDay, status: String, stacked: Boolean) {
    val count = day.entries.size + day.remainingCount
    val date: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CalendarText(day.date.dayOfWeek.abbreviation(), 11, 13, dateRed, FontWeight.Bold)
            CalendarText(day.date.dayOfMonth.toString(), 25, 28)
        }
    }
    val details: @Composable () -> Unit = {
        Column {
            CalendarText(day.date.monthName().replaceFirstChar { it.titlecase(calendarLocale) }, 13, 17, weight = FontWeight.Medium)
            CalendarText(
                if (count == 0) status else pluralStringResource(R.plurals.warehouse_widget_events, count, count),
                12, 16, fermaColors.secondaryText,
            )
        }
    }
    if (stacked) {
        Column {
            date()
            details()
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            date()
            details()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Today(day: WarehouseCalendarDay, status: String, medium: Boolean, modifier: Modifier = Modifier) {
    val date = day.date
    val limit = if (medium) 1 else 2
    val extra = day.entries.size + day.remainingCount - limit
    val condensed = !medium && extra > 0
    Column(
        modifier.fillMaxWidth().heightIn(min = 114.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val label = if (condensed) "${date.dayOfWeek.abbreviation()}, ${date.format(shortDate)}"
                    else date.dayOfWeek.getDisplayName(TextStyle.FULL, calendarLocale)
                CalendarText(label.uppercase(calendarLocale), 12, 16, dateRed, FontWeight.Bold)
                if (extra > 0) {
                    CalendarText(stringResource(R.string.warehouse_calendar_more_entries, extra), 12, 16, taskBlue, FontWeight.Medium)
                }
            }
            if (!condensed) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CalendarText(date.dayOfMonth.toString(), 38, 42)
                    if (medium) {
                        CalendarText(date.month.getDisplayName(TextStyle.FULL, calendarLocale), 13, 18, fermaColors.secondaryText,
                            modifier = Modifier.align(Alignment.Bottom).padding(bottom = 4.dp))
                    }
                }
            }
        }
        if (day.entries.isEmpty()) CalendarText(status, 13, 17, fermaColors.secondaryText)
        day.entries.take(limit).forEach { event ->
            EventRow(event, timeBelow = medium, twoLines = condensed)
        }
    }
}

@Composable
private fun EventRow(event: CalendarEvent, timeBelow: Boolean, twoLines: Boolean = false, task: Boolean = false) {
    val time = event.time?.format(timeFormat)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (task) {
            Box(Modifier.size(18.dp).border(1.5.dp, taskBlue, CircleShape))
        } else {
            Box(Modifier.width(4.dp).height(if (timeBelow || twoLines) 33.dp else 17.dp).background(fermaColors.foreground(event.category.color)))
        }
        Column(Modifier.weight(1f)) {
            CalendarText(event.title, 13, 17, weight = FontWeight.Medium, maxLines = if (twoLines || timeBelow) 2 else 1)
            if (timeBelow && time != null) CalendarText(time, 12, 16, fermaColors.secondaryText)
        }
        if (!timeBelow && time != null) CalendarText(time, 12, 16, fermaColors.secondaryText)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TomorrowOrMonth(date: LocalDate, tasks: List<CalendarEvent>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().heightIn(min = 114.dp), verticalArrangement = Arrangement.SpaceBetween) {
        if (tasks.isEmpty()) {
            CalendarText(date.monthName().uppercase(calendarLocale), 12, 16, dateRed, FontWeight.Bold)
            MonthGrid(date)
        } else {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CalendarText(stringResource(R.string.warehouse_calendar_tomorrow).uppercase(calendarLocale), 12, 16, dateRed, FontWeight.Bold)
                CalendarText(date.plusDays(1).format(shortDate), 12, 16, fermaColors.secondaryText)
            }
            Column(Modifier.heightIn(min = 88.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                tasks.take(2).forEach { EventRow(it, timeBelow = true, task = true) }
            }
        }
    }
}

@Composable
private fun MonthGrid(today: LocalDate) {
    val offset = today.withDayOfMonth(1).dayOfWeek.value - 1
    val length = today.lengthOfMonth()
    val weeks = (offset + length + 6) / 7
    val cell = with(LocalDensity.current) { 14.sp.toDp() }
    Column(Modifier.heightIn(min = 98.dp), verticalArrangement = Arrangement.SpaceBetween) {
        for (week in -1 until weeks) {
            Row(Modifier.fillMaxWidth()) {
                for (column in 0..6) {
                    val number = week * 7 + column - offset + 1
                    val selected = number == today.dayOfMonth
                    val color = when {
                        selected -> Color.White
                        column >= 5 || week < 0 -> fermaColors.secondaryText
                        else -> dateInk
                    }
                    Box(Modifier.weight(1f).height(cell), contentAlignment = Alignment.Center) {
                        if (selected) Box(Modifier.size(cell).background(dateRed, CircleShape))
                        if (week < 0) {
                            CalendarText(DayOfWeek.of(column + 1).abbreviation(), 9, 12, color, FontWeight.Medium)
                        } else if (number in 1..length) {
                            CalendarText(number.toString(), 10, 12, color)
                        }
                    }
                }
            }
        }
    }
}

private fun DayOfWeek.abbreviation() = getDisplayName(TextStyle.SHORT, calendarLocale).uppercase(calendarLocale)
private fun LocalDate.monthName() = month.getDisplayName(TextStyle.FULL_STANDALONE, calendarLocale)

@Composable
private fun CalendarText(
    text: String,
    font: Int,
    line: Int,
    color: Color = dateInk,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        text, modifier, color = if (color == dateRed) fermaColors.pick(dateRed, fermaColors.error) else color,
        fontSize = font.sp, lineHeight = line.sp,
        fontWeight = weight, letterSpacing = 0.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}
