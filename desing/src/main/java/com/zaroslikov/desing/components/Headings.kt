package com.zaroslikov.desing.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.text_16

@Composable
fun HeadingAnimalCard(
    @DrawableRes icon: Int,
    @StringRes intRes: Int
) {
    Row(
        modifier = Modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painter = painterResource(icon), contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = fermaColors.secondaryText
        )
        Text(
            text = stringResource(intRes),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = text_16,
            color = fermaColors.pick(dark, fermaColors.text)
        )
    }
}
