package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zaroslikov.domain.repository.FeedAnimal
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.fermacompose2.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun FeedStockCard(
    batch: FeedBatch, animals: Map<Long, FeedAnimal>, herdSizes: Map<Long, Int>, onClick: () -> Unit
) {
    val recipients = remember(batch.plan, animals, herdSizes) { batch.stockRecipients(animals, herdSizes) }
    val sources = remember(batch.ingredients) { batch.ingredients.map { it.input.key }.distinct() }
    val subtitle = remember(sources) { sources.stockIngredients() }
    val title = if (sources.size > 3 && batch.name == sources.joinToString(" + ") { it.title }) subtitle else batch.name
    val ratio = (batch.remaining / batch.quantity).toFloat().coerceIn(0f, 1f)
    val portions = remember(batch) { batch.fullServings() }
    val forecast = remember(batch) { batch.stockForecast()?.lastDate?.format(stockDate) }
    val planEnd = remember(batch.plan) {
        batch.plan?.takeIf { it.automatic }?.end?.let { LocalDate.parse(it).format(stockDate) }
    }
    FeedCard(onClick = onClick, padding = 14.dp, gap = 10.dp) {
        ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(color = FeedInk, fontWeight = FontWeight.SemiBold)) {
            StockHeading(batch, sources.singleOrNull()?.kind() ?: FeedKind.Mix, title, subtitle)
            FeedBar(ratio, brush = remember(ratio) { stockGradient(ratio) })
            if (recipients.isNotEmpty()) StockRecipients(recipients)
            StockSchedule(batch, portions)
            val warning = batch.warning ?: if (batch.shortOnFeed()) "Не хватает на порцию" else null
            if (warning != null) {
                Box(Modifier.fillMaxWidth().background(FeedKind.Error.surface, FeedShape).padding(12.dp)) {
                    StockItem(FeedKind.Error.icon, warning, FeedKind.Error.tint)
                }
            }
            if (batch.plan?.automatic == true && portions != null) StockSummary(portions, forecast, planEnd)
        }
    }
}

@Composable
private fun StockHeading(batch: FeedBatch, kind: FeedKind, title: String, subtitle: String) {
    val unit = batch.suffix.unitText()
    val supportingStyle = MaterialTheme.typography.bodySmall.copy(color = FeedMuted)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FeedTile(kind, wheat = true)
        Column(Modifier.weight(1f)) {
            Text(title, Modifier.semantics { heading() }, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank() && subtitle != title) Text(subtitle, style = supportingStyle)
        }
        Column(Modifier.widthIn(max = 125.dp), horizontalAlignment = Alignment.End) {
            Text("${batch.remaining.stockAmount()} $unit", textAlign = TextAlign.End)
            if (batch.remaining != batch.quantity || batch.plan?.automatic == true) {
                Text("из ${batch.quantity.stockAmount()} $unit", style = supportingStyle, textAlign = TextAlign.End)
            }
        }
    }
}

private fun stockGradient(ratio: Float): Brush {
    fun shade(low: Color, middle: Color, high: Color) =
        if (ratio < .5f) lerp(low, middle, ratio * 2) else lerp(middle, high, ratio * 2 - 1)
    return Brush.horizontalGradient(listOf(
        shade(Color(0xFFC81E39), Color(0xFFE68B08), Color(0xFF00855F)),
        shade(Color(0xFFFA4242), Color(0xFFFFB725), Color(0xFF0ABC89))
    ))
}

@Composable
private fun StockRecipients(recipients: List<StockRecipient>) {
    val chips = recipients.size > 1
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        recipients.forEach { recipient ->
            val icon = when {
                recipient.herd -> ImageVector.vectorResource(R.drawable.ic_herd)
                recipient.heads != null -> Icons.Outlined.Groups
                else -> Icons.Outlined.Pets
            }
            val shape = RoundedCornerShape(12.dp)
            val background = if (recipient.pregnant) FeedKind.Animal.surface else FeedKind.Own.surface
            val modifier = if (chips) Modifier.background(background, shape).padding(horizontal = 9.dp, vertical = 5.dp)
                else Modifier
            Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val tint = if (recipient.pregnant) FeedKind.Animal.tint else FeedGreen
                Icon(icon, null, Modifier.size(17.dp), tint = tint)
                Text(recipient.label, Modifier.weight(1f, fill = false))
                if (recipient.pregnant) {
                    Icon(Icons.Outlined.PregnantWoman, "Беременна", Modifier.size(17.dp), tint = tint)
                }
            }
        }
    }
}

@Composable
private fun StockSchedule(batch: FeedBatch, portions: Long?) {
    val plan = batch.plan
    if (plan?.automatic != true) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StockItem(Icons.Outlined.PanToolAlt, "Вручную", FeedKind.Time.tint)
            if (portions != null) StockPortions(portions)
        }
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StockItem(Icons.Outlined.EventRepeat, plan.stockPeriod(), FeedKind.Time.tint)
        StockItem(Icons.Outlined.Schedule, plan.slots.sortedBy { it.time }.joinToString { it.time },
            FeedKind.Time.tint)
        when {
            plan.paused -> StockItem(Icons.Outlined.PauseCircleOutline, "На паузе", FeedOrange, color = FeedOrange)
            batch.next == null -> StockItem(Icons.Outlined.EventBusy, "Расписание завершено", FeedMuted)
        }
    }
}

@Composable
private fun StockItem(icon: ImageVector, text: String, tint: Color, color: Color = Color.Unspecified) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(17.dp), tint = tint)
        Text(text, color = color)
    }
}

private val stockDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@Composable
private fun StockSummary(portions: Long, forecast: String?, planEnd: String?) {
    val date = when {
        forecast != null -> "До $forecast"
        planEnd != null -> "План до $planEnd"
        else -> null
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (date != null) StockItem(Icons.Outlined.Event, date, if (forecast == null) FeedMuted else FeedInk)
        StockPortions(portions)
    }
}

@Composable
private fun StockPortions(portions: Long) {
    StockItem(ImageVector.vectorResource(R.drawable.feed_bowl), portions.stockServings(),
        if (portions == 0L) FeedKind.Error.tint else FeedGreen)
}
