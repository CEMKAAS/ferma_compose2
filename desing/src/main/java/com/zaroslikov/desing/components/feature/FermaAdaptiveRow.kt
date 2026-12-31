package com.zaroslikov.desing.components.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Учитываем ширину внутри карточки после отступов и системный масштаб текста. */
@Composable
fun FermaAdaptiveRow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    compactColumns: Int = 1,
    equalHeight: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // На экране 320 dp после внешних и внутренних отступов карточки остаётся 248 dp.
        if (maxWidth >= 240.dp * scale) {
            Row(
                modifier = if (equalHeight) modifier.height(IntrinsicSize.Min) else modifier,
                horizontalArrangement = horizontalArrangement,
                verticalAlignment = verticalAlignment,
                content = content
            )
        } else {
            // Каждая строка получает высоту по содержимому, без общей высоты всего блока.
            FlowRow(
                modifier = modifier.fillMaxWidth(),
                maxItemsInEachRow = if (maxWidth >= 144.dp * scale) compactColumns else 1,
                horizontalArrangement = horizontalArrangement,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                itemVerticalAlignment = verticalAlignment
            ) { content() }
        }
    }
}
