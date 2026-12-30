package com.zaroslikov.desing.components.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Учитываем ширину самой формы после отступов карточки или диалога, а не всего экрана. */
@Composable
fun FermaFieldPair(
    firstWeight: Float = 1f,
    modifier: Modifier = Modifier,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit
) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = 12.dp
        val smallerWidth = (maxWidth - gap) / (firstWeight + 1f) * minOf(firstWeight, 1f)
        if (maxWidth < 290.dp * scale || smallerWidth < 112.dp * scale) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                first(Modifier.fillMaxWidth())
                second(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                first(Modifier.weight(firstWeight))
                second(Modifier.weight(1f))
            }
        }
    }
}
