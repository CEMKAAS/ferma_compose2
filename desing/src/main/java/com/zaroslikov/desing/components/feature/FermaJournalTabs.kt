package com.zaroslikov.desing.components.feature

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.grey_2
import com.zaroslikov.desing.theme.grey_3
import com.zaroslikov.desing.theme.white

data class FermaJournalTab(
    @DrawableRes val iconRes: Int,
    val label: String,
    val color: Color,
    val selectedBackground: Brush = SolidColor(color)
)

@Composable
fun FermaJournalTabs(
    tabs: List<FermaJournalTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // На узком экране сначала убираем поля, сохраняя зоны нажатия по 48 dp.
        val inset = ((maxWidth - 48.dp * tabs.size) / 2).coerceIn(0.dp, 12.dp)
        Row(Modifier.fillMaxWidth().padding(horizontal = inset).selectableGroup()) {
            tabs.forEachIndexed { index, tab ->
                val selected = index == selectedIndex
                Box(
                    Modifier.weight(1f).height(53.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(selected, role = Role.Tab, onClick = { onTabSelected(index) })
                ) {
                    Box(
                        Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(40.dp)
                            .background(
                                if (selected) tab.selectedBackground else SolidColor(fermaColors.pick(grey_2, fermaColors.control)),
                                RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painterResource(tab.iconRes),
                            contentDescription = tab.label,
                            modifier = Modifier.size(22.dp),
                            tint = if (selected) white else fermaColors.foreground(grey_3)
                        )
                    }
                    if (selected) {
                        Spacer(
                            Modifier.align(Alignment.BottomCenter).size(26.dp, 3.dp)
                                .background(tab.color, RoundedCornerShape(50))
                        )
                    }
                }
            }
        }
    }
}
