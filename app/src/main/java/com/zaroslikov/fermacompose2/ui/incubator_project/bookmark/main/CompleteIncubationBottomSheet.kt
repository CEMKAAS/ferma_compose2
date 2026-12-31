package com.zaroslikov.fermacompose2.ui.incubator_project.bookmark.main

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainProjectTable
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.green_11
import com.zaroslikov.desing.theme.green_13
import com.zaroslikov.desing.theme.green_5
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.green_9
import com.zaroslikov.desing.theme.green_g_5
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_15
import com.zaroslikov.desing.theme.orang_17
import com.zaroslikov.desing.theme.orang_4
import com.zaroslikov.desing.theme.orang_5
import com.zaroslikov.desing.theme.orang_6
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.price_green_2
import com.zaroslikov.desing.theme.red_11
import com.zaroslikov.desing.theme.red_13
import com.zaroslikov.desing.theme.red_14
import com.zaroslikov.desing.theme.red_15
import com.zaroslikov.desing.components.BaseBottomSheet
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.IconTransaction2
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedNumberNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.PriceFields
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextNoteNew
import com.zaroslikov.desing.theme.textBold_28
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.text_18
import com.zaroslikov.desing.theme.text_24
import com.zaroslikov.desing.components.SliderGradient
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.ui.incubator_project.bookmark.entry.IconToggle
import kotlin.collections.forEach

@Composable
fun CompleteIncubationBottomSheet(
    chicksBred: String,
    chicksPrice: String,
    pricePerChick: Boolean,
    chicksTotal: String,
    allEgg: Int,
    rejectedEgg: Int,
    nameBookmark: String,
    isChoiceProjectMode: Boolean?,
    currentEgg: Int,
    enabled: Boolean,
    enabledTwo: Boolean,
    newNameProject: String,
    indexProject: Long,
    precent: Double,
    percentFloat: Float,
    isErrorCompleted: Boolean,
    currencySuffix: Suffix,
    projectList: List<DomainProjectTable>,
    onIntent: (BookmarkIntent) -> Unit
) {
    BaseBottomSheet(
        skipPartiallyExpanded = true,
        title = stringResource(R.string.bookmark_screen_сomplete_incubation),
        onDismissRequest = { onIntent(BookmarkIntent.OpenCompleteIncubationBottomSheetClick(false)) },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BorderCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = fermaColors.container(orang_5),
                containerColor = fermaColors.container(orang_4),
                padding = PaddingValues(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconTransaction2(
                        sizeCard = 48.dp,
                        icon = R.drawable.outline_egg_24,
                        iconColor = fermaColors.foreground(orang_6),
                        boxColor = fermaColors.container(orang_5)
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(nameBookmark, style = text_14, color = fermaColors.foreground(marengo))
                        Text(
                            stringResource(R.string.bookmark_screen_s_eggs_laid).format(currentEgg),
                            style = text_18,
                            color = fermaColors.text
                        )
                    }
                }
            }
            AnimatedVisibility(
                modifier = Modifier.fillMaxWidth(),
                visible = chicksBred.isNotBlank()
            ) {
                BorderCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = fermaColors.container(green_11),
                    containerColor = fermaColors.container(price_green_2),
                    padding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f, fill = false),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.outline_check_circle_24),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = fermaColors.foreground(green_9)
                            )
                            Text(
                                stringResource(R.string.bookmark_screen_egg_success),
                                style = text_14,
                                color = fermaColors.foreground(green_13)
                            )
                        }
                        Text("${precent.formatNumber()}%", style = textBold_28, color = fermaColors.foreground(green_9))
                    }
                    SliderGradient(
                        percentFloat = percentFloat,
                        colors = listOf(green_6, green_5)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        IconText(
                            stringRes = R.string.bookmark_screen_toggle_all_egg,
                            iconRes = R.drawable.outline_egg_24,
                            iconColor = fermaColors.warning,
                            value = allEgg.toString()
                        )
                        IconText(
                            stringRes = R.string.bookmark_screen_chicks_been_bred,
                            iconRes = R.drawable.outline_raven_24,
                            iconColor = fermaColors.foreground(green_g_5),
                            value = chicksBred
                        )
                        IconText(
                            stringRes = R.string.bookmark_screen_rejected_egg,
                            iconRes = R.drawable.outline_cancel_24,
                            iconColor = fermaColors.secondaryText,
                            value = rejectedEgg.toString()
                        )
                    }
                }
            }
            OutlinedNumberNew(
                value = chicksBred,
                onValueChange = { onIntent(BookmarkIntent.ChicksBredChanged(it)) },
                intRes = R.string.bookmark_screen_chicks_been_bred,
                intResSup = R.string.bookmark_screen_support_count_chicks,
                intResError = R.string.entry_bookmark_error_reject_count,
                isError = isErrorCompleted,
                drawableRes = R.drawable.outline_check_circle_24
            )
            PriceFields(
                price = chicksPrice,
                priceAll = chicksTotal,
                isAutoPrice = pricePerChick,
                count = chicksBred,
                countSuffix = Suffix.PIECES,
                priceSuffix = currencySuffix,
                unitLabelRes = R.string.bookmark_screen_price_chick,
                onPriceChange = { value, perUnit -> onIntent(BookmarkIntent.ChicksPriceChanged(value, perUnit)) }
            )
            AnimatedVisibility(
                modifier = Modifier.fillMaxWidth(),
                visible = enabled
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            stringResource(R.string.bookmark_screen_where_add_chicks),
                            style = text_16,
                            color = fermaColors.text
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Cards(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                enabled = isChoiceProjectMode == true,
                                iconRes = DesingR.drawable.icon_add,
                                stringRes = R.string.bookmark_screen_new_project
                            ) {
                                onIntent(BookmarkIntent.ChoiceProjectModeClick(true))
                            }
                            if (projectList.isNotEmpty())
                                Cards(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    enabled = isChoiceProjectMode == false,
                                    iconRes = R.drawable.outline_work_24,
                                    stringRes = R.string.bookmark_screen_existing_project
                                ) {
                                    onIntent(BookmarkIntent.ChoiceProjectModeClick(false))
                                }
                        }
                    }
                    when (isChoiceProjectMode) {
                        true -> OutlinedTextNew(
                            value = newNameProject,
                            onValueChange = { onIntent(BookmarkIntent.NameProjectChanged(it)) },
                            labelIntRes = R.string.warehouse_edit_screen_name_new_project,
                            supportingText = R.string.warehouse_edit_screen_name_project_support
                        )

                        false -> {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    stringResource(R.string.bookmark_screen_choice_project),
                                    style = text_14,
                                    color = fermaColors.foreground(dark)
                                )
                                projectList.forEach { projectTable ->
                                    ProjectCard(
                                        indexProject == projectTable.id,
                                        nameProject = projectTable.title,
                                        dateBegin = projectTable.date
                                    ) {
                                        onIntent(BookmarkIntent.IndexChoiceProjectClick(projectTable.id))
                                    }
                                }
                            }
                        }

                        null -> {}
                    }
                }
            }
            BottomPanel(
                enabled = enabled && enabledTwo,
                onCloseClick = {
                    onIntent(
                        BookmarkIntent.OpenCompleteIncubationBottomSheetClick(
                            false
                        )
                    )
                },
                onSaveClick = { onIntent(BookmarkIntent.CompleteIncubatorClick) }
            )
        }
    }
}

@Composable
private fun IconText(
    @StringRes stringRes: Int,
    @DrawableRes iconRes: Int,
    iconColor: Color,
    value: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconToggle(
            stringRes = stringRes,
            iconRes = iconRes,
            iconColor = iconColor
        )
        Text(value, style = text_12, color = iconColor)
    }
}


@Composable
fun EarlyCompleteIncubationBottomSheet(
    currentDay: Int,
    daysToEnd: Int,
    reasonNote: String,
    onIntent: (BookmarkIntent) -> Unit
) {
    BaseBottomSheet(
        skipPartiallyExpanded = true,
        title = stringResource(R.string.bookmark_screen_early_completion_incubation),
        onDismissRequest = { onIntent(BookmarkIntent.OpenCompleteIncubationBottomSheetClick(false)) },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BorderCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = fermaColors.container(red_15),
                containerColor = fermaColors.container(red_11),
                padding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        IconTransaction2(
                            sizeCard = 48.dp,
                            icon = R.drawable.icon_warning,
                            iconColor = fermaColors.foreground(red_14),
                            boxColor = fermaColors.container(red_15)
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                stringResource(R.string.animal_count_screen_warning_title),
                                style = text_18,
                                color = fermaColors.foreground(orang_17)
                            )
                            Text(
                                stringResource(R.string.bookmark_screen_incubation_end_early),
                                style = text_14,
                                color = fermaColors.foreground(red_14)
                            )
                        }
                    }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = fermaColors.card
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Rowww(
                                stringRes = R.string.bookmark_screen_current_day,
                                value = currentDay.toString()
                            )
                            Rowww(
                                stringRes = R.string.bookmark_screen_days_to_end,
                                value = daysToEnd.toString(),
                                style = text_18,
                                color = fermaColors.text
                            )
                        }
                    }
                }
            }
            OutlinedTextNoteNew(
                value = reasonNote,
                onValueChange = { onIntent(BookmarkIntent.ReasonNoteChanged(it)) },
                labelIntRes = R.string.bookmark_screen_reason_incubation_end_early,
                supportingText = R.string.bookmark_screen_reason_sup_incubation_end_early,
            )
            BottomPanel(
                enabled = true,
                colors = listOf(orang_15, red_13),
                iconRes = R.drawable.outline_cancel_24,
                onCloseClick = {
                    onIntent(BookmarkIntent.OpenCompleteIncubationBottomSheetClick(false))
                },
                onSaveClick = { onIntent(BookmarkIntent.EarlyCompleteIncubatorClick) }
            )
        }
    }
}

@Composable
private fun Rowww(
    value: String,
    @StringRes stringRes: Int,
    style: TextStyle = text_24.copy(fontWeight = FontWeight.Bold),
    color: Color = fermaColors.foreground(red_14)
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            stringResource(stringRes),
            style = text_14,
            color = fermaColors.foreground(marengo)
        )
        Text(
            value,
            style = style,
            color = color
        )
    }
}

@Composable
private fun ProjectCard(
    enabled: Boolean,
    nameProject: String,
    dateBegin: String,
    onClick: () -> Unit
) {
    val (borderColor, containerColor) = if (enabled) fermaColors.foreground(green_6) to fermaColors.container(price_green_2) else fermaColors.border to fermaColors.card
    val (iconBackgroundColor, iconColor) = if (enabled) fermaColors.container(green_11) to fermaColors.foreground(green_9) else fermaColors.control to fermaColors.foreground(marengo)

    BorderCard(
        padding = PaddingValues(17.dp),
        onClick = onClick,
        borderColor = borderColor,
        containerColor = containerColor
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconTransaction2(
                    sizeCard = 32.dp,
                    icon = R.drawable.outline_work_24,
                    iconColor = iconColor,
                    boxColor = iconBackgroundColor
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(nameProject, style = text_16, color = fermaColors.text)
                    Text(dateBegin, style = text_12, color = fermaColors.secondaryText)
                }
            }
            if (enabled)
                Icon(
                    painter = painterResource(R.drawable.outline_check_circle_24),
                    contentDescription = null,
                    tint = fermaColors.foreground(price_green),
                    modifier = Modifier.size(20.dp)
                )
        }
    }
}

@Composable
private fun Cards(
    modifier: Modifier = Modifier,
    enabled: Boolean?,
    @DrawableRes iconRes: Int,
    @StringRes stringRes: Int,
    onClick: () -> Unit
) {
    val (borderColor, iconColor, containerColor) = if (enabled == true) Triple(
        fermaColors.foreground(green_6), fermaColors.foreground(price_green), fermaColors.container(price_green_2)
    ) else Triple(
        fermaColors.border, fermaColors.inactive, fermaColors.card
    )

    BorderCard(
        modifier = modifier,
        padding = PaddingValues(17.dp),
        onClick = onClick,
        borderColor = borderColor,
        containerColor = containerColor
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = iconColor
            )
            Text(
                stringResource(stringRes),
                style = text_14,
                color = fermaColors.foreground(marengo),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxHeight()
            )
        }
    }
}
