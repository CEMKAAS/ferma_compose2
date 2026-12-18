package com.zaroslikov.assistant.ui.chat

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.R
import com.zaroslikov.assistant.data.history.ChatMemory
import com.zaroslikov.assistant.data.history.HistoryDatabase
import com.zaroslikov.assistant.data.packs.AndroidPackManager
import com.zaroslikov.assistant.data.packs.PackModule
import com.zaroslikov.assistant.engine.AnalyticsService
import com.zaroslikov.assistant.engine.CommandExecutor
import com.zaroslikov.assistant.engine.ProjectContext
import com.zaroslikov.assistant.engine.ProjectContextSource
import com.zaroslikov.assistant.engine.RuleBasedAssistantEngine
import com.zaroslikov.assistant.model.ChatAuthor
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.speech.replayVoice
import com.zaroslikov.assistant.speech.AndroidSpeechOutput
import com.zaroslikov.assistant.speech.AssistantVoice
import com.zaroslikov.assistant.speech.VoiceSettings
import com.zaroslikov.assistant.speech.SpeechOutput
import com.zaroslikov.assistant.speech.VoiceProfile
import com.zaroslikov.assistant.speech.SpeechErrorKind
import com.zaroslikov.assistant.speech.SpeechInput
import com.zaroslikov.assistant.speech.SpeechState
import com.zaroslikov.assistant.ui.navigation.AssistantDestination
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.repository.FarmOperationRepositoryImpl
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.data.room.table.project.SettingsTable
import com.zaroslikov.domain.models.enums.Suffix
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

class VoiceChatTest {
    @get:Rule val compose = createComposeRule()

    @Test fun missingPacksCancellationAndFinalText() = runChat(dialog = false)

    @Test fun dialogSpeaksPreviewAndReceiptBetweenInputTurns() = runChat(dialog = true)

    private fun runChat(dialog: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val history = Room.inMemoryDatabaseBuilder(context, HistoryDatabase::class.java).build()
        val farm = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        runBlocking {
            farm.projectDao().insertProject(ProjectTable(42L, "Ферма", "", "", true, false, null, null))
            farm.settingsDao().insertSettings(SettingsTable(1, Suffix.RUBLE, Suffix.KILOGRAM, Suffix.LITERS, Suffix.METERS, 42))
            farm.addDao().insertAllAddTable(listOf(AddTable(
                title = "Яйца", count = 20.0, countSuffix = Suffix.PIECES, price = 0.0, priceSuffix = Suffix.RUBLE,
                day = 1, month = 1, year = 2024, category = null, animalId = null, note = "", idPT = 42
            )))
        }
        val voice = object : SpeechInput {
            override val state = MutableStateFlow<SpeechState>(SpeechState.Idle)
            override fun isAvailable() = true
            override fun start() { state.value = SpeechState.Preparing }
            override fun stop() { state.value = SpeechState.Recognizing }
            override fun cancel() = consume()
            override fun consume() { state.value = SpeechState.Idle }
            override fun release() = consume()
        }
        val root = context.noBackupFilesDir.resolve("dialog-test-" + UUID.randomUUID())
        val packs = AndroidPackManager(context, root)
        val settings = VoiceSettings(context)
        val previous = settings.selected
        val speaker = AndroidSpeechOutput(context, PackModule.access(packs))
        val played = mutableListOf<String>()
        val output = object : SpeechOutput by speaker {
            override suspend fun speak(text: String) {
                assertEquals(SpeechState.Idle, voice.state.value)
                speaker.speak(text)
                assertEquals(SpeechState.Idle, voice.state.value)
                played.add(text)
            }
        }
        val vm = compose.runOnIdle {
            AssistantChatViewModel(
                SavedStateHandle(mapOf(AssistantDestination.itemIdPT to 42L)),
                RuleBasedAssistantEngine(AnalyticsService(
                    unused(), unused(), unused(), unused(), unused(), unused(), unused()
                )),
                CommandExecutor(FarmOperationRepositoryImpl(farm)),
                ProjectContextSource {
                    ProjectContext(it, "Ферма", Suffix.RUBLE, NluContext(
                        productTitles = listOf(KnownProduct("Яйца", Suffix.PIECES))
                    ))
                },
                voice, ChatMemory(history.history()), output
            )
        }
        try {
            compose.setContent { AssistantChatScreen(navigateBack = {}, viewModel = vm) }
            compose.waitUntil(10_000) { !vm.state.value.isLoading }
            fun mic() = compose.onNodeWithContentDescription(context.getString(R.string.assistant_mic)).performClick()
            fun show(id: Int) = compose.onNodeWithText(context.getString(id)).assertIsDisplayed()
            if (dialog) {
                settings.selected = AssistantVoice.IRINA
                compose.onNodeWithContentDescription(context.getString(R.string.assistant_menu)).performClick()
                compose.onNodeWithText(context.getString(R.string.assistant_voice_dialog)).performClick()
                compose.waitUntil(30_000) { voice.state.value == SpeechState.Preparing }
                compose.runOnIdle { voice.state.value = SpeechState.Result("Продал 10 яиц по 12 рублей") }
                compose.waitUntil(10_000) { vm.state.value.voiceDialog == VoiceDialogState.SPEAKING }
                show(R.string.assistant_voice_speaking)
                val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
                context.cacheDir.resolve("dialog.png").outputStream().use {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                compose.waitUntil(60_000) { voice.state.value == SpeechState.Preparing }
                compose.runOnIdle { assertTrue(played.single().contains("кнопку")) }
                assertTrue(runBlocking { farm.saleDao().getAllSaleItems(42L).first() }.isEmpty())
                compose.onNodeWithText("Записать").performScrollTo().performClick()
                compose.waitUntil(60_000) {
                    vm.state.value.messages.last().operationId != null && voice.state.value == SpeechState.Preparing
                }
                compose.runOnIdle { assertEquals("Изменения сохранены.", played[1]) }
                assertEquals(listOf(VoiceProfile.FEMALE_TTS_ID), runBlocking { packs.list().map { it.packId } })
                assertEquals(1, runBlocking { farm.saleDao().getAllSaleItems(42L).first() }.size)
                show(R.string.assistant_voice_end).performClick()
                compose.runOnIdle { assertEquals(SpeechState.Idle, voice.state.value) }
                return
            }
            mic()
            show(R.string.assistant_preparing)
            compose.runOnIdle { voice.state.value = SpeechState.Error(SpeechErrorKind.ASR_PACK) }
            show(R.string.assistant_need_asr)
            show(R.string.assistant_retry_mic).performClick()
            show(R.string.assistant_preparing)
            compose.runOnIdle { voice.state.value = SpeechState.Error(SpeechErrorKind.NO_PERMISSION) }
            show(R.string.assistant_allow_mic)
            show(R.string.assistant_pack_close).performClick()
            mic()
            compose.runOnIdle { voice.state.value = SpeechState.Listening() }
            show(R.string.assistant_listening)
            show(R.string.assistant_cancel).performClick()
            compose.runOnIdle { assertEquals(SpeechState.Idle, voice.state.value) }

            mic()
            compose.runOnIdle { voice.state.value = SpeechState.Listening() }
            compose.onNodeWithContentDescription(context.getString(R.string.assistant_mic_stop)).performClick()
            show(R.string.assistant_recognizing)
            // Дополнительный прогон с синтетическим PCM из локального стенда вместо заданного ответа.
            val sale = InstrumentationRegistry.getArguments().getString("stage10Sale") == "true"
            val text = if (sale) replaySale() else context.getString(R.string.assistant_help_query)
            assertTrue(text.isNotBlank())
            val started = android.os.SystemClock.elapsedRealtime()
            compose.runOnIdle { voice.state.value = SpeechState.Result(text) }
            compose.waitUntil(10_000) {
                val state = vm.state.value
                !state.isThinking && state.messages.any { it.author == ChatAuthor.USER }
            }
            val messages = vm.state.value.messages
            assertEquals(listOf(text), messages.filter { it.author == ChatAuthor.USER }.map { it.text })
            assertEquals(ChatAuthor.ASSISTANT, messages.last().author)
            assertEquals(messages.last().text, false, messages.last().isError)
            if (sale) {
                android.util.Log.i("OfflineVoiceTest", "saleToPreviewMs=${android.os.SystemClock.elapsedRealtime() - started}")
                assertEquals("120 ₽", messages.last().action?.rows?.single { it.label == "Сумма" }?.value)
                compose.onNodeWithText("Записать").performScrollTo().assertIsDisplayed()
                val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
                context.cacheDir.resolve("voice-sale.png").outputStream().use {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                assertTrue(runBlocking { farm.saleDao().getAllSaleItems(42L).first() }.isEmpty())
                farm.openHelper.readableDatabase.query("SELECT COUNT(*) FROM farm_operation_table").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(0, it.getInt(0))
                }
            }
        } finally {
            compose.runOnIdle { vm.onIntent(AssistantChatIntent.StopListening) }
            vm.viewModelScope.cancel()
            settings.selected = previous
            root.deleteRecursively()
            history.close()
            farm.close()
        }
    }

    private fun replaySale(): String = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = context.noBackupFilesDir.resolve("sale-test-" + UUID.randomUUID())
        val packs = AndroidPackManager(context, root)
        val file = context.cacheDir.resolve("stage10-sale.pcm")
        try {
            val bytes = file.readBytes()
            require(bytes.size in 2..(16000 * 2 * 15) && bytes.size % 2 == 0)
            val pcm = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val samples = FloatArray(pcm.limit() + 24000)
            for (i in 0 until pcm.limit()) samples[i + 8000] = pcm.get(i) / 32768f
            val result = replayVoice(PackModule.access(packs), samples)
            assertTrue(result.endpointMs > 0)
            android.util.Log.i("OfflineVoiceTest", "sale openMs=${result.openMs} vadMs=${result.vadMs} " +
                "asrMs=${result.asrMs} endpointMs=${result.endpointMs}")
            result.text
        } finally {
            file.delete()
            root.deleteRecursively()
        }
    }
}
