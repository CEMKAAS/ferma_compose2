package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.components.feature.FermaFieldIcon
import com.zaroslikov.desing.components.feature.FermaFieldIconButton
import com.zaroslikov.desing.components.feature.FermaFieldPair
import com.zaroslikov.desing.components.feature.FermaPriceFields
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.desing.components.feature.formatFieldDate
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.rememberSectionPickerTheme
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
internal fun Suffix.processingSymbol() = if (this == Suffix.NO) "" else stringResource(toResId()).removeSuffix(".")

private val fieldShape = RoundedCornerShape(14.dp)
private val numberInput = Regex("""[0-9]{0,12}([.,][0-9]{0,12})?""")

@Composable
internal fun ProcessingField(
    value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    placeholder: String = "Введите", numeric: Boolean = true, suffix: String = "", singleLine: Boolean = true,
    description: String = label, onNoteDone: (() -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null
) {
    val focusManager = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    FermaTextField(
        value = value,
        onValueChange = { if (!numeric || numberInput.matches(it)) onValueChange(it) },
        label = label,
        modifier = modifier.semantics { contentDescription = description },
        placeholder = placeholder,
        singleLine = singleLine,
        singleLineLabel = false,
        expanded = !singleLine,
        suffix = suffix.ifBlank { null },
        interactionSource = interaction,
        keyboardOptions = if (numeric) KeyboardOptions(keyboardType = KeyboardType.Decimal)
            else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        trailingIcon = if (singleLine || !focused) trailingIcon else {
            {
                IconButton(onClick = {
                    focusManager.clearFocus()
                    onNoteDone?.invoke()
                }) {
                    Icon(Icons.Outlined.Check, "Готово", Modifier.size(20.dp), tint = processingAccent)
                }
            }
        }
    )
}

private val processingUnits = listOf(
    "Единицы массы" to listOf(Suffix.KILOGRAM to "Килограммы", Suffix.GRAM to "Граммы", Suffix.TONS to "Тонны"),
    "Единицы объёма" to listOf(Suffix.LITERS to "Литры", Suffix.MILLILITRES to "Миллилитры",
        Suffix.CUBIC_METERS to "Кубометры"),
    "Количество" to listOf(Suffix.PIECES to "Штуки", Suffix.UNITS to "Единицы"),
    "Единицы длины" to listOf(Suffix.METERS to "Метры", Suffix.CENTIMETERS to "Сантиметры",
        Suffix.MILLIMETERS to "Миллиметры")
)

@Composable
internal fun ProcessingUnit(
    value: Suffix, onChange: (Suffix) -> Unit, modifier: Modifier, productTitle: String
) {
    var open by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    Box(modifier) {
        FermaTextField(
            value = value.processingSymbol(),
            onValueChange = {},
            label = "Единица",
            placeholder = "Выбрать",
            fieldIcon = FermaFieldIcon.Dropdown,
            onClickLabel = if (productTitle.isBlank()) "Выбрать единицу измерения"
                else "Выбрать единицу измерения для «$productTitle»",
            onClick = {
                focusManager.clearFocus()
                open = true
            }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = fermaColors.card,
            modifier = Modifier.widthIn(min = 192.dp).heightIn(max = 320.dp), shape = fieldShape) {
            processingUnits.forEach { (group, units) ->
                Text(group, Modifier.padding(horizontal = 16.dp, vertical = 6.dp).semantics { heading() },
                    color = fermaColors.foreground(marengo), fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                units.forEach { (unit, name) ->
                    val chosen = unit == value
                    DropdownMenuItem(
                        text = { Text(name, color = if (chosen) processingAccent else fermaColors.text, fontSize = 15.sp) },
                        modifier = Modifier.semantics { selected = chosen },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(unit.processingSymbol(), color = fermaColors.foreground(marengo), fontSize = 14.sp)
                                if (chosen) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = processingAccent)
                            }
                        },
                        onClick = {
                            open = false
                            onChange(unit)
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun ProcessingName(value: String, onChange: (String) -> Unit, suggestions: List<String>) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        ProcessingField(
            value, onChange, "Название", placeholder = "Введите название", numeric = false,
            trailingIcon = if (suggestions.isEmpty()) null else {
                {
                    FermaFieldIconButton(FermaFieldIcon.Dropdown, "Выбрать продукт") { open = true }
                }
            }
        )
        if (suggestions.isNotEmpty()) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = fermaColors.card,
                modifier = Modifier.heightIn(max = 340.dp), shape = fieldShape) {
                suggestions.sortedByDescending { it.startsWith(value, ignoreCase = true) }.forEach { title ->
                    DropdownMenuItem(text = { Text(title) }, onClick = { open = false; onChange(title) })
                }
            }
        }
    }
}

@Composable
internal fun ProcessingDateTime(value: LocalDateTime, onChange: (LocalDateTime) -> Unit) {
    val (context, pickerTheme) = rememberSectionPickerTheme()
    // Для полного названия месяца нужен более широкий столбец, на узком экране поля идут подряд.
    FermaFieldPair(firstWeight = 1.7f, first = { modifier ->
        FermaTextField(
            value = formatFieldDate(value.toLocalDate()),
            onValueChange = {},
            label = "Дата",
            modifier = modifier.semantics { contentDescription = "Выбрать дату" },
            fieldIcon = FermaFieldIcon.Date,
            onClick = {
                DatePickerDialog(context, pickerTheme, { _, y, m, d ->
                    onChange(java.time.LocalDate.of(y, m + 1, d).atTime(value.toLocalTime()))
                }, value.year, value.monthValue - 1, value.dayOfMonth).show()
            }
        )
    }, second = { modifier ->
        FermaTextField(
            value = value.format(DateTimeFormatter.ofPattern("HH:mm")),
            onValueChange = {},
            label = "Время",
            modifier = modifier.semantics { contentDescription = "Выбрать время" },
            fieldIcon = FermaFieldIcon.Time,
            onClick = {
                TimePickerDialog(context, pickerTheme, { _, h, m -> onChange(value.toLocalDate().atTime(h, m)) },
                    value.hour, value.minute, true).show()
            }
        )
    })
}

@Composable
internal fun ProcessingPriceEditor(
    quantity: Double, suffix: Suffix, currency: Suffix, estimate: RawEstimate,
    onChange: (RawEstimate) -> Unit
) {
    FermaPriceFields(
        price = estimate.input,
        isPerUnit = estimate.isPerUnit,
        count = quantity.toBigDecimal().toPlainString(),
        totalLabel = "Стоимость",
        unitLabel = "Цена за ${suffix.processingSymbol()}",
        currency = currency.processingSymbol(),
        total = estimate.total,
        maxFractionDigits = 9,
        onPriceChange = { input, perUnit ->
            val edited = if (perUnit) RawEstimate(price = input) else RawEstimate(total = input, isPerUnit = false)
            onChange(edited.withQuantity(quantity))
        }
    )
}
