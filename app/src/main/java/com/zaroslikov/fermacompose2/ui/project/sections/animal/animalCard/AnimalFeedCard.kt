package com.zaroslikov.fermacompose2.ui.project.sections.animal.animalCard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.feature.FermaSegmentedButtons
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.fermacompose2.ui.project.sections.feed.pretty
import com.zaroslikov.fermacompose2.ui.project.sections.feed.money
import com.zaroslikov.fermacompose2.ui.project.sections.feed.displayDate
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.ui.project.finance.analysis.animalFeedLines
import java.time.LocalDate

@Composable
internal fun AnimalFeedCard(animalIds: Set<Long>, batches: List<FeedBatch>, herd: Boolean = false) {
    val all = remember(animalIds, batches) { animalFeedLines(animalIds, batches) }
    if (all.isEmpty()) return
    var period by rememberSaveable(animalIds) { mutableIntStateOf(0) }
    var count by rememberSaveable(animalIds, period) { mutableIntStateOf(3) }
    val today = LocalDate.now()
    val lines = remember(all, period, today) {
        if (period == 0) all else all.filter {
            it.date.take(10) in today.minusDays(period - 1L).toString()..today.toString()
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = fermaColors.pick(Color(0xFFFFF1DF), fermaColors.card),
            contentColor = fermaColors.pick(Color(0xFF542B0B), fermaColors.text)
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (herd) "Кормление текущих участников" else "Кормление", style = MaterialTheme.typography.titleMedium)
            val periods = listOf(0, 7, 30)
            FermaSegmentedButtons(
                options = periods.map { if (it == 0) "Всё" else "$it дн." },
                selectedIndex = periods.indexOf(period),
                onSelect = { period = periods[it] }
            )
            if (lines.isEmpty()) Text("За этот период выдач нет")
            lines.groupBy { it.currency }.forEach { (currency, items) ->
                val unit = stringResource(currency.toResId())
                val cost = items.sumOf { it.share.cost }
                val charged = items.sumOf { it.share.charged }
                Text("Стоимость корма · ${cost.money()} $unit", style = MaterialTheme.typography.titleSmall)
                if (charged != cost) Text("Из них новых затрат · ${charged.money()} $unit",
                    style = MaterialTheme.typography.bodySmall)
            }
            lines.take(count).forEach { line ->
                Text("${line.name} · ${line.share.quantity.pretty()} ${stringResource(line.unit.toResId())}" +
                    " · ${line.share.cost.money()} ${stringResource(line.currency.toResId())}",
                    style = MaterialTheme.typography.bodyMedium)
                Text(if (herd) line.date.displayDate() + " · " + line.share.name else line.date.displayDate(), style = MaterialTheme.typography.bodySmall)
            }
            if (lines.size > 3) TextButton(onClick = { count = if (count < lines.size) count + 10 else 3 }) {
                Text(if (count < lines.size) "Ещё выдачи" else "Свернуть")
            }
        }
    }
}
