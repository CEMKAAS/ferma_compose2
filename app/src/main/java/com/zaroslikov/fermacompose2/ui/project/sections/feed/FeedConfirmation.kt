package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.domain.repository.FeedAnimal
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.fermacompose2.R

@Composable
internal fun FeedConfirmation(
    vm: FeedViewModel, batch: FeedBatch, archived: Boolean, deleting: Boolean, back: () -> Unit,
    recipientsWithoutFeed: List<FeedAnimal>
) {
    val unit = batch.suffix.unitText()
    val currency = batch.currency.unitText()
    val remaining = "${batch.remaining.pretty()} $unit"
    val title = if (deleting) "Удалить корм?" else "Утилизировать корм?"
    FeedSheet(title, "", vm.busy, back, back, compactHeader = true, footer = {
        vm.error?.let { message ->
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { ErrorText(message) }
        }
        FeedFooter("Отмена", if (deleting) "Удалить корм" else "Утилизировать",
            !archived && (deleting || batch.remaining > 0), vm.busy, back, {
                if (deleting) vm.undo(batch.id) else vm.discard(batch.id, batch.remaining)
            }, destructive = true)
    }) {
        if (deleting) {
            FeedBatchSummary(FeedKind.Error, batch.name, remaining, iconRes = R.drawable.feed_delete)
            Heading("Вернётся на склад")
            IngredientReturns(batch)
            if (recipientsWithoutFeed.isNotEmpty()) {
                Heading("Останутся без корма")
                AffectedRecipients(recipientsWithoutFeed)
            }
        } else {
            val cost = if (batch.remainingCost > 0) "${batch.remainingCost.cash()} $currency" else ""
            DisposalSummary(batch, remaining, cost)
        }
        val servings = remember(batch.events) { batch.events.filterNot { it.disposal } }
        if (servings.isNotEmpty()) {
            val served = servings.sumOf { it.quantity }.pretty()
            val charged = servings.sumOf { event -> event.shares.sumOf { it.charged } }
            val expenses = if (charged > 0) " и расходы на ${charged.cash()} $currency" else ""
            val message = if (deleting) "Отменятся выдачи на $served $unit$expenses."
                else "Выдачи на $served $unit$expenses сохранятся."
            FeedNote(message, if (deleting) FeedKind.Error else FeedKind.Mix)
        }
        val explanation = if (deleting) {
            val previous = if (batch.events.any { it.disposal }) " Списания за утилизацию отменятся." else ""
            "Партия, её выдачи и расписание будут удалены.$previous " +
                if (batch.legacyId != null) "Исходная покупка вернётся на склад."
                else "Остатки продукции и покупок вернутся к значениям до приготовления."
        } else if (servings.isNotEmpty()) {
            "Партия закроется. Выданное количество попадёт в «На корм», остаток — в утиль."
        } else "Весь остаток спишется в утиль. Сырьё на склад не вернётся."
        Text(explanation, color = FeedMuted, style = MaterialTheme.typography.bodyMedium, lineHeight = 21.sp)
    }
}

@Composable
private fun DisposalSummary(batch: FeedBatch, remaining: String, cost: String) {
    val parts = remember(batch.ingredients) { batch.ingredients.groupBy { it.input.key } }
    val single = parts.keys.singleOrNull()
    val fraction = batch.remaining / batch.quantity
    val quantities = parts.values.map { rows -> rows.sumOf { it.quantity } * fraction }
    FeedBatchSummary(FeedKind.Mix, batch.name, remaining, cost, iconRes = DesingR.drawable.baseline_delete_24) {
        if (parts.size > 1) FeedCompositionBar(quantities)
    }
    if (parts.size > 1 || single != null && (single.title != batch.name || single.suffix != batch.suffix)) {
        Heading("Что будет списано")
        FeedCard {
            parts.entries.forEachIndexed { index, (key, rows) ->
                val amount = rows.sumOf { it.input.amount } * fraction
                val mass = if (key.suffix != batch.suffix)
                    "${quantities[index].pretty()} ${batch.suffix.unitText()}" else null
                FeedIngredientRow(index, key, mass, "${amount.pretty()} ${key.suffix.unitText()}")
            }
        }
    }
}

@Composable
private fun AffectedRecipients(animals: List<FeedAnimal>) {
    FeedCard {
        animals.forEachIndexed { index, animal ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 50.dp), color = FeedLine)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RecipientTile(animal)
                Column(Modifier.weight(1f)) {
                    Text(animal.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    val subtitle = if (animal.isGroup || animal.heads > 1) headLabel(animal.heads.toLong())
                        else animal.type
                    if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = FeedMuted)
                }
            }
        }
    }
}

@Composable
private fun IngredientReturns(batch: FeedBatch) {
    val ingredients = remember(batch.ingredients) { batch.ingredients.groupBy { it.input.key } }
    if (ingredients.isEmpty()) {
        FeedNote(if (batch.legacyId != null) "Исходная покупка" else "Состав партии не сохранён.")
        return
    }
    FeedCard {
        ingredients.entries.forEachIndexed { index, (key, rows) ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 46.dp), color = FeedLine)
            Row(Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val kind = key.kind()
                SourceIcon(key, kind.surface, kind.tint)
                val value = if (batch.legacyId != null) "Исходная покупка"
                    else "+${rows.sumOf { it.input.amount }.pretty()} ${key.suffix.unitText()}"
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(key.title, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold)
                    Text(value, color = FeedGreen, style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
            }
        }
    }
}
