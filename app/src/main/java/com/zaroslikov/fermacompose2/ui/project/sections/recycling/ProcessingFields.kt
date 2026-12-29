package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.desing.theme.black_2
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.gray_7
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.white
import com.zaroslikov.fermacompose2.supportFun.toResId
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
    description: String = label, onNoteDone: (() -> Unit)? = null
) {
    val focusManager = LocalFocusManager.current
    var editingNote by remember { mutableStateOf(false) }
    BasicTextField(
        value = value,
        onValueChange = { if (!numeric || numberInput.matches(it)) onValueChange(it) },
        modifier = modifier.fillMaxWidth().background(if (editingNote) ProcessingMint else ghostly_white, fieldShape)
            .then(if (singleLine) Modifier else Modifier.onFocusChanged { editingNote = it.isFocused })
            .heightIn(min = if (singleLine) 56.dp else 108.dp)
            .semantics { contentDescription = description },
        singleLine = singleLine,
        textStyle = TextStyle(color = black_2, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
        cursorBrush = SolidColor(ProcessingGreen),
        keyboardOptions = if (numeric) KeyboardOptions(keyboardType = KeyboardType.Decimal)
            else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { input ->
            Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (label.isNotBlank()) Text(label, color = if (editingNote) ProcessingGreen else marengo,
                        fontSize = 12.sp, lineHeight = 15.sp)
                    Box(Modifier.fillMaxWidth()) {
                        if (value.isEmpty()) Text(placeholder, fontSize = 15.sp, color = marengo, lineHeight = 19.sp)
                        input()
                    }
                }
                if (suffix.isNotBlank()) Text(suffix, Modifier.padding(start = 4.dp), fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold, color = marengo)
                if (editingNote) {
                    IconButton(onClick = {
                        focusManager.clearFocus()
                        onNoteDone?.invoke()
                    }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Outlined.Check, "Готово", Modifier.size(20.dp), tint = ProcessingGreen)
                    }
                }
            }
        }
    )
}

@Composable
internal fun ProcessingSearch(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    BasicTextField(
        value, onValueChange, modifier.background(ghostly_white, fieldShape).heightIn(min = 48.dp)
            .semantics { contentDescription = placeholder },
        singleLine = true, textStyle = TextStyle(color = black_2, fontSize = 14.sp),
        cursorBrush = SolidColor(ProcessingGreen),
        decorationBox = { input ->
            Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = gray_7)
                Box(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp)) {
                    if (value.isEmpty()) Text(placeholder, fontSize = 13.sp, lineHeight = 17.sp, color = marengo)
                    input()
                }
                if (value.isNotEmpty()) IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Outlined.Close, "Очистить поиск", tint = marengo)
                }
            }
        }
    )
}

@Composable
private fun ChoiceField(
    label: String, value: String, modifier: Modifier, onClick: () -> Unit,
    onClickLabel: String? = null,
    trailing: @Composable () -> Unit
) {
    Row(modifier.clip(fieldShape).background(ghostly_white).clickable(onClickLabel = onClickLabel, onClick = onClick)
        .heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = marengo, fontSize = 12.sp, lineHeight = 15.sp)
            Text(value, color = black_2, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
        }
        trailing()
    }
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
        ChoiceField("Единица", value.processingSymbol().ifBlank { "Выбрать" }, Modifier.fillMaxWidth(), {
            focusManager.clearFocus()
            open = true
        }, onClickLabel = if (productTitle.isBlank()) "Выбрать единицу измерения"
            else "Выбрать единицу измерения для «$productTitle»") {
            Icon(if (open) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                null, Modifier.size(18.dp), tint = marengo)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = white,
            modifier = Modifier.widthIn(min = 192.dp).heightIn(max = 320.dp), shape = fieldShape) {
            processingUnits.forEach { (group, units) ->
                Text(group, Modifier.padding(horizontal = 16.dp, vertical = 6.dp).semantics { heading() },
                    color = marengo, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                units.forEach { (unit, name) ->
                    val chosen = unit == value
                    DropdownMenuItem(
                        text = { Text(name, color = if (chosen) ProcessingGreen else black_2, fontSize = 15.sp) },
                        modifier = Modifier.semantics { selected = chosen },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(unit.processingSymbol(), color = marengo, fontSize = 14.sp)
                                if (chosen) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = ProcessingGreen)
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
    Box(Modifier.fillMaxWidth().background(ghostly_white, fieldShape)) {
        ProcessingField(value, onChange, "Название", Modifier.padding(end = if (suggestions.isEmpty()) 0.dp else 44.dp),
            placeholder = "Введите название", numeric = false)
        if (suggestions.isNotEmpty()) {
            IconButton({ open = true }, Modifier.align(Alignment.CenterEnd)) {
                Icon(Icons.Outlined.KeyboardArrowDown, "Выбрать продукт", tint = marengo)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = white,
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
    val context = LocalContext.current
    ProcessingPair(1.45f, first = { modifier ->
        ChoiceField("Дата", value.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")), modifier, {
            DatePickerDialog(context, { _, y, m, d ->
                onChange(java.time.LocalDate.of(y, m + 1, d).atTime(value.toLocalTime()))
            }, value.year, value.monthValue - 1, value.dayOfMonth).show()
        }) { Icon(Icons.Outlined.CalendarToday, "Выбрать дату", Modifier.size(18.dp), tint = marengo) }
    }, second = { modifier ->
        ChoiceField("Время", value.format(DateTimeFormatter.ofPattern("HH:mm")), modifier, {
            TimePickerDialog(context, { _, h, m -> onChange(value.toLocalDate().atTime(h, m)) },
                value.hour, value.minute, true).show()
        }) { Icon(Icons.Outlined.Schedule, "Выбрать время", Modifier.size(18.dp), tint = marengo) }
    })
}

@Composable
internal fun ProcessingPriceEditor(
    quantity: Double, suffix: Suffix, currency: Suffix, price: String, total: String,
    onChange: (String, String) -> Unit
) {
    val money = currency.processingSymbol()
    ProcessingPair(first = { modifier ->
        ProcessingField(price, { unit ->
            onChange(unit, unit.processingValue()?.times(quantity)?.moneyText().orEmpty())
        }, "Цена за ${suffix.processingSymbol()}", modifier, "0", suffix = money)
    }, second = { modifier ->
        ProcessingField(total, { sum ->
            val unit = if (quantity > 0) sum.processingValue()?.div(quantity) else null
            onChange(unit?.processingNumber().orEmpty(), sum)
        }, "Стоимость", modifier, "0", suffix = money)
    })
}
