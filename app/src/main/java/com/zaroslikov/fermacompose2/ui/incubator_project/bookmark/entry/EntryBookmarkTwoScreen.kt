@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.incubator_project.bookmark.entry

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaCardVariant
import com.zaroslikov.desing.components.feature.FermaSegmentedButtons
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.domain.models.table.DomainBookmark
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.blue_3
import com.zaroslikov.desing.theme.blue_4
import com.zaroslikov.desing.theme.blue_9
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.gray_6
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.green_9
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_6
import com.zaroslikov.desing.theme.orang_8
import com.zaroslikov.desing.theme.price_green_2
import com.zaroslikov.desing.theme.red_13
import com.zaroslikov.desing.components.BorderButton
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.desing.components.IconText
import com.zaroslikov.desing.components.FermaNumberCell
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.violet_4
import kotlinx.coroutines.launch
import kotlin.collections.forEach

@Composable
fun EntryBookmarkTwoScreen(
    modifier: Modifier = Modifier,
    bookmarkList: List<DomainBookmark>,
    indexBookmark: Long,
    isTemplatesPlan: Boolean,
    isAutoOver: Boolean,
    isAutoAiring: Boolean,
    parametersDayList: List<ParameterDay>,
    onIntent: (EntryBookmarkIntent) -> Unit
) {
    Column(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .padding(bottom = 20.dp),
    ) {
        if (bookmarkList.isNotEmpty())
            TemplatesCard(indexBookmark, isTemplatesPlan, bookmarkList, onIntent)
        WarningCard(indexBookmark)
        Spacer(Modifier.padding(vertical = 8.dp))
        CardFieldNew(padding = PaddingValues()) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // На день и четыре значения нужно по 54 dp с учётом масштаба шрифта.
                val split = maxWidth < 270.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                Column {
                    if (!split) TitleRow()
                    parametersDayList.forEachIndexed { index, parameter ->
                        IncubatorRow(
                            index = index,
                            isTemplatesPlan = isTemplatesPlan,
                            isAutoAiring = isAutoAiring,
                            isAutoOver = isAutoOver,
                            parameterDay = parameter,
                            split = split,
                            onIntent = onIntent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplatesCard(
    /* isShowFastAddProduct: Boolean,
     list: List<DomainFastAddProduct>,
     onShowClick: (Boolean) -> Unit,
     onClick: (DomainFastAddProduct) -> Unit*/
    indexBookmark: Long,
    isTemplatesPlan: Boolean,
    bookmarkList: List<DomainBookmark>,
    onIntent: (EntryBookmarkIntent) -> Unit
) {
    var isShowFastAddProduct by rememberSaveable { mutableStateOf(false) }
    val icon =
        if (isShowFastAddProduct) DesingR.drawable.icon_keyboard_arrow_up else DesingR.drawable.icon_keyboard_arrow_down
    BorderCard(
        borderColor = fermaColors.container(blue_9),
        containerColor = fermaColors.container(blue_3),
        shape = RoundedCornerShape(14.dp),
        onClick = { isShowFastAddProduct = !isShowFastAddProduct }
    ) {
        Column {
            Column {
                Spacer(Modifier.padding(vertical = 2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        stringResource(R.string.entry_bookmark_templates_previous_bookmarks),
                        modifier = Modifier.weight(1f),
                        style = text_16,
                        color = fermaColors.text
                    )
                    Icon(
                        painterResource(icon),
                        contentDescription = null,
                        tint = fermaColors.secondaryText
                    )
                }
            }
            AnimatedVisibility(
                visible = isShowFastAddProduct
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Spacer(Modifier.padding(vertical = 2.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                stringResource(R.string.entry_bookmark_select_template),
                                modifier = Modifier.weight(1f),
                                style = text_12,
                                color = fermaColors.secondaryText
                            )
                            BorderButton(
                                text = stringResource(R.string.button_by_default),
                                iconRes = R.drawable.outline_refresh_24,
                                textColor = fermaColors.foreground(marengo),
                                iconColor = fermaColors.foreground(marengo),
                                paddingValues = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) { onIntent(EntryBookmarkIntent.ByDefaultTemplatesClicked) }
                        }
                        HorizontalDivider(thickness = 1.dp, color = fermaColors.container(blue_9))
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        bookmarkList.forEach { bookmark ->
                            BookmarkCard(
                                enabled = indexBookmark == bookmark.id,
                                isTemplatesPlan = isTemplatesPlan,
                                bookmark = bookmark,
                                onClick = {
                                    onIntent(EntryBookmarkIntent.IndexChoiceBookmarkClicked(bookmark.id))
                                },
                                onTemplatesClick = {
                                    onIntent(EntryBookmarkIntent.ChoiceTemplatesBookmarkClicked)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarkCard(
    enabled: Boolean,
    isTemplatesPlan: Boolean,
    bookmark: DomainBookmark,
    onClick: () -> Unit,
    onTemplatesClick: () -> Unit
) {
    val (borderColor, containerColor) = if (enabled) fermaColors.foreground(green_6) to fermaColors.container(price_green_2) else fermaColors.container(blue_9) to fermaColors.card
    val textColor = if (enabled) fermaColors.foreground(green_9) else fermaColors.text

    BorderCard(
        shape = RoundedCornerShape(10.dp),
        borderColor = borderColor,
        containerColor = containerColor,
        padding = PaddingValues(12.dp),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(bookmark.title, style = text_14, color = textColor)
            Text(
                stringResource(R.string.entry_bookmark_completed_s).format(bookmark.endDate),
                style = text_12,
                color = fermaColors.secondaryText
            )
            if (enabled) {
                val selected = if (isTemplatesPlan) 0 else 1
                FermaSegmentedButtons(
                    modifier = Modifier.padding(top = 4.dp),
                    options = listOf(
                        stringResource(R.string.entry_bookmark_plan),
                        stringResource(R.string.entry_bookmark_fact)
                    ),
                    selectedIndex = selected,
                    onSelect = { if (it != selected) onTemplatesClick() }
                )
            }
        }
    }
}

private enum class IncubatorColumn(@StringRes val title: Int, @DrawableRes val icon: Int, val tint: Color) {
    DAY(R.string.entry_bookmark_day_tooltip, DesingR.drawable.baseline_calendar_month_24, dark),
    TEMPERATURE(R.string.entry_bookmark_temp_tooltip, R.drawable.outline_device_thermostat_24, red_13),
    HUMIDITY(R.string.entry_bookmark_damp_tooltip, R.drawable.outline_dew_point_24, blue_4),
    ROTATION(R.string.entry_bookmark_over_tooltip, R.drawable.outline_cached_24, violet_4),
    AIRING(R.string.entry_bookmark_airing_tooltip, R.drawable.outline_air_24, green_6);

    @Composable
    fun Header() = IconToggle(title, icon, fermaColors.foreground(tint))
}

@Composable
private fun TitleRow() {
    Row(
        modifier = Modifier.fillMaxWidth().background(fermaColors.border).padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceAround
    ) {
        IncubatorColumn.entries.forEach { it.Header() }
    }
}

@Composable
private fun IncubatorRow(
    index: Int,
    isTemplatesPlan: Boolean,
    isAutoAiring: Boolean,
    isAutoOver: Boolean,
    parameterDay: ParameterDay,
    split: Boolean,
    onIntent: (EntryBookmarkIntent) -> Unit
) {
    HorizontalDivider(thickness = 1.dp, color = fermaColors.pick(gray_6, fermaColors.border))
    Row(
        modifier = Modifier.fillMaxWidth().background(fermaColors.card).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = if (split) Modifier.width(48.dp) else Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (split) IncubatorColumn.DAY.Header()
            IconText(
                number = parameterDay.day.toString(),
                colorBackground = fermaColors.container(orang_8),
                colorText = fermaColors.foreground(orang_6),
                sizeCard = 40.dp
            )
        }
        FlowRow(modifier = Modifier.weight(4f), maxItemsInEachRow = if (split) 2 else 4) {
            IncubatorCell(
                IncubatorColumn.TEMPERATURE, split, Modifier.weight(1f),
                if (isTemplatesPlan) parameterDay.temp else parameterDay.tempFact
            ) { onIntent(EntryBookmarkIntent.TempChanged(index, it)) }
            IncubatorCell(
                IncubatorColumn.HUMIDITY, split, Modifier.weight(1f),
                if (isTemplatesPlan) parameterDay.damp else parameterDay.dampFact
            ) { onIntent(EntryBookmarkIntent.DampChanged(index, it)) }
            IncubatorCell(
                IncubatorColumn.ROTATION, split, Modifier.weight(1f),
                if (isTemplatesPlan) parameterDay.over else parameterDay.overFact, isAutoOver
            ) { onIntent(EntryBookmarkIntent.OverChanged(index, it)) }
            IncubatorCell(
                IncubatorColumn.AIRING, split, Modifier.weight(1f),
                if (isTemplatesPlan) parameterDay.airing else parameterDay.airingFact, isAutoAiring
            ) { onIntent(EntryBookmarkIntent.AiringChanged(index, it)) }
        }
    }
}

@Composable
private fun IncubatorCell(
    column: IncubatorColumn,
    showHeader: Boolean,
    modifier: Modifier,
    value: String,
    automatic: Boolean = false,
    onValueChange: (String) -> Unit
) {
    val title = stringResource(column.title)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (showHeader) column.Header()
        FermaNumberCell(
            modifier = Modifier.semantics { contentDescription = title },
            value = if (automatic) stringResource(R.string.entry_bookmark_auto) else value,
            readOnly = automatic,
            onValueChange = onValueChange
        )
    }
}

@Composable
fun IconToggle(
    @StringRes stringRes: Int,
    @DrawableRes iconRes: Int,
    iconColor: Color,
    size: Dp = 24.dp
) {
    val tooltipState = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    TooltipBox(
        positionProvider = rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip {
                Text(
                    text = stringResource(stringRes),
                    style = text_14
                )
            }
        },
        state = tooltipState
    ) {
        IconButton(onClick = { scope.launch { tooltipState.show() } }) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(size)
            )
        }
    }
}

@Composable
private fun WarningCard(
    indexBookmark: Long
) {
    AnimatedVisibility(
        visible = indexBookmark == 0L
    ) {
        Column {
            Spacer(modifier = Modifier.padding(vertical = 8.dp))
            FermaCard(
                title = stringResource(R.string.entry_bookmark_warning_title),
                description = stringResource(R.string.entry_bookmark_warning_text),
                variant = FermaCardVariant.Warning
            )
        }
    }
}