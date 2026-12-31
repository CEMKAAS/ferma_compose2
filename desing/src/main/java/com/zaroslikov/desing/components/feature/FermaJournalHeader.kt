package com.zaroslikov.desing.components.feature

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.nunitoWithWeights

@Composable
fun FermaJournalHeader(
    title: String,
    query: String,
    onQueryChange: (String) -> Unit,
    searchPlaceholder: String,
    actionDescription: String,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
    actionContainerColor: Color = fermaColors.pick(ghostly_white, fermaColors.control),
    actionContentColor: Color = fermaColors.text,
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, end = 12.dp),
    listState: LazyListState? = null,
    collapsesOnScroll: Boolean = false,
    actionIcon: @Composable () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    val active = expanded || query.isNotEmpty()
    // Сворачиваемая панель раскрывается раньше, чем сам список меняет направление.
    // Подготавливаем поиск, пока она ещё скрыта.
    val showOnScroll = listState != null && listState.canScrollBackward &&
        (collapsesOnScroll || listState.lastScrolledBackward)
    // Направление сохраняется после остановки. Закрытие действует до следующей прокрутки.
    var dismissed by remember(listState, listState?.isScrollInProgress) { mutableStateOf(false) }
    val preview = showOnScroll && !dismissed && !active
    val showSearch = active || preview
    var requestFocus by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val headerModifier = modifier.fillMaxWidth().animateContentSize(tween(180)).heightIn(min = 56.dp)
        .padding(contentPadding).padding(vertical = 4.dp)

    Layout(modifier = headerModifier, content = {
        Box {
            AnimatedVisibility(
                visible = !showSearch,
                enter = fadeIn(tween(150, delayMillis = 70)) + slideInHorizontally(tween(200)) { -it / 8 },
                exit = if (preview) ExitTransition.None
                    else fadeOut(tween(100)) + slideOutHorizontally(tween(140)) { -it / 8 }
            ) {
                Text(
                    text = title,
                    modifier = Modifier.semantics { heading() },
                    color = fermaColors.text,
                    fontFamily = nunitoWithWeights,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    letterSpacing = 0.sp
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(
                visible = !preview,
                enter = expandHorizontally(tween(180)) + fadeIn(tween(150)),
                exit = ExitTransition.None
            ) {
                Box(Modifier.padding(end = 4.dp)) {
                    JournalAction(
                        description = stringResource(if (active) R.string.journal_close_search else R.string.journal_search),
                        onClick = {
                            if (active) {
                                focusManager.clearFocus()
                                dismissed = true
                                onQueryChange("")
                            }
                            expanded = !active
                            requestFocus = !active
                        }
                    ) {
                        Crossfade(active, animationSpec = tween(160), label = "JournalSearchIcon") { close ->
                            Icon(if (close) Icons.Outlined.Close else Icons.Outlined.Search, null, Modifier.size(22.dp))
                        }
                    }
                }
            }
            JournalAction(
                description = actionDescription,
                onClick = onActionClick,
                containerColor = actionContainerColor,
                contentColor = actionContentColor,
                icon = actionIcon
            )
        }
        // Закрепляем справа и сам редактор, и видимую часть. Иначе при получении фокуса
        // выходящий за край редактор заставляет HorizontalPager перейти на соседнюю страницу.
        Box(Modifier.clip(FieldStyle.shape)) {
            AnimatedVisibility(
                visible = showSearch,
                enter = if (preview) EnterTransition.None
                    else expandHorizontally(tween(260), expandFrom = Alignment.End) + fadeIn(tween(160)),
                exit = shrinkHorizontally(tween(200), shrinkTowards = Alignment.End) + fadeOut(tween(140))
            ) {
                val focusRequester = remember { FocusRequester() }
                FermaSearchField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = searchPlaceholder,
                    compact = true,
                    modifier = Modifier.focusRequester(focusRequester)
                        .onFocusChanged { if (it.isFocused) expanded = true }
                )
                if (requestFocus) {
                    LaunchedEffect(focusRequester) {
                        focusRequester.requestFocus()
                        requestFocus = false
                    }
                }
            }
        }
    }) { children, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val heading = children[0].measure(loose)
        val actions = children[1].measure(loose)
        val gap = 4.dp.roundToPx()
        val rowWidth = heading.width + gap + actions.width
        val stacked = rowWidth > constraints.maxWidth
        val width = constraints.constrainWidth(rowWidth)
        val fieldWidth = (width - actions.width - gap).coerceAtLeast(0)
        val field = children[2].measure(loose.copy(maxWidth = fieldWidth))
        val rowHeight = maxOf(field.height, actions.height)
        val height = constraints.constrainHeight(
            if (stacked) heading.height + rowHeight else maxOf(heading.height, rowHeight)
        )
        layout(width, height) {
            val center = if (stacked) height - rowHeight / 2 else height / 2
            heading.placeRelative(0, if (stacked) 0 else (height - heading.height) / 2)
            actions.placeRelative(width - actions.width, center - actions.height / 2)
            field.placeRelative(fieldWidth - field.width, center - field.height / 2)
        }
    }
}

@Composable
private fun JournalAction(
    description: String,
    onClick: () -> Unit,
    containerColor: Color = fermaColors.pick(ghostly_white, fermaColors.control),
    contentColor: Color = fermaColors.text,
    icon: @Composable () -> Unit
) {
    Box(
        modifier = Modifier.size(48.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(4.dp)
            .background(containerColor, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor, content = icon)
    }
}
