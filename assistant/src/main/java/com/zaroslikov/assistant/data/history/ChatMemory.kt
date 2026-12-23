package com.zaroslikov.assistant.data.history

import com.zaroslikov.assistant.core.DialogueState
import com.zaroslikov.assistant.model.ChatMessage
import com.zaroslikov.domain.models.enums.Suffix
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Сравниваем неизменяемые сообщения только с последним успешным снимком этой сессии. */
internal class HistoryWriter(val lease: String, var persisted: List<ChatMessage> = emptyList())

internal data class RestoredChat(
    val lease: String,
    val messages: List<ChatMessage>,
    val state: DialogueState,
    val startedAt: Long?,
    val readOnly: Boolean,
    val currencyChanged: Boolean
)

/** После ухода с экрана завершаем только уже заказанные локальные сохранения. */
@Singleton
class ChatMemory @Inject constructor(private val history: ChatHistory) {
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Mutex()

    @Serializable
    private data class Draft(
        val projectId: Long,
        val currency: Suffix,
        val startedAt: Long?,
        val wallStartedAt: Long?,
        val payload: String
    )

    internal suspend fun open(projectId: Long, currency: Suffix, elapsed: Long): RestoredChat = queue.withLock {
        withContext(Dispatchers.IO) {
            val stored = history.open(projectId)
            val seen = hashSetOf<Long>()
            val messages = stored.messages.mapNotNull { payload ->
                // Только журнал целевой базы определяет, требуется ли ещё подтверждение показа.
                try {
                    HistoryCodec.decodeMessage(payload).takeIf { seen.add(it.id) }?.copy(receiptId = null)
                } catch (_: Exception) {
                    null
                }
            }
            var readOnly = messages.size != stored.messages.size
            var currencyChanged = false
            var startedAt: Long? = null
            val state = stored.context?.let { encoded ->
                try {
                    val draft = Json.decodeFromString(Draft.serializer(), encoded)
                    require(!readOnly && projectId == draft.projectId)
                    val decoded = HistoryCodec.decodeContext(draft.payload)
                    if (currency != draft.currency) {
                        currencyChanged = true
                        return@let null
                    }
                    startedAt = draft.startedAt?.let {
                        restoredStart(it, requireNotNull(draft.wallStartedAt), elapsed, System.currentTimeMillis())
                    }
                    decoded
                } catch (_: Exception) {
                    readOnly = true
                    null
                }
            }
            RestoredChat(stored.lease, messages, state ?: DialogueState(), startedAt, readOnly, currencyChanged)
        }
    }

    internal fun save(
        projectId: Long, writer: HistoryWriter, messages: List<ChatMessage>, currency: Suffix,
        state: DialogueState, startedAt: Long?, elapsed: Long
    ): Deferred<Boolean> {
        val wallStartedAt = startedAt?.let { System.currentTimeMillis() - (elapsed - it) }
        return enqueue {
            val context = HistoryCodec.encodeContext(state)?.let {
                Json.encodeToString(Draft.serializer(), Draft(projectId, currency, startedAt, wallStartedAt, it))
            }
            val changes = messages.mapIndexed { position, message ->
                if (message === writer.persisted.getOrNull(position)) null else HistoryCodec.encodeMessage(message)
            }
            val saved = history.save(projectId, writer.lease, changes, context)
            if (saved) writer.persisted = messages
            saved
        }
    }

    internal fun clear(projectId: Long, lease: String, nextLease: String) = enqueue {
        history.clear(projectId, lease, nextLease)
    }

    // Встаём в очередь до возврата на экран. Следующее открытие дождётся записи и очистки.
    private fun enqueue(block: suspend () -> Boolean): Deferred<Boolean> =
        writes.async(start = CoroutineStart.UNDISPATCHED) {
            try {
                queue.withLock { withContext(Dispatchers.IO) { block() } }
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                false
            }
        }

    suspend fun deleteForProject(projectId: Long) = queue.withLock { history.deleteForProject(projectId) }
    suspend fun clearAll() = queue.withLock { history.clearAll() }
}

/** После перезагрузки отсчёт elapsedRealtime начинается с нуля. Берём больший из двух возрастов. */
internal fun restoredStart(start: Long, wallStart: Long, elapsed: Long, wall: Long): Long? {
    if (start !in 0..elapsed || wallStart !in 0..wall) return null
    return minOf(start, elapsed - (wall - wallStart))
}
