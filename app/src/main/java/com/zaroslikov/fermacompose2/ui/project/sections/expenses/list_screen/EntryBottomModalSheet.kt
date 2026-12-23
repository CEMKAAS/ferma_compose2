package com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.base.intent.TemplateIntent
import com.zaroslikov.desing.theme.black
import com.zaroslikov.desing.theme.black_2
import com.zaroslikov.desing.theme.blue_1
import com.zaroslikov.desing.theme.blue_14
import com.zaroslikov.desing.theme.blue_3
import com.zaroslikov.desing.theme.blue_4
import com.zaroslikov.desing.theme.blue_8
import com.zaroslikov.desing.theme.blue_9
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.gray_6
import com.zaroslikov.desing.theme.gray_8
import com.zaroslikov.desing.theme.green_11
import com.zaroslikov.desing.theme.green_13
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.green_9
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.price_green_2
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.ButtonForGroupButtons
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedCountInputNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedNumberNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedPriceInputNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextCategoryNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextDateNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextNoteNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextTitleAddNew
import com.zaroslikov.desing.components.TextMiniCard
import com.zaroslikov.fermacompose2.ui.elements.WarehouseCountCard
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.text_18
import com.zaroslikov.desing.components.GroupButton
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedSwitch
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextTemplate
import com.zaroslikov.fermacompose2.ui.project.finance.category.WarningCard
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.WarningCard2
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.EntryBottomSheet
import com.zaroslikov.desing.theme.violet_1
import com.zaroslikov.desing.theme.white

@Composable
fun ExpensesEntryBottomSheet(
    colors: List<Color>,
    state: ExpensesProductState,
    onIntent: (ExpensesListIntent) -> Unit,
    onTemplateIntent: (TemplateIntent) -> Unit
) {
    val product = state.product
    val errors = state.errors
    val isTemplate = state.template.isTemplate
    val template = state.template.activeField

    val titleEdit =
        if (state.product.hasIndicators) R.string.expenses_screen_title_edit_animal else R.string.expenses_screen_title_edit
    EntryBottomSheet(
        titleEntryRes = if (isTemplate) R.string.template_title_entry else R.string.expenses_screen_title_entry,
        titleEditRes = if (isTemplate) R.string.template_title_edit else titleEdit,
        isEntry = product.isEntry,
        enabledButton = state.errors.hasAnyError,
        colors = colors,
        onDismissRequest = {
            onIntent(
                ExpensesListIntent.OpenEntryBottomSheetByItem(
                    isOpen = false,
                    isSaveStateForBottomSheet = product.isEntry
                )
            )
        },
        onSecondDismissRequest = {
            onIntent(ExpensesListIntent.OpenEntryBottomSheetByItem(false))
        },
        onInsertClick = {
            Log.i("expenses_template", "insert-isTemplate $isTemplate ")
            if (isTemplate) onTemplateIntent(TemplateIntent.InsertTemplate)
            else onIntent(ExpensesListIntent.Insert)
        },
        onUpdateClick = {
            if (isTemplate) onTemplateIntent(TemplateIntent.UpdateTemplate)
            else onIntent(ExpensesListIntent.Update)
        }
    ) {
        if (!product.isEntry && isTemplate)
            WarningCard2()
        if (isTemplate)
            OutlinedTextTemplate(
                value = state.template.name,
                onValueChange = { onIntent(ExpensesListIntent.NameTemplateChanged(it)) },
                isError = errors.isErrorNameTemplate,
            )
        OutlinedTextTitleAddNew(
            value = product.title,
            onValueChange = {
                onIntent(ExpensesListIntent.TitleChanged(it))
            },
            onValueChangeSuffix = {
                onIntent(ExpensesListIntent.TitleAndSuffixClicked(it.first, it.second))
            },
            titleList = state.pickList.titles,
            isErrorTitle = errors.isErrorTitle,
            isErrorSlash = errors.isErrorSlash,
            readOnly = product.hasIndicators,
            enable = !product.hasIndicators,
            isBorderCard = true,
            isNecessarily = !template.isTitle,
            isShowSwitch = isTemplate,
            checked = template.isTitle,
            onCheckedChange = { onIntent(ExpensesListIntent.TitleTemplateChanged(it)) },
        )
        OutlinedCountInputNew(
            count = product.count,
            countSuffixList = product.suffixList,
            onCountChange = { onIntent(ExpensesListIntent.CountChanged(it)) },
            countSuffix = product.countSuffix,
            onSuffixChange = { onIntent(ExpensesListIntent.SuffixClicked(it)) },
            enabled = !product.hasIndicators,
            isAutoCalculate = false,
            onAutoCalculate = {},
            weight = "",
            weightSuffix = Suffix.KILOGRAM,
            weightAll = "",
            weightAllSuffix = Suffix.KILOGRAM,
            isError = errors.isErrorCount,
            isShowSwitchForValue = isTemplate,
            checkedForValue = template.isCount,
            onCheckedForValueChange = { onIntent(ExpensesListIntent.CountTemplateChanged(it)) },

            isShowSwitchForSuffix = isTemplate,
            checkedForSuffix = template.isSuffix,
            onCheckedForSuffixChange = { onIntent(ExpensesListIntent.SuffixTemplateClicked(it)) },
        )
        if (!product.hasIndicators && !isTemplate)
            WarehouseCountCard(
                title = product.title,
                warehouseList = state.pickList.warehouseList
            )
        OutlinedPriceInputNew(
            price = product.price,
            onPriceChange = {
                onIntent(ExpensesListIntent.PriceChanged(it))
            },
            isAutoCalculate = product.isAutoPrice,
            onAutoCalculate = {
                onIntent(ExpensesListIntent.AutoPriceClicked(it))
            },
            isManyCount = true,
            isError = errors.isErrorPrice,
            isNecessarily = !template.isPrice,
            count = if (template.isCount) "" else product.count,
            countSuffix = if (template.isSuffix) Suffix.NO else product.countSuffix,
            priceAll =  if (template.isCount) "-" else product.priceAll,
            priceSuffix = product.priceSuffix,
            supportTextRes = R.string.support_text_price_expenses_all,
            supportTextResAutoCal = R.string.support_text_price_expenses_one,
            tooltipTextResAutoCal = R.string.expenses_entry_screen_auto_calculate,

            isShowSwitch = isTemplate,
            checked = template.isPrice,
            onCheckedChange = { onIntent(ExpensesListIntent.PriceTemplateClicked(it)) },
        )
        OutlinedTextCategoryNew(
            value = product.category,
            onValueChange = {
                onIntent(ExpensesListIntent.CategoryChanged(it))
            },
            titleList = state.pickList.categories,

            isShowSwitch = isTemplate,
            checked = template.isCategory,
            onCheckedChange = { onIntent(ExpensesListIntent.CategoryTemplateChanged(it)) },
        )
        if (!product.hasIndicators && !isTemplate)
            OutlinedTextDateNew(
                value = product.date,
                onValueChange = {
                    onIntent(ExpensesListIntent.DateClicked(it))
                }
            )

        if (isTemplate)
            OutlinedSwitch(
                checked = template.isDate,
                onCheckedChange = { onIntent(ExpensesListIntent.DateTemplateChanged(it)) },
                leadingIconRes = DesingR.drawable.baseline_calendar_month_24,
                labelIntRes = R.string.outlined_text_current_date,
                supportingText = R.string.support_text_current_date,
            )
        if (!product.hasIndicators && state.pickList.animalList2.isNotEmpty() && !isTemplate)
            AdditionalFunction(
                animalList = state.pickList.animalList2,
                isPercent = product.isPercent,
                priceSuffix = product.priceSuffix,
                onAnimalChipClicked = { onIntent(ExpensesListIntent.AnimalChipByIdClicked(it)) },
                onPercentClicked = { onIntent(ExpensesListIntent.PercentClicked(it)) },
                onEquallyClick = { onIntent(ExpensesListIntent.EquallyClicked) },
                onSliderChange = {
                    onIntent(
                        ExpensesListIntent.AnimalSliderClicked(
                            animal = it.first,
                            newValue = it.second
                        )
                    )
                },
                onValueChange = {
                    onIntent(
                        ExpensesListIntent.AnimalValueChanged(
                            animal = it.first, newValue = it.second
                        )
                    )
                }
            )
        OutlinedTextNoteNew(
            value = product.note,
            onValueChange = {
                onIntent(ExpensesListIntent.NoteChanged(it))
            },
            isShowSwitch = isTemplate,
            checked = template.isNote,
            onCheckedChange = { onIntent(ExpensesListIntent.NoteTemplateChanged(it)) },
        )
        if (isTemplate)
            OutlinedSwitch(
                checked = template.isMultiProjectTemplate,
                onCheckedChange = { onIntent(ExpensesListIntent.MultiProjectTemplateChanged(it)) }
            )
    }
}

@Composable
private fun AdditionalFunction(
    animalList: List<AnimalExpensesUi>,
    isPercent: Boolean,
    priceSuffix: Suffix,
    onAnimalChipClicked: (Long) -> Unit,
    onPercentClicked: (Boolean) -> Unit,
    onEquallyClick: () -> Unit,
    onSliderChange: (Pair<Long, Double>) -> Unit,
    onValueChange: (Pair<Long, String>) -> Unit
) {
    WarningCard(
        colorBackground = blue_3,
        colorBorder = blue_9,
        colorIcon = blue_1,
        colorTitle = black_2,
        colorText = marengo,
        icon = R.drawable.baseline_pets_24,
        title = R.string.expenses_screen_cost_allocation_title,
        text = R.string.expenses_screen_cost_allocation_text
    )
    ChoiceAnimalCard(
        animalList = animalList,
        onAnimalChipClick = onAnimalChipClicked
    )
    if (animalList.any { it.ps }) {
        ChoiceMode(
            isTemplatesPlan = isPercent,
            onValueChange = onPercentClicked,
            onEquallyClick = onEquallyClick
        )
        AnimalFinanceList(
            isPercent = isPercent,
            priceSuffix = priceSuffix,
            animalList = animalList.filter { it.ps },
            onValueChange = onValueChange,
            onSliderChange = onSliderChange
        )
    }
}


@Composable
private fun ChoiceAnimalCard(
    animalList: List<AnimalExpensesUi>,
    onAnimalChipClick: (Long) -> Unit,
) {
    BorderCard {
        Text(
            stringResource(R.string.expenses_screen_choice_animals),
            style = text_16,
            color = dark
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            animalList.forEach { animal ->
                val leadingIcon: @Composable (() -> Unit)? = if (animal.ps) {
                    {
                        Icon(
                            painterResource(DesingR.drawable.icon_check),
                            contentDescription = null,
                            modifier = Modifier.size(FilterChipDefaults.IconSize)
                        )
                    }
                } else null

                val borderColor = if (animal.ps) blue_4 else gray_8

                FilterChip(
                    selected = animal.ps,
                    onClick = {
                        onAnimalChipClick(animal.id)
                    },
                    shape = RoundedCornerShape(99.dp),
                    label = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(animal.name, style = text_14, color = marengo)
                            TextMiniCard(
                                value = animal.type,
                                textColor = white,
                                backgroundColor = blue_1
                            )
                        }
                    },
                    leadingIcon = leadingIcon,
                    colors = FilterChipDefaults.filterChipColors().copy(
                        containerColor = ghostly_white,
                        labelColor = dark,
                        selectedContainerColor = blue_3,
                        selectedLabelColor = blue_8,
                        selectedLeadingIconColor = blue_8,
                    ),
                    border = BorderStroke(
                        1.dp, color = borderColor
                    )
                )
            }
        }
    }
}

@Composable
private fun ChoiceMode(
    isTemplatesPlan: Boolean,
    onValueChange: (Boolean) -> Unit,
    onEquallyClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.weight(1f)
        ) {
            GroupButton {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val (textColor, backgroundColor) =
                        if (isTemplatesPlan) white to blue_4
                        else marengo to gray_6

                    val (textColorTwo, backgroundColorTwo) =
                        if (!isTemplatesPlan) white to green_6
                        else marengo to gray_6

                    ButtonForGroupButtons(
                        modifier = Modifier.weight(1f),
                        text = R.string.expenses_screen_percents,
                        backgroundColor = backgroundColor,
                        textColor = textColor
                    ) { onValueChange(!isTemplatesPlan) }

                    ButtonForGroupButtons(
                        modifier = Modifier.weight(1f),
                        text = R.string.expenses_screen_by_hand,
                        backgroundColor = backgroundColorTwo,
                        textColor = textColorTwo
                    ) { onValueChange(!isTemplatesPlan) }
                }
            }
        }
        BorderCard(
            modifier = Modifier.fillMaxHeight(),
            padding = PaddingValues(horizontal = 12.dp),
            onClick = { onEquallyClick() }
        ) {
            Column(
                modifier = Modifier.fillMaxHeight(),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    stringResource(R.string.expenses_screen_equally),
                    style = text_14,
                    color = black
                )
            }
        }
    }
}

@Composable
private fun AnimalFinanceList(
    isPercent: Boolean,
    priceSuffix: Suffix,
    animalList: List<AnimalExpensesUi>,
    onSliderChange: (Pair<Long, Double>) -> Unit,
    onValueChange: (Pair<Long, String>) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        animalList.forEach { animal ->
            AnimalFinanceCard(
                isPercent = isPercent,
                name = animal.name,
                type = animal.type,
                price = animal.price,
                priceSuffix = priceSuffix,
                percent = animal.presentException,
                isError = animal.error.isErrorPrice,
                onValueChange = { onValueChange(animal.id to it) },
                onSliderChange = { onSliderChange(animal.id to it) }
            )
        }
    }
}

@Composable
private fun AnimalFinanceCard(
    isPercent: Boolean,
    name: String,
    type: String,
    price: Double,
    priceSuffix: Suffix,
    percent: Double,
    isError: Boolean,
    onValueChange: (String) -> Unit,
    onSliderChange: (Double) -> Unit
) {
    BorderCard(
        padding = PaddingValues(18.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(name, style = text_16, color = black_2)
                TextMiniCard(
                    value = type,
                    textColor = white,
                    backgroundColor = violet_1
                )
            }
            if (isPercent)
                SliderFunction(
                    price = price,
                    priceSuffix = priceSuffix,
                    percent = percent,
                    onSliderChanged = onSliderChange
                )
            else
                ValueFunction(
                    price = price.formatNumber(),
                    suffix = Suffix.RUBLE,
                    percent = percent,
                    isError = isError,
                    onValueChange = onValueChange
                )
        }
    }
}


@Composable
private fun ValueFunction(
    price: String,
    suffix: Suffix,
    percent: Double,
    isError: Boolean,
    onValueChange: (String) -> Unit,
) {
    OutlinedNumberNew(
        value = price,
        onValueChange = onValueChange,
        suffix = suffix,
        intRes = R.string.expenses_screen_sum,
        isError = isError,
        isBorderCard = false
    )
    SupportFinanceCard(
        titleRes = R.string.expenses_screen_percent,
        textColor = blue_8,
        value = "${percent.formatNumber()}%",
        valueColor = blue_14,
        containerColor = blue_3,
        borderColor = blue_9
    )
}

@Composable
private fun SliderFunction(
    price: Double,
    priceSuffix: Suffix,
    percent: Double,
    onSliderChanged: (Double) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            stringResource(R.string.expenses_screen_percent),
            style = text_14,
            color = marengo
        )
        Text("${percent.formatNumber()}%", color = blue_1, style = text_18)
    }
    Slider(
        value = percent.toFloat(),
        onValueChange = { newValue ->
            onSliderChanged(newValue.toDouble())
        },
        colors = SliderDefaults.colors(
            thumbColor = blue_4,
            activeTrackColor = blue_4,
            activeTickColor = blue_4,
            inactiveTrackColor = blue_9,
            inactiveTickColor = blue_9
        ),
        valueRange = 0f..100f,
        steps = 99,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    )
    SupportFinanceCard(
        titleRes = R.string.expenses_screen_sum,
        textColor = green_9,
        value = "${price.formatNumber()} ${stringResource(priceSuffix.toResId())}",
        valueColor = green_13,
        containerColor = price_green_2,
        borderColor = green_11
    )
}

@Composable
private fun SupportFinanceCard(
    @StringRes titleRes: Int,
    textColor: Color,
    value: String,
    valueColor: Color,
    containerColor: Color,
    borderColor: Color
) {
    BorderCard(
        containerColor = containerColor,
        borderColor = borderColor,
        padding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                stringResource(titleRes),
                style = text_14,
                color = textColor
            )
            Text(
                value,
                style = text_16,
                color = valueColor
            )
        }
    }
}
