package com.zaroslikov.assistant.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.zaroslikov.assistant.R
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.nlu.Units
import com.zaroslikov.assistant.ui.chat.ActionEditForm
import com.zaroslikov.assistant.ui.chat.parsedDate
import com.zaroslikov.assistant.ui.theme.textBold_16
import com.zaroslikov.assistant.ui.theme.textBold_20
import com.zaroslikov.assistant.ui.theme.text_16
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.gray_7
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.assistant.util.toInputDouble
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.FermaDatePickerDialog
import com.zaroslikov.desing.components.feature.FermaFieldIcon
import com.zaroslikov.desing.components.feature.FermaFieldIconButton
import com.zaroslikov.desing.components.feature.FermaFieldPair
import com.zaroslikov.desing.components.feature.FermaPriceFields
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.domain.models.enums.Suffix

/** Ошибка числового поля: пусто и обязательно → «Заполните поле», не число → «Введите число». */
private enum class FieldError(@StringRes val message: Int) {
    EMPTY(R.string.assistant_edit_error_empty),
    NUMBER(R.string.assistant_edit_error_number),
    DATE(R.string.assistant_edit_date_hint)
}

private fun numberError(value: String, required: Boolean): FieldError? {
    if (value.isBlank()) return if (required) FieldError.EMPTY else null
    val number = value.toInputDouble() ?: return FieldError.NUMBER
    return if (number <= 0.0) FieldError.NUMBER else null
}

/** Поголовье — только целое число больше нуля. */
private fun headCountError(value: String): FieldError? {
    if (value.isBlank()) return FieldError.EMPTY
    val count = value.trim().toIntOrNull() ?: return FieldError.NUMBER
    return if (count <= 0) FieldError.NUMBER else null
}

private fun textError(value: String): FieldError? = if (value.isBlank()) FieldError.EMPTY else null

/**
 * Шторка «Изменить запись»: набор полей зависит от типа команды
 * (продукция, продажа, расход, животное). «Сохранить» недоступна, пока есть ошибки.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionEditSheet(
    form: ActionEditForm,
    basicTrial: Boolean = false,
    onChange: (ActionEditForm) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val command = form.command
    var showCalendar by remember(form.messageId) { mutableStateOf(false) }
    if (showCalendar) {
        FermaDatePickerDialog(
            value = form.date,
            onDismissRequest = { showCalendar = false },
            onDateSelected = { onChange(form.copy(date = it)) }
        )
    }

    // Ошибки по полям; null — поле в порядке или не показывается для этой команды
    val titleError = if (command is ParsedCommand.AddAnimal) null else textError(form.title)
    val categoryError = if (basicTrial && command is ParsedCommand.AddExpense) textError(form.category) else null
    val animalTypeError = if (command is ParsedCommand.AddAnimal) textError(form.animalType) else null
    val countError = when (command) {
        is ParsedCommand.AddProduction, is ParsedCommand.AddSale -> numberError(form.count, required = true)
        is ParsedCommand.AddExpense -> numberError(form.count, required = basicTrial || form.priceIsPerUnit)
        is ParsedCommand.AddAnimal -> headCountError(form.count)
    }
    // Одиночному животному нужна кличка, группе — нет
    val animalNameError = if (command is ParsedCommand.AddAnimal && form.count.trim().toIntOrNull() == 1)
        textError(form.animalName) else null
    val priceError = when (command) {
        is ParsedCommand.AddSale, is ParsedCommand.AddExpense -> numberError(form.price, required = true)
        is ParsedCommand.AddAnimal -> numberError(form.price, required = false)
        is ParsedCommand.AddProduction -> null
    }
    val dateError = if (form.parsedDate() == null) FieldError.DATE else null
    val canSave = listOf(dateError, titleError, animalTypeError, countError, animalNameError, priceError, categoryError)
        .all { it == null }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = fermaColors.card
    ) {
        val focusManager = LocalFocusManager.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(text = stringResource(R.string.assistant_edit_title), style = textBold_20, color = fermaColors.text)

            val sentenceKeyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            if (command is ParsedCommand.AddAnimal) {
                FermaTextField(
                    value = form.animalType,
                    onValueChange = { onChange(form.copy(animalType = it)) },
                    label = stringResource(R.string.assistant_edit_animal_type),
                    placeholder = stringResource(DesingR.string.field_enter_animal_type),
                    singleLineLabel = false,
                    isError = animalTypeError != null,
                    errorText = animalTypeError?.let { stringResource(it.message) },
                    keyboardOptions = sentenceKeyboard
                )
                FermaTextField(
                    value = form.animalName,
                    onValueChange = { onChange(form.copy(animalName = it)) },
                    label = stringResource(R.string.assistant_edit_animal_name),
                    placeholder = stringResource(DesingR.string.field_enter_animal_name),
                    singleLineLabel = false,
                    isError = animalNameError != null,
                    errorText = animalNameError?.let { stringResource(it.message) },
                    keyboardOptions = sentenceKeyboard
                )
                FermaTextField(
                    value = form.count,
                    onValueChange = { onChange(form.copy(count = it)) },
                    label = stringResource(R.string.assistant_edit_count),
                    placeholder = stringResource(DesingR.string.field_number_hint),
                    singleLineLabel = false,
                    isError = countError != null,
                    errorText = countError?.let { stringResource(it.message) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                EditPriceFields(form, priceError, onChange)
            } else {
                FermaTextField(
                    value = form.title,
                    onValueChange = { onChange(form.copy(title = it)) },
                    label = stringResource(R.string.assistant_edit_name),
                    placeholder = stringResource(DesingR.string.field_enter_name),
                    isError = titleError != null,
                    errorText = titleError?.let { stringResource(it.message) },
                    keyboardOptions = sentenceKeyboard
                )
                FermaFieldPair(
                    firstWeight = 1.25f,
                    first = { modifier ->
                        FermaTextField(
                            value = form.count,
                            onValueChange = { onChange(form.copy(count = it)) },
                            label = stringResource(R.string.assistant_edit_count),
                            placeholder = stringResource(DesingR.string.field_number_hint),
                            singleLineLabel = false,
                            isError = countError != null,
                            errorText = countError?.let { stringResource(it.message) },
                            modifier = modifier,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                    },
                    second = { modifier ->
                        UnitDropdown(
                            selected = form.unitSuffix,
                            onSelect = { onChange(form.copy(unitSuffix = it, unitLabel = Units.label(it))) },
                            modifier = modifier
                        )
                    }
                )
                if (command is ParsedCommand.AddSale || command is ParsedCommand.AddExpense) {
                    EditPriceFields(form, priceError, onChange)
                }
                if (command is ParsedCommand.AddSale)
                    FermaTextField(
                        value = form.buyer,
                        onValueChange = { onChange(form.copy(buyer = it)) },
                        label = stringResource(R.string.assistant_edit_buyer),
                        placeholder = stringResource(DesingR.string.field_enter_buyer),
                        singleLineLabel = false,
                        keyboardOptions = sentenceKeyboard
                    )
                if (command is ParsedCommand.AddExpense)
                    FermaTextField(
                        value = form.category,
                        onValueChange = { onChange(form.copy(category = it)) },
                        label = stringResource(R.string.assistant_edit_category),
                        isError = categoryError != null,
                        errorText = categoryError?.let { stringResource(it.message) },
                        placeholder = stringResource(DesingR.string.field_enter_category),
                        singleLineLabel = false,
                        keyboardOptions = sentenceKeyboard
                    )
            }

            FermaTextField(
                value = form.date,
                onValueChange = { onChange(form.copy(date = it)) },
                label = stringResource(R.string.assistant_edit_date),
                placeholder = stringResource(R.string.assistant_edit_date_hint),
                trailingIcon = {
                    FermaFieldIconButton(FermaFieldIcon.Date, stringResource(DesingR.string.field_open_calendar)) {
                        focusManager.clearFocus()
                        showCalendar = true
                    }
                },
                isError = dateError != null,
                errorText = dateError?.let { stringResource(it.message) },
                keyboardOptions = sentenceKeyboard
            )
            FermaTextField(
                value = form.note,
                onValueChange = { onChange(form.copy(note = it)) },
                label = stringResource(R.string.assistant_edit_note),
                placeholder = stringResource(DesingR.string.field_add_details),
                singleLine = false,
                minLines = 2,
                keyboardOptions = sentenceKeyboard
            )

            Button(
                onClick = onSave,
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = fermaColors.pick(green_6, fermaColors.accent),
                    contentColor = fermaColors.onAccent,
                    disabledContainerColor = fermaColors.control,
                    disabledContentColor = fermaColors.pick(gray_7, fermaColors.inactive)
                )
            ) {
                Text(text = stringResource(R.string.assistant_save), style = textBold_16)
            }
        }
    }
}

@Composable
private fun EditPriceFields(form: ActionEditForm, error: FieldError?, onChange: (ActionEditForm) -> Unit) {
    val unit = if (form.command is ParsedCommand.AddAnimal) Suffix.HEADS else form.unitSuffix
    FermaPriceFields(
        price = form.price,
        isPerUnit = form.priceIsPerUnit,
        count = form.count,
        totalLabel = stringResource(when (form.command) {
            is ParsedCommand.AddSale -> R.string.assistant_sale_amount
            is ParsedCommand.AddAnimal -> R.string.assistant_animal_amount
            else -> R.string.assistant_edit_price_total
        }),
        unitLabel = if (unit == Suffix.HEADS) stringResource(DesingR.string.price_per_head)
            else stringResource(DesingR.string.price_per_unit, Units.label(unit)),
        onPriceChange = { value, perUnit -> onChange(form.copy(price = value, priceIsPerUnit = perUnit)) },
        currency = form.currencyLabel,
        errorText = error?.let { stringResource(it.message) },
        maxFractionDigits = 64
    )
}

/** Единицы, доступные для выбора в шторке правки. */
private val EDIT_UNITS = listOf(
    Suffix.PIECES, Suffix.GRAM, Suffix.KILOGRAM, Suffix.TONS, Suffix.MILLILITRES, Suffix.LITERS,
    Suffix.CUBIC_METERS, Suffix.HEADS, Suffix.UNITS, Suffix.METERS, Suffix.CENTIMETERS
)

/** Выпадающий список единицы измерения рядом с количеством. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnitDropdown(
    selected: Suffix,
    onSelect: (Suffix) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        FermaTextField(
            value = Units.label(selected),
            onValueChange = {},
            readOnly = true,
            label = stringResource(R.string.assistant_edit_unit),
            fieldIcon = FermaFieldIcon.Dropdown,
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = fermaColors.card
        ) {
            EDIT_UNITS.forEach { unit ->
                DropdownMenuItem(
                    text = { Text(text = Units.label(unit), style = text_16, color = fermaColors.text) },
                    onClick = {
                        onSelect(unit)
                        expanded = false
                    }
                )
            }
        }
    }
}
