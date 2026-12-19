package com.zaroslikov.crm.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaIconCircle
import com.zaroslikov.desing.theme.black_2
import com.zaroslikov.desing.theme.gray_7
import com.zaroslikov.desing.theme.textBold_20
import com.zaroslikov.desing.theme.text_12

private val CardShape = RoundedCornerShape(14.dp)

/** Градиентная карточка со свечением, порт `BigColorCard` из :app. */
@Composable
fun CrmBigCard(
    glowColor: Color,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(20.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(16.dp),
    borderStroke: BorderStroke? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                shadowElevation = 20f
                shape = CardShape
                clip = false
                ambientShadowColor = glowColor.copy(alpha = 0.8f)
                spotShadowColor = glowColor.copy(alpha = 0.8f)
            }
            .then(if (borderStroke != null) Modifier.border(borderStroke, CardShape) else Modifier)
            .drawBehind {
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = colors,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    ),
                    cornerRadius = CornerRadius(14.dp.toPx())
                )
            }
            .then(
                if (onClick != null) Modifier
                    .clip(CardShape)
                    .clickable { onClick() }
                else Modifier
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(
            modifier = Modifier.padding(padding),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = verticalArrangement
        ) {
            content()
        }
    }
}

/** KPI-плитка: иконка, подпись, значение и необязательная подпись снизу. */
@Composable
fun CrmKpiTile(
    icon: ImageVector,
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    caption: String? = null,
    onClick: (() -> Unit)? = null
) {
    FermaCard(
        modifier = modifier,
        padding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        onClick = onClick
    ) {
        FermaIconCircle(icon = icon, color = color, size = 36.dp)
        Text(
            text = label,
            style = text_12,
            color = gray_7,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = textBold_20,
            color = black_2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (caption != null)
            Text(
                text = caption,
                style = text_12,
                color = gray_7,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
    }
}
