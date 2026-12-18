@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.elements

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DrawerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingToolbarHorizontalFabPosition
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.gray_6
import com.zaroslikov.fermacompose2.ui.elements.TextField.SearchBar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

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
        true -> if (isGroup) R.drawable.baseline_archive_24 else R.drawable.baseline_unarchive_24
        false -> if (isGroup) R.drawable.icon_group else R.drawable.icon_list
    }

    TopAppBar(
        contentPadding = PaddingValues(
            end = dimensionResource(id = R.dimen.padding_medium),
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

@Composable
fun TopAppBarBack(
    @StringRes intRes: Int? = null,
    title: String = "",
    onNavigateBackClick: ((() -> Unit)?) = null,
    onNoteClick: (() -> Unit)? = null,
    onSettingsClick: (() -> Unit)? = null,
    /** Открыть чат помощника (модуль :assistant). */
    onAssistantClick: (() -> Unit)? = null,
    onTasksClick: (() -> Unit)? = null,
    onCalendarClick: (() -> Unit)? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    isHorizontalDriver: Boolean = false
) {
    Column {
        CenterAlignedTopAppBar(
            title = {
                Text(
                    text = if (intRes != null) stringResource(intRes) else title, maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            navigationIcon = {
                onNavigateBackClick?.let {
                    IconButton(onClick = onNavigateBackClick) {
                        Icon(
                            painterResource(R.drawable.baseline_arrow_back_24),
                            contentDescription = "Назад"
                        )
                    }
                }
            },
            windowInsets = WindowInsets(0),
            scrollBehavior = scrollBehavior,
            actions = {
                onCalendarClick?.let {
                    IconButton(onClick = it) {
                        Icon(
                            painterResource(R.drawable.baseline_calendar_month_24),
                            contentDescription = stringResource(R.string.warehouse_screen_calendar),
                        )
                    }
                }
                onTasksClick?.let {
                    IconButton(onClick = it) {
                        Icon(
                            painterResource(R.drawable.outline_check_circle_24),
                            contentDescription = stringResource(R.string.warehouse_screen_tasks)
                        )
                    }
                }
                onAssistantClick?.let {
                    IconButton(onClick = it) {
                        Icon(
                            painterResource(R.drawable.outline_chat_bubble_24),
                            contentDescription = stringResource(R.string.warehouse_assistant_button)
                        )
                    }
                }
                onNoteClick?.let {
                    IconButton(onClick = it) {
                        Icon(
                            painterResource(R.drawable.baseline_sticky_note_2_24),
                            contentDescription = "Date Range"
                        )
                    }
                }
                onSettingsClick?.let {
                    IconButton(onClick = it) {
                        Icon(
                            painterResource(R.drawable.icon_setting),
                            contentDescription = null
                        )
                    }
                }
            }
        )
        if (isHorizontalDriver)
            HorizontalDivider(thickness = 1.dp, color = gray_6)
    }
}
