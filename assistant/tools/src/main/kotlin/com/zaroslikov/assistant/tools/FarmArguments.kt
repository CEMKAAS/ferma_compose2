package com.zaroslikov.assistant.tools

import com.zaroslikov.assistant.core.Arguments
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate

sealed interface FarmArguments : Arguments

data class ProductRef(
    val title: String,
    val suffix: Suffix,
    val isExpense: Boolean = false,
    val origin: ProductOrigin = if (isExpense) ProductOrigin.EXPENSES else ProductOrigin.ADD
)

data class AnimalRef(val id: Long, val name: String, val type: String, val isGroup: Boolean)

enum class Field {
    TITLE, COUNT, PRICE, ANIMAL_TYPE, ANIMAL_NAME, HEAD_COUNT, UNIT, ORIGIN, BUYER, ANIMAL, PRICE_BASIS, DATE, CURRENCY
}

data class FieldIssue(val field: Field, val code: String)

sealed interface WriteArgs : FarmArguments {
    val date: LocalDate
    val note: String?
    val issue: FieldIssue?
}

data class ProductionArgs(
    val title: String?,
    val count: Double?,
    val suffix: Suffix?,
    override val date: LocalDate,
    val animal: AnimalRef? = null,
    override val note: String? = null,
    val titleResolved: Boolean = false,
    val animalChoices: List<AnimalRef>? = null,
    val productChoices: List<ProductRef> = emptyList(),
    override val issue: FieldIssue? = null
) : WriteArgs

data class SaleArgs(
    val title: String?,
    val count: Double?,
    val suffix: Suffix?,
    val pricePerUnit: Double? = null,
    val priceTotal: Double? = null,
    val buyer: String? = null,
    override val date: LocalDate,
    override val note: String? = null,
    val titleResolved: Boolean = false,
    val productOrigin: ProductOrigin? = null,
    val productChoices: List<ProductRef> = emptyList(),
    val buyerChoices: List<String> = emptyList(),
    val needsPriceBasis: Boolean = false,
    override val issue: FieldIssue? = null
) : WriteArgs

data class ExpenseArgs(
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
    override val issue: FieldIssue? = null
) : WriteArgs

data class AnimalArgs(
    val name: String?,
    val type: String?,
    val species: AnimalSpecies,
    val sex: Boolean?,
    val count: Int,
    override val date: LocalDate,
    val priceTotal: Double? = null,
    val purchaseRate: Double? = null,
    override val note: String? = null,
    override val issue: FieldIssue? = null
) : WriteArgs

enum class ReportKind { PRODUCTION, SALES, EXPENSES, FINANCE, STOCK, ANIMALS, PRODUCT_SUMMARY }

data class ReportPeriod(val begin: LocalDate, val end: LocalDate, val label: String, val isAllTime: Boolean)

data class AnalysisArgs(
    val kind: ReportKind,
    val product: String?,
    val period: ReportPeriod,
    val species: AnimalSpecies?,
    val periodExplicit: Boolean,
    val selectedProduct: ProductRef?
) : FarmArguments

/** Набор вариантов для уточнения. Сам по себе не запрашивает отчёт. */
data class AnalysisOptions(val analysis: AnalysisArgs?, val products: List<ProductRef>) :
    FarmArguments, com.zaroslikov.assistant.core.Options
