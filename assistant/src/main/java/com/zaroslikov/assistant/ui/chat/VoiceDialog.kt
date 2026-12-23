package com.zaroslikov.assistant.ui.chat

import com.zaroslikov.assistant.engine.AssistantReply
import com.zaroslikov.assistant.engine.Delivery
import com.zaroslikov.assistant.nlu.MissingSlot
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.speech.SpeechOutput
import com.zaroslikov.assistant.speech.SpeechOutputInterrupted
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

enum class VoiceDialogState {
    OFF, CHECKING, INPUT, WAITING, SPEAKING, FAILED, INTERRUPTED;

    val active get() = this == CHECKING || this == INPUT || this == WAITING || this == SPEAKING
}

/** Управляется из главного потока. Номер хода отсекает поздние ответы после остановки или новой кнопки. */
internal class VoiceDialog(
    private val scope: CoroutineScope,
    private val output: SpeechOutput?,
    private val publish: (VoiceDialogState) -> Unit,
    private val listen: () -> Unit
) {
    private var generation = 0L
    private var worker: Job? = null

    fun start() {
        publish(VoiceDialogState.CHECKING)
        runAudio(++generation, null)
    }

    fun stop() {
        generation++
        worker?.cancel()
        worker = null
        output?.cancel()
        publish(VoiceDialogState.OFF)
    }

    fun waitForReply(): Long {
        stop()
        publish(VoiceDialogState.WAITING)
        return generation
    }

    fun reply(owner: Long?, reply: SpokenReply) {
        if (owner == null || owner != generation) return
        publish(VoiceDialogState.SPEAKING)
        runAudio(owner, reply.text)
    }

    fun endIfWaiting(owner: Long?, state: VoiceDialogState) {
        if (owner == generation && state == VoiceDialogState.WAITING) stop()
    }

    private fun runAudio(owner: Long, text: String?) {
        worker = scope.launch {
            val result = try {
                val engine = checkNotNull(output)
                if (text == null) check(engine.isAvailable() && engine.isReady())
                else engine.speak(text)
                VoiceDialogState.INPUT
            } catch (_: SpeechOutputInterrupted) {
                VoiceDialogState.INTERRUPTED
            } catch (_: Exception) {
                ensureActive()
                VoiceDialogState.FAILED
            } catch (_: LinkageError) {
                VoiceDialogState.FAILED
            }
            ensureActive()
            if (owner != generation) return@launch
            publish(result)
            if (result == VoiceDialogState.INPUT) listen()
        }
    }
}

/** Полный набор реплик для словаря текущего голосового пакета. */
internal enum class SpokenReply(val text: String) {
    PREVIEW("Проверьте карточку. Для подтверждения нажмите кнопку."),
    HELP("Могу записать продукцию, продажи и расходы, показать задачи и ответить на вопросы о хозяйстве."),
    CANCEL("Хорошо."),
    UNKNOWN("Уточните, что записать или показать."),
    TITLE("Назовите товар."),
    COUNT("Назовите количество."),
    PRICE("Назовите цену за единицу или сумму за всё."),
    PRICE_BASIS("Это цена за единицу или за всё?"),
    ANIMAL_TYPE("Какое животное добавить?"),
    ANIMAL_NAME("Как назовём животное?"),
    HEAD_COUNT("Назовите количество голов."),
    UNIT("Уточните единицу измерения."),
    ORIGIN("Товар свой или покупной?"),
    BUYER("Уточните покупателя."),
    ANIMAL("Уточните животное."),
    DATE("Назовите дату."),
    CURRENCY("Назовите сумму в валюте проекта."),
    DETAILS("Проверьте данные в чате."),
    ANALYSIS("Ответ на вопрос смотрите в чате."),
    RESULT("Результат запроса в чате."),
    CLARIFY("Уточните команду. Подробности в чате."),
    UNDONE("Действие отменено."),
    SAVED("Изменения сохранены.")
}

/** Не пересказываем содержимое заметок, имена и поля команд. Озвучиваем только итог локального разбора. */
internal fun AssistantReply.spoken(command: ParsedCommand?): SpokenReply {
    if (action != null) return SpokenReply.PREVIEW
    return when (command) {
        ParsedCommand.Help -> SpokenReply.HELP
        ParsedCommand.Cancel -> SpokenReply.CANCEL
        is ParsedCommand.Unknown -> SpokenReply.UNKNOWN
        is ParsedCommand.Write -> when (command.missingSlot()) {
            MissingSlot.TITLE -> SpokenReply.TITLE
            MissingSlot.COUNT -> SpokenReply.COUNT
            MissingSlot.PRICE -> SpokenReply.PRICE
            MissingSlot.PRICE_BASIS -> SpokenReply.PRICE_BASIS
            MissingSlot.ANIMAL_TYPE -> SpokenReply.ANIMAL_TYPE
            MissingSlot.ANIMAL_NAME -> SpokenReply.ANIMAL_NAME
            MissingSlot.HEAD_COUNT -> SpokenReply.HEAD_COUNT
            MissingSlot.UNIT -> SpokenReply.UNIT
            MissingSlot.ORIGIN -> SpokenReply.ORIGIN
            MissingSlot.BUYER -> SpokenReply.BUYER
            MissingSlot.ANIMAL -> SpokenReply.ANIMAL
            MissingSlot.DATE -> SpokenReply.DATE
            MissingSlot.CURRENCY -> SpokenReply.CURRENCY
            null -> SpokenReply.DETAILS
        }
        is ParsedCommand.Analysis -> SpokenReply.ANALYSIS
        null -> SpokenReply.RESULT
        else -> SpokenReply.CLARIFY
    }
}

// Delivery формируется только после сверки результата с операцией.
internal fun Delivery.spoken(undo: Boolean): SpokenReply = when {
    undo -> SpokenReply.UNDONE
    else -> SpokenReply.SAVED
}
