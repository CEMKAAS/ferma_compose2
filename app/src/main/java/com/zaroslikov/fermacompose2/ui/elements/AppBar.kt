@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.elements

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.SearchBar
import com.zaroslikov.fermacompose2.R

@Composable
fun TopAppBarNavigationNew(
    value: String,
    isGroup: Boolean,
    @StringRes intRes: Int = R.string.search_section,
    onValueChange: (String) -> Unit,
    onClick: (Boolean) -> Unit,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    isAnimal: Boolean = false,
) {
    val iconRes = when (isAnimal) {
        true -> if (isGroup) DesingR.drawable.baseline_archive_24 else R.drawable.baseline_unarchive_24
        false -> if (isGroup) DesingR.drawable.icon_group else DesingR.drawable.icon_list
    }

    TopAppBar(
        contentPadding = PaddingValues(
            end = dimensionResource(id = DesingR.dimen.padding_medium),
            top = 16.dp,
            bottom = 8.dp
        ),
        title = {
            SearchBar(
                value = value,
                onValueChange = onValueChange,
                onClick = onClick,
                intRes = if (isAnimal) R.string.search_section_animal else intRes,
                isGroup = isGroup,
                iconRes = iconRes
            )
        },
        windowInsets = WindowInsets(0),
        scrollBehavior = scrollBehavior
    )
}
