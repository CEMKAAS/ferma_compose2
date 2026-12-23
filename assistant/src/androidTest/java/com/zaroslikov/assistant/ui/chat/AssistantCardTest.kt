package com.zaroslikov.assistant.ui.chat

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.Process
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.engine.AnalyticsService
import androidx.room.Room
import com.zaroslikov.assistant.data.history.ChatMemory
import com.zaroslikov.assistant.data.history.HistoryDatabase
import com.zaroslikov.assistant.engine.CommandExecutor
import com.zaroslikov.assistant.engine.RecordReader
import com.zaroslikov.crm.data.room.database.CrmDatabase
import com.zaroslikov.crm.data.room.repository.CrmClientRepositoryImpl
import com.zaroslikov.crm.data.room.repository.CrmOperationRepositoryImpl
import com.zaroslikov.crm.domain.model.CrmInteractionType
import com.zaroslikov.crm.domain.model.DomainCrmClient
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.repository.FarmOperationRepositoryImpl
import com.zaroslikov.data.room.repository.NoteRepositoryImpl
import com.zaroslikov.data.room.table.ferma.NoteTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.data.room.table.project.SettingsTable
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.zaroslikov.assistant.engine.ProjectContext
import com.zaroslikov.assistant.engine.ProjectContextSource
import com.zaroslikov.assistant.engine.RuleBasedAssistantEngine
import com.zaroslikov.assistant.model.ActionStatus
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.speech.SpeechInput
import com.zaroslikov.assistant.speech.SpeechState
import com.zaroslikov.assistant.ui.navigation.AssistantDestination
import com.zaroslikov.domain.models.enums.Suffix
import java.lang.reflect.Proxy
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test

class AssistantCardTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var vm: AssistantChatViewModel
    private val history = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, HistoryDatabase::class.java
    ).build()

    @After fun closeHistory() = history.close()

    @Test
    fun chatRecoversAfterWriterProcessDiesWithoutAnotherInsert() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "receipt-test-${UUID.randomUUID()}.db"
        runWriterProcess(context, name)
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            val repo = FarmOperationRepositoryImpl(db)
            val receipt = runBlocking { repo.unreported(42).single() }
            assertEquals("before-death", receipt.operationId)
            val engine = RuleBasedAssistantEngine(AnalyticsService(
                unused(), unused(), unused(), unused(), unused(), unused(), unused()
            ))
            compose.runOnUiThread {
                vm = AssistantChatViewModel(
                    SavedStateHandle(mapOf(AssistantDestination.itemIdPT to 42L)), engine, CommandExecutor(repo),
                    ProjectContextSource { ProjectContext(it, "Ферма", Suffix.RUBLE, NluContext()) }, NoSpeech,
                    ChatMemory(history.history())
                )
            }
            compose.setContent { AssistantChatScreen(navigateBack = {}, viewModel = vm) }
            compose.waitUntil(10_000) { vm.state.value.messages.any { it.text.contains("По журналу") } }
            compose.onNodeWithText("По журналу сохранена запись «продукция №${receipt.addId}».").assertIsDisplayed()
            compose.waitUntil(10_000) { vm.state.value.messages.none { it.receiptId != null } }
            runBlocking {
                assertTrue(repo.unreported(42).isEmpty())
                assertEquals(receipt, repo.receipt(42, receipt.operationId))
                assertEquals(receipt.addId, db.addDao().getAllAddTableForExport().first().single().id)
            }
            assertTrue(vm.state.value.messages.none { it.action != null })
        } finally {
            if (::vm.isInitialized) vm.viewModelScope.cancel()
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun correctedSaleNeedsSaveAndUndoButtons() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("assistant_prefs", Context.MODE_PRIVATE)
        val previous = prefs.all["auto_confirm"] as Boolean?
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val repo = FarmOperationRepositoryImpl(db)
        fun sales() = runBlocking { db.saleDao().getAllSaleItems(42L).first() }
        fun operations() = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM farm_operation_table").use {
            check(it.moveToFirst())
            it.getInt(0)
        }
        val project = ProjectContext(42L, "Учебная ферма", Suffix.RUBLE, NluContext(
            productTitles = listOf(KnownProduct("Яйца", Suffix.PIECES)),
            today = LocalDate.now()
        ))
        val engine = RuleBasedAssistantEngine(AnalyticsService(
            unused(), unused(), unused(), unused(), unused(), unused(), unused()
        ))
        try {
            runBlocking {
                db.projectDao().insertProject(ProjectTable(42L, project.projectTitle, "", "", true, false, null, null))
                db.settingsDao().insertSettings(SettingsTable(1, Suffix.RUBLE, Suffix.KILOGRAM, Suffix.LITERS, Suffix.METERS, 42))
                db.addDao().insertAllAddTable(listOf(AddTable(
                    title = "Яйца", count = 20.0, countSuffix = Suffix.PIECES, price = 0.0, priceSuffix = Suffix.RUBLE,
                    day = 1, month = 1, year = 2024, category = null, animalId = null, note = "", idPT = 42
                )))
            }
            assertTrue(prefs.edit().putBoolean("auto_confirm", true).commit())
            compose.runOnUiThread {
                vm = AssistantChatViewModel(
                    SavedStateHandle(mapOf(AssistantDestination.itemIdPT to project.idPT)),
                    engine, CommandExecutor(repo), ProjectContextSource { project }, NoSpeech, ChatMemory(history.history())
                )
            }
            compose.setContent { AssistantChatScreen(navigateBack = {}, viewModel = vm) }
            compose.waitUntil(10_000) { !vm.state.value.isLoading }

            fun send(text: String) {
                val oldId = vm.state.value.pendingMessageId
                compose.onNode(hasSetTextAction()).performTextReplacement(text)
                compose.onNodeWithContentDescription("Отправить").performClick()
                compose.waitUntil(10_000) {
                    val state = vm.state.value
                    !state.isThinking && state.pendingMessageId != null && state.pendingMessageId != oldId
                }
                // Состояние уже обновлено, а новая карточка ещё может быть за краем списка.
                compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Записать"))
                compose.onNodeWithText("Записать").assertIsDisplayed()
                assertTrue(sales().isEmpty())
                assertEquals(0, operations())
            }

            send("Продал 10 яиц по 12 рублей")
            compose.onNodeWithText("120 ₽").performScrollTo().assertIsDisplayed()
            val original = requireNotNull(vm.state.value.pendingMessageId)
            compose.onNode(hasSetTextAction()).performTextReplacement("Ещё купил зерно за 700 рублей")
            compose.onNodeWithContentDescription("Отправить").performClick()
            compose.waitUntil(10_000) {
                !vm.state.value.isThinking && vm.state.value.pendingMessageId == null
            }
            val choice = hasText("Оставь первую карточку", substring = true)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(choice)
            compose.onNode(choice).assertIsDisplayed()
            compose.runOnIdle { vm.onIntent(AssistantChatIntent.ConfirmCard(original)) }
            assertTrue(sales().isEmpty())
            send("Оставь первую карточку")
            send("Нет, 12 за все")
            send("Да")
            compose.onAllNodesWithText("1,2 ₽").onLast().performScrollTo().assertIsDisplayed()
            val current = vm.state.value.messages.last().action!!
            assertEquals("12 ₽", current.rows.single { it.label == "Сумма" }.value)
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            context.openFileOutput("corrected-card.png", Context.MODE_PRIVATE).use {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }

            compose.onNodeWithText("Записать").performScrollTo().performClick()
            compose.waitUntil(10_000) { vm.state.value.messages.any { it.action?.status == ActionStatus.SAVED } }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Отменить запись"))
            compose.onNodeWithText("Отменить запись").assertIsDisplayed()
            val sale = sales().single()
            assertEquals("Яйца", sale.title)
            assertEquals(10.0, sale.count, 0.0)
            assertEquals(Suffix.PIECES, sale.countSuffix)
            assertEquals(12.0, sale.priceAll!!, 0.0)
            assertEquals(1.2, sale.price, 0.0)
            assertEquals(ProductOrigin.ADD, sale.productOrigin)
            assertEquals(1, operations())
            compose.onNodeWithText("Отменить запись").performClick()
            compose.waitUntil(10_000) { vm.state.value.messages.any { it.action?.status == ActionStatus.UNDONE } }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Запись удалена"))
            compose.onNodeWithText("Запись удалена").assertIsDisplayed()
            assertTrue(sales().isEmpty())
            assertEquals(2, operations())
            compose.waitUntil(10_000) { vm.state.value.messages.none { it.receiptId != null } }
            assertTrue(runBlocking { repo.unreported(42L) }.isEmpty())
        } finally {
            val edit = prefs.edit()
            if (previous == null) edit.remove("auto_confirm") else edit.putBoolean("auto_confirm", previous)
            assertTrue(edit.commit())
            if (::vm.isInitialized) vm.viewModelScope.cancel()
            db.close()
        }
    }

    @Test
    fun createNoteNeedsButtonAndUndoRemovesIt() = checkNote(
        "добавь заметку Посев: проверить всходы", "проверить всходы"
    )

    @Test
    fun editNoteNeedsButtonAndUndoRestoresOriginal() = checkNote(
        "измени заметку №1: полить грядки", "полить грядки", existing = true
    )

    @Test
    fun deleteNoteNeedsButtonAndUndoRestoresOriginal() = checkNote(
        "удали заметку №1", "проверить всходы", existing = true, delete = true
    )

    @Test
    fun clientNoteNeedsButtonAndUndoOnlyChangesCrm() = checkNote(
        "заметка клиенту Иванов: перезвонить", "перезвонить", client = true
    )

    private fun checkNote(
        request: String,
        content: String,
        existing: Boolean = false,
        delete: Boolean = false,
        client: Boolean = false
    ) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val crm = Room.inMemoryDatabaseBuilder(context, CrmDatabase::class.java).build()
        val repo = FarmOperationRepositoryImpl(db)
        val clients = CrmClientRepositoryImpl(crm, crm.crmClientDao())
        val crmRepo = CrmOperationRepositoryImpl(crm)
        val reader = RecordReader(
            NoteRepositoryImpl(db.noteDao()), clients, unused(), crmRepo,
            unused(), unused(), unused(), unused()
        )
        val project = ProjectContext(42, "Ферма", Suffix.RUBLE, NluContext(today = LocalDate.now()))
        val original = NoteTable(1, "Посев", "проверить всходы", "10.10.2025", 42)
        val button = if (delete) "Удалить" else "Записать"

        fun notes() = runBlocking { db.noteDao().getAllNote(42).first() }
        fun interactions() = runBlocking { crmRepo.getForActiveClient(42, 7, 5) }
        fun assertJournals(count: Int) {
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM farm_operation_table").use {
                check(it.moveToFirst())
                assertEquals(if (client) 0 else count, it.getInt(0))
            }
            crm.openHelper.readableDatabase.query("SELECT COUNT(*) FROM crm_operation_table").use {
                check(it.moveToFirst())
                assertEquals(if (client) count else 0, it.getInt(0))
            }
        }
        fun assertOriginal() {
            assertEquals(if (existing) listOf(original) else emptyList(), notes())
            assertTrue(interactions().isEmpty())
        }
        fun show(label: String) {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label))
            compose.onNodeWithText(label).assertIsDisplayed()
        }
        fun preview(text: String) {
            val before = vm.state.value.pendingMessageId
            compose.onNode(hasSetTextAction()).performTextReplacement(text)
            compose.onNodeWithContentDescription("Отправить").performClick()
            compose.waitUntil(10_000) {
                val state = vm.state.value
                !state.isThinking && state.pendingMessageId != null && state.pendingMessageId != before
            }
            show(button)
            val state = vm.state.value
            val card = requireNotNull(state.messages.single { it.id == state.pendingMessageId }.action)
            assertEquals(ActionStatus.PENDING, card.status)
            assertTrue(card.rows.any { it.value.contains(content) })
            assertTrue(card.rows.any { it.value == if (client) "Иванов №7" else "Посев" })
            assertOriginal()
            assertJournals(0)
        }

        try {
            runBlocking {
                db.projectDao().insertProject(ProjectTable(42, project.projectTitle, "", "", true, false, null, null))
                db.settingsDao().insertSettings(SettingsTable(1, Suffix.RUBLE, Suffix.KILOGRAM, Suffix.LITERS, Suffix.METERS, 42))
                if (existing) db.noteDao().insertNote(original)
                clients.insertClient(DomainCrmClient(
                    id = 7, idPT = 42, name = "Иванов", salesKey = "Иванов", createdDate = "2025-10-10"
                ))
            }
            val engine = RuleBasedAssistantEngine(AnalyticsService(
                unused(), unused(), unused(), unused(), unused(), unused(), unused()
            ))
            compose.runOnUiThread {
                vm = AssistantChatViewModel(
                    SavedStateHandle(mapOf(AssistantDestination.itemIdPT to project.idPT)),
                    engine, CommandExecutor(repo, reader, crmRepo), ProjectContextSource { project }, NoSpeech,
                    ChatMemory(history.history())
                )
            }
            compose.setContent { AssistantChatScreen(navigateBack = {}, viewModel = vm) }
            compose.waitUntil(10_000) { !vm.state.value.isLoading }
            preview(request)
            preview("Да")
            compose.onNodeWithText(button).performClick()
            compose.waitUntil(10_000) { vm.state.value.messages.any { it.action?.status == ActionStatus.SAVED } }
            show("Отменить запись")
            assertJournals(1)
            if (client) {
                assertTrue(notes().isEmpty())
                val interaction = interactions().single()
                assertEquals(CrmInteractionType.NOTE, interaction.type)
                assertEquals(content, interaction.note)
                assertEquals(7L, interaction.clientId)
            } else {
                assertTrue(interactions().isEmpty())
                if (delete) assertTrue(notes().isEmpty()) else {
                    val saved = notes().single()
                    assertEquals(1L, saved.id)
                    assertEquals("Посев", saved.title)
                    assertEquals(content, saved.note)
                }
            }
            compose.onNodeWithText("Отменить запись").performClick()
            compose.waitUntil(10_000) { vm.state.value.messages.any { it.action?.status == ActionStatus.UNDONE } }
            assertOriginal()
            assertJournals(2)
            compose.waitUntil(10_000) { vm.state.value.messages.none { it.receiptId != null } }
            runBlocking {
                assertTrue(repo.unreported(42).isEmpty())
                assertTrue(crmRepo.unreported(42).isEmpty())
            }
        } finally {
            if (::vm.isInitialized) vm.viewModelScope.cancel()
            crm.close()
            db.close()
        }
    }

}

internal object NoSpeech : SpeechInput {
    override val state = MutableStateFlow<SpeechState>(SpeechState.Idle)
    override fun isAvailable() = false
    override fun start() = error("Микрофон не используется")
    override fun stop() = Unit
    override fun cancel() = Unit
    override fun consume() = Unit
    override fun release() = Unit
}

// В диалоге продажи нет запросов аналитики. Обращение к любому репозиторию — ошибка.
internal inline fun <reified T> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        error("Неожиданный вызов ${method.name}")
    } as T

internal fun runWriterProcess(context: Context, name: String, withHistory: Boolean = false) {
    val connected = CompletableDeferred<IBinder>()
    val died = CompletableDeferred<Unit>()
    val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            connected.complete(binder)
        }
        override fun onServiceDisconnected(name: ComponentName) {
            died.complete(Unit)
        }
    }
    val intent = Intent(context, ReceiptWriterService::class.java)
        .putExtra("database", name).putExtra("readerPid", Process.myPid()).putExtra("history", withHistory)
    assertTrue(context.bindService(intent, connection, Context.BIND_AUTO_CREATE))
    try {
        runBlocking {
            withTimeout(20_000) {
                Messenger(connected.await()).send(Message.obtain())
                died.await()
            }
        }
    } finally {
        context.unbindService(connection)
    }
}
