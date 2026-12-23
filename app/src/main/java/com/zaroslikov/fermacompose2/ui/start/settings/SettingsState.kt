package com.zaroslikov.fermacompose2.ui.start.settings

import com.zaroslikov.calendar.domain.CalendarBackup
import com.zaroslikov.crm.domain.model.DomainCrmBackup
import com.zaroslikov.todo.domain.model.DomainTodoBackup
import com.zaroslikov.domain.models.DomainAddTable
import com.zaroslikov.domain.models.DomainAnimalTable.DomainAnimalTable
import com.zaroslikov.domain.models.table.DomainAnimalHerd
import com.zaroslikov.domain.models.DomainExpensesAnimal
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.DomainNoteTable
import com.zaroslikov.domain.models.DomainSaleTable
import com.zaroslikov.domain.models.table.DomainAnimalCount
import com.zaroslikov.domain.models.table.DomainAnimalPregnancy
import com.zaroslikov.domain.models.table.DomainAnimalPregnancyNote
import com.zaroslikov.domain.models.table.DomainAnimalSize
import com.zaroslikov.domain.models.table.DomainAnimalVaccination
import com.zaroslikov.domain.models.table.DomainAnimalWeight
import com.zaroslikov.domain.models.table.DomainBookmark
import com.zaroslikov.domain.models.table.DomainIncubatorParameters
import com.zaroslikov.domain.models.table.DomainIncubatorTable
import com.zaroslikov.domain.models.table.DomainProjectTable
import com.zaroslikov.domain.models.table.DomainSettings
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingInterruption
import com.zaroslikov.domain.models.table.FeedBackup
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.app.DomainAppSettings
import com.zaroslikov.domain.models.table.incubator.DomainTimeNotificationIncubator
import com.zaroslikov.domain.models.table.profile.DomainProfileTable
import com.zaroslikov.domain.models.table.project.DomainTimeNotificationProject
import com.zaroslikov.domain.models.table.template.DomainTemplateTable
import com.zaroslikov.fermacompose2.base.state.BaseState
import com.zaroslikov.fermacompose2.ui.navigation.UiEvent
import kotlinx.serialization.Serializable

data class SettingsState(
    override val isLoading: Boolean = false,
    override val navigate: UiEvent? = null,
    val backupDataText: String? = null,
    val isOpenExportBottomSheet: Boolean = false,
    val isOpenImportBottomSheet: Boolean = false,
    val isOpenDeleteBottomSheet: Boolean = false
) : BaseState


@Serializable
data class BackupData(
    val version: Int,
    val projectTable: List<DomainProjectTable> = emptyList(),
    val settingsTable: List<DomainSettings> = emptyList(),
    val timeNotificationProjectTable: List<DomainTimeNotificationProject> = emptyList(),

    val addTable: List<DomainAddTable> = emptyList(),
    val saleTable: List<DomainSaleTable> = emptyList(),
    val writeOff: List<DomainWriteOffTable> = emptyList(),
    /** Партии переработки (с версии схемы 16); в старых бэкапах поля нет. */
    val recyclingTable: List<DomainRecycling> = emptyList(),
    /** Продукция партий переработки (с версии схемы 17); в старых бэкапах поля нет. */
    val recyclingProductTable: List<DomainRecyclingProduct> = emptyList(),
    /** История прерываний переработки (с версии схемы 20). */
    val recyclingInterruptionTable: List<DomainRecyclingInterruption> = emptyList(),
    val feed: FeedBackup = FeedBackup(),
    val expensesTable: List<DomainExpensesTable> = emptyList(),
    val noteTable: List<DomainNoteTable> = emptyList(),

    val templateTable: List<DomainTemplateTable> = emptyList(),

    val expensesAnimal: List<DomainExpensesAnimal> = emptyList(),

    /** Сборные группы (с версии схемы 8); в старых бэкапах поля нет. Фото — base64, как у животных. */
    val animalHerdTable: List<DomainAnimalHerd> = emptyList(),
    val animalTable: List<DomainAnimalTable> = emptyList(),
    val animalCountTable: List<DomainAnimalCount> = emptyList(),
    val animalWeightTable: List<DomainAnimalWeight> = emptyList(),
    val animalSizeTable: List<DomainAnimalSize> = emptyList(),
    val animalVaccinationTable: List<DomainAnimalVaccination> = emptyList(),
    /** Беременности (с версии схемы 10); в старых бэкапах поля нет. */
    val animalPregnancyTable: List<DomainAnimalPregnancy> = emptyList(),
    /** Заметки к беременностям по дням (с версии схемы 12); в старых бэкапах поля нет. */
    val animalPregnancyNoteTable: List<DomainAnimalPregnancyNote> = emptyList(),

    val incubatorTable: List<DomainIncubatorTable> = emptyList(),
    val bookmarkTable: List<DomainBookmark> = emptyList(),
    val incubatorParameters: List<DomainIncubatorParameters> = emptyList(),
    val timeNotificationIncubatorTable: List<DomainTimeNotificationIncubator> = emptyList(),
    val profileTable: List<DomainProfileTable> = emptyList(),
    val appSettingsTable: List<DomainAppSettings> = emptyList(),
    /** CRM (отдельная база `crm_database`); в старых бэкапах поля нет. */
    val crm: DomainCrmBackup? = null,
    /** Задачи (отдельная база `todo_database`); в старых бэкапах поля нет. */
    val todo: DomainTodoBackup? = null,
    /** Свои события и фильтры календаря. Внешние события читаются из своих разделов. */
    val calendar: CalendarBackup = CalendarBackup(),
)
