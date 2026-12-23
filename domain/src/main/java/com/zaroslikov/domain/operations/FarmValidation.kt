package com.zaroslikov.domain.operations

import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.Suffix
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate

/** Одинаковая проверка до показа карточки и внутри транзакции. Связи проверяет целевая БД. */
fun validateFarmChange(scope: FarmScope, change: FarmChange, today: LocalDate) {
    require(scope.projectId > 0)
    require(scope.currency in setOf(Suffix.RUBLE, Suffix.TENGE, Suffix.DOLLAR, Suffix.EURO))

    fun dateAndNote(date: LocalDate, note: String) {
        require(date.year in 2000..2100 && date <= today)
        require(note.length <= 4096 && note.none { it.isISOControl() && it !in "\r\n\t" })
    }

    fun label(value: String) {
        require(value.isNotBlank() && value.length <= 500 && value == value.trim())
        require(value.none { it.isISOControl() })
    }

    fun product(title: String, count: BigDecimal, suffix: Suffix) {
        label(title)
        checkAmount(count)
        when (suffix) {
            Suffix.PIECES, Suffix.HEADS, Suffix.UNITS -> require(count.stripTrailingZeros().scale() <= 0)
            Suffix.GRAM, Suffix.KILOGRAM, Suffix.TONS, Suffix.MILLILITRES, Suffix.LITERS,
            Suffix.CUBIC_METERS, Suffix.MILLIMETERS, Suffix.CENTIMETERS, Suffix.METERS -> Unit
            else -> throw IllegalArgumentException("Недопустимая единица количества")
        }
    }

    fun amounts(count: BigDecimal, price: BigDecimal, total: BigDecimal, perUnit: Boolean) {
        checkAmount(total)
        if (perUnit) {
            checkAmount(price)
            require((price * count).compareTo(total) == 0)
        } else {
            // Сумма остаётся исходной, ставка может быть бесконечной десятичной дробью.
            require(price.compareTo(total.divide(count, MathContext.DECIMAL64)) == 0)
        }
    }

    fun noteFields(title: String, note: String, date: LocalDate) {
        label(title)
        require(date == today && note == note.trim())
        dateAndNote(date, note)
    }

    change.previousNote?.let {
        require(it.id > 0 && it.idPT == scope.projectId)
        label(it.title)
        require(it.date.length <= 32 && it.date.none { char -> char.isISOControl() })
        dateAndNote(today, it.note)
    }
    when (change) {
        is FarmChange.NoteAdd -> noteFields(change.title, change.note, change.date)
        is FarmChange.NoteEdit -> {
            noteFields(change.title, change.note, change.date)
            require(change.title != change.before.title || change.note != change.before.note)
        }
        is FarmChange.NoteDelete -> Unit
        is FarmChange.Production -> with(change) {
            dateAndNote(date, note)
            product(title, count, suffix)
            animal?.let {
                require(it.id > 0)
                label(it.name)
                label(it.type)
            }
        }
        is FarmChange.Sale -> with(change) {
            dateAndNote(date, note)
            product(title, count, suffix)
            amounts(count, price, total, perUnit)
            buyer?.let(::label)
        }
        is FarmChange.Expense -> with(change) {
            dateAndNote(date, note)
            product(title, count, suffix)
            amounts(count, price, total, perUnit)
            category?.let(::label)
        }
        is FarmChange.Animal -> with(change) {
            dateAndNote(date, note)
            label(name)
            label(type)
            require(count > 0 && AnimalSpecies.resolve(type) == species)
            require(total != null || !perUnit)
            total?.let {
                checkAmount(it)
                if (perUnit) amounts(count.toBigDecimal(), requireNotNull(price), it, true)
            }
        }
        is FarmChange.Undo -> require(change.originalId.isNotBlank() && change.originalId.length <= 128)
    }
}

/** До 15 значащих цифр, до девяти дробных знаков (включая пересчёт мл и граммов). */
private fun checkAmount(value: BigDecimal) {
    require(value.signum() > 0 && value.precision() <= 64 && value.scale() in -64..64)
    val normalized = value.stripTrailingZeros()
    require(normalized.precision() <= 15 && normalized.scale() <= 9)
    require(normalized.precision() - normalized.scale() <= 15)
    require(BigDecimal.valueOf(value.toDouble()).compareTo(value) == 0)
}
