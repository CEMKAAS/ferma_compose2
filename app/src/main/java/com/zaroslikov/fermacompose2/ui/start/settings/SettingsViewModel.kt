package com.zaroslikov.fermacompose2.ui.start.settings

import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.zaroslikov.fermacompose2.ui.start.ProjectRestore
import com.zaroslikov.fermacompose2.ui.start.replaceOrClear
import com.zaroslikov.fermacompose2.ui.start.updateSeparateDatabases
import com.zaroslikov.assistant.data.history.ChatMemory
import com.zaroslikov.calendar.domain.CalendarBackupRepository
import com.zaroslikov.crm.domain.model.DomainCrmBackup
import com.zaroslikov.crm.domain.repository.CrmBackupRepository
import com.zaroslikov.todo.domain.model.DomainTodoBackup
import com.zaroslikov.todo.domain.repository.TodoBackupRepository
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.domain.models.table.app.DomainAppSettings
import com.zaroslikov.domain.models.table.profile.DomainProfileTable
import com.zaroslikov.domain.repository.AddRepository
import com.zaroslikov.domain.models.animal.pregnancy.normalizedForImport
import com.zaroslikov.domain.models.animal.pregnancy.normalizedNotesForImport
import com.zaroslikov.domain.repository.AnimalCountRepository
import com.zaroslikov.domain.repository.AnimalHerdRepository
import com.zaroslikov.domain.models.animal.group.normalizedHerdsForImport
import com.zaroslikov.domain.repository.AnimalPregnancyRepository
import com.zaroslikov.domain.repository.AnimalRepository
import com.zaroslikov.domain.repository.AnimalSizeRepository
import com.zaroslikov.domain.repository.AnimalVaccinationRepository
import com.zaroslikov.domain.repository.AnimalWeightRepository
import com.zaroslikov.domain.repository.AppSettingsRepository
import com.zaroslikov.domain.repository.BookmarkRepository
import com.zaroslikov.domain.repository.ExpensesAnimalRepository
import com.zaroslikov.domain.repository.ExpensesRepository
import com.zaroslikov.domain.repository.IncubatorParametersRepository
import com.zaroslikov.domain.repository.IncubatorTableRepository
import com.zaroslikov.domain.repository.NoteRepository
import com.zaroslikov.domain.repository.ProfileRepository
import com.zaroslikov.domain.repository.ProjectRepository
import com.zaroslikov.domain.repository.SaleRepository
import com.zaroslikov.domain.repository.SettingsRepository
import com.zaroslikov.domain.repository.TimeNotificationIncubatorRepository
import com.zaroslikov.domain.repository.TimeNotificationProjectRepository
import com.zaroslikov.domain.repository.WriteOffRepository
import com.zaroslikov.domain.repository.RecyclingRepository
import com.zaroslikov.domain.repository.template.TemplateRepository
import com.zaroslikov.fermacompose2.BuildConfig
import com.zaroslikov.data.room.mapper.table.exportFeed
import com.zaroslikov.data.room.mapper.table.restoreFeed
import com.zaroslikov.domain.repository.FeedRepository
import com.zaroslikov.fermacompose2.data.worker.FeedWorker
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.base.viewModel.BaseViewModel2
import com.zaroslikov.fermacompose2.data.worker.WorkManagerRepository
import com.zaroslikov.fermacompose2.ui.navigation.EventFile
import com.zaroslikov.fermacompose2.utils.PregnancyReminderScheduler
import com.zaroslikov.fermacompose2.utils.ResourceProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import io.appmetrica.analytics.AppMetrica
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val database: AppDatabase,
    private val resourceProvider: ResourceProvider,
    private val projectRepository: ProjectRepository,
    private val settingsRepository: SettingsRepository,
    private val timeNotificationProjectRepository: TimeNotificationProjectRepository,

    private val addRepository: AddRepository,
    private val saleRepository: SaleRepository,
    private val writeOffRepository: WriteOffRepository,
    private val recyclingRepository: RecyclingRepository,
    private val feedRepository: FeedRepository,
    private val expensesRepository: ExpensesRepository,
    private val noteRepository: NoteRepository,

    private val templateRepository: TemplateRepository,

    private val expensesAnimalRepository: ExpensesAnimalRepository,

    private val animalRepository: AnimalRepository,
    private val animalHerdRepository: AnimalHerdRepository,
    private val animalCountRepository: AnimalCountRepository,
    private val animalWeightRepository: AnimalWeightRepository,
    private val animalSizeRepository: AnimalSizeRepository,
    private val animalVaccinationRepository: AnimalVaccinationRepository,
    private val animalPregnancyRepository: AnimalPregnancyRepository,
    private val pregnancyReminderScheduler: PregnancyReminderScheduler,

    private val incubatorTableRepository: IncubatorTableRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val incubatorParametersRepository: IncubatorParametersRepository,
    private val timeNotificationIncubatorRepository: TimeNotificationIncubatorRepository,

    private val profileRepository: ProfileRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val workManagerRepository: WorkManagerRepository,
    private val crmBackupRepository: CrmBackupRepository,
    private val todoBackupRepository: TodoBackupRepository,
    private val calendarBackupRepository: CalendarBackupRepository,
    private val projectRestore: ProjectRestore,
    private val chatMemory: ChatMemory,

) :
    BaseViewModel2<SettingsState, SettingsIntent, SettingsReduce>(
        SettingsState(),
        SettingsReduce()
    ) {


    fun onIntent(intent: SettingsIntent) {
        sendIntent(intent)
        when (intent) {
            is SettingsIntent.OpenExportBottomSheetClick -> createDatabaseForUploading(intent.value)
            is SettingsIntent.ImportDatabasePress -> setAllData(intent.value, intent.context)
            is SettingsIntent.ExportDatabasePress -> shapeExportDatabase()
            is SettingsIntent.DeleteDatabasePress -> deleteDatabase()
            else -> Unit
        }
    }

    private fun deleteDatabase() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                workManagerRepository.cancelAllNotifications()
                val failed = withContext(NonCancellable) {
                    chatMemory.clearAll()
                    database.withTransaction {
                        database.clearAllTables()

                        appSettingsRepository.createAppSettings(
                            domainAppSettings = DomainAppSettings(
                                lastVersionApp = BuildConfig.VERSION_NAME,
                                currentVersionApp = BuildConfig.VERSION_NAME,
                                isFirstLaunch = false,
                                deviceId = UUID.randomUUID().toString()
                            )
                        )
                        profileRepository.createProfile(
                            DomainProfileTable(
                                name = resourceProvider.getString(R.string.profile_screen_base)
                            )
                        )
                    }
                    // После очистки проектов сбрасываем и базы с отдельным хранением.
                    updateSeparateDatabases(
                        calendarBackupRepository::clearAll,
                        crmBackupRepository::clearAll,
                        todoBackupRepository::clearAll,
                    )
                }

                withContext(Dispatchers.Main) {
                    sendIntent(SettingsIntent.OpenDeleteBottomSheetClick(false))
                    if (failed.isEmpty()) showMessage("База данных очищена")
                    else showMessage("Не удалось очистить разделы ${failed.joinToString()}.")
                }
                AppMetrica.reportEvent("Удаление базы данных")
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    sendIntent(SettingsIntent.OpenDeleteBottomSheetClick(false))
                    showMessage("Ошибка очистки базы")
                }
            }
        }
    }

    private var exportJob: Job? = null

    private fun shapeExportDatabase() {
        val text = getState().backupDataText ?: return
        event(EventFile.FileUri(text))
        AppMetrica.reportEvent("Экспорт базы данных через отправку")
    }

    fun exportFailed() {
        sendIntent(SettingsIntent.OpenExportBottomSheetClick(false))
        showMessage("Не удалось выгрузить резервную копию. Повторите попытку.")
    }

    private fun createDatabaseForUploading(isOpenExportBottomSheet: Boolean) {
        exportJob?.cancel()
        if (!isOpenExportBottomSheet) return
        exportJob = viewModelScope.launch {
            val json = try {
                buildExport()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                ensureActive()
                exportFailed()
                return@launch
            }
            ensureActive()
            updateState { state -> state.copy(backupDataText = json) }
            AppMetrica.reportEvent("Экспорт базы данных в фаил")
        }
    }

    private suspend fun buildExport(): String =
        withContext(Dispatchers.IO) {
            // Готовность и списание меняют сразу несколько таблиц. Читаем их одним снимком.
            val warehouseBackup = database.withTransaction {
                BackupData(
                    version = 1,
                    projectTable = projectRepository.getAllProjectTableForExport().first(),
                    addTable = addRepository.getAllAddTableForExport().first(),
                    saleTable = saleRepository.getAllSaleTableForExport().first(),
                    expensesAnimal = expensesAnimalRepository.getAllExpensesAnimalTableForExport().first(),
                    writeOff = writeOffRepository.getAllWriteOffTableForExport().first(),
                    expensesTable = expensesRepository.getAllExpensesTableForExport().first(),
                    recyclingTable = recyclingRepository.getAllRecyclingForExport().first(),
                    recyclingProductTable = recyclingRepository.getAllRecyclingProductsForExport().first(),
                    recyclingInterruptionTable = recyclingRepository.getAllRecyclingInterruptionsForExport().first(),
                    feed = database.feedDao().exportFeed(),
                )
            }
            val settingsTable = settingsRepository.getAllSettingsTableForExport().first()
            val timeNotificationProjectTable =
                timeNotificationProjectRepository.getAllTimeNotificationTableForExport().first()

            val noteTable = noteRepository.getAllNoteTableForExport().first()

            val templateTable = templateRepository.getAllAddTemplateTableForExport().first()

            val animalHerdTable = animalHerdRepository.getAllForExport().first()
            val animalTable = animalRepository.getAllAnimalTableForExport().first()
            val animalCountTable = animalCountRepository.getAllAnimalCountTableForExport().first()
            val animalWeightTable =
                animalWeightRepository.getAllAnimalWeightTableForExport().first()
            val animalSizeTable = animalSizeRepository.getAllAnimalSizeTableForExport().first()
            val animalVaccinationTable =
                animalVaccinationRepository.getAllAnimalVaccinationTableForExport().first()
            val animalPregnancyTable = animalPregnancyRepository.getAllForExport().first()
            val animalPregnancyNoteTable = animalPregnancyRepository.getAllNotesForExport().first()

            val incubatorTable = incubatorTableRepository.getAllIncubatorTableForExport().first()
            val bookmarkTable = bookmarkRepository.getAllBookmarkTableForExport().first()
            val timeNotificationIncubatorTable =
                timeNotificationIncubatorRepository.getAllTimeNotificationTableForExport().first()
            val incubatorParameters =
                incubatorParametersRepository.getAllIncubatorParameterTableForExport().first()
            val profileTable = profileRepository.getAllProfileTableForExport().first()
            val appSettingsTable = appSettingsRepository.getAllAppSettingsTableForExport().first()
            val crm = crmBackupRepository.export()
            val todo = todoBackupRepository.export()
            val calendar = calendarBackupRepository.export()

            val backupData = warehouseBackup.copy(
                projectTable = warehouseBackup.projectTable.map { project ->
                    val base64 = project.imagePath?.let { path ->
                        val file = File(path)
                        if (file.exists()) {
                            val bytes = file.readBytes()
                            Base64.encodeToString(bytes, Base64.DEFAULT)
                        } else null
                    }
                    project.copy(
                        imagePath = base64 // может быть null — это нормально
                    )
                },
                settingsTable = settingsTable,
                timeNotificationProjectTable = timeNotificationProjectTable,
                noteTable = noteTable,
                templateTable = templateTable,
                animalHerdTable = animalHerdTable.map { herd ->
                    herd.copy(imagePath = herd.imagePath?.let(::encodeImage))
                },
                animalTable = animalTable.map { project ->
                    val base64 = project.imagePath?.let { path ->
                        val file = File(path)
                        if (file.exists()) {
                            val bytes = file.readBytes()
                            Base64.encodeToString(bytes, Base64.DEFAULT)
                        } else null
                    }
                    project.copy(
                        imagePath = base64 // может быть null — это нормально
                    )
                },
                animalCountTable = animalCountTable,
                animalWeightTable = animalWeightTable,
                animalSizeTable = animalSizeTable,
                animalVaccinationTable = animalVaccinationTable,
                animalPregnancyTable = animalPregnancyTable,
                animalPregnancyNoteTable = animalPregnancyNoteTable,
                incubatorTable = incubatorTable,
                bookmarkTable = bookmarkTable,
                incubatorParameters = incubatorParameters,
                timeNotificationIncubatorTable = timeNotificationIncubatorTable,
                profileTable = profileTable,
                appSettingsTable = appSettingsTable,
                crm = crm,
                todo = todo,
                calendar = calendar,
            )
            Json.encodeToString(backupData)
        }

    private fun setAllData(value: String?, context: Context) {
        viewModelScope.launch {
            sendIntent(SettingsIntent.OpenImportBottomSheetClick(false))
            if (value == null) {
                showMessage("Ошибка файла")
                return@launch
            }

            val backup = try {
                BackupParser.parse(value)
            } catch (e: Exception) {
                showMessage("Ошибка чтения файла")
                return@launch
            }
            try {
                workManagerRepository.cancelAllNotifications()

                val projects = backup.projectTable.map { project ->
                    val newPath = project.imagePath?.let { base64 ->
                        decodeImage(base64, project.id, context)
                    }
                    project.copy(
                        imagePath = newPath
                    )
                }
                val projectIds = projects.map { it.id }.toSet()
                // После замены проектов старые записи из других БД не должны перейти
                // к проектам с теми же номерами. Каждая база заменяется независимо.
                require(projects.size == projectIds.size && projectIds.all { it > 0 })
                val failed = withContext(NonCancellable + Dispatchers.IO) {
                    projectRestore.guard.restore { markPending ->
                        database.withTransaction {
                            projectRepository.clearAndInsertProjectTableForImport(projects)
                            settingsRepository.clearAndInsertSettingsTableForImport(backup.settingsTable)
                            timeNotificationProjectRepository.clearAndInsertTimeNotificationTableForImport(
                                backup.timeNotificationProjectTable
                            )
                            // Сборные группы — раньше животных: на них ссылается animal_table.herd_id
                            val herds = backup.animalHerdTable
                                .normalizedHerdsForImport(projectIds = backup.projectTable.map { it.id }.toSet())
                                .map { herd ->
                                herd.copy(imagePath = herd.imagePath?.let { base64 ->
                                    decodeImage(base64 = base64, herd.id, context, prefix = "herd")
                                })
                            }
                            animalHerdRepository.clearAndInsertForImport(herds)
                            animalRepository.clearAndInsertAnimalTableForImport(backup.animalTable.map { animalTable ->
                                val newPath = animalTable.imagePath?.let { base64 ->
                                    decodeImage(base64 = base64, animalTable.id, context)
                                }
                                animalTable.copy(
                                    imagePath = newPath
                                )
                            }, herds)

                            noteRepository.clearAndInsertNoteTableForImport(backup.noteTable)

                            templateRepository.clearAndInsertAddTemplateTableForImport(backup.templateTable)

                            // Метка несуществующей сборной группы нарушила бы FK — запись остаётся вне группы
                            val herdIds = herds.map { it.id }.toSet()
                            animalCountRepository.clearAndInsertAnimalCountTableForImport(
                                backup.animalCountTable.map { count ->
                                    if (count.herdId != null && count.herdId !in herdIds) count.copy(herdId = null) else count
                                }
                            )
                            animalWeightRepository.clearAndInsertAnimalWeightTableForImport(backup.animalWeightTable)
                            animalSizeRepository.clearAndInsertAnimalSizeTableForImport(backup.animalSizeTable)
                            animalVaccinationRepository.clearAndInsertAnimalVaccinationTableForImport(backup.animalVaccinationTable)
                            // Только после животных: их пересоздание каскадно удаляет беременности
                            val pregnancies = backup.animalPregnancyTable.normalizedForImport(
                                animals = backup.animalTable,
                                projectIds = backup.projectTable.map { it.id }.toSet()
                            )
                            animalPregnancyRepository.clearAndInsertForImport(pregnancies)
                            // Заметки — после беременностей (каскад) и только к уцелевшим
                            animalPregnancyRepository.clearAndInsertNotesForImport(
                                backup.animalPregnancyNoteTable.normalizedNotesForImport(
                                    pregnancyIds = pregnancies.map { it.id }.toSet()
                                )
                            )

                            // Движения склада и выданные порции должны появиться одновременно, после поголовья.
                            addRepository.clearAndInsertAddTableForImport(backup.addTable)
                            saleRepository.clearAndInsertSaleTableForImport(backup.saleTable)
                            writeOffRepository.clearAndInsertWriteOffTableForImport(backup.writeOff)
                            recyclingRepository.clearAndInsertRecyclingForImport(
                                backup.recyclingTable,
                                backup.recyclingProductTable,
                                backup.recyclingInterruptionTable
                            )
                            expensesRepository.clearAndInsertExpensesTableForImport(backup.expensesTable)
                            expensesAnimalRepository.clearAndInsertExpensesAnimalTableForImport(backup.expensesAnimal)
                            database.feedDao().restoreFeed(backup.feed)

                            incubatorTableRepository.clearAndInsertIncubatorTableForImport(backup.incubatorTable)
                            bookmarkRepository.clearAndInsertBookmarkTableForImport(backup.bookmarkTable)
                            incubatorParametersRepository.clearAndInsertIncubatorParametersTableForImport(backup.incubatorParameters)
                            timeNotificationIncubatorRepository.clearAndInsertTimeNotificationTableForImport(
                                backup.timeNotificationIncubatorTable
                            )

                            profileRepository.clearAndInsertProfileTableForImport(backup.profileTable)
                            appSettingsRepository.clearAndInsertAppSettingsTableForImport(backup.appSettingsTable.map {
                                it.copy(
                                    currentVersionApp = BuildConfig.VERSION_NAME,
                                    deviceId = it.deviceId.ifBlank { UUID.randomUUID().toString() }
                                )
                            })
                            markPending()
                        }
                        // Пока прежняя история не очищена, открывать заменённые проекты нельзя.
                        chatMemory.clearAll()
                        updateSeparateDatabases(
                            calendar = {
                                replaceOrClear(calendarBackupRepository::clearAll) {
                                    calendarBackupRepository.import(backup.calendar, projectIds)
                                }
                            },
                            crm = {
                                replaceOrClear(crmBackupRepository::clearAll) {
                                    crmBackupRepository.import(backup.crm ?: DomainCrmBackup(), projectIds)
                                }
                            },
                            todo = {
                                replaceOrClear(todoBackupRepository::clearAll) {
                                    todoBackupRepository.import(backup.todo ?: DomainTodoBackup(), projectIds)
                                }
                            },
                        )
                    }
                }
                // Напоминания старых беременностей сняты, новые — по импортированным данным
                pregnancyReminderScheduler.resetAfterImport()
                feedRepository.refresh()
                // cancelAllNotifications cancels all jobs. The restored next time may
                // equal the previous one, so the observer may not see a change.
                FeedWorker.enqueue(context.applicationContext, feedRepository.nextTime())
                launchNotification()
                if (failed.isNotEmpty()) {
                    showMessage("Импорт выполнен частично. Не удалось восстановить разделы ${failed.joinToString()}.")
                    return@launch
                }
                showMessage("Импорт прошел успешно")
                AppMetrica.reportEvent("Импорт базы данных")
                return@launch
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage("Ошибка при импорте базы данных!\nОбратитесь в службу поддержки.")
                Log.i("error", "setAllData: $e")
            }
        }
    }

    /** Фото для бэкапа: содержимое файла в base64; файла нет — null. */
    private fun encodeImage(path: String): String? {
        val file = File(path)
        return if (file.exists()) Base64.encodeToString(file.readBytes(), Base64.DEFAULT) else null
    }

    /** [prefix] разводит файлы таблиц с пересекающимися id (животное и сборная группа). */
    private fun decodeImage(base64: String, id: Long, context: Context, prefix: String = "project"): String? {
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val file = File(
                context.filesDir,
                "${prefix}_${System.currentTimeMillis()}_${id}.jpg"
            )
            file.writeBytes(bytes)
            file.absolutePath

        } catch (e: Exception) {
            null
        }
    }

    private suspend fun launchNotification() {
        launchNotificationForIncubator()
        launchNotificationForProject()
    }

    suspend fun launchNotificationForIncubator() {
        val timeNotificationList =
            timeNotificationIncubatorRepository.getTimeNotificationInAllActiveBookmark().first()
        if (timeNotificationList.isNotEmpty()) {
            timeNotificationList.forEach { item ->
                workManagerRepository.scheduleReminderIncubator(
                    name = item.nameBookmark,
                    time = item.time,
                    bookmarkId = item.bookmarkId,
                    note = item.note,
                    projectId = item.projectId
                )
            }
            showMessage("Уведомления у инкубатора перезапущены")
        }
    }

    suspend fun launchNotificationForProject() {
        val timeNotificationList =
            timeNotificationProjectRepository.getTimeNotificationInAllActiveProject().first()
        if (timeNotificationList.isNotEmpty()) {
            timeNotificationList.forEach { item ->
                workManagerRepository.scheduleReminderProject(
                    name = item.nameProject,
                    time = item.time,
                    note = item.note,
                    projectId = item.projectId
                )
            }
            showMessage("Уведомления у проекта перезапущены")
        }
    }
}
