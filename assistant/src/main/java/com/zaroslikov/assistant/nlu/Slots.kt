package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate

/**
 * Известный продукт проекта — для сопоставления названий и единицы по умолчанию.
 * [origin] — откуда продукт: ADD (своя продукция), EXPENSES (купленный товар), SALE (только в продажах);
 * продажа наследует его, иначе склад и аналитика продаж (они смотрят `product_origin = 0`) её не увидят.
 */
data class KnownProduct(
    val title: String,
    val suffix: Suffix,
    val isExpense: Boolean = false,
    val origin: ProductOrigin = if (isExpense) ProductOrigin.EXPENSES else ProductOrigin.ADD
)

/** Животное проекта — для «надоила 10 л от Зорьки». */
data class KnownAnimal(val id: Long, val name: String, val type: String, val isGroup: Boolean)

/** Контекст проекта, который помощник знает перед разбором фразы. */
data class NluContext(
    val productTitles: List<KnownProduct> = emptyList(),
    val animals: List<KnownAnimal> = emptyList(),
    val buyers: List<String> = emptyList(),
    val expenseCategories: List<String> = emptyList(),
    val today: LocalDate = LocalDate.now(),
    val currency: Suffix = Suffix.RUBLE
)

/** Что спрашивают в аналитике. */
enum class AnalysisKind {
    /** Сколько произведено продукта (или всех продуктов). */
    PRODUCTION,
    /** Сколько продано и на какую сумму. */
    SALES,
    /** Расходы за период. */
    EXPENSES,
    /** Выручка, расходы, прибыль, баланс. */
    FINANCE,
    /** Остаток на складе. */
    STOCK,
    /** Поголовье. */
    ANIMALS,
    /** Сводка по продукту: произведено, продано, выручка, остаток. */
    PRODUCT_SUMMARY
}

/** Разобранная команда. Слоты nullable — чего не хватает, помощник уточнит. */
sealed interface ParsedCommand {

    /** Команды, которые пишут в БД и требуют подтверждения. */
    sealed interface Write : ParsedCommand {
        val date: LocalDate
        val note: String?
        val issue: SlotIssue?

        /** Какого обязательного слота не хватает; null — команда полная. */
        fun missingSlot(): MissingSlot?
    }

    data class AddProduction(
        val title: String?,
        val count: Double?,
        val suffix: Suffix?,
        override val date: LocalDate,
        val animal: KnownAnimal? = null,
        override val note: String? = null,
        /** Название взято из лексикона/БД (true) или это сырое слово пользователя. */
        val titleResolved: Boolean = false,
        val animalChoices: List<KnownAnimal>? = null,
        val productChoices: List<KnownProduct> = emptyList(),
        override val issue: SlotIssue? = null
    ) : Write {
        override fun missingSlot(): MissingSlot? = issue?.slot ?: when {
            title.isNullOrBlank() -> MissingSlot.TITLE
            count == null || !validQuantity(count, suffix) -> MissingSlot.COUNT
            suffix == null -> MissingSlot.UNIT
            animalChoices != null -> MissingSlot.ANIMAL
            else -> null
        }
    }

    data class AddSale(
        val title: String?,
        val count: Double?,
        val suffix: Suffix?,
        val pricePerUnit: Double?,
        val priceTotal: Double?,
        val buyer: String?,
        override val date: LocalDate,
        override val note: String? = null,
        val titleResolved: Boolean = false,
        /** Происхождение проданного продукта; null — неизвестный продукт (запишется как SALE). */
        val productOrigin: ProductOrigin? = null,
        val productChoices: List<KnownProduct> = emptyList(),
        val buyerChoices: List<String> = emptyList(),
        val needsPriceBasis: Boolean = false,
        override val issue: SlotIssue? = null
    ) : Write {
        override fun missingSlot(): MissingSlot? = issue?.slot ?: when {
            title.isNullOrBlank() -> MissingSlot.TITLE
            productChoices.map { it.origin }.distinct().size > 1 -> MissingSlot.ORIGIN
            productChoices.isNotEmpty() || suffix == null -> MissingSlot.UNIT
            buyerChoices.isNotEmpty() -> MissingSlot.BUYER
            count == null || !validQuantity(count, suffix) -> MissingSlot.COUNT
            !validPrice(pricePerUnit, priceTotal, count) -> MissingSlot.PRICE
            needsPriceBasis -> MissingSlot.PRICE_BASIS
            else -> null
        }
    }

    data class AddExpense(
        val title: String?,
        val count: Double?,
        val suffix: Suffix?,
        val pricePerUnit: Double?,
        val priceTotal: Double?,
        val category: String?,
        override val date: LocalDate,
        override val note: String? = null,
        val titleResolved: Boolean = false,
        val needsUnpackedQuantity: Boolean = false,
        val needsPriceBasis: Boolean = false,
        override val issue: SlotIssue? = null
    ) : Write {
        override fun missingSlot(): MissingSlot? = issue?.slot ?: when {
            title.isNullOrBlank() -> MissingSlot.TITLE
            count != null && !validQuantity(count, suffix) -> MissingSlot.COUNT
            count == null && pricePerUnit != null -> MissingSlot.COUNT
            count != null && suffix == null -> MissingSlot.UNIT
            !validPrice(pricePerUnit, priceTotal, count ?: 1.0) -> MissingSlot.PRICE
            needsUnpackedQuantity -> MissingSlot.COUNT
            needsPriceBasis -> MissingSlot.PRICE_BASIS
            else -> null
        }
    }

    data class AddAnimal(
        val name: String?,
        /** Тип для `animal_table.type`: «Корова», «Бык», «Куры», «Цыплята» или слово пользователя. */
        val type: String?,
        val species: AnimalSpecies,
        /** `true` — самец; null — не определён (станет самкой, как в форме приложения). */
        val sex: Boolean?,
        /** Поголовье; > 1 — обезличенная группа. */
        val count: Int,
        override val date: LocalDate,
        /** Цена покупки — тогда создаётся и расход. */
        val priceTotal: Double? = null,
        /** Ставка нужна, чтобы пересчитать итог при исправлении поголовья. */
        val purchaseRate: Double? = null,
        override val note: String? = null,
        override val issue: SlotIssue? = null
    ) : Write {
        val isGroup: Boolean get() = count > 1

        override fun missingSlot(): MissingSlot? = issue?.slot ?: when {
            type.isNullOrBlank() -> MissingSlot.ANIMAL_TYPE
            count <= 0 -> MissingSlot.HEAD_COUNT
            !isGroup && name.isNullOrBlank() -> MissingSlot.ANIMAL_NAME
            priceTotal != null && (!priceTotal.isFinite() || priceTotal <= 0) -> MissingSlot.PRICE
            else -> null
        }
    }

    data class Analysis(
        val kind: AnalysisKind,
        /** Продукт, о котором спрашивают; null — по всем. */
        val product: String?,
        val period: Period,
        /** Вид животного для «сколько коров». */
        val species: AnimalSpecies? = null,
        val periodExplicit: Boolean = true,
        val selectedProduct: KnownProduct? = null
    ) : ParsedCommand

    data object Help : ParsedCommand
    data object Confirm : ParsedCommand
    data object Cancel : ParsedCommand
    data class Clarify(
        val field: String,
        val code: String,
        val question: String,
        val candidates: List<String> = emptyList(),
        val products: List<KnownProduct> = emptyList(),
        val analysis: Analysis? = null
    ) : ParsedCommand

    data class Unknown(val text: String, val code: String? = null) : ParsedCommand

    /** Понятная, но не поддерживаемая операция (продажа/падёж животного): [reason] — что ответить. */
    data class Unsupported(val reason: String, val code: String? = null) : ParsedCommand
}

internal fun validQuantity(count: Double, suffix: Suffix?): Boolean =
    count.isFinite() && count > 0 && when (suffix) {
        Suffix.PIECES, Suffix.UNITS, Suffix.HEADS -> count % 1.0 == 0.0
        else -> true
    }

private fun validPrice(perUnit: Double?, total: Double?, count: Double): Boolean = when {
    perUnit != null -> total == null && perUnit > 0 && (perUnit * count).isFinite() && perUnit * count > 0
    total != null -> total > 0 && (total / count).isFinite() && total / count > 0
    else -> false
}

data class SlotIssue(val slot: MissingSlot, val code: String)

enum class MissingSlot {
    TITLE, COUNT, PRICE, ANIMAL_TYPE, ANIMAL_NAME, HEAD_COUNT, UNIT, ORIGIN, BUYER, ANIMAL, PRICE_BASIS, DATE, CURRENCY
}
