package com.zaroslikov.desing.components.feature

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.textBold_16
import com.zaroslikov.desing.theme.textBold_20
import com.zaroslikov.desing.theme.white

/** Верхняя панель экрана: заголовок по центру, «назад» слева, действия справа. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FermaTopBar(
    title: String,
    navigateBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null
) {
    CenterAlignedTopAppBar(
        title = {
            Text(
                text = title,
                style = textBold_20,
                color = fermaColors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        modifier = modifier,
        navigationIcon = {
            if (navigateBack != null)
                IconButton(onClick = navigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.desing_back),
                        tint = fermaColors.text
                    )
                }
        },
        actions = actions,
        scrollBehavior = scrollBehavior,
        // Отступ под статус-бар уже даёт внешний Scaffold проекта — иначе он удваивается
        windowInsets = WindowInsets(0),
        colors = TopAppBarDefaults.topAppBarColors(
            scrolledContainerColor = fermaColors.background
        )
    )
}

/** Плавающая кнопка; с [text] — расширенная. [containerColor] — например, цвет списка. */
@Composable
fun FermaFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.Add,
    contentDescription: String? = null,
    text: String? = null,
    containerColor: Color = fermaColors.pick(green_6, fermaColors.accent)
) {
    val contentColor = if (containerColor == fermaColors.accent) fermaColors.onAccent else white
    if (text != null)
        ExtendedFloatingActionButton(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(16.dp),
            containerColor = containerColor,
            contentColor = contentColor,
            icon = { Icon(imageVector = icon, contentDescription = contentDescription) },
            text = { Text(text = text, style = textBold_16) }
        )
    else
        FloatingActionButton(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(16.dp),
            containerColor = containerColor,
            contentColor = contentColor
        ) {
            Icon(imageVector = icon, contentDescription = contentDescription)
        }
}
