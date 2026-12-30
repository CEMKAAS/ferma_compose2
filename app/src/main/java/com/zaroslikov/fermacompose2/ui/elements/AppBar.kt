@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.elements

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.feature.FermaJournalHeader
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.Page

@Composable
fun TopAppBarNavigationNew(
    page: Page,
    value: String,
    showDetails: Boolean,
    onValueChange: (String) -> Unit,
    onClick: (Boolean) -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    listState: LazyListState,
) {
    val isAnimal = page == Page.ANIMAL
    val (iconRes, actionRes) = when {
        isAnimal && showDetails -> DesingR.drawable.baseline_archive_24 to R.string.journal_show_animal_archive
        isAnimal -> R.drawable.baseline_unarchive_24 to R.string.journal_show_active_animals
        showDetails -> DesingR.drawable.icon_group to DesingR.string.field_show_groups
        else -> DesingR.drawable.icon_list to DesingR.string.field_show_list
    }

    TopAppBar(
        expandedHeight = 56.dp,
        contentPadding = PaddingValues(0.dp),
        title = {
            FermaJournalHeader(
                listState = listState,
                collapsesOnScroll = true,
                title = stringResource(page.toResId()),
                query = value,
                onQueryChange = onValueChange,
                searchPlaceholder = stringResource(
                    if (isAnimal) R.string.search_section_animal else R.string.search_section
                ),
                actionDescription = stringResource(actionRes),
                onActionClick = { onClick(!showDetails) },
                // Слот title уже добавляет 16 dp слева и 8 dp справа.
                contentPadding = PaddingValues(end = 4.dp)
            ) {
                Icon(painterResource(iconRes), contentDescription = null, modifier = Modifier.size(22.dp))
            }
        },
        windowInsets = WindowInsets(0),
        scrollBehavior = scrollBehavior
    )
}
