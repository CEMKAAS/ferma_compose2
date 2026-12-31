package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedIngredient
import com.zaroslikov.domain.repository.FeedKey
import com.zaroslikov.fermacompose2.supportFun.toDrawRes

internal fun FeedKey.receiptTitle() = sourceId?.let { "$title №$it" } ?: title

@Composable
internal fun FeedBatchSource(batch: FeedBatch, ingredients: Map<FeedKey, List<FeedIngredient>>) {
    var expanded by remember(batch.id) { mutableStateOf(false) }
    val composition = remember { BringIntoViewRequester() }
    val single = ingredients.keys.singleOrNull()
    val amounts = remember(ingredients) {
        ingredients.mapValues { (_, rows) -> rows.sumOf { it.quantity } }
    }
    FeedCard(Modifier.bringIntoViewRequester(composition).testTag("feedBatchSourceCard"),
        padding = 0.dp, gap = 0.dp) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }
            .padding(12.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (single == null) FeedTile(FeedKind.Mix)
            else SourceIcon(single, single.kind().surface, single.kind().tint)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(single?.title ?: "Состав кормосмеси",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (single == null) FeedCompositionBar(amounts.values.toList())
                else FeedAmountText(single.sourceAmount(ingredients.getValue(single), batch.suffix))
            }
            Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                if (expanded) "Свернуть" else "Развернуть", Modifier.size(20.dp), tint = FeedMuted)
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
        ) {
            LaunchedEffect(transition.currentState) {
                if (transition.currentState == EnterExitState.Visible) composition.bringIntoView()
            }
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider(color = FeedLine)
                if (single == null) {
                    val shares = remember(amounts) { FeedSplit.from(amounts).toggle().fields }
                    ingredients.entries.forEachIndexed { index, (key, rows) ->
                        FeedIngredientRow(index, key, key.sourceAmount(rows, batch.suffix), "${shares.getValue(key)} %")
                    }
                    HorizontalDivider(color = FeedLine)
                }
                if (batch.cost > 0) {
                    FeedPair("Стоимость партии", "${batch.cost.cash()} ${batch.currency.unitText()}")
                }
                FeedPair("Приготовлено", batch.created.displayDate())
                batch.fullServings()?.let { FeedPair("Осталось", it.servingLabel()) }
            }
        }
    }
}

@Composable
private fun FeedKey.sourceAmount(rows: List<FeedIngredient>, batchUnit: Suffix): String {
    val amount = "${rows.sumOf { it.input.amount }.pretty()} ${suffix.unitText()}"
    return when {
        batchUnit == Suffix.KILOGRAM && suffix != batchUnit ->
            "$amount → ${rows.sumOf { it.quantity }.pretty()} ${batchUnit.unitText()}"
        suffix == Suffix.LITERS -> "$amount · масса не указана"
        else -> amount
    }
}

@Composable
internal fun SourceIcon(key: FeedKey, surface: Color, tint: Color) {
    Box(Modifier.size(36.dp).background(surface, RoundedCornerShape(11.dp)), Alignment.Center) {
        Icon(painterResource(key.origin.toDrawRes()), key.source(), Modifier.size(20.dp), tint = tint)
    }
}

@Composable
internal fun FeedIngredientRow(index: Int, key: FeedKey, detail: String?, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val color = ingredientColor(index)
        SourceIcon(
            key,
            surface = lerp(fermaColors.card, color, 0.13f),
            tint = lerp(color, fermaColors.pick(Color.Black, Color.White), 0.22f)
        )
        Column(Modifier.weight(1f)) {
            Text(key.title, style = MaterialTheme.typography.bodyMedium)
            if (!detail.isNullOrBlank()) FeedAmountText(detail)
        }
        Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}
