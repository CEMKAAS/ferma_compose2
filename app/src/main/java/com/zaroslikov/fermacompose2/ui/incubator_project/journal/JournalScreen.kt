@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.incubator_project.journal

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.enums.TypeEgg
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaCardVariant
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.blue_13
import com.zaroslikov.desing.theme.blue_21
import com.zaroslikov.desing.theme.blue_4
import com.zaroslikov.desing.theme.blue_8
import com.zaroslikov.desing.theme.blue_9
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.error_base
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.green_7
import com.zaroslikov.desing.theme.orang_10
import com.zaroslikov.desing.theme.orang_15
import com.zaroslikov.desing.theme.orang_17
import com.zaroslikov.desing.theme.orang_19
import com.zaroslikov.desing.theme.orang_20
import com.zaroslikov.desing.theme.orang_21
import com.zaroslikov.desing.theme.orang_4
import com.zaroslikov.desing.theme.orang_8
import com.zaroslikov.desing.theme.orang_9
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.red_11
import com.zaroslikov.desing.theme.red_12
import com.zaroslikov.desing.theme.red_13
import com.zaroslikov.desing.theme.red_14
import com.zaroslikov.desing.theme.red_4
import com.zaroslikov.fermacompose2.supportFun.toCardColor
import com.zaroslikov.fermacompose2.supportFun.toColor
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.desing.components.AlertDialogStandard
import com.zaroslikov.desing.components.BigColorCard
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.CardClips
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.desing.components.CircularProgress
import com.zaroslikov.desing.components.IconTransaction2
import com.zaroslikov.fermacompose2.ui.elements.TextField.DropdownMenuEdit
import com.zaroslikov.desing.components.TextMiniCard
import com.zaroslikov.desing.components.TopAppBarBack
import com.zaroslikov.desing.components.modifierScreen
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.text_20
import com.zaroslikov.desing.theme.text_24
import com.zaroslikov.desing.components.IconTitle
import com.zaroslikov.desing.components.BaseSlider
import com.zaroslikov.desing.components.SliderGradient
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.ui.elements.AdsCard
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.fermacompose2.ui.project.finance.category.WarningCard
import com.zaroslikov.desing.theme.white


object JournalDestination : NavigationDestination {
    override val route = "JournalScreen"
    override val titleRes = R.string.app_name
    const val itemIdPT = "itemIdPT"
    val routeWithArgs = "$route/{$itemIdPT}"
}

@Composable
fun JournalScreen(
    navigateToEdit: (Long) -> Unit,
    viewModel: JournalViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBarBack(
                intRes = R.string.journal_screen_title,
                onSettingsClick = if (state.isArchive) null
                else {
                    { navigateToEdit(state.projectId) }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        if (state.isLoading)
            CircularProgress(
                modifier = Modifier.padding(innerPadding),
            )
        else
            JournalContainer(
                modifier = Modifier.modifierScreen(innerPadding),
                state = state,
                onIntent = viewModel::onIntent
            )
        if (state.isShowDeleteAlertDialog)
            DeleteBookmarkAlertDialog(
                title = state.choiceNameBookmark,
                onClick = {
                    viewModel.onIntent(JournalIntent.ShowDeleteBookmarkClicked(true))
                },
                onDismissRequest = {
                    viewModel.onIntent(JournalIntent.ShowDeleteBookmarkClicked(false))
                }
            )
        if (state.isShowActiveAlertDialog)
            ActivateBookmarkAlertDialog(
                title = state.choiceNameBookmark,
                onClick = {
                    viewModel.onIntent(JournalIntent.ShowActiveBookmarkClicked(true))
                },
                onDismissRequest = {
                    viewModel.onIntent(JournalIntent.ShowActiveBookmarkClicked(false))
                }
            )
    }
}

@Composable
private fun JournalContainer(
    modifier: Modifier,
    state: JournalState,
    onIntent: (JournalIntent) -> Unit
) {
    Column(
        modifier = modifier.padding(bottom = 15.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        MainCard(
            title = state.domainIncubator.title,
            brand = state.domainIncubator.brand,
            model = state.domainIncubator.model,
            capacity = state.domainIncubator.capacity,
            bookmarkCount = state.domainBookmarkList.size,
            bredEggs = state.domainIncubator.egg,
            hatchedEggs = state.domainIncubator.rejectedEgg,
            percent = state.domainIncubator.percent,
            percentFloat = state.domainIncubator.percentFloat,
            note = state.domainIncubator.note
        )
        StatisticsCard(
            typeList = state.typeList,
            breedList = state.breedList,
            onChoiceClick = { onIntent(JournalIntent.ChoiceTypeClicked(it)) },
            onResetClick = { onIntent(JournalIntent.ResetTypeClicked) }
        )
        AdsCard()
        HistoryConclusions(
            list = state.domainBookmarkList,
            isArchive = state.isArchive,
            onActiveClick = { onIntent(JournalIntent.ActiveBookmarkClicked(it.first, it.second)) },
            onDeleteClick = { onIntent(JournalIntent.DeleteBookmarkClicked(it.first, it.second)) },
        )
    }
}


@Composable
private fun MainCard(
    title: String,
    brand: String?,
    model: String?,
    capacity: Int,
    bookmarkCount: Int,
    bredEggs: Int,
    hatchedEggs: Int,
    percent: Double,
    percentFloat: Float,
    note: String
) {
    BigColorCard(
        colors = listOf(blue_21, blue_4),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconTransaction2(
                    sizeCard = 56.dp,
                    icon = R.drawable.outline_egg_24,
                    iconColor = white,
                    boxColor = white.copy(alpha = 0.2f)
                )
                Column(
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(
                        title,
                        style = text_20,
                        color = white
                    )
                    if (brand!= null || model != null) {
                        val point = if (brand == null || model == null) "" else " • "
                        Text(
                            "${(brand ?: "")}$point${(model ?: "")}",
                            style = text_12,
                            color = white.copy(alpha = 0.8f)
                        )
                    }
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                JournalDoubleCard(
                    iconResOne = R.drawable.outline_egg_24,
                    stringResOne = R.string.add_incubator_screen_capacity,
                    valueOne = capacity.toString(),
                    iconResTwo = DesingR.drawable.baseline_calendar_month_24,
                    stringResTwo = R.string.journal_screen_bookmarks,
                    valueTwo = bookmarkCount.toString()
                )
                if (bookmarkCount > 0)
                    JournalDoubleCard(
                        iconResOne = R.drawable.outline_check_circle_24,
                        stringResOne = R.string.journal_screen_chicks,
                        valueOne = bredEggs.toString(),
                        iconResTwo = R.drawable.outline_cancel_24,
                        stringResTwo = R.string.journal_screen_hatch,
                        valueTwo = hatchedEggs.toString()
                    )
            }
            if (bookmarkCount > 0)
                SliderOverallEfficiency(
                    percent = percent,
                    percentFloat = percentFloat
                )
            if (note.isNotBlank())
                SupportNoteCard(Modifier.fillMaxHeight(), note)
        }
    }
}

@Composable
private fun SliderOverallEfficiency(
    percent: Double,
    percentFloat: Float
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                stringResource(R.string.journal_screen_overall_efficiency),
                style = text_12,
                color = white.copy(alpha = 0.8f)
            )
            Text(
                "${percent.formatNumber()}%",
                style = text_14,
                color = white
            )
        }
        BaseSlider(
            percentFloat = percentFloat,
            color = white
        )
    }
}

@Composable
private fun JournalDoubleCard(
    @DrawableRes iconResOne: Int,
    @StringRes stringResOne: Int,
    valueOne: String,
    @DrawableRes iconResTwo: Int,
    @StringRes stringResTwo: Int,
    valueTwo: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        JournalSupportCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            iconRes = iconResOne,
            stringRes = stringResOne,
            value = valueOne
        )
        JournalSupportCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            iconRes = iconResTwo,
            stringRes = stringResTwo,
            value = valueTwo
        )
    }
}

@Composable
private fun JournalSupportCard(
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int,
    @StringRes stringRes: Int,
    value: String
) {
    TranslucentCard(modifier) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = white,
                    modifier = Modifier.size(16.dp)
                )
                Text(stringResource(stringRes), style = text_12, color = white.copy(0.8f))
            }
            Text(value, style = text_24, color = white)
        }
    }
}

@Composable
private fun SupportNoteCard(
    modifier: Modifier = Modifier,
    value: String,
) {
    TranslucentCard(
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                painter = painterResource(R.drawable.baseline_sticky_note_2_24),
                contentDescription = null,
                tint = white,
                modifier = Modifier.size(16.dp)
            )
            Text(value, style = text_12, color = white)
        }
    }
}

@Composable
fun TranslucentCard(
    modifier: Modifier = Modifier,
    container: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = white.copy(0.1f)
        ),
        border = BorderStroke(1.dp, white.copy(0.2f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        container()
    }
}

@Composable
private fun StatisticsCard(
    typeList: List<TypeUi>,
    breedList: List<BreedUi>,
    onChoiceClick: (TypeEgg) -> Unit,
    onResetClick: () -> Unit
) {
    if (typeList.isNotEmpty())
        CardFieldNew(
            padding = PaddingValues(16.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconTitle(
                        modifier = Modifier.weight(1f),
                        iconRes = R.drawable.outline_analytics_24,
                        sizeIcon = 32.dp,
                        colorIcon = fermaColors.warning,
                        colorBackgroundIcon = fermaColors.container(orang_8),
                        textTitle = stringResource(R.string.journal_screen_statistics),
                        styleTitle = text_14,
                        colorTitle = fermaColors.text,
                        textSup = stringResource(R.string.journal_screen_types_and_breeds),
                        styleSup = text_12,
                        colorSup = fermaColors.secondaryText
                    )
                    if (breedList.isNotEmpty())
                        TextButton(
                            onClick = onResetClick
                        ) {
                            Text(
                                stringResource(R.string.button_reset),
                                style = text_12,
                                color = fermaColors.warning,
                            )
                        }
                }
                StatisticList(
                    title = R.string.journal_screen_types,
                    list = typeList
                ) { type ->
                    SliderStatistics(
                        title = stringResource(type.typeEgg.toResId()),
                        eggCount = type.count,
                        percent = type.percent,
                        percentFloat = type.percentFloat,
                        colors = type.typeEgg.toColor(),
                        cardColor = type.typeEgg.toCardColor(),
                        isBorder = true,
                        isChoice = type.isChoice,
                        onClick = { onChoiceClick(type.typeEgg) }
                    )
                }
            }
            AnimatedVisibility(
                visible = breedList.isNotEmpty()
            ) {
                Column {
                    Spacer(Modifier.padding(vertical = 4.dp))
                    StatisticList(
                        title = R.string.journal_screen_breeds,
                        list = breedList
                    ) { breed ->
                        SliderStatistics(
                            title = breed.breed,
                            eggCount = breed.count,
                            percent = breed.percent,
                            percentFloat = breed.percentFloat,
                            colors = listOf(orang_10, orang_15),
                        )
                    }
                }
            }
        }
}

@Composable
private fun <T> StatisticList(
    @StringRes title: Int,
    list: List<T>,
    sliderStatistic: @Composable (T) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            stringResource(title),
            style = text_12,
            color = fermaColors.secondaryText
        )
        list.forEach { sliderStatistic(it) }
    }
}

@Composable
private fun SliderStatistics(
    title: String,
    eggCount: Int,
    percent: Double,
    percentFloat: Float,
    colors: List<Color>,
    cardColor: Pair<Color, Color> = fermaColors.border to fermaColors.card,
    isBorder: Boolean = false,
    isChoice: Boolean = false,
    onClick: () -> Unit = {}
) {
    val slider: @Composable () -> Unit = {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.outline_egg_24),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = colors.last()
                    )
                    Text(title, style = text_12, color = fermaColors.text)
                    if (isBorder && isChoice)
                        Icon(
                            painter = painterResource(R.drawable.outline_check_circle_24),
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = colors.last()
                        )
                }
                Row {
                    Text(
                        "$eggCount ${stringResource(Suffix.PIECES.toResId())}",
                        style = text_12,
                        color = fermaColors.text
                    )
                    if (isBorder)
                        Icon(
                            painter = painterResource(
                                if (isChoice) DesingR.drawable.icon_keyboard_arrow_down
                                else R.drawable.baseline_chevron_right_24
                            ),
                            contentDescription = null,
                            modifier = Modifier
                                .size(14.dp),
                            tint = colors.last()
                        )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SliderGradient(
                    modifier = Modifier.weight(1f),
                    percentFloat = percentFloat,
                    colors = colors
                )
                Text(
                    "${percent.formatNumber()}%",
                    style = text_12,
                    color = fermaColors.text,
                    textAlign = TextAlign.End
                )
            }
        }
    }
    val (containerColor, borderColor) = if (isChoice) {
        fermaColors.container(cardColor.first) to fermaColors.foreground(cardColor.second)
    } else fermaColors.card to fermaColors.border
    if (isBorder) BorderCard(
        borderColor = borderColor,
        containerColor = containerColor,
        shape = RoundedCornerShape(10.dp),
        padding = PaddingValues(9.dp),
        onClick = onClick
    ) { slider() } else slider()
}

@Composable
private fun HistoryConclusions(
    list: List<BookmarkUi>,
    isArchive: Boolean,
    onActiveClick: (Pair<Long, String>) -> Unit,
    onDeleteClick: (Pair<Long, String>) -> Unit,
) {
    if (list.isNotEmpty())
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    stringResource(R.string.journal_screen_history_conclusions),
                    style = text_16,
                    color = fermaColors.text
                )
                TextMiniCard(
                    value = list.size.toString(),
                    textColor = fermaColors.foreground(blue_8),
                    backgroundColor = fermaColors.container(blue_13)
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                list.forEachIndexed { index, history ->
                    HistoryCard(
                        title = history.title,
                        textSup = history.textSup,
                        isEarlyCompletionStatus = history.isEarlyCompletionStatus,
                        percent = history.percent,
                        percentFloat = history.percentFloat,
                        startDate = history.startDate,
                        endDate = history.endDate,
                        egg = history.egg,
                        rejectedEgg = history.rejectedEgg,
                        isArchive = isArchive,
                        onActiveClick = { onActiveClick(history.id to history.title) },
                        onDeleteClick = { onDeleteClick(history.id to history.title) }
                    )
                    if ((index + 1) % 5 == 0 && index != list.lastIndex)
                        AdsCard()
                }
            }
        }
}

@Composable
private fun HistoryCard(
    title: String,
    textSup: String,
    isEarlyCompletionStatus: Boolean,
    percent: Double,
    percentFloat: Float,
    startDate: String,
    endDate: String,
    egg: Int,
    rejectedEgg: Int,
    isArchive: Boolean,
    onActiveClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    CardFieldNew(
        padding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val (backgroundColor, iconColor, icon) =
                if (isEarlyCompletionStatus)
                    Triple(fermaColors.container(orang_20), fermaColors.foreground(orang_21), R.drawable.outline_info_24)
                else
                    Triple(fermaColors.container(blue_13), fermaColors.foreground(blue_8), R.drawable.outline_check_circle_24)
            IconTitle(
                modifier = Modifier.weight(1f),
                iconRes = icon,
                sizeIcon = 36.dp,
                colorIcon = iconColor,
                colorBackgroundIcon = backgroundColor,
                textTitle = title,
                styleTitle = text_14,
                colorTitle = fermaColors.text,
                textSup = textSup,
                styleSup = text_12,
                colorSup = fermaColors.secondaryText
            )
            Row(
//                modifier = Modifier.weight(0.45f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                CompleteStatus(isEarlyCompletionStatus)
                if (!isArchive)
                    DropdownMenuEdit(
                        onActiveClick = { onActiveClick() },
                        onDeleteClick = { onDeleteClick() }
                    )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconText(
                iconRes = DesingR.drawable.baseline_calendar_month_24,
                value = "$startDate > $endDate",
                iconColor = fermaColors.foreground(orang_9),
                textColor = fermaColors.secondaryText,
                textStyle = text_12
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconText(
                    iconRes = R.drawable.outline_check_circle_24,
                    value = egg.toString(),
                    iconColor = fermaColors.foreground(green_6),
                    textColor = fermaColors.foreground(price_green),
                )
                IconText(
                    iconRes = R.drawable.outline_info_24,
                    value = rejectedEgg.toString(),
                    iconColor = fermaColors.foreground(red_13),
                    textColor = fermaColors.error,
                )
            }
        }
        if (!isEarlyCompletionStatus)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SliderGradient(
                    modifier = Modifier.weight(1f),
                    percentFloat = percentFloat,
                    colors = listOf(green_7, price_green)
                )
                Text(
                    "${percent.formatNumber()}%",
                    style = text_12,
                    color = fermaColors.text,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(0.15f)
                )
            }
    }
}

@Composable
private fun CompleteStatus(
    isEarlyCompletionStatus: Boolean
) {
    val (backgroundColor, borderColor) = if (isEarlyCompletionStatus) {
        fermaColors.container(orang_20) to fermaColors.container(orang_19)
    } else fermaColors.container(blue_13) to fermaColors.container(blue_9)
    val (textColor, statusText) = if (isEarlyCompletionStatus) fermaColors.foreground(orang_21) to R.string.journal_screen_early_completed
    else fermaColors.foreground(blue_8) to R.string.journal_screen_completed
    CardClips(
        colorBackground = backgroundColor,
        colorBorder = borderColor,
        colorText = textColor,
        value = stringResource(statusText)
    )
}

@Composable
private fun IconText(
    @DrawableRes iconRes: Int,
    value: String,
    iconColor: Color,
    textColor: Color,
    textStyle: TextStyle = text_14
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(14.dp)
        )
        Text(value, style = textStyle, color = textColor)
    }
}

@Composable
private fun ActivateBookmarkAlertDialog(
    title: String,
    onClick: () -> Unit,
    onDismissRequest: () -> Unit
) {
    AlertDialogStandard(
        titleRes = R.string.journal_screen_active_bookmark,
        iconRes = R.drawable.outline_info_24,
        titleBackgroundColor = fermaColors.container(orang_4),
        onDismissRequest = onDismissRequest,
        textButtonRes = R.string.button_confirm,
        onClick = onClick,
        colors = listOf(orang_9, orang_15)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.journal_screen_activate_this_bookmark_now_s).format(title),
                color = fermaColors.foreground(dark),
                style = text_16
            )
            WarningCard(
                colorBackground = red_11,
                colorBorder = red_12,
                colorIcon = error_base,
                colorTitle = orang_17,
                colorText = red_14,
                icon = R.drawable.outline_info_24,
                title = R.string.journal_screen_activate_bookmark_end,
                text = R.string.journal_screen_activate_bookmark_end_sup,
            )
            FermaCard(
                title = stringResource(R.string.journal_screen_new_date),
                description = stringResource(R.string.journal_screen_new_date_sup),
                variant = FermaCardVariant.Warning
            )
        }
    }
}


@Composable
private fun DeleteBookmarkAlertDialog(
    title: String,
    onClick: () -> Unit,
    onDismissRequest: () -> Unit
) {
    AlertDialogStandard(
        titleRes = R.string.journal_screen_delete_bookmark,
        iconRes = DesingR.drawable.baseline_delete_24,
        titleBackgroundColor = fermaColors.container(red_11),
        onDismissRequest = onDismissRequest,
        textButtonRes = DesingR.string.button_delete,
        onClick = onClick,
        colors = listOf(red_13, red_4)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.journal_screen_delete_this_bookmark_now_s).format(title),
                color = fermaColors.foreground(dark),
                style = text_16
            )
            WarningCard(
                colorBackground = red_11,
                colorBorder = red_12,
                colorIcon = error_base,
                colorTitle = orang_17,
                colorText = red_14,
                icon = R.drawable.outline_info_24,
                title = R.string.journal_screen_delete_title,
                text = R.string.journal_screen_delete_title_sup,
            )
        }
    }
}
