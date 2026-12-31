package com.zaroslikov.desing.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.getSelectedDate
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.components.feature.parseFieldDate
import com.zaroslikov.desing.components.feature.toFieldDateInput
import com.zaroslikov.desing.components.feature.toPickerMillis
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.white
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FermaDatePickerDialog(
    value: String,
    onDismissRequest: () -> Unit,
    onDateSelected: (String) -> Unit,
    minDate: String? = null,
    limitToToday: Boolean = false
) {
    val selectableDates = remember(minDate, limitToToday) {
        val minimum = minDate?.let(::parseFieldDate)
        when {
            minimum != null -> MinDateSelectableDates(minimum.toPickerMillis())
            limitToToday -> PastOrPresentSelectableDates
            else -> DatePickerDefaults.AllDates
        }
    }
    val initialDate = remember(value) {
        if (value.isBlank()) LocalDate.now()
        else parseFieldDate(value)?.takeIf { it.year in DatePickerDefaults.YearRange }
    }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialDate?.toPickerMillis(),
        selectableDates = selectableDates
    )
    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            Buttons(onDismissRequest = onDismissRequest) {
                datePickerState.getSelectedDate()?.let { onDateSelected(it.toFieldDateInput()) }
                onDismissRequest()
            }
        }
    ) {
        DatePicker(
            title = { Title(R.string.date_picker_title, onDismissRequest) },
            state = datePickerState,
            dateFormatter = DatePickerDefaults.dateFormatter(),
            showModeToggle = false
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateRangePickerModal(
    onDateRangeSelected: (Pair<Long?, Long?>) -> Unit,
    onDismissRequest: () -> Unit,
    dateBegin: Long,
    dateEnd: Long
) {
    val dateRangePickerState = rememberDateRangePickerState(
        selectableDates = PastOrPresentSelectableDates,
        initialSelectedStartDateMillis = dateBegin,
        initialSelectedEndDateMillis = dateEnd
    )

    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            Buttons(onDismissRequest = onDismissRequest) {
                onDateRangeSelected(
                    Pair(
                        dateRangePickerState.selectedStartDateMillis,
                        dateRangePickerState.selectedEndDateMillis
                    )
                )
                onDismissRequest()
            }
        }
    ) {
        DateRangePicker(
            state = dateRangePickerState,
            title = { Title(R.string.date_picker_range_title) { onDismissRequest() } },
            showModeToggle = false
        )
    }
}


@Composable
private fun Buttons(
    onDismissRequest: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GradientButton(
            modifier = Modifier.weight(1f),
            colors = listOf(fermaColors.control, fermaColors.control),
            text = stringResource(R.string.button_text_cancel_2),
            textColor = fermaColors.foreground(dark),
            onClick = onDismissRequest
        )
        GradientButton(
            modifier = Modifier.weight(1f),
            colors = listOf(green_6, green_shamrock),
            isShadow = true,
            text = stringResource(R.string.button_text_take),
            onClick = onClick
        )
    }
}

@Composable
private fun Title(
    @StringRes titleRes: Int,
    onDismissClick: () -> Unit
) {
    Column(
        modifier = Modifier.padding(
            bottom = 12.dp
        )
    ) {
        Column(
            modifier = Modifier.background(color = fermaColors.pick(ghostly_white, fermaColors.control))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconGradient(
                        sizeCard = 48.dp,
                        icon = R.drawable.baseline_calendar_month_24,
                        colorIcon = white,
                        colors = listOf(green_6, green_shamrock)
                    )
                    Text(
                        stringResource(titleRes),
                        style = text_16,
                        color = fermaColors.text
                    )
                }
                IconButton(
                    onClick = onDismissClick
                ) {
                    Icon(
                        painter = painterResource(R.drawable.baseline_clear_24),
                        contentDescription = null, tint = fermaColors.foreground(marengo)
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = fermaColors.border)
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
object PastOrPresentSelectableDates : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long): Boolean {
        return utcTimeMillis <= LocalDate.now().toPickerMillis()
    }

    override fun isSelectableYear(year: Int): Boolean {
        return year <= LocalDate.now().year
    }
}

@OptIn(ExperimentalMaterial3Api::class)
class MinDateSelectableDates(
    private val minDateMillis: Long
) : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long): Boolean {
        return utcTimeMillis >= minDateMillis
    }

    override fun isSelectableYear(year: Int): Boolean {
        // Можно ограничить и года (чтобы не проматывали слишком далеко назад)
        val minYear = Instant.ofEpochMilli(minDateMillis)
            .atZone(ZoneOffset.UTC).year
        return year >= minYear
    }
}
