package com.zaroslikov.assistant.tools

import com.zaroslikov.assistant.core.Access
import com.zaroslikov.assistant.core.Command
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.operations.AnimalLink
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmScope
import com.zaroslikov.domain.operations.validateFarmChange
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate

/** Декодер предложений v1. Undo создаётся приложением из квитанции, не из реплики. */
object FarmValidator {
    fun decode(command: Command, scope: FarmScope, today: LocalDate): FarmChange {
        require(command.access == Access.WRITE && command.complete && FarmCommands.accepts(command))
        val change = when (val args = command.arguments) {
            is ProductionArgs -> with(args) {
                FarmChange.Production(
                    requireNotNull(title).trim(), count.decimal(), requireNotNull(suffix), date,
                    animal?.let { AnimalLink(it.id, it.name, it.type, it.isGroup) }, note.orEmpty()
                )
            }
            is SaleArgs -> with(args) {
                val quantity = count.decimal()
                val (price, total) = prices(quantity, pricePerUnit, priceTotal)
                FarmChange.Sale(
                    requireNotNull(title).trim(), quantity, requireNotNull(suffix), date, price, total,
                    productOrigin ?: ProductOrigin.SALE, buyer?.trim(), note.orEmpty(), pricePerUnit != null
                )
            }
            is ExpenseArgs -> with(args) {
                require(count != null || suffix == null || suffix == Suffix.PIECES)
                val quantity = count?.decimal() ?: BigDecimal.ONE
                val (price, total) = prices(quantity, pricePerUnit, priceTotal)
                FarmChange.Expense(
                    requireNotNull(title).trim(), quantity, suffix ?: Suffix.PIECES, date, price, total,
                    category?.trim(), note.orEmpty(), pricePerUnit != null
                )
            }
            is AnimalArgs -> with(args) {
                val kind = requireNotNull(type).trim()
                val total = if (purchaseRate == null) priceTotal?.decimal() else {
                    // NLU v1 передаёт также производную сумму, рассчитанную через Double.
                    val exact = purchaseRate.decimal() * count.toBigDecimal()
                    require(priceTotal.decimal().compareTo(exact) == 0 || priceTotal == purchaseRate * count)
                    exact
                }
                FarmChange.Animal(
                    name?.trim() ?: kind, kind, species, sex, count, date, total, note.orEmpty(), purchaseRate != null
                )
            }
            else -> throw IllegalArgumentException("Ожидалась команда записи")
        }
        require(command.name == change.tool && command.version == change.version)
        validateFarmChange(scope, change, today)
        return change
    }

    private fun Double?.decimal(): BigDecimal {
        require(this != null && isFinite() && this > 0)
        return BigDecimal.valueOf(this)
    }

    private fun prices(count: BigDecimal, rate: Double?, sum: Double?): Pair<BigDecimal, BigDecimal> {
        require((rate == null) != (sum == null))
        return if (rate != null) {
            val price = rate.decimal()
            price to price * count
        } else {
            val total = sum.decimal()
            total.divide(count, MathContext.DECIMAL64) to total
        }
    }
}
