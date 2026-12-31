@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.elements.TextField

import com.zaroslikov.desing.components.feature.FermaSwitch
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.BaseOutlinedTextNew
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.FermaDatePickerDialog
import com.zaroslikov.desing.components.KeyboardActionFocus
import com.zaroslikov.desing.components.SwitchWitchText
import com.zaroslikov.desing.components.feature.FermaFieldIcon
import com.zaroslikov.desing.components.feature.FermaFieldPair
import com.zaroslikov.desing.components.feature.FermaPeriodField
import com.zaroslikov.desing.components.feature.formatFieldDate
import com.zaroslikov.desing.components.keyboardOptionsNext
import com.zaroslikov.desing.components.keyboardOptionsNextNumber
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.domain.models.dto.add.TitleAndSuffixDomain
import com.zaroslikov.domain.models.dto.animal.AnimalForAddDomain
import com.zaroslikov.domain.models.dto.shared.DomainTitleSuffixCategory
import com.zaroslikov.domain.models.enums.AnimalTypeSuggestion
import com.zaroslikov.domain.models.enums.FilterDate
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.enums.TypeEgg
import com.zaroslikov.domain.models.list.suffixAllList
import com.zaroslikov.domain.models.list.suffixWeightList
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.toAnimalIcon
import com.zaroslikov.fermacompose2.supportFun.toColorList
import com.zaroslikov.fermacompose2.supportFun.toDrawRes
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.ui.elements.AutoWeightCheckbox
import com.zaroslikov.fermacompose2.ui.elements.icon.drawableRes
import com.zaroslikov.fermacompose2.ui.elements.сompositions.TimePicker
import kotlinx.coroutines.launch

@Composable
fun OutlinedTextNoteNew(
    value: String,
    onValueChange: (String) -> Unit,
    isBorderCard: Boolean = false,
    @DrawableRes leadingIconRes: Int? = R.drawable.baseline_sticky_note_2_24,
    @StringRes labelIntRes: Int? = R.string.outlined_text_note,
    @StringRes supportingText: Int = DesingR.string.field_add_details,
    minLines: Int = 3,
    //Pattern
    isShowSwitch: Boolean = false,
    checked: Boolean = false,
    onCheckedChange: (Boolean) -> Unit = {},
    focusRequester: FocusRequester? = null,
    @StringRes switchTextRes: Int = R.string.support_text_enter_when_applying,
    fontSize: TextUnit = TextUnit.Unspecified,
) {
    val textField: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BaseOutlinedTextNew(
                value = if (checked) stringResource(R.string.is_empty_2) else value,
                onValueChange = { onValueChange(it) },
                leadingIconRes = leadingIconRes,
                labelIntRes = labelIntRes,
                intResSup = if (checked) R.string.is_empty_2 else supportingText,
                singleLine = false,
                keyboardOptions = keyboardOptionsNext(),
                keyboardActions = KeyboardActionFocus.CLEAN,
                minLines = minLines,
                enabled = !checked,
                focusRequester = focusRequester, fontSize = fontSize
            )
        }
        if (isShowSwitch)
            SwitchWitchText(
                checked = checked,
                onCheckedChange = onCheckedChange,
                intRes = switchTextRes
            )
    }
    if (isBorderCard) BorderCard {
        textField()
    } else textField()
}

@Composable
fun OutlinedTextNew(
    value: String,
    onValueChange: (String) -> Unit,
    isError: Boolean = false,
    isBorderCard: Boolean = false,
    isNecessarily: Boolean = false,
    @StringRes labelIntRes: Int? = R.string.outlined_text_note,
    @StringRes supportingText: Int = R.string.support_text_note,
) {
    val textField: @Composable () -> Unit = {
        BaseOutlinedTextNew(
            value = value,
            onValueChange = { onValueChange(it) },
            labelIntRes = labelIntRes,
            intResSup = supportingText,
            isError = isError,
            singleLine = false,
            isNecessarily = isNecessarily,
            keyboardOptions = keyboardOptionsNext(),
        )
    }
    if (isBorderCard) BorderCard {
        textField()
    } else textField()
}

@Composable
fun OutlinedTextTemplate(
    value: String,
    onValueChange: (String) -> Unit,
    isError: Boolean = false,
    isBorderCard: Boolean = false,
    @StringRes labelIntRes: Int = R.string.label_template,
    @StringRes supportingText: Int = R.string.support_text_template_title
) {
    val textField: @Composable () -> Unit = {
        BaseOutlinedTextNew(
            value = value,
            onValueChange = { onValueChange(it) },
            labelIntRes = labelIntRes,
            intResSup = supportingText,
            isError = isError,
            singleLine = false,
            isNecessarily = true,
            keyboardOptions = keyboardOptionsNext(),
        )
    }
    if (isBorderCard) BorderCard {
        textField()
    } else textField()
}

@Composable
fun OutlinedNumberNew(
    modifier: Modifier = Modifier,
    value: String,
    onValueChange: (String) -> Unit,
    suffix: Suffix? = null,
    isError: Boolean = false,
    @DrawableRes drawableRes: Int? = null,
    @DrawableRes drawableRes2: Int? = null,
    drawableColor2: Color = fermaColors.pick(Color(0xFF9A9A9A), fermaColors.inactive),
    @StringRes intRes: Int? = R.string.outlined_text_field_quantity,
    @StringRes intResSup: Int = R.string.support_text_product,
    @StringRes intResError: Int = DesingR.string.error_missing_quantity,
    keyboardOptions: KeyboardOptions = keyboardOptionsNextNumber(),
    maxLength: Int? = null,
    isBorderCard: Boolean = false,
    isNecessarily: Boolean = false
) {
    val textField: @Composable () -> Unit = {
        BaseOutlinedTextNew(
            modifier = modifier,
            value = value,
            onValueChange = onValueChange,
            suffixRes = suffix?.toResId(),
            isError = isError,
            leadingIconRes = drawableRes,
            labelIntRes = intRes,
            intResSup = intResSup,
            intResError = intResError,
            keyboardOptions = keyboardOptions,
            leadingIconRes2 = drawableRes2,
            leadingIconColor2 = drawableColor2,
            maxLength = maxLength,
            isNecessarily = isNecessarily
        )
    }
    if (isBorderCard) BorderCard {
        textField()
    } else textField()
}

@Composable
fun OutlinedTextDropdownMenuNew(
    value: String,
    onValueChange: (String) -> Unit,
    titleList: List<String>,
    enable: Boolean = true,
    readOnly: Boolean = false,
    isBorderCard: Boolean = false,
    @DrawableRes leadingIconRes: Int? = null,
    @StringRes labelIntRes: Int,
    @StringRes intResSup: Int
) {
    val textField: @Composable () -> Unit = {
        ExposedDropdownMenuCategoryBuyer(
            title = value,
            setTitle = { onValueChange(it) },
            titleList = titleList,
            enableDropMenu = enable
        ) {
            BaseOutlinedTextNew(
                modifier = it.first,
                value = value,
                onValueChange = { onValueChange(it) },
                onClear = { onValueChange("") },
                leadingIconRes = leadingIconRes,
                isError = false,
                singleLine = false,
                labelIntRes = labelIntRes,
                intResSup = intResSup,
                keyboardOptions = keyboardOptionsNext(),
                enabled = enable,
                readOnly = readOnly, showDropdown = titleList.isNotEmpty()
            )
        }
    }
    if (isBorderCard) BorderCard {
        textField()
    } else textField()
}

@Composable
fun OutlinedTextDropdownMenuTypeEgg(
    value: TypeEgg,
    onValueChange: (TypeEgg) -> Unit,
    titleList: List<TypeEgg>,
    enable: Boolean = true,
    readOnly: Boolean = true,
    isBorderCard: Boolean = false,
    @DrawableRes leadingIconRes: Int? = null,
    @StringRes labelIntRes: Int,
    @StringRes intResSup: Int
) {
    val textField: @Composable () -> Unit = {
        ExposedDropdownMenuEnum(
            valueList = titleList,
            enabled = enable,
            dropdownMenuItem = { index, item, closeMenu ->
                val trailingIcon: @Composable (() -> Unit)? = if (item == value) {
                    { Icon(Icons.Default.Done, contentDescription = null) }
                } else null
                DropdownMenuItem(
                    text = { Text(text = stringResource(item.toResId())) },
                    trailingIcon = trailingIcon,
                    onClick = {
                        onValueChange(item)
                        closeMenu()
                    }
                )
            }
        ) {
            BaseOutlinedTextNew(
                modifier = it.first,
                value = stringResource(value.toResId()),
                onValueChange = { },
                leadingIconRes = leadingIconRes,
                isError = false,
                labelIntRes = labelIntRes,
                intResSup = intResSup,
                keyboardOptions = keyboardOptionsNext(),
                enabled = enable,
                readOnly = readOnly,
                showDropdown = titleList.isNotEmpty(),
            )
        }
    }
    if (isBorderCard) BorderCard {
        textField()
    } else textField()
}

@Composable
fun OutlinedTextAnimalNew(
    value: String,
    onValueChange: (Pair<Long, String>) -> Unit,
    onClickClear: (String) -> Unit,
    selectedAnimalIndex: Long,
    animalList: List<AnimalForAddDomain>,
    //Pattern
    isShowSwitch: Boolean = false,
    checked: Boolean = false,
    enabledChecked: Boolean = true,
    onCheckedChange: (Boolean) -> Unit = {},
    focusRequester: FocusRequester? = null,
    @StringRes switchTextRes: Int = R.string.support_text_enter_when_applying,
    fontSize: TextUnit = TextUnit.Unspecified,
) {
    val focusManager = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExposedDropdownMenuAnimals(
                selectedItemIndex = selectedAnimalIndex,
                setTitle = {
                    onValueChange(it)
                    focusManager.clearFocus()
                },
                animalList = animalList,
                enableDropMenu = !checked,
            ) {
                BaseOutlinedTextNew(
                    modifier = it.first,
                    value = if (checked) stringResource(R.string.is_empty_2) else value,
                    onValueChange = {},
                    onClear = {
                        onClickClear("")
                        focusManager.clearFocus()
                    },
                    leadingIconRes = R.drawable.baseline_pets_24,
                    readOnly = true, showDropdown = animalList.isNotEmpty(),
                    labelIntRes = R.string.outlined_text_animals,
                    focusRequester = focusRequester, enabled = !checked,
                    intResSup = if (checked) R.string.is_empty_2 else R.string.support_text_animal,
                    fontSize = fontSize
                )
            }
            if (isShowSwitch)
                SwitchWitchText(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    intRes = switchTextRes,
                    enabled = enabledChecked
                )
        }
    }
}

@Composable
fun OutlinedTextTitleAddNew(
    value: String,
    onValueChange: (String) -> Unit,
    onValueChangeSuffix: (Pair<String, Suffix>) -> Unit,
    @StringRes intRes: Int = R.string.outlined_text_product,
    @StringRes intResSup: Int = R.string.support_text_product,
    @StringRes intResError: Int = R.string.error_no_product,
    drawableRes: Int? = null,
    isNecessarily: Boolean = true,
    readOnly: Boolean = false,
    enable: Boolean = true,
    titleList: List<TitleAndSuffixDomain>,
    isErrorTitle: Boolean,
    isErrorSlash: Boolean,
    isBorderCard: Boolean = false,
    //Template
    isShowSwitch: Boolean = false,
    checked: Boolean = false,
    onCheckedChange: (Boolean) -> Unit = {},
    focusRequester: FocusRequester? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    @StringRes switchTextRes: Int = R.string.support_text_enter_when_applying,
) {
    val focusManager = LocalFocusManager.current
    val textField: @Composable () -> Unit = {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExposedDropdownMenuProduct(
                title = value,
                setTitle = {
                    onValueChangeSuffix(it)
                    focusManager.moveFocus(FocusDirection.Down)
                },
                titleList = titleList,
                enableDropMenu = !checked && enable,
            ) {
                BaseOutlinedTextNew(
                    modifier = it.first,
                    isNecessarily = isNecessarily,
                    value = if (checked) stringResource(R.string.is_empty_2) else value,
                    onValueChange = { onValueChange(it) },
                    onClear = { onValueChange("") },
                    leadingIconRes = drawableRes,
                    isError = isErrorTitle,
                    isErrorSlash = isErrorSlash,
                    labelIntRes = intRes,
                    intResError = intResError,
                    intResSup = if (checked) R.string.is_empty_2 else intResSup,
                    singleLine = false,
                    fontSize = fontSize,
                    readOnly = readOnly, enabled = !checked && enable, showDropdown = titleList.isNotEmpty(),
                    keyboardOptions = keyboardOptionsNext(),
                    focusRequester = focusRequester,
                )
            }
        }
        if (isShowSwitch)
            SwitchWitchText(
                checked = checked,
                onCheckedChange = onCheckedChange,
                intRes = switchTextRes
            )
    }
    if (isBorderCard) BorderCard {
        textField()
    } else textField()
}

@Composable
fun OutlinedTextDateNew(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes intRes: Int = R.string.outlined_text_date,
    @StringRes intResSup: Int = R.string.support_text_date,
    drawableRes: Int = DesingR.drawable.baseline_calendar_month_24,
    enable: Boolean = true,
    isLimit: Boolean = true,
    isNecessarily: Boolean = false,
    isBorderCard: Boolean = false,
    minDate: String? = null,
    focusRequester: FocusRequester? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
) {
    val date = remember(value) { formatFieldDate(value) }
    var openDialog by remember { mutableStateOf(false) }
    if (openDialog) {
        FermaDatePickerDialog(
            value = value,
            minDate = minDate,
            limitToToday = isLimit,
            onDismissRequest = { openDialog = false },
            onDateSelected = onValueChange
        )
    }
    val textField: @Composable () -> Unit = {
        BaseOutlinedTextNew(
            onClick = { openDialog = !openDialog },
            value = date,
            onValueChange = { },
            readOnly = true,
            enabled = enable,
            labelIntRes = intRes,
            intResSup = intResSup,
            fieldIcon = FermaFieldIcon.Date,
            isNecessarily = isNecessarily,
            fontSize = fontSize,
            focusRequester = focusRequester
        )
    }
    if (isBorderCard) BorderCard { textField() }
    else textField()
}

@Composable
fun TimeOutlinedTextFieldNew(
    time: String,
    onValueChange: (String) -> Unit,
    @StringRes intRes: Int = R.string.outlined_text_notification,
    @StringRes intResSup: Int = R.string.support_text_notification,
    drawableRes: Int = R.drawable.baseline_access_time_24,
    enable: Boolean = true,
    isBorderCard: Boolean = false,
) {
    var openDialog by remember { mutableStateOf(false) }

    if (openDialog)
        TimePicker(
            time = time,
            showDialog = {
                onValueChange(it)
                openDialog = !openDialog
            })

    val textField: @Composable () -> Unit = {
        BaseOutlinedTextNew(
            value = time,
            onValueChange = { },
            onClick = { openDialog = !openDialog },
            readOnly = true,
            enabled = enable,
            labelIntRes = intRes,
            intResSup = intResSup,
            fieldIcon = FermaFieldIcon.Time
        )
    }
    if (isBorderCard) BorderCard { textField() }
    else textField()
}

@Composable
fun OutlinedTextCategoryNew(
    value: String,
    onValueChange: (String) -> Unit,
    titleList: List<String>,
    enable: Boolean = true,
    readOnly: Boolean = false,
    //Pattern
    isShowSwitch: Boolean = false,
    checked: Boolean = false,
    onCheckedChange: (Boolean) -> Unit = {},
    @StringRes switchTextRes: Int = R.string.support_text_enter_when_applying,
    focusRequester: FocusRequester? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExposedDropdownMenuCategoryBuyer(
                title = value,
                setTitle = { onValueChange(it) },
                titleList = titleList,
                enableDropMenu = enable && !checked
            ) {
                BaseOutlinedTextNew(
                    modifier = it.first,
                    value = if (checked) stringResource(R.string.is_empty_2) else value,
                    onValueChange = { onValueChange(it) },
                    onClear = { onValueChange("") },
                    leadingIconRes = R.drawable.baseline_format_list_bulleted_24,
                    isError = false,
                    labelIntRes = R.string.outlined_text_field_category,
                    intResSup = when {
                        checked -> R.string.is_empty_2
                        titleList.isEmpty() -> DesingR.string.field_enter_category
                        else -> R.string.support_text_category
                    },
                    keyboardOptions = keyboardOptionsNext(),
                    enabled = enable && !checked,
                    focusRequester = focusRequester,
                    readOnly = readOnly, showDropdown = titleList.isNotEmpty(), fontSize = fontSize
                )
            }
            if (isShowSwitch)
                SwitchWitchText(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    intRes = switchTextRes
                )
        }
    }
}

@Composable
fun OutlinedTextFilterNew(
    value: FilterDate,
    currentPeriod: String,
    onValueChange: (FilterDate) -> Unit,
    titleList: List<FilterDate>,
) {
    val valueFinal = if (value == FilterDate.PERIOD) currentPeriod
    else stringResource(value.toResId())
    ExposedDropdownMenuFilterDate(
        title = value,
        setTitle = { onValueChange(it) },
        titleList = titleList
    ) {
        FermaPeriodField(value = valueFinal, modifier = it.first)
    }
}

@Composable
fun OutlinedTextVaccinationNew(
    value: String,
    onValueChange: (String) -> Unit,
    titleList: List<String>,
    isError: Boolean,
    enable: Boolean = true,
    readOnly: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExposedDropdownMenuCategoryBuyer(
            title = value,
            setTitle = { onValueChange(it) },
            titleList = titleList,
            enableDropMenu = enable
        ) {
            BaseOutlinedTextNew(
                modifier = it.first,
                value = value,
                onValueChange = { onValueChange(it) },
                onClear = { onValueChange("") },
                leadingIconRes = R.drawable.vaccines_24dp_000000_fill0_wght400_grad0_opsz24,
                isError = isError,
                labelIntRes = R.string.animal_vaccination_title,
                intResSup = R.string.support_text_vaccination_animals,
                intResError = R.string.error_no_vaccination,
                isNecessarily = true,
                singleLine = false,
                keyboardOptions = keyboardOptionsNext(),
                enabled = enable,
                readOnly = readOnly, showDropdown = titleList.isNotEmpty()
            )
        }
    }
}

@Composable
fun OutlinedTextCountAnimalNew(
    modifier: Modifier = Modifier,
    value: String,
    onValueChange: (String) -> Unit,
    isError: Boolean,
    isErrorCountZero: Boolean,
    countAnimal: String?,
    suffix: Suffix,
    drawableRes: Int = R.drawable.baseline_shopping_basket_24,
    @StringRes intRes: Int = R.string.outlined_text_field_quantity,
    @StringRes intResSup: Int = R.string.support_text_count_animals,
    @StringRes intResError: Int = DesingR.string.error_missing_quantity,
    @StringRes countZeroTextErrorRes: Int = R.string.error_count_zero_animals,
    @StringRes tooltipTextResAutoCal: Int = R.string.tooltip_auto_calculate_weight,
    keyboardOptions: KeyboardOptions = keyboardOptionsNextNumber(),
    isBorderCard: Boolean = false,
) {

    val (isError, textError) = when {
        isError -> true to intResError
        isErrorCountZero -> true to countZeroTextErrorRes
        else -> false to intResError
    }

    val textField: @Composable () -> Unit = {
        BaseOutlinedTextNew(
            modifier = modifier,
            value = value,
            onValueChange = onValueChange,
            suffixRes = suffix.toResId(),
            isError = isError,
            isNecessarily = true,
            leadingIconRes = drawableRes,
            labelIntRes = intRes,
            intResSup = intResSup,
            intResError = textError,
            keyboardOptions = keyboardOptions,
        )
        Text(
            countAnimal?.let {
                stringResource(R.string.support_text_count_sale_animals).format(
                    countAnimal,
                    stringResource(suffix.toResId())
                )
            } ?: stringResource(R.string.support_text_count_sale_no_animals),
            style = text_14,
            color = fermaColors.secondaryText
        )
    }

    if (isBorderCard) BorderCard { textField() } else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { textField() }

    /*if (isWeightCalculate && suffix !in setOf(
            Suffix.KILOGRAM,
            Suffix.GRAM,
            Suffix.TONS
        )
    )
        AutoWeightCheckbox(
            count = value,
            weight = weightValue,
            onWeightChange = onWeightChange,
            suffix = weightSuffix,
            onSuffixChance = onWeightSuffixChance,
            isChecked = isAutoCalculate,
            onCheckedChange = onAutoCalculate,
            tooltipTextResAutoCal = tooltipTextResAutoCal
        )*/
}

@Composable
fun OutlinedTextCountNew(
    modifier: Modifier = Modifier,
    value: String?,
    onValueChange: (String) -> Unit,
    suffix: Suffix?,
    onSuffixChange: ((Suffix) -> Unit)? = null,
    suffixList: List<Suffix> = suffixAllList,
    isError: Boolean,
    enabled: Boolean = true,
    drawableRes: Int = R.drawable.baseline_shopping_basket_24,
    @StringRes intRes: Int = R.string.outlined_text_field_quantity,
    @StringRes intResSup: Int = R.string.support_text_product,
    @StringRes intResError: Int = DesingR.string.error_missing_quantity,
    errorText: String? = null,
    keyboardOptions: KeyboardOptions = keyboardOptionsNextNumber(),
    isBorderCard: Boolean = false,
    isNecessarily: Boolean = true,
    isShowSwitchForValue: Boolean = false,
    isShowSwitchForSuffix: Boolean = false,
    checkedForValue: Boolean = false,
    onCheckedForValueChange: (Boolean) -> Unit = {},

    checkedForSuffix: Boolean = false,
    enabledCheckedForSuffix: Boolean = true,
    onCheckedForSuffixChange: (Boolean) -> Unit = {},
    @StringRes switchTextRes: Int = R.string.support_text_enter_when_applying,
    focusRequester: FocusRequester? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
) {
    val focusManager = LocalFocusManager.current
    val countField: @Composable (Modifier) -> Unit = { fieldModifier ->
        Column(
            modifier = fieldModifier,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BaseOutlinedTextNew(
                value = if (checkedForValue) stringResource(R.string.is_empty_2) else value.orEmpty(),
                onValueChange = onValueChange,
                isError = isError,
                leadingIconRes = drawableRes,
                labelIntRes = intRes,
                intResSup = if (checkedForValue) R.string.is_empty_2 else R.string.outlined_text_count,
                intResError = intResError,
                errorText = errorText,
                keyboardOptions = keyboardOptions,
                isNecessarily = isNecessarily,
                focusRequester = focusRequester,
                fontSize = fontSize,
                enabled = enabled && !checkedForValue
            )
            if (isShowSwitchForValue)
                SwitchWitchText(
                    checked = checkedForValue,
                    onCheckedChange = onCheckedForValueChange,
                    intRes = switchTextRes
                )
        }
    }
    val unitField: @Composable (Modifier) -> Unit = { fieldModifier ->
        if (suffix != null) Column(
            modifier = fieldModifier,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExposedDropdownMenuSuffix(
                suffix = suffix,
                setSuffix = {
                    onSuffixChange?.let { it1 ->
                        it1(it)
                        focusManager.moveFocus(FocusDirection.Down)
                    }
                },
                suffixList = suffixList,
                enableDropMenu = enabled && !checkedForSuffix,
                content = {
                    BaseOutlinedTextNew(
                        modifier = it.first,
                        value = if (checkedForSuffix) stringResource(R.string.is_empty_2)
                        else stringResource(suffix.toResId()),
                        onValueChange = {},
                        leadingIconRes = R.drawable.baseline_edit_document_24,
                        labelIntRes = R.string.outlined_text_suffix,
                        intResSup = if (checkedForSuffix) R.string.is_empty_2 else R.string.outlined_text_suffix,
                        keyboardOptions = keyboardOptions,
                        enabled = enabled && !checkedForSuffix,
                        showDropdown = true,
                        readOnly = true,
                        fontSize = fontSize,
                    )
                }
            )
            if (isShowSwitchForSuffix)
                SwitchWitchText(
                    checked = checkedForSuffix,
                    onCheckedChange = onCheckedForSuffixChange,
                    enabled = enabledCheckedForSuffix,
                    intRes = switchTextRes
                )
        }
    }
    val textField: @Composable () -> Unit = {
        when {
            value != null && suffix != null -> FermaFieldPair(modifier = modifier, first = countField, second = unitField)
            value != null -> countField(modifier.fillMaxWidth())
            suffix != null -> unitField(modifier.fillMaxWidth())
        }
    }
    if (isBorderCard) BorderCard {
        textField()
    } else textField()
}

@Composable
fun OutlinedCountInputNew(
    count: String,
    onCountChange: (String) -> Unit,
    countSuffixList: List<Suffix> = suffixAllList,
    countSuffix: Suffix,
    onSuffixChange: ((Suffix) -> Unit)? = null,
    enabled: Boolean = true,
    isAutoCalculate: Boolean,
    onAutoCalculate: (Boolean) -> Unit,
    weight: String,
    onWeightChange: (String) -> Unit = {},
    weightSuffix: Suffix,
    onWeightSuffixChance: (Suffix) -> Unit = {},
    isError: Boolean = false,
    isShowCheckbox: Boolean = false,
    weightAll: String,
    weightAllSuffix: Suffix,
    enabledWeightSuffix: Boolean = true,
    isBorderCard: Boolean = false,

    isShowSwitchForValue: Boolean = false,
    isShowSwitchForSuffix: Boolean = false,
    checkedForValue: Boolean = false,
    onCheckedForValueChange: (Boolean) -> Unit = {},
    checkedForSuffix: Boolean = false,
    onCheckedForSuffixChange: (Boolean) -> Unit = {},
    @StringRes switchTextRes: Int = R.string.support_text_enter_when_applying,
) {
    val target = when {
        isAutoCalculate -> 4.dp
        else -> 0.dp
    }
    val animatedPadding by animateDpAsState(
        targetValue = target,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        )
    )
    val textField: @Composable () -> Unit = {
        Column {
            OutlinedTextCountNew(
                modifier = Modifier.padding(bottom = animatedPadding.coerceAtLeast(0.dp)),
                value = count,
                onValueChange = onCountChange,
                suffix = countSuffix,
                onSuffixChange = onSuffixChange,
                suffixList = countSuffixList,
                isError = isError,
                enabled = enabled,
                isBorderCard = false,
                isNecessarily = !checkedForValue,
                isShowSwitchForValue = isShowSwitchForValue,
                isShowSwitchForSuffix = isShowSwitchForSuffix,
                checkedForValue = checkedForValue,
                onCheckedForValueChange = onCheckedForValueChange,
                checkedForSuffix = checkedForSuffix,
                onCheckedForSuffixChange = onCheckedForSuffixChange,
                switchTextRes = switchTextRes
            )
            AnimatedVisibility(
                modifier = Modifier.fillMaxWidth(),
                visible = isShowCheckbox
            ) {
                AutoWeightCheckbox(
                    count = count,
                    countSuffix = countSuffix,
                    weightAll = weightAll,
                    weight = weight,
                    onWeightChange = onWeightChange,
                    suffix = weightSuffix,
                    onSuffixChance = onWeightSuffixChance,
                    isChecked = isAutoCalculate,
                    onCheckedChange = onAutoCalculate,
                    suffixEnabled = enabledWeightSuffix,
                    totalSuffix = weightAllSuffix,
                    tooltipTextResAutoCal = R.string.tooltip_auto_calculate_weight,
                )
            }
        }
    }
    if (isBorderCard) BorderCard { textField() } else textField()
}

@Composable
fun WeightOutlinedTextField(
    modifier: Modifier = Modifier,
    value: String,
    onValueChange: (String) -> Unit,
    suffix: Suffix,
    onSuffixChance: (Suffix) -> Unit,
) {
    BaseOutlinedTextNew(
        modifier = modifier,
        value = value,
        onValueChange = onValueChange,
        suffixRes = suffix.toResId(),
        isError = false,
        leadingIconRes = R.drawable.weight_24dp_000000_fill0_wght400_grad0_opsz24,
        labelIntRes = R.string.weight_screen_title,
        intResSup = R.string.support_text_weight,
        keyboardOptions = keyboardOptionsNextNumber(),
    )
}

@Composable
fun WeightOutlinedTextFieldNew(
    modifier: Modifier = Modifier,
    value: String,
    onValueChange: (String) -> Unit,
    suffix: Suffix,
    onSuffixChange: ((Suffix) -> Unit)? = null,
    suffixList: List<Suffix> = suffixWeightList,
    isError: Boolean = false,
    suffixEnabled: Boolean = true,
    drawableRes: Int = R.drawable.weight_24dp_000000_fill0_wght400_grad0_opsz24,
    @StringRes intRes: Int = R.string.weight_screen_title,
    @StringRes intResSup: Int = R.string.support_text_product,
    @StringRes intResError: Int = DesingR.string.error_missing_quantity,
    @StringRes tooltipTextResAutoCal: Int = R.string.tooltip_auto_calculate_weight,
    keyboardOptions: KeyboardOptions = keyboardOptionsNextNumber(),
    isBorderCard: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    val suffixText = stringResource(suffix.toResId())
    val textField: @Composable () -> Unit = {
        BaseOutlinedTextNew(
            modifier = modifier,
            value = value,
            onValueChange = onValueChange,
            isError = isError,
            leadingIconRes = drawableRes,
            labelIntRes = intRes,
            intResSup = R.string.outlined_text_count,
            intResError = intResError,
            keyboardOptions = keyboardOptions,
        )
    }

    val textField2: @Composable () -> Unit = {
        ExposedDropdownMenuSuffix(
            suffix = suffix,
            setSuffix = {
                onSuffixChange?.let { it1 ->
                    it1(it)
                    focusManager.moveFocus(FocusDirection.Down)
                }
            },
            suffixList = suffixList,
            enableDropMenu = suffixEnabled,
            content = {
                BaseOutlinedTextNew(
                    modifier = it.first,
                    value = suffixText,
                    onValueChange = {},
                    leadingIconRes = R.drawable.baseline_edit_document_24,
                    labelIntRes = R.string.outlined_text_suffix,
                    intResSup = R.string.outlined_text_suffix,
                    keyboardOptions = keyboardOptions,
                    showDropdown = true,
                    readOnly = true,
                    enabled = suffixEnabled
                )
            },
        )
    }

    FermaFieldPair(
        first = { slot ->
            if (isBorderCard) BorderCard(modifier = slot) { textField() }
            else Box(modifier = slot) { textField() }
        },
        second = { slot ->
            if (isBorderCard) BorderCard(modifier = slot) { textField2() }
            else Box(modifier = slot) { textField2() }
        }
    )
}

@Composable
fun OutlinedTextTitleSaleNew(
    value: String,
    onValueChange: (String) -> Unit = {},
    onValueChoice: (DomainTitleSuffixCategory) -> Unit = {},
    productOrigin: ProductOrigin?,
    @StringRes intResSup: Int = R.string.support_text_product,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    titleList: List<DomainTitleSuffixCategory>,
    isMore: Boolean = value.isBlank(),
    isErrorTitle: Boolean = false,
    isErrorSlash: Boolean = false,
    isNecessarily: Boolean = true,
    isShowSwitch: Boolean = false,
    checked: Boolean = false,
    enabledChecked: Boolean = true,
    onCheckedChange: (Boolean) -> Unit = {},
    @StringRes switchTextRes: Int = R.string.support_text_enter_when_applying,
    fontSize: TextUnit = TextUnit.Unspecified, focusRequester: FocusRequester? = null,
    isBorderCard: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    var category by rememberSaveable { mutableStateOf(productOrigin) }
    var suffix by rememberSaveable { mutableStateOf(Suffix.PIECES) }

    val clearSelection: () -> Unit = {
        onValueChange("")
        category = null
    }
    val textField: @Composable () -> Unit = {
        ExposedDropdownMenuPair(
            title = value,
            setTitle = {
                onValueChoice(it)
                category = it.productOrigin
                suffix = it.suffix
                focusManager.moveFocus(FocusDirection.Down)
            },
            suffix = suffix,
            productOrigin = category,
            list = titleList,
            enableDropMenu = enabled && !checked,
            content = {
                BaseOutlinedTextNew(
                    value = if (checked) stringResource(R.string.is_empty_2) else value,
                    onValueChange = { text -> onValueChange(text) },
                    onClear = if (isMore) null else clearSelection,
                    leadingIconRes2 = if (checked) null else category?.toDrawRes(),
                    leadingIconColor2 = fermaColors.foreground(category?.toColorList() ?: ProductOrigin.ADD.toColorList()),
                    labelIntRes = R.string.outlined_text_product,
                    isError = isErrorTitle, isErrorSlash = isErrorSlash,
                    intResSup = if (checked) R.string.is_empty_2 else intResSup,
                    intResError = R.string.error_no_product,
                    readOnly = readOnly,
                    enabled = enabled && !checked,
                    singleLine = false,
                    modifier = it.first,
                    showDropdown = titleList.isNotEmpty(),
                    isNecessarily = isNecessarily,
                    focusRequester = focusRequester,
                    keyboardOptions = keyboardOptionsNext(), fontSize = fontSize
                )
            },
        )
        if (isShowSwitch)
            SwitchWitchText(
                checked = checked,
                onCheckedChange = {
                    onCheckedChange(it)
                },
                enabled = enabledChecked,
                intRes = switchTextRes
            )
    }
    if (isBorderCard) BorderCard { textField() } else textField()
}

@Composable
fun OutlinedWriteOffStatus(
    value: Boolean,
    onValueChange: (Boolean) -> Unit = {},
    isShowSwitch: Boolean = false,
    checked: Boolean = false,
    onCheckedChange: (Boolean) -> Unit = {},
    focusRequester: FocusRequester? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
) {
    val focusManager = LocalFocusManager.current
    var selectedItemIndex by remember { mutableIntStateOf(if (value) 0 else 1) }
    val statusList = listOf(
        Triple(R.drawable.baseline_cottage_24, R.string.ration_button_own_needs, true),
        Triple(DesingR.drawable.baseline_delete_24, R.string.ration_button_disposal, false)
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExposedDropdownMenuStatusWriteOff(
            status = value,
            setStatus = {
                onValueChange(it.first)
                selectedItemIndex = it.second
                focusManager.moveFocus(FocusDirection.Down)
            },
            enableDropMenu = !checked,
            statusList = statusList
        ) {
            BaseOutlinedTextNew(
                value = if (checked) stringResource(R.string.is_empty_2) else stringResource(
                    statusList[selectedItemIndex].second
                ),
                onValueChange = { },
                leadingIconRes2 = if (checked) null else statusList[selectedItemIndex].first,
                leadingIconColor2 = if (selectedItemIndex == 0) fermaColors.purple else fermaColors.error,
                labelIntRes = R.string.outlined_text_status_write_off,
                intResSup = if (checked) R.string.is_empty_2 else R.string.support_text_product,
                readOnly = true,
                modifier = it.first,
                showDropdown = true,
                keyboardOptions = keyboardOptionsNext(),
                fontSize = fontSize,
                enabled = !checked,
                focusRequester = focusRequester
            )
        }
        if (isShowSwitch)
            SwitchWitchText(
                checked = checked,
                onCheckedChange = onCheckedChange,
                intRes = R.string.support_text_enter_when_applying
            )
    }
}

@Composable
fun OutlinedTextSexNew(
    value: Boolean,
    onValueChange: (Boolean) -> Unit = {},
    isBorderCard: Boolean = false
) {
    val focusManager = LocalFocusManager.current
    // Пол может смениться извне (например, при вводе типа «Бык»), поэтому индекс производный от value
    val selectedItemIndex = if (value) 0 else 1
    val statusList = listOf(
        Triple(R.drawable.baseline_male_24, R.string.animal_entry_screen_sex_man, true),
        Triple(R.drawable.baseline_female_24, R.string.animal_entry_screen_sex_woman, false)
    )
    val textField: @Composable () -> Unit = {
        ExposedDropdownMenuStatusWriteOff(
            status = value,
            setStatus = {
                onValueChange(it.first)
                focusManager.moveFocus(FocusDirection.Down)
            },
            statusList = statusList
        ) {
            BaseOutlinedTextNew(
                value = stringResource(statusList[selectedItemIndex].second),
                onValueChange = { },
                leadingIconRes2 = statusList[selectedItemIndex].first,
                leadingIconColor2 = if (selectedItemIndex == 0) fermaColors.purple else fermaColors.error,
                labelIntRes = R.string.outlined_text_sex,
                intResSup = R.string.support_text_sex_animals,
                readOnly = true,
                modifier = it.first,
                showDropdown = true,
                keyboardOptions = keyboardOptionsNext()
            )
        }
    }
    if (isBorderCard) BorderCard { textField() } else textField()
}

@Composable
fun OutlinedTextBuyerNew(
    value: String,
    onValueChange: (String) -> Unit,
    list: List<String>,
    isShowSwitch: Boolean = false,
    checked: Boolean = false,
    onCheckedChange: (Boolean) -> Unit = {},
    focusRequester: FocusRequester? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExposedDropdownMenuCategoryBuyer(
            title = value,
            setTitle = { onValueChange(it) },
            titleList = list,
            enableDropMenu = !checked,
        ) {
            BaseOutlinedTextNew(
                value = if (checked) stringResource(R.string.is_empty_2) else value,
                onValueChange = { onValueChange(it) },
                onClear = { onValueChange("") },
                labelIntRes = R.string.outlined_text_buyer,
                intResSup = when {
                    checked -> R.string.is_empty_2
                    list.isEmpty() -> DesingR.string.field_enter_buyer
                    else -> R.string.support_text_buyer
                },
                modifier = it.first,
                leadingIconRes = R.drawable.baseline_person_24,
                keyboardOptions = keyboardOptionsNext(),
                showDropdown = list.isNotEmpty(),
                fontSize = fontSize,
                enabled = !checked,
                focusRequester = focusRequester
            )
        }
        if (isShowSwitch)
            SwitchWitchText(
                checked = checked,
                onCheckedChange = onCheckedChange,
                intRes = R.string.support_text_enter_when_applying
            )
    }
}

@Composable
fun OutlinedTextAnimalTypeNew(
    value: String,
    @StringRes intResSup: Int,
    onValueChange: (String) -> Unit,
    onTrailingChance: () -> Unit = {},
    list: List<AnimalTypeSuggestion>,
    isError: Boolean = false,
    @StringRes intResError: Int = DesingR.string.error_missing_quantity,
) {
    val focusManager = LocalFocusManager.current
    // Выбран системный вид — показываем его иконку в поле рядом с названием
    val systemIcon = list.firstOrNull { it.isSystem && it.name.equals(value.trim(), ignoreCase = true) }
        ?.species?.toAnimalIcon()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExposedDropdownMenuAnimalType(
            title = value,
            setTitle = { onValueChange(it) },
            titleList = list
        ) {
            BaseOutlinedTextNew(
                value = value,
                onValueChange = onValueChange,
                onClear = { onValueChange("") },
                labelIntRes = R.string.outlined_text_type,
                intResSup = intResSup,
                isNecessarily = true,
                singleLine = false,
                modifier = it.first,
                leadingIconRes = R.drawable.baseline_pets_24,
                leadingIconRes2 = systemIcon?.drawableRes,
                leadingIconColor2 = fermaColors.secondaryText,
                isError = isError,
                intResError = intResError,
                keyboardOptions = keyboardOptionsNext(),
                showDropdown = list.isNotEmpty()
            )
        }
    }
}

@Composable
fun AnimalNameOutlinedTextNew(
    value: String,
    onValueChange: (String) -> Unit,
    isAnimalGroup: Boolean,
    isErrorTitle: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BaseOutlinedTextNew(
            value = value,
            onValueChange = onValueChange,
            labelIntRes = if (!isAnimalGroup) R.string.outlined_text_name_animal else R.string.outlined_text_name_animals,
            isError = isErrorTitle,
            isNecessarily = true,
            singleLine = false,
            intResSup = if (!isAnimalGroup) R.string.support_text_name_animal else R.string.support_text_names_animals,
            intResError = if (!isAnimalGroup) R.string.error_no_name_animal else R.string.error_no_name_animals,
            keyboardOptions = keyboardOptionsNext()
        )
    }
}

/**
 * Порода — необязательное поле карточки животного.
 * [list] — уже встречающиеся в проекте породы этого вида; пустой — поле без выпадающего списка.
 */
@Composable
fun OutlinedTextAnimalBreedNew(
    value: String,
    onValueChange: (String) -> Unit,
    list: List<String>,
    isAnimalGroup: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExposedDropdownMenuCategoryBuyer(
            title = value,
            setTitle = onValueChange,
            titleList = list
        ) {
            BaseOutlinedTextNew(
                modifier = it.first,
                value = value,
                onValueChange = onValueChange,
                onClear = { onValueChange("") },
                labelIntRes = R.string.outlined_text_breed_animal,
                singleLine = false,
                intResSup = if (!isAnimalGroup) R.string.support_text_breed_animal else R.string.support_text_breed_animals,
                keyboardOptions = keyboardOptionsNext(),
                // Стрелка — только когда есть что выбрать; крестик очистки — когда введён текст
                showDropdown = list.isNotEmpty()
            )
        }
    }
}

@Composable
fun OutlinedSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isBorderCard: Boolean = true,
    @DrawableRes leadingIconRes: Int = R.drawable.outline_language_24,
    @StringRes labelIntRes: Int = R.string.outlined_text_multi_project_template,
    @StringRes supportingText: Int? = R.string.support_text_multi_project_template,
    /** Пояснение по значку «i» рядом с подписью — вместо или вместе с [supportingText]. */
    @StringRes infoRes: Int? = null,
) {
    val tooltipState = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    val textField: @Composable () -> Unit = {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(leadingIconRes), contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = fermaColors.secondaryText
                    )
                    Text(
                        text = stringResource(labelIntRes),
                        style = text_16,
                        color = fermaColors.foreground(dark)
                    )
                    if (infoRes != null)
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberRichTooltipPositionProvider(),
                            tooltip = { RichTooltip { Text(text = stringResource(infoRes), style = text_14) } },
                            state = tooltipState
                        ) {
                            Icon(
                                painter = painterResource(DesingR.drawable.icon_info),
                                contentDescription = stringResource(R.string.content_description_info),
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .clickable { scope.launch { tooltipState.show() } },
                                tint = fermaColors.secondaryText
                            )
                        }
                }
                FermaSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                )
            }
            if (supportingText != null)
                Text(
                    text = stringResource(supportingText),
                    style = text_12,
                    color = fermaColors.secondaryText,
                    lineHeight = 20.sp
                )
        }
    }

    if (isBorderCard) BorderCard {
        textField()
    } else textField()
}
