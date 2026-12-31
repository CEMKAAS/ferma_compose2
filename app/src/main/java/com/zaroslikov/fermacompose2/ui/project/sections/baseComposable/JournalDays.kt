package com.zaroslikov.fermacompose2.ui.project.sections.baseComposable

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.nunitoWithWeights
import com.zaroslikov.fermacompose2.ui.project.sections.feed.plural
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.time.DateTimeException
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun journalDate(year: Int, month: Int, day: Int): LocalDate? = try {
    if (year > 0) LocalDate.of(year, month, day) else null
} catch (_: DateTimeException) {
    null
}

internal fun journalDate(timestamp: String): LocalDate? = try {
    LocalDate.parse(timestamp.substringBefore('T')).takeIf { it.year > 0 }
} catch (_: DateTimeException) {
    null
}

private val journalDayFormat = DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru"))

internal fun journalDayTitle(date: LocalDate?, today: LocalDate): String = when (date) {
    null -> "Без даты"
    today -> "Сегодня"
    today.minusDays(1) -> "Вчера"
    else -> date.format(journalDayFormat) + if (date.year == today.year) "" else " ${date.year}"
}

internal fun journalPositionCount(count: Int): String =
    "$count " + count.toLong().plural("позиция", "позиции", "позиций")

internal fun <T> groupJournalDays(items: List<T>, dateOf: (T) -> LocalDate?): Map<LocalDate?, List<T>> =
    items.groupBy(dateOf).toSortedMap(nullsLast(reverseOrder()))

internal class JournalDays<T>(
    val groups: Map<LocalDate?, List<T>>,
    val key: (T) -> Long,
    val today: LocalDate,
    val collapsed: Set<LocalDate?>,
    val toggle: (LocalDate?) -> Unit
)

@Composable
internal fun <T> rememberJournalDays(
    items: List<T>,
    filterKey: Any?,
    key: (T) -> Long,
    dateOf: (T) -> LocalDate?
): JournalDays<T> {
    val groups = remember(items, dateOf) { groupJournalDays(items, dateOf) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val today by produceState(LocalDate.now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                val now = ZonedDateTime.now()
                value = now.toLocalDate()
                val midnight = value.plusDays(1).atStartOfDay(now.zone)
                delay(Duration.between(now, midnight).toMillis().coerceAtLeast(1L))
            }
        }
    }
    // У каждого запроса свои открытые группы. После очистки возвращаем состояние журнала.
    val ordinary = rememberSaveable { mutableStateOf(emptySet<LocalDate?>()) }
    val collapsed = if (filterKey == null) ordinary else rememberSaveable(filterKey) {
        mutableStateOf(emptySet<LocalDate?>())
    }
    return JournalDays(groups, key, today, collapsed.value) { date ->
        val current = collapsed.value
        collapsed.value = if (date in current) current - date else current + date
    }
}

internal val journalDayGap = 4.dp
private const val DayMotionMillis = 260

// Убираем карточки перед сдвигом соседних дней, новые проявляем в конце сдвига.
internal fun LazyItemScope.journalItemMotion(): Modifier = Modifier.animateItem(
    fadeOutSpec = tween(80),
    placementSpec = tween(DayMotionMillis - 30, delayMillis = 30),
    fadeInSpec = tween(130, delayMillis = 130)
)

internal fun <T> LazyListScope.journalDayItems(
    days: JournalDays<T>,
    cardSpacing: Dp,
    content: @Composable (index: Int, lastIndex: Int, item: T) -> Unit
) {
    // Реклама считает только видимые записи, без разделителей и свёрнутых групп.
    val lastIndex = days.groups.entries.sumOf { (day, rows) ->
        if (day in days.collapsed) 0 else rows.size
    } - 1
    var offset = 0
    days.groups.forEach { (day, rows) ->
        val collapsed = day in days.collapsed
        item(key = "journal-day:$day", contentType = "journal-day") {
            JournalDayDivider(journalDayTitle(day, days.today), rows.size, collapsed, journalItemMotion()) {
                days.toggle(day)
            }
        }
        if (!collapsed) {
            val first = offset
            itemsIndexed(rows, key = { _, row -> days.key(row) }) { index, row ->
                val extraGap = if (index == 0) 0.dp else cardSpacing - journalDayGap
                Box(journalItemMotion().padding(top = extraGap)) {
                    content(first + index, lastIndex, row)
                }
            }
            offset += rows.size
        }
    }
}

@Composable
private fun JournalDayDivider(
    title: String, count: Int, collapsed: Boolean, modifier: Modifier, onClick: () -> Unit
) {
    val rotation by animateFloatAsState(
        if (collapsed) 0f else 180f, animationSpec = tween(DayMotionMillis), label = "JournalDayArrow"
    )
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(
                role = Role.Button,
                onClickLabel = if (collapsed) "Развернуть" else "Свернуть",
                onClick = onClick
            )
            .semantics {
                heading()
                stateDescription = if (collapsed) "Свёрнуто" else "Развёрнуто"
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val stacked = maxWidth < 254.dp * LocalDensity.current.fontScale
            val textWidth = if (stacked) Modifier.fillMaxWidth() else Modifier
            val dateLabel = @Composable {
                Text(title, textWidth, fontFamily = nunitoWithWeights, fontWeight = FontWeight.Bold,
                    fontSize = 16.sp, lineHeight = 21.sp, color = fermaColors.text)
            }
            val countLabel = @Composable {
                Text(journalPositionCount(count), textWidth, fontFamily = nunitoWithWeights,
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp, color = fermaColors.foreground(marengo))
            }
            if (stacked) {
                Column {
                    dateLabel()
                    countLabel()
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    dateLabel()
                    Spacer(Modifier.weight(1f))
                    countLabel()
                }
            }
        }
        Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(22.dp).rotate(rotation), tint = fermaColors.foreground(marengo))
    }
}
