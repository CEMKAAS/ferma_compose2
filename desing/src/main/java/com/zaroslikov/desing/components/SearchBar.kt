package com.zaroslikov.desing.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.components.feature.FermaSearchField
import com.zaroslikov.desing.components.feature.FieldStyle

@Composable
fun SearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    isGroup: Boolean? = null,
    onClick: (Boolean) -> Unit = {},
    @StringRes intRes: Int,
    iconRes: Int = if (isGroup == true) R.drawable.icon_group else R.drawable.icon_list
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FermaSearchField(value, onValueChange, stringResource(intRes), Modifier.weight(1f))
        if (isGroup != null) {
            IconButton(onClick = { onClick(!isGroup) }) {
                Icon(
                    painterResource(iconRes),
                    contentDescription = stringResource(
                        if (isGroup) R.string.field_show_list else R.string.field_show_groups
                    ),
                    modifier = Modifier.size(24.dp),
                    tint = FieldStyle.icon
                )
            }
        }
    }
}
