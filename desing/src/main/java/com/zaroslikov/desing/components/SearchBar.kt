@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.desing.components

import androidx.annotation.StringRes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.grey

@Composable
fun SearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    isGroup: Boolean? = null,
    onClick: (Boolean) -> Unit = {},
    @StringRes intRes: Int,
    iconRes: Int = if (isGroup == true) R.drawable.icon_group else R.drawable.icon_list
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val borderWidth = when {
        isFocused -> 2.dp
        else -> 1.dp
    }
    Row(
        modifier = Modifier
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BorderCard(
            modifier = Modifier
                .height(62.dp)
                .weight(1f),
            borderWidth = borderWidth
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = grey
                )
                BaseOutlinedTextNew2(
                    value = value,
                    onValueChange = onValueChange,
                    intResSup = intRes,
                    interactionSource = interactionSource
                )
            }
        }
        isGroup?.let {
            BorderCard(
                modifier = Modifier
                    .size(62.dp)
                    .wrapContentWidth(),
                onClick = { onClick(!isGroup) }
            ) {
                Icon(
                    painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp)
                )
            }
        }
    }
}
