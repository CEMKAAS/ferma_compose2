package com.zaroslikov.desing.components.feature

import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

private val storedDate = DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT)
private val displayDate = DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.forLanguageTag("ru"))

private val pickerResult = DateTimeFormatter.ofPattern("dd.MM.uuuu", Locale.ROOT)

fun formatFieldDate(value: LocalDate): String = value.format(displayDate)

fun formatFieldDate(value: String): String = parseFieldDate(value)?.let { formatFieldDate(it) } ?: value

/** Формы фермы получают день, месяц и год через точку, задачи и CRM — дату ISO. */
internal fun parseFieldDate(value: String): LocalDate? {
    val input = value.trim()
    if (input.isEmpty()) return null
    val format = if ('-' in input) DateTimeFormatter.ISO_LOCAL_DATE else storedDate
    return try {
        LocalDate.parse(input, format)
    } catch (_: DateTimeParseException) {
        null
    }
}

// Календарь Material представляет выбранный день полуночью UTC независимо от часового пояса устройства.
internal fun LocalDate.toPickerMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun LocalDate.toFieldDateInput(): String = format(pickerResult)
