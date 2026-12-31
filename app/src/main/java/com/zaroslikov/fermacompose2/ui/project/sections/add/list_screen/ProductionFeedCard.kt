package com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen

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
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.fermacompose2.ui.project.sections.feed.pretty
import com.zaroslikov.fermacompose2.ui.project.sections.feed.money
import com.zaroslikov.fermacompose2.ui.project.sections.feed.displayDate
import com.zaroslikov.fermacompose2.ui.project.sections.feed.source
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.mutableLongStateOf
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.domain.repository.FeedAnimal

@Composable
internal fun ProductionFeedCard(batches: List<FeedBatch>, animals: List<FeedAnimal>) {
    var count by rememberSaveable { mutableIntStateOf(1) }
    var historyId by rememberSaveable { mutableLongStateOf(0L) }
    val names = remember(animals) { animals.associate { it.id to it.name } }
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(
            containerColor = fermaColors.pick(Color(0xFFFFF1DF), fermaColors.card),
            contentColor = fermaColors.pick(Color(0xFF542B0B), fermaColors.text)
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Переработано в корм", style = MaterialTheme.typography.titleMedium)
            batches.take(count).forEach { batch ->
                val unit = stringResource(batch.suffix.toResId())
                val money = stringResource(batch.currency.toResId())
                Text(
                    "${batch.name} · ${batch.quantity.pretty()} $unit · ${batch.created.displayDate()}",
                    style = MaterialTheme.typography.titleSmall
                )
                batch.ingredients.forEach { ingredient ->
                    val input = ingredient.input
                    Text(
                        "${input.key.title} · ${input.key.source()} · " +
                            "${input.amount.pretty()} ${stringResource(input.key.suffix.toResId())}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                val planned = batch.plan?.portions.orEmpty()
                if (planned.isNotEmpty() && batch.remaining > 0) {
                    Text("Назначено · " + planned.joinToString { names[it.animalId] ?: "№${it.animalId}" },
                        style = MaterialTheme.typography.bodySmall)
                }
                val issued = remember(batch) {
                    batch.events.flatMap { it.shares }.groupBy { it.animalId }
                }
                issued.values.forEach { shares ->
                    Text(
                        "Выдано · ${shares.last().name} · ${shares.sumOf { it.quantity }.pretty()} $unit · " +
                            "${shares.sumOf { it.cost }.money()} $money",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Text("Остаток · ${batch.remaining.pretty()} $unit из ${batch.quantity.pretty()} $unit",
                    style = MaterialTheme.typography.labelLarge)
                if (batch.events.isNotEmpty())
                    TextButton(onClick = { historyId = batch.id }) { Text("История выдач и утилизации") }
            }
            if (batches.size > 1) TextButton(onClick = { count = if (count < batches.size) count + 5 else 1 }) {
                Text(if (count < batches.size) "Ещё партии (${batches.size - count})" else "Свернуть")
            }
        }
    }
    batches.find { it.id == historyId }?.let { batch ->
        AlertDialog(
            onDismissRequest = { historyId = 0L },
            title = { Text(batch.name) },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(batch.events.sortedByDescending { it.actual }) { event ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val label = when {
                                event.disposal -> "Утилизация"
                                event.planned == null -> "Вручную"
                                else -> "По расписанию"
                            }
                            Text(label + " · " + (event.planned ?: event.actual).displayDate(),
                                style = MaterialTheme.typography.labelLarge)
                            val unit = stringResource(batch.suffix.toResId())
                            val currency = stringResource(batch.currency.toResId())
                            Text(event.quantity.pretty() + " " + unit + " · " + event.cost.money() + " " + currency)
                            event.shares.forEach { share ->
                                Text(share.name + " · " + share.quantity.pretty() + " " + unit +
                                    " · " + share.cost.money() + " " + currency)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { historyId = 0L }) { Text("Закрыть") } }
        )
    }
}
