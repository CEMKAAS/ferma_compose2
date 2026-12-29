package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.zaroslikov.domain.models.enums.AppIcon
import com.zaroslikov.domain.repository.FeedAnimal
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.elements.icon.drawableRes
import java.io.File

@Composable
internal fun FeedRecipientRow(
    animal: FeedAnimal, checked: Boolean? = null, grouped: Boolean = false, onClick: (() -> Unit)? = null
) {
    val amount = if (animal.foodDay > 0) "${animal.foodDay.pretty()} ${animal.foodDaySuffix.unitText()}"
        else "Не указан"
    val label = stringResource(R.string.animal_list_food)
    FeedRow(
        FeedKind.Animal, animal.name, animal.recipientSubtitle(grouped), amount,
        detail = if (animal.isGroup) "$label на голову" else label,
        checked = checked, tile = { RecipientTile(animal) }, onClick = onClick
    )
}

@Composable
internal fun PortionRecipientsHeader(selected: List<FeedAnimal>) {
    if (selected.isEmpty()) return
    val daily = selected.sumOf { it.dailyKg }
    val amount = when {
        selected.none { it.dailyKg > 0 } -> "Не указан"
        selected.any { it.dailyKg <= 0 } || !daily.isFinite() -> "Не все нормы заданы"
        else -> "${daily.pretty()} кг/сутки"
    }
    FeedRow(FeedKind.Animal, selected.recipientTitle(), headLabel(selected.sumOf { it.heads.toLong() }),
        amount, "Общий расход корма", tile = {
            if (selected.any { !it.imagePath.isNullOrBlank() || (it.currentIcon ?: AppIcon.PETS) != AppIcon.PETS }) {
                Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                    selected.take(2).forEach { RecipientTile(it) }
                }
            } else FeedTile(FeedKind.Animal)
        })
}

private fun FeedAnimal.recipientSubtitle(grouped: Boolean = false, showHeads: Boolean = true): String {
    val herd = herdName?.takeIf { it.isNotBlank() }
    return listOfNotNull(
        type.takeIf { it.isNotBlank() },
        breed?.takeIf { it.isNotBlank() },
        if (showHeads && (isGroup || heads > 1)) headLabel(heads.toLong()) else null,
        if (grouped) herd?.let { "В группе «$it»" } ?: "В группе" else herd
    ).distinct().joinToString("  ·  ")
}

@Composable
internal fun <T> FeedRecipientsCard(
    recipients: List<T>, dividerStart: Dp = 50.dp, padding: Dp = 12.dp,
    row: @Composable (Int, T) -> Unit
) {
    if (recipients.isEmpty()) return
    FeedCard(Modifier.testTag("feedRecipientCard"), padding = padding) {
        recipients.forEachIndexed { index, recipient ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = dividerStart), color = FeedLine)
            row(index, recipient)
        }
    }
}

@Composable
internal fun ServingRecipient(
    animal: FeedAnimal?, amount: Double, sum: Double, unit: String, cost: String?, single: Boolean,
    showGroupSize: Boolean = false, showHeadCount: Boolean = false
) {
    val headCount = animal?.takeIf { showHeadCount || showGroupSize && (it.isGroup || it.heads > 1) }?.let {
        "На ${it.heads} " + it.heads.toLong().plural("голову", "головы", "голов")
    }
    val subtitle = listOfNotNull(
        if (single) animal?.recipientSubtitle(showHeads = headCount == null)?.takeIf { it.isNotBlank() } else null,
        if (!single) "${(portionRatio(amount, sum) * 100).percentText()} % порции" else null,
        if (animal != null && animal.heads > 1) "${(amount / animal.heads).pretty()} $unit на голову" else null
    ).joinToString(if (headCount != null) "\n" else "  ·  ")
    FeedRowContent(animal?.name ?: "Недоступное животное", subtitle,
        "${amount.pretty()} $unit", listOfNotNull(headCount, cost).joinToString("\n"),
        tile = { if (animal != null) RecipientTile(animal) else FeedTile(FeedKind.Animal) })
}

@Composable
internal fun RecipientTile(animal: FeedAnimal) {
    val (tint, surface) = when (animal.sex) {
        true -> Color(0xFF2454AA) to Color(0xFFEAF2FF)
        false -> FeedKind.Animal.tint to FeedKind.Animal.surface
        null -> FeedMuted to FeedFieldBg
    }
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(surface), Alignment.Center) {
        val path = animal.imagePath
        var failed by remember(path) { mutableStateOf(false) }
        if (!path.isNullOrBlank() && !failed) {
            AsyncImage(model = File(path), contentDescription = null, modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop, onError = { failed = true })
        } else {
            Icon(painterResource((animal.currentIcon ?: AppIcon.PETS).drawableRes), null,
                Modifier.size(24.dp), tint = tint)
        }
    }
}
