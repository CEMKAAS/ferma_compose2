package com.zaroslikov.crm.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaIconCircle
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.textBold_20
import com.zaroslikov.desing.theme.text_12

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
            color = fermaColors.secondaryText,
            maxLines = if (LocalDensity.current.fontScale > 1.3f) 2 else 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = textBold_20,
            color = fermaColors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (caption != null)
            Text(
                text = caption,
                style = text_12,
                color = fermaColors.secondaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
    }
}
