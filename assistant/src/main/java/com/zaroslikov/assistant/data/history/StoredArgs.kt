package com.zaroslikov.assistant.data.history

import com.zaroslikov.assistant.tools.AnalysisArgs
import com.zaroslikov.assistant.tools.AnalysisOptions
import com.zaroslikov.assistant.tools.AnimalArgs
import com.zaroslikov.assistant.tools.AnimalRef
import com.zaroslikov.assistant.tools.ExpenseArgs
import com.zaroslikov.assistant.tools.FarmArguments
import com.zaroslikov.assistant.tools.Field
import com.zaroslikov.assistant.tools.FieldIssue
import com.zaroslikov.assistant.tools.ProductRef
import com.zaroslikov.assistant.tools.ProductionArgs
import com.zaroslikov.assistant.tools.ReportKind
import com.zaroslikov.assistant.tools.ReportPeriod
import com.zaroslikov.assistant.tools.SaleArgs
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Допустимые параметры контекста v1. У каждого варианта собственный обязательный набор полей. */
@Serializable
internal sealed interface StoredArgs {
    fun restore(): FarmArguments
}

internal fun FarmArguments.snapshot(): StoredArgs = when (this) {
    is ProductionArgs -> Production(
        title, count, suffix, date.toString(), animal?.snapshot(), note, titleResolved,
        animalChoices?.map { it.snapshot() }, productChoices.map { it.snapshot() }, issue?.snapshot()
    )
    is SaleArgs -> Sale(
        title, count, suffix, pricePerUnit, priceTotal, buyer, date.toString(), note, titleResolved, productOrigin,
        productChoices.map { it.snapshot() }, buyerChoices, needsPriceBasis, issue?.snapshot()
    )
    is ExpenseArgs -> Expense(
        title, count, suffix, pricePerUnit, priceTotal, category, date.toString(), note,
        titleResolved, needsUnpackedQuantity, needsPriceBasis, issue?.snapshot()
    )
    is AnimalArgs -> Animal(
        name, type, species, sex, count, date.toString(), priceTotal, purchaseRate, note, issue?.snapshot()
    )
    is AnalysisArgs -> report()
    is AnalysisOptions -> Options(analysis?.report(), products.map { it.snapshot() })
}

private fun AnimalRef.snapshot() = AnimalChoice(id, name, type, isGroup)
private fun ProductRef.snapshot() = Product(title, suffix, isExpense, origin)
private fun FieldIssue.snapshot() = Issue(field, code)
private fun AnalysisArgs.report() = Report(
    kind, product, period.begin.toString(), period.end.toString(), period.label, period.isAllTime,
    species, periodExplicit, selectedProduct?.snapshot()
)

@Serializable
private data class Product(
    val title: String, val suffix: Suffix, val isExpense: Boolean, val origin: ProductOrigin
) {
    fun restore() = ProductRef(title, suffix, isExpense, origin)
}

@Serializable
private data class AnimalChoice(val id: Long, val name: String, val type: String, val isGroup: Boolean) {
    fun restore() = AnimalRef(id, name, type, isGroup)
}

@Serializable
private data class Issue(val field: Field, val code: String) {
    fun restore() = FieldIssue(field, code)
}

@Serializable
@SerialName("production")
private data class Production(
    val title: String?, val count: Double?, val suffix: Suffix?, val date: String,
    val animal: AnimalChoice?, val note: String?, val titleResolved: Boolean,
    val animalChoices: List<AnimalChoice>?, val productChoices: List<Product>, val issue: Issue?
) : StoredArgs {
    override fun restore() = ProductionArgs(
        title, count, suffix, LocalDate.parse(date), animal?.restore(), note, titleResolved,
        animalChoices?.map(AnimalChoice::restore), productChoices.map(Product::restore), issue?.restore()
    )
}

@Serializable
@SerialName("sale")
private data class Sale(
    val title: String?, val count: Double?, val suffix: Suffix?, val pricePerUnit: Double?, val priceTotal: Double?,
    val buyer: String?, val date: String, val note: String?, val titleResolved: Boolean, val productOrigin: ProductOrigin?,
    val productChoices: List<Product>, val buyerChoices: List<String>, val needsPriceBasis: Boolean, val issue: Issue?
) : StoredArgs {
    override fun restore() = SaleArgs(
        title, count, suffix, pricePerUnit, priceTotal, buyer, LocalDate.parse(date), note, titleResolved,
        productOrigin, productChoices.map(Product::restore), buyerChoices, needsPriceBasis, issue?.restore()
    )
}

@Serializable
@SerialName("expense")
private data class Expense(
    val title: String?, val count: Double?, val suffix: Suffix?, val pricePerUnit: Double?, val priceTotal: Double?,
    val category: String?, val date: String, val note: String?, val titleResolved: Boolean,
    val needsUnpackedQuantity: Boolean, val needsPriceBasis: Boolean, val issue: Issue?
) : StoredArgs {
    override fun restore() = ExpenseArgs(
        title, count, suffix, pricePerUnit, priceTotal, category, LocalDate.parse(date), note,
        titleResolved, needsUnpackedQuantity, needsPriceBasis, issue?.restore()
    )
}

@Serializable
@SerialName("animal")
private data class Animal(
    val name: String?, val animalType: String?, val species: AnimalSpecies, val sex: Boolean?, val count: Int,
    val date: String, val priceTotal: Double?, val purchaseRate: Double?, val note: String?, val issue: Issue?
) : StoredArgs {
    override fun restore() = AnimalArgs(
        name, animalType, species, sex, count, LocalDate.parse(date), priceTotal, purchaseRate, note, issue?.restore()
    )
}

@Serializable
@SerialName("report")
private data class Report(
    val kind: ReportKind, val product: String?, val begin: String, val end: String, val label: String,
    val isAllTime: Boolean, val species: AnimalSpecies?, val periodExplicit: Boolean, val selectedProduct: Product?
) : StoredArgs {
    override fun restore() = AnalysisArgs(
        kind, product, ReportPeriod(LocalDate.parse(begin), LocalDate.parse(end), label, isAllTime),
        species, periodExplicit, selectedProduct?.restore()
    )
}

@Serializable
@SerialName("options")
private data class Options(val analysis: Report?, val products: List<Product>) : StoredArgs {
    override fun restore() = AnalysisOptions(analysis?.restore(), products.map(Product::restore))
}
