@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.desing.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.gray_6

@Composable
fun TopAppBarBack(
    @StringRes intRes: Int? = null,
    title: String = "",
    onNavigateBackClick: ((() -> Unit)?) = null,
    onSettingsClick: (() -> Unit)? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    isHorizontalDriver: Boolean = false,
    additionalActions: @Composable RowScope.() -> Unit = {},
    @StringRes settingsDescription: Int? = null,
    titleStyle: TextStyle = TextStyle.Default,
) {
    Column {
        CenterAlignedTopAppBar(
            title = {
                Text(
                    text = if (intRes != null) stringResource(intRes) else title, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.merge(titleStyle),
                )
            },
            navigationIcon = {
                onNavigateBackClick?.let {
                    IconButton(onClick = onNavigateBackClick) {
                        Icon(
                            painterResource(R.drawable.baseline_arrow_back_24),
                            contentDescription = stringResource(R.string.desing_back)
                        )
                    }
                }
            },
            windowInsets = WindowInsets(0),
            scrollBehavior = scrollBehavior,
            actions = {
                additionalActions()
                onSettingsClick?.let {
                    IconButton(onClick = it) {
                        Icon(
                            painterResource(R.drawable.icon_setting),
                            contentDescription = settingsDescription?.let { stringResource(it) }
                        )
                    }
                }
            }
        )
        if (isHorizontalDriver)
            HorizontalDivider(thickness = 1.dp, color = fermaColors.pick(gray_6, fermaColors.border))
    }
}
