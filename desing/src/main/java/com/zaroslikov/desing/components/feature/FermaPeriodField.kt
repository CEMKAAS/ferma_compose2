package com.zaroslikov.desing.components.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.text_16

/** Весь ряд открывает одно меню. Владелец передаёт его якорь через [modifier]. */
@Composable
fun FermaPeriodField(value: String, modifier: Modifier = Modifier) {
    val outline = fermaColors.pick(Color(0xFFD6E1E2), fermaColors.border)
    val content = fermaColors.pick(Color(0xFF18282D), fermaColors.text)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(fermaColors.pick(Color(0xFFF8FAFB), fermaColors.control), FieldStyle.shape)
            .border(1.dp, outline, FieldStyle.shape)
            .padding(end = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier.size(48.dp).border(1.dp, outline, FieldStyle.shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(R.drawable.icon_period_filter),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = content
            )
        }
        Text(
            text = value,
            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
            style = text_16,
            color = content
        )
        Icon(
            painterResource(FermaFieldIcon.Dropdown.drawable),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = FieldStyle.icon
        )
    }
}
