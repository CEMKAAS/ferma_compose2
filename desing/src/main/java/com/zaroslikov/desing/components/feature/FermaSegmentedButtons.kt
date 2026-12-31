package com.zaroslikov.desing.components.feature

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.text_14

/** В обычной строке плашка занимает 40 dp, вся высота сегмента доступна для нажатия. */
@Composable
fun FermaSegmentedButtons(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    enabled: Boolean = true,
    optionModifier: (Int) -> Modifier = { Modifier },
    optionEnabled: (Int) -> Boolean = { true },
    role: Role = Role.RadioButton
) {
    val selection = RoundedCornerShape(10.dp)
    SegmentLayout(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .clip(FieldStyle.shape)
            .background(FieldStyle.track)
            .padding(horizontal = 4.dp)
    ) {
        options.forEachIndexed { index, text ->
            val selected = index == selectedIndex
            val active = enabled && optionEnabled(index)
            val interactions = remember { MutableInteractionSource() }
            Box(
                modifier = optionModifier(index)
                    .selectable(
                        interactionSource = interactions,
                        indication = null,
                        selected = selected,
                        enabled = active,
                        role = role,
                        onClick = { onSelect(index) }
                    )
                    .padding(vertical = 4.dp),
                propagateMinConstraints = true
            ) {
                Box(
                    modifier = Modifier
                        .then(
                            if (selected) Modifier.shadow(1.dp, selection)
                                .background(fermaColors.pick(Color.White, fermaColors.border), selection)
                            else Modifier.clip(selection)
                        )
                        .indication(interactions, LocalIndication.current)
                        .padding(horizontal = if (compact) 2.dp else 4.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = text,
                        modifier = Modifier.fillMaxWidth(),
                        style = text_14.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            letterSpacing = 0.sp,
                            lineHeight = 18.sp
                        ),
                        color = when {
                            !active -> fermaColors.pick(FieldStyle.hint, fermaColors.inactive)
                            selected -> fermaColors.pick(Color.Black, fermaColors.accent)
                            else -> FieldStyle.icon
                        },
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/** Если даже одно слово не помещается в сегмент, показываем варианты друг под другом. */
@Composable
private fun SegmentLayout(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { items, constraints ->
        val count = items.size.coerceAtLeast(1)
        // В прокручиваемой строке ширину задаёт самая длинная подпись.
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else {
            constraints.constrainWidth((items.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0) * count)
        }
        val stacked = items.any { it.minIntrinsicWidth(Constraints.Infinity) > width / count }
        val columns = if (stacked) 1 else count
        val rows = if (stacked) count else 1
        val naturalHeight = items.maxOfOrNull { it.minIntrinsicHeight(width / columns) } ?: 0
        val rowHeight = maxOf(48.dp.roundToPx(), naturalHeight)
        val height = constraints.constrainHeight(rowHeight * rows)
        val cells = items.mapIndexed { index, item ->
            val col = index % columns
            val row = index / columns
            val cellWidth = width * (col + 1) / columns - width * col / columns
            val cellHeight = height * (row + 1) / rows - height * row / rows
            item.measure(Constraints.fixed(cellWidth, cellHeight))
        }
        layout(width, height) {
            cells.forEachIndexed { index, cell ->
                cell.placeRelative(width * (index % columns) / columns, height * (index / columns) / rows)
            }
        }
    }
}
