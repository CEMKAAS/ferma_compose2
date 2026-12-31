package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.domain.models.enums.WarehouseCard
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.ui.project.sections.feed.unitText
import com.zaroslikov.fermacompose2.ui.project.sections.feed.stockAmount
import kotlin.math.roundToInt

@Composable
internal fun WarehouseWidgetContent(
    card: WarehouseCard,
    size: WarehouseCardSize,
    visuals: WarehouseCardVisuals,
    state: WarehouseState,
    records: WarehouseWidgetRecords,
) {
    val items = when (card) {
        WarehouseCard.PRODUCTION -> state.productList
        WarehouseCard.GOODS -> state.expensesList
        else -> emptyList()
    }
    val stock = remember(items) { items.filter(WarehouseItem::visibleByDefault) }
    val count = when (card) {
        WarehouseCard.PRODUCTION, WarehouseCard.GOODS -> stock.size
        WarehouseCard.FEED -> state.foodList.size
        WarehouseCard.NOTES -> records.notesCount
        WarehouseCard.TASKS -> records.tasksCount
        WarehouseCard.RECYCLING -> records.recyclingCount
        WarehouseCard.CALENDAR -> return
    }
    val subtitle = when (card) {
        WarehouseCard.TASKS -> stringResource(R.string.warehouse_count_tasks_today, records.tasksToday.formatNumber())
        WarehouseCard.NOTES -> pluralStringResource(R.plurals.warehouse_widget_notes, count)
        WarehouseCard.PRODUCTION, WarehouseCard.FEED -> pluralStringResource(R.plurals.warehouse_widget_positions, count)
        else -> visuals.subtitle?.let { stringResource(it) }.orEmpty()
    }
    val title = stringResource(visuals.title)
    val small = size == WarehouseCardSize.SMALL
    val large = size == WarehouseCardSize.LARGE
    val feed = if (card == WarehouseCard.FEED) state.feedSummary.widgetAmount() else null
    CompositionLocalProvider(LocalContentColor provides visuals.foreground) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val narrow = maxWidth < 170.dp * scale
            val stack = large && maxWidth < 318.dp * scale
            val inset = if (narrow || small) 10.dp else 15.dp
            val vertical = if (small) 6.dp else 10.dp
            val content = Modifier.fillMaxWidth().heightIn(min = if (small) 60.dp else 134.dp)
                .padding(horizontal = inset, vertical = vertical)
            if (small) {
                val batch = if (card == WarehouseCard.RECYCLING) records.recycling.firstOrNull() else null
                val lines: @Composable () -> Unit = {
                    if (feed != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WidgetText(title, 13, bold = true)
                            WidgetText(feed.current, 13, bold = true)
                        }
                        StockBar(feed.fraction, thin = true)
                    } else {
                        WidgetText(title, if (batch == null) 13 else 12, bold = true)
                        if (batch != null) {
                            WidgetText(batch.ready, 11)
                            batch.progress?.let { StockBar(it, thin = true) }
                        } else {
                            WidgetText(subtitle, 11, color = if (card == WarehouseCard.TASKS) fermaColors.foreground(marengo) else visuals.foreground)
                        }
                    }
                }
                val showCount = feed == null && batch == null
                if (maxWidth < 141.dp * scale || count >= 1000) {
                    Column(content, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            WarehouseTileIcon(visuals, small = true)
                            if (showCount) WidgetText(count.formatNumber(), 20, bold = true)
                        }
                        lines()
                    }
                } else {
                    Row(content, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        WarehouseTileIcon(visuals, small = true)
                        Column(Modifier.weight(1f)) { lines() }
                        if (showCount) WidgetText(count.formatNumber(), 23, bold = true, modifier = Modifier.padding(end = 14.dp))
                    }
                }
                return@BoxWithConstraints
            }
            val summary: @Composable () -> Unit = {
                WidgetHeader(visuals, title, compact = narrow || large)
                if (feed != null) {
                    FeedAmount(feed, count, subtitle, compact = large || narrow)
                } else {
                    val number = count.formatNumber()
                    if (large) {
                        WidgetText(number, 30, bold = true)
                        WidgetText(subtitle, 13)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
                            WidgetText(number, 25, bold = true)
                            WidgetText(subtitle, 13, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
            val details: @Composable () -> Unit = {
                when (card) {
                    WarehouseCard.PRODUCTION, WarehouseCard.GOODS -> {
                        if (stock.isEmpty()) EmptyDetail(R.string.warehouse_widget_empty_stock)
                        stock.take(if (large) 3 else 2).forEach {
                            DetailLine(it.title, "${it.count.stockAmount()} ${it.suffix.unitText()}", large)
                        }
                    }
                    WarehouseCard.NOTES -> {
                        if (records.notes.isEmpty()) EmptyDetail(R.string.warehouse_widget_empty_notes)
                        records.notes.take(if (large) 3 else 1).forEach { note ->
                            if (large) DetailLine(note.title, note.date, large = true)
                            else {
                                WidgetText(note.title, 13, bold = true, lines = 1)
                                WidgetText(note.date, 12)
                            }
                        }
                    }
                    WarehouseCard.TASKS -> TaskDetails(records.tasks, large)
                    WarehouseCard.RECYCLING -> RecyclingDetails(records.recycling, large)
                    WarehouseCard.FEED -> {
                        if (state.foodList.isEmpty()) EmptyDetail(R.string.warehouse_widget_empty_stock)
                        state.foodList.take(if (large) 3 else 1).forEach { row ->
                            Column {
                                val amount = row.initialQuantity.stockAmount() + " " + row.weightSuffix.unitText()
                                DetailLine(row.title, row.weightAll.stockAmount() + " " + stringResource(R.string.warehouse_widget_of, amount), large = false)
                                StockBar(row.percentFloat, thin = true)
                            }
                        }
                    }
                    WarehouseCard.CALENDAR -> Unit
                }
            }
            when {
                large && !stack -> Row(content, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(if (card == WarehouseCard.TASKS) 0.30f else 0.37f).heightIn(min = 104.dp),
                        verticalArrangement = Arrangement.SpaceEvenly) { summary() }
                    Box(Modifier.width(1.dp).height(90.dp).background(visuals.foreground.copy(alpha = 0.17f)))
                    Column(Modifier.weight(0.63f).heightIn(min = 108.dp), verticalArrangement = Arrangement.SpaceEvenly) { details() }
                }
                else -> Column(content, verticalArrangement = Arrangement.SpaceEvenly) {
                    if (!large && card == WarehouseCard.TASKS) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            WidgetText(title, 14, bold = true)
                            WidgetText(records.tasksToday.formatNumber(), 12, bold = true,
                                modifier = Modifier.background(fermaColors.pick(Color(0xFFF0F3F5), fermaColors.control), CircleShape).padding(horizontal = 6.dp))
                        }
                        HorizontalDivider(color = fermaColors.pick(Color(0xFFE8ECEF), fermaColors.border), modifier = Modifier.padding(vertical = 3.dp))
                    } else summary()
                    if (large || card != WarehouseCard.FEED || feed == null) details()
                }
            }
        }
    }
}

@Composable
private fun WidgetHeader(visuals: WarehouseCardVisuals, title: String, compact: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.align(Alignment.CenterVertically)) { WarehouseTileIcon(visuals, small = compact) }
        WidgetText(title, if (compact) 12 else 13, Modifier.align(Alignment.CenterVertically), bold = true)
    }
}

@Composable
private fun WidgetText(
    text: String,
    size: Int,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
    lines: Int = Int.MAX_VALUE,
    color: Color = LocalContentColor.current,
) {
    Text(text, modifier, color = color, fontSize = size.sp, lineHeight = (size + 4).sp, letterSpacing = 0.sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun EmptyDetail(label: Int) = WidgetText(stringResource(label), 12)

@Composable
private fun DetailLine(title: String, value: String, large: Boolean) {
    val font = if (large) 13 else 12
    // У длинного значения своя строка, если рядом уже не читается название.
    Layout(content = {
        WidgetText(title, font, lines = 1)
        WidgetText(value, font, bold = true)
    }, modifier = Modifier.fillMaxWidth()) { children, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val amount = children[1].measure(loose)
        val available = constraints.maxWidth - amount.width - 5.dp.roundToPx()
        val stack = available < minOf(52.sp.roundToPx(), children[0].maxIntrinsicWidth(loose.maxHeight))
        val label = children[0].measure(if (stack) loose else loose.copy(maxWidth = available))
        val height = if (stack) label.height + amount.height else maxOf(label.height, amount.height)
        layout(constraints.maxWidth, height) {
            label.placeRelative(0, 0)
            amount.placeRelative(if (stack) 0 else constraints.maxWidth - amount.width, if (stack) label.height else 0)
        }
    }
}

@Composable
private fun TaskDetails(tasks: List<WidgetTask>, large: Boolean) {
    if (tasks.isEmpty()) EmptyDetail(R.string.warehouse_widget_empty_tasks)
    for (task in tasks.take(if (large) 3 else 2)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.size(18.dp).border(1.dp, fermaColors.foreground(marengo), CircleShape))
            Column(Modifier.weight(1f)) {
                WidgetText(task.title, 12, lines = 1)
                if (!large && task.time.isNotBlank()) WidgetText(task.time, 11, color = fermaColors.foreground(marengo))
            }
            if (large && task.time.isNotBlank()) WidgetText(task.time, 11, color = fermaColors.foreground(marengo))
        }
    }
}

@Composable
private fun RecyclingDetails(products: List<WidgetRecycling>, large: Boolean) {
    if (products.isEmpty()) EmptyDetail(R.string.warehouse_widget_empty_recycling)
    for (product in products.take(if (large) 2 else 1)) {
        Column {
            DetailLine(product.title, product.ready, large = false)
            product.progress?.let {
                StockBar(it, thin = large)
                if (large) DetailLine(product.remaining, percent(it), large = false)
            }
        }
    }
}

private data class FeedAmount(val current: String, val initial: String, val fraction: Float)

@Composable
private fun WarehouseFeedSummary.widgetAmount(): FeedAmount? {
    val (current, initial, unit) = widgetMeasure() ?: return null
    val suffix = unit.unitText()
    return FeedAmount("${current.stockAmount()} $suffix", "${initial.stockAmount()} $suffix", (current / initial).toFloat())
}

@Composable
private fun FeedAmount(amount: FeedAmount, count: Int, subtitle: String, compact: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        WidgetText(amount.current, if (compact) 20 else 25, bold = true)
        WidgetText(stringResource(R.string.warehouse_widget_of, amount.initial), 11,
            modifier = Modifier.padding(top = if (compact) 6.dp else 10.dp))
    }
    StockBar(amount.fraction)
    DetailLine("${count.formatNumber()} $subtitle", percent(amount.fraction), large = false)
}

@Composable
private fun percent(value: Float) = stringResource(R.string.warehouse_widget_percent, (value.coerceIn(0f, 1f) * 100).roundToInt())

@Composable
private fun StockBar(value: Float, thin: Boolean = false) {
    val progress = value.coerceIn(0f, 1f)
    Canvas(Modifier.fillMaxWidth().height(if (thin) 10.dp else 14.dp)
        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }) {
        val width = (if (thin) 4.dp else 6.dp).toPx()
        val left = Offset(width / 2, center.y)
        val right = Offset(size.width - width / 2, center.y)
        val knob = Offset(left.x + (right.x - left.x) * progress, center.y)
        drawLine(Color.Black.copy(alpha = .22f), left, right, width, StrokeCap.Round)
        if (progress > 0f) drawLine(Color.White, left, knob, width, StrokeCap.Round)
        drawCircle(Color.White, width * .8f, knob)
    }
}
