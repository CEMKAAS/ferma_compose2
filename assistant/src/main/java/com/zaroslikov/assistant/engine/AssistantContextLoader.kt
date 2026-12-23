package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.nlu.KnownAnimal
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.operations.FarmCatalogRepository
import com.zaroslikov.domain.repository.AnimalRepository
import com.zaroslikov.domain.repository.ExpensesRepository
import com.zaroslikov.domain.repository.ProjectRepository
import com.zaroslikov.domain.repository.SaleRepository
import com.zaroslikov.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.first
import com.zaroslikov.domain.models.table.DomainSettings
import java.time.LocalDate
import javax.inject.Inject

/** Что помощник знает о проекте перед разбором фразы. */
data class ProjectContext(
    val idPT: Long,
    val projectTitle: String,
    val currency: Suffix,
    val nlu: NluContext,
    val settings: DomainSettings = DomainSettings(currencySuffix = currency),
    val archived: Boolean = false
)

fun interface ProjectContextSource {
    suspend fun load(idPT: Long): ProjectContext
}

/** Собирает [ProjectContext] из domain-репозиториев: названия продукции, животные, покупатели, категории. */
class AssistantContextLoader @Inject constructor(
    private val catalog: FarmCatalogRepository,
    private val saleRepository: SaleRepository,
    private val expensesRepository: ExpensesRepository,
    private val animalRepository: AnimalRepository,
    private val settingsRepository: SettingsRepository,
    private val projectRepository: ProjectRepository
) : ProjectContextSource {

    override suspend fun load(idPT: Long): ProjectContext {
        val project = projectRepository.getProject(idPT).first()
        if (idPT <= 0 || project.id != idPT || !project.mode || project.archive) {
            throw RecordProblem("Помощник доступен только в действующем хозяйстве.")
        }
        val settings = settingsRepository.getSettings(idPT).first()
        check(settings.idPT == idPT)
        val titles = catalog.catalog(idPT).map {
            KnownProduct(it.title, it.suffix, isExpense = it.origin == ProductOrigin.EXPENSES, origin = it.origin)
        }
        val animals = animalRepository.getAllAnimalWithGroups(idPT).first()
            .filter { !it.isArchive }
            .map { KnownAnimal(it.id, it.name, it.type, it.group) }
        val buyers = saleRepository.getItemsBuyerSaleList(idPT).first().map { it.trim() }.filter { it.isNotEmpty() }
        val categories = expensesRepository.getItemsCategoryExpensesList(idPT).first().map { it.trim() }.filter { it.isNotEmpty() }
        val currency = settings.currencySuffix
        return ProjectContext(
            idPT = idPT,
            projectTitle = project.title,
            settings = settings,
            archived = project.archive,
            currency = currency,
            nlu = NluContext(
                productTitles = titles,
                animals = animals,
                buyers = buyers.distinct(),
                expenseCategories = categories.distinct(),
                today = LocalDate.now(),
                currency = currency
            )
        )
    }
}
