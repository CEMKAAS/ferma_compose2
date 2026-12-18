package com.zaroslikov.assistant.model

import com.zaroslikov.assistant.core.Command
import com.zaroslikov.assistant.nlu.ParsedCommand

enum class ChatAuthor { USER, ASSISTANT }
enum class Journal(val label: String) {
    FARM("Хозяйство"), CRM("CRM"), TODO("Задачи"), CALENDAR("Календарь")
}

/** Строка карточки: подпись → значение («Количество» → «10 л»). */
data class CardRow(val label: String, val value: String)

/** Статус карточки действия. */
enum class ActionStatus {
    /** Ждёт подтверждения пользователя. */
    PENDING,
    /** Идёт запись в БД — кнопки заблокированы, повторное нажатие игнорируется. */
    SAVING,
    /** Получен подтверждённый результат записи. */
    SAVED,
    /** Нет доступа к журналу после попытки записи или отмены. */
    UNKNOWN,
    /** Идёт удаление записи. */
    UNDOING,
    /** Отменено пользователем. */
    CANCELLED,
    /** Запись удалена кнопкой «Отменить». */
    UNDONE
}

/** Карточка команды записи в чате: распознанные поля + кнопки «Записать / Изменить / Отмена». */
data class ActionCard(
    val command: ParsedCommand.Write?,
    val title: String,
    val rows: List<CardRow>,
    val status: ActionStatus = ActionStatus.PENDING,
    val canUndo: Boolean = false,
    val record: Command? = null
) {
    init { require((command == null) != (record == null)) }
}

/** Карточка ответа аналитики. */
data class AnalysisCard(
    val title: String,
    val subtitle: String? = null,
    val rows: List<CardRow>,
    /** Доп. список, например топ покупателей или остатки по продуктам. */
    val listTitle: String? = null,
    val list: List<CardRow> = emptyList()
)

data class ChatMessage(
    val id: Long,
    val author: ChatAuthor,
    val text: String,
    val action: ActionCard? = null,
    val analysis: AnalysisCard? = null,
    /** Чипы-подсказки под сообщением помощника. */
    val suggestions: List<String> = emptyList(),
    /** Сообщение-ошибка (микрофон, БД) — рисуется приглушённо. */
    val isError: Boolean = false,
    val receiptId: String? = null,
    val journal: Journal = Journal.FARM,
    /** Стабильная ссылка на результат остаётся и после показа уведомления. */
    val operationId: String? = receiptId
)
