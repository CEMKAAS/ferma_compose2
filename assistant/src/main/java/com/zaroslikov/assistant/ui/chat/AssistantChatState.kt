package com.zaroslikov.assistant.ui.chat

import com.zaroslikov.assistant.model.ActionStatus
import com.zaroslikov.assistant.model.ChatMessage
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.speech.SpeechState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

/** Поля шторки «Изменить» для карточки действия. Все значения — строки полей ввода. */
data class ActionEditForm(
    val messageId: Long,
    val command: ParsedCommand.Write,
    val title: String = "",
    val count: String = "",
    /** Единица количества; для животных — всегда головы. */
    val unitSuffix: com.zaroslikov.domain.models.enums.Suffix = com.zaroslikov.domain.models.enums.Suffix.PIECES,
    val unitLabel: String = "",
    val price: String = "",
    /** true — [price] это цена за единицу, false — сумма. */
    val priceIsPerUnit: Boolean = true,
    val buyer: String = "",
    val category: String = "",
    val animalName: String = "",
    val animalType: String = "",
    val date: String = "",
    val note: String = "",
    val currencyLabel: String? = null
)

private val editDateFormat = DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)

internal fun ActionEditForm.parsedDate(): LocalDate? = try {
    LocalDate.parse(date.trim(), editDateFormat)
} catch (_: DateTimeParseException) {
    null
}

internal val basicSuggestions = listOf("Продукция", "Продажа", "Покупка")

data class AssistantChatState(
    val isLoading: Boolean = true,
    val projectTitle: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    /** Помощник «думает» (запрос к БД) — индикатор печати. */
    val isThinking: Boolean = false,
    val speech: SpeechState = SpeechState.Idle,
    val speechAvailable: Boolean = false,
    val voiceDialog: VoiceDialogState = VoiceDialogState.OFF,
    val editForm: ActionEditForm? = null,
    val showMenu: Boolean = false,
    val showClearDialog: Boolean = false,
    val basicTrial: Boolean = false
) {
    val canChangeTrial: Boolean
        get() = !isLoading && !isThinking && editForm == null && messages.none {
            it.action?.status == ActionStatus.SAVING || it.action?.status == ActionStatus.UNDOING
        }

    /** Только эту карточку можно подтвердить кнопкой или изменить. */
    val pendingMessageId: Long?
        get() = messages.lastOrNull { it.action?.status == ActionStatus.PENDING }?.id
}
