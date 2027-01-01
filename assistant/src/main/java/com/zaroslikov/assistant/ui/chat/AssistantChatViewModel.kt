package com.zaroslikov.assistant.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.zaroslikov.assistant.BuildConfig
import com.zaroslikov.assistant.core.HistoryTurn
import com.zaroslikov.assistant.data.history.ChatMemory
import com.zaroslikov.assistant.data.history.HistoryWriter
import kotlinx.coroutines.Deferred
import com.zaroslikov.assistant.engine.CommandExecutor
import com.zaroslikov.assistant.engine.UnknownOutcome
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmConflict
import com.zaroslikov.assistant.engine.Delivery
import com.zaroslikov.assistant.engine.PendingAction
import com.zaroslikov.assistant.engine.RecordProblem
import com.zaroslikov.assistant.engine.recordCard
import com.zaroslikov.assistant.core.Command
import com.zaroslikov.assistant.tools.RecordArgs
import com.zaroslikov.assistant.tools.ScheduleArgs
import com.zaroslikov.assistant.core.Access
import com.zaroslikov.assistant.model.Journal
import com.zaroslikov.todo.domain.repository.TodoConflict
import com.zaroslikov.calendar.domain.CalendarConflict
import com.zaroslikov.crm.domain.repository.CrmConflict
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.zaroslikov.assistant.engine.AssistantEngine
import com.zaroslikov.assistant.engine.AssistantReply
import com.zaroslikov.assistant.engine.ProjectContext
import com.zaroslikov.assistant.engine.ProjectContextSource
import com.zaroslikov.assistant.model.ActionCard
import com.zaroslikov.assistant.model.ActionStatus
import com.zaroslikov.assistant.model.ChatAuthor
import com.zaroslikov.assistant.model.ChatMessage
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.nlu.Lexicon
import com.zaroslikov.assistant.nlu.basicProblem
import com.zaroslikov.assistant.core.Preview
import com.zaroslikov.assistant.core.Route
import com.zaroslikov.assistant.engine.toCommand
import com.zaroslikov.assistant.engine.toWrite
import com.zaroslikov.assistant.nlu.RuDates
import com.zaroslikov.assistant.nlu.Units
import com.zaroslikov.assistant.speech.SpeechErrorKind
import com.zaroslikov.assistant.speech.SpeechInput
import com.zaroslikov.assistant.speech.SpeechOutput
import com.zaroslikov.assistant.speech.SpeechState
import com.zaroslikov.assistant.ui.base.AssistantBaseViewModel
import com.zaroslikov.assistant.ui.base.AssistantUiEvent
import com.zaroslikov.assistant.ui.navigation.AssistantDestination
import com.zaroslikov.assistant.util.assistantFormat
import com.zaroslikov.assistant.util.toInputDouble
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class AssistantChatViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val engine: AssistantEngine,
    private val executor: CommandExecutor,
    private val contextLoader: ProjectContextSource,
    private val speech: SpeechInput,
    private val memory: ChatMemory,
    output: SpeechOutput? = null
) : AssistantBaseViewModel<AssistantChatState, AssistantChatIntent>(
    AssistantChatState(basicTrial = BuildConfig.DEBUG && savedStateHandle.get<Boolean>("basicTrial") == true),
    ::assistantChatReduce
) {

    private val idPT: Long = checkNotNull(savedStateHandle[AssistantDestination.itemIdPT])

    private val messages = ArrayList<ChatMessage>()
    private var nextId = UUID.randomUUID().leastSignificantBits
    private var sessionId = UUID.randomUUID().toString()
    private var prepared: PendingAction? = null
    private data class UndoButton(val operation: PendingAction, val basicTrial: Boolean)
    private val undoButtons = mutableMapOf<Long, UndoButton>()
    private val readyJournals = mutableSetOf<Journal>()
    private var ctx: ProjectContext? = null
    private var historyWriter: HistoryWriter? = null
    private var checkpoint: Deferred<Boolean>? = null
    private var warnedAboutHistory = false
    private var readOnlyHistory = false

    private val dialogue = engine.newDialogue(idPT, executor.now)
    private val session = dialogue.session
    private var displayed: Preview? = null

    private val voiceDialog = VoiceDialog(
        viewModelScope, output, { phase -> updateState { it.copy(voiceDialog = phase) } }, ::listen
    )

    init {
        viewModelScope.launch {
            openChat()
        }
        viewModelScope.launch {
            speech.state.collect { state ->
                if (!voiceActive) return@collect
                when (state) {
                    is SpeechState.Result -> {
                        voiceActive = false
                        speech.consume()
                        sendIntent(AssistantChatIntent.SpeechChanged(SpeechState.Idle))
                        val text = state.text.trim()
                        if (text.isEmpty()) cancelVoice()
                        else if (getState().voiceDialog == VoiceDialogState.INPUT) {
                            send(text, voiceDialog.waitForReply())
                        } else send(text)
                    }
                    is SpeechState.Error -> {
                        voiceDialog.stop()
                        voiceActive = false
                        speech.consume()
                        sendIntent(AssistantChatIntent.SpeechChanged(state))
                    }
                    SpeechState.Idle -> Unit
                    else -> sendIntent(AssistantChatIntent.SpeechChanged(state))
                }
            }
        }
    }

    private suspend fun openChat(retry: String? = null): Boolean {
        val initial = try {
            loadContext()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            sendIntent(AssistantChatIntent.Loaded("", speech.isAvailable()))
            if (retry != null) addMessage(ChatMessage(nextId++, ChatAuthor.USER, retry))
            addError(problem(e))
            return false
        }
        val saved = try {
            memory.open(idPT, initial.currency, executor.now())
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            null
        }
        ctx = initial
        var detached = false
        if (saved != null) {
            messages.addAll(0, saved.messages)
            if (messages.isEmpty()) greet()
            readOnlyHistory = saved.readOnly
            if (saved.readOnly) addError("Часть истории не читается. До очистки чата история доступна только для просмотра.")
            if (saved.currencyChanged) addError("Валюта проекта изменилась. Повторите команду.")
            // История общая. Продолжать в пробном режиме можно только черновик этого экрана.
            if (getState().basicTrial && saved.messages.isNotEmpty() &&
                savedStateHandle.get<Long>(BASIC_TAIL) != saved.messages.last().id
            ) {
                detached = true
                greet()
            } else if (!session.restore(idPT, saved.state, saved.startedAt)) addError(EXPIRED)
        } else {
            addError(HISTORY_ERROR)
        }
        recoverResults()
        historyWriter = saved?.let { HistoryWriter(it.lease, it.messages) }
        // Само открытие другого режима не заменяет прежний черновик приветствием.
        publish(persist = !detached)
        sendIntent(AssistantChatIntent.Loaded(initial.projectTitle, speech.isAvailable()))
        return true
    }

    /** Не читаем журналы до проверки доступа к хозяйству. Отказ одной БД не закрывает остальные. */
    private suspend fun recoverResults() {
        for (journal in executor.journals) {
            try {
                val results = executor.recover(idPT, journal)
                readyJournals.add(journal)
                for (receipt in results) {
                    val index = messages.indexOfFirst { it.journal == journal && it.operationId == receipt.id }
                    if (index < 0) report(receipt, receipt.recovery)
                    else messages[index] = messages[index].copy(text = receipt.recovery, receiptId = receipt.id)
                }
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                readyJournals.remove(journal)
                addError("${journal.label}. $UNKNOWN")
            }
        }
    }

    private fun requireJournal(journal: Journal) {
        if (historyWriter == null || readOnlyHistory) throw RecordProblem(HISTORY_ERROR)
        if (journal !in readyJournals) throw UnknownOutcome()
    }

    private var voiceActive = false

    private fun listen() {
        voiceActive = true
        sendIntent(AssistantChatIntent.SpeechChanged(SpeechState.Preparing))
        speech.start()
    }

    private fun cancelVoice() {
        voiceDialog.stop()
        cancelInput()
    }

    private fun cancelInput() {
        voiceActive = false
        speech.cancel()
        sendIntent(AssistantChatIntent.SpeechChanged(SpeechState.Idle))
    }

    override fun onIntent(intent: AssistantChatIntent) {
        val before = getState()
        if (before.isLoading && intent !is AssistantChatIntent.StopListening) return
        if (intent is AssistantChatIntent.BasicTrialChanged) {
            if (!BuildConfig.DEBUG || !before.canChangeTrial || before.basicTrial == intent.enabled) return
            cancelVoice()
            cancelPreview()
            savedStateHandle["basicTrial"] = intent.enabled
            sendIntent(intent)
            greet()
            return
        }
        if (intent is AssistantChatIntent.SuggestionClicked) {
            // Чип из предыдущего режима мог остаться на экране до следующей отрисовки.
            if (before.basicTrial != (intent.value in basicSuggestions)) return
            if (!before.basicTrial) return onIntent(AssistantChatIntent.Send(intent.value))
            val prefix = basicSuggestions.firstOrNull { before.input.startsWith("$it: ") }
            val rest = if (prefix == null) before.input else before.input.removePrefix("$prefix: ")
            return onIntent(AssistantChatIntent.InputChanged("${intent.value}: $rest"))
        }
        if (before.speech != SpeechState.Idle || voiceActive || before.voiceDialog != VoiceDialogState.OFF) {
            when (intent) {
                is AssistantChatIntent.ConfirmCard, is AssistantChatIntent.UndoCard ->
                    if (!before.voiceDialog.active) cancelVoice()
                is AssistantChatIntent.InputChanged, is AssistantChatIntent.Send,
                is AssistantChatIntent.CancelCard, is AssistantChatIntent.EditCard, is AssistantChatIntent.MenuToggled,
                AssistantChatIntent.ClearChat -> cancelVoice()
                else -> Unit
            }
        }
        sendIntent(intent)
        when (intent) {
            is AssistantChatIntent.Send -> {
                val text = (intent.text ?: before.input).trim()
                if (text.isNotEmpty()) send(text)
            }

            AssistantChatIntent.StartVoiceDialog -> {
                if (!before.speechAvailable || before.isThinking || before.voiceDialog.active || voiceActive) return
                cancelVoice()
                voiceDialog.start()
            }

            AssistantChatIntent.MicClicked -> {
                when {
                    before.voiceDialog.active && before.speech !is SpeechState.Listening -> return
                    !before.speechAvailable || before.isThinking -> return
                    voiceActive && before.speech is SpeechState.Listening -> speech.stop()
                    voiceActive -> cancelVoice()
                    else -> {
                        voiceDialog.stop()
                        listen()
                    }
                }
            }

            AssistantChatIntent.StopListening -> cancelVoice()
            AssistantChatIntent.MicPermissionDenied -> sendIntent(
                AssistantChatIntent.SpeechChanged(SpeechState.Error(SpeechErrorKind.NO_PERMISSION))
            )

            is AssistantChatIntent.ConfirmCard -> confirmCard(intent.messageId)
            is AssistantChatIntent.CancelCard -> if (intent.messageId == before.pendingMessageId) {
                cancelPreview()
            }
            is AssistantChatIntent.UndoCard -> undoCard(intent.messageId)
            is AssistantChatIntent.ReceiptShown -> acknowledge(intent.messageId)
            is AssistantChatIntent.EditCard -> openEdit(intent.messageId)
            AssistantChatIntent.EditFormSaved -> before.editForm?.let { saveEdit(it) }

            AssistantChatIntent.ClearChat -> clearChat()
            else -> Unit
        }
    }

    override fun onCleared() {
        session.reset()
        voiceDialog.stop()
        speech.release()
        super.onCleared()
    }

    // ---------- Диалог ----------

    private fun send(text: String, voiceOwner: Long? = null) {
        if (text.length > MAX_INPUT_LENGTH) {
            voiceDialog.endIfWaiting(voiceOwner, getState().voiceDialog)
            cancelPreview()
            return addError("Сократите запрос до $MAX_INPUT_LENGTH символов.")
        }
        if (ctx == null) {
            voiceDialog.endIfWaiting(voiceOwner, getState().voiceDialog)
            updateState { it.copy(isLoading = true) }
            viewModelScope.launch {
                if (openChat(text)) send(text)
            }
            return
        }
        queuedTurns++
        sendIntent(AssistantChatIntent.Thinking(true))
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                handle(text, voiceOwner)
            } finally {
                voiceDialog.endIfWaiting(voiceOwner, getState().voiceDialog)
                if (--queuedTurns == 0) sendIntent(AssistantChatIntent.Thinking(false))
            }
        }
    }

    private var queuedTurns = 0

    /** Скрытие старой кнопки не сбрасывает уже подготовленный следующий ход. */
    private fun retireCard() {
        displayed = null
        prepared = null
        val id = getState().pendingMessageId ?: return
        updateCard(id) { it.copy(status = ActionStatus.CANCELLED) }
        sendIntent(AssistantChatIntent.EditFormDismissed)
    }

    private fun cancelPreview() {
        session.reset()
        retireCard()
    }

    private fun currentPreview(): ActionCard? {
        val id = getState().pendingMessageId ?: return null
        if (session.expire()) {
            retireCard()
            addError(EXPIRED)
            return null
        }
        val button = displayed ?: return null
        if (button !== session.preview) return null
        return messages.firstOrNull { it.id == id }?.action?.takeIf {
            if (it.record != null) it.record == button.command else it.command == button.command.toWrite()
        }
    }

    private suspend fun handle(text: String, voiceOwner: Long?) {
        val owner = sessionId
        val basic = getState().basicTrial
        try {
            lateinit var context: ProjectContext
            var parsed: ParsedCommand? = null
            var operation: PendingAction? = null
            val recordHandler: suspend (Command, Boolean) -> AssistantReply = { command, repeat ->
                if (basic) throw RecordProblem(BASIC_HELP)
                if (command.access == Access.READ) {
                    withContext(Dispatchers.Default) { executor.read(command, context) }
                } else {
                    requireJournal(when (command.arguments) {
                        is RecordArgs.ClientNote -> Journal.CRM
                        is ScheduleArgs.TaskWrite -> Journal.TODO
                        is ScheduleArgs.EventWrite -> Journal.CALENDAR
                        else -> Journal.FARM
                    })
                    val action = if (repeat) {
                        // Повтор не меняет ни адресата, ни исходный снимок, ни срок.
                        if (displayed?.command != command || context != ctx) throw FarmConflict()
                        prepared ?: throw FarmConflict()
                    } else executor.prepareRecord(command, context, sessionId)
                    operation = action
                    AssistantReply("Проверьте данные в карточке.", action = action.recordCard(command), repeatsCard = repeat)
                }
            }
            val userId = nextId++
            val reply = dialogue.submit(text, { state ->
                // Запрос попадает в историю только после ответа на предыдущий ход.
                addMessage(ChatMessage(userId, ChatAuthor.USER, text))
                context = loadContext()
                if (state.draft != null && ctx?.currency != context.currency) throw FarmConflict()
                context.nlu
            }, onExpiry = {
                retireCard()
                addError(EXPIRED)
            }, renderRecord = recordHandler.takeIf { executor.recordsAvailable }, history = {
                messages.takeWhile { it.id != userId }.map { HistoryTurn(it.id, it.author == ChatAuthor.USER, it.text) }
            }, basicTrial = basic) { turn, previous ->
                parsed = turn.command
                val answer = if (basic) basicReply(turn.command) else null
                val reply = answer ?: withContext(Dispatchers.Default) { engine.present(turn, context, previous) }
                reply.action?.let {
                    requireJournal(Journal.FARM)
                    val command = requireNotNull(it.command)
                    if (basic) command.basicProblem(context.nlu)?.let { issue -> throw RecordProblem(issue.question) }
                    operation = PendingAction.Farm(executor.prepare(command.toCommand(), context, sessionId))
                }
                reply
            } ?: return
            ctx = context
            retireCard()
            displayed = session.preview
            when (session.lastRoute) {
                Route.TIMEOUT -> return addError("Не дождался ответа. Повторите команду.")
                Route.INCOMPATIBLE -> return addError("Не удалось проверить формат команды. Повторите её другими словами.")
                Route.FAILED, Route.UNAVAILABLE -> return addError("Распознавание недоступно. Попробуйте ещё раз.")
                else -> Unit
            }
            if (reply.action != null) {
                val button = requireNotNull(displayed)
                if (reply.action.record != null) require(reply.action.record == button.command)
                else require(reply.action.command == button.command.toWrite())
                prepared = requireNotNull(operation).startingAt(button.started)
            }
            addAssistant(reply)
            if (voiceOwner != null) voiceDialog.reply(voiceOwner, reply.spoken(parsed))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (sessionId != owner) return
            cancelPreview()
            addError(problem(e))
        }
    }

    private fun editablePreview(messageId: Long): ActionCard? {
        val state = getState()
        if (state.isThinking || state.pendingMessageId != messageId) return null
        return currentPreview()
    }

    private fun confirmCard(messageId: Long) {
        if (getState().editForm != null) return
        val card = editablePreview(messageId) ?: return
        val shown = ctx ?: return
        val button = displayed ?: return
        val operation = prepared ?: return
        if (!session.consume(button)) return
        displayed = null
        prepared = null
        // Погашение кнопки и смена статуса синхронны, до первого приостановления.
        updateCard(messageId) { it.copy(status = ActionStatus.SAVING) }
        execute(messageId, operation) {
            val fresh = loadContext()
            if (fresh != shown || session.expired(button)) throw FarmConflict()
            savedText(card)
        }
    }

    private fun undoCard(messageId: Long) {
        val card = messages.firstOrNull { it.id == messageId }?.action ?: return
        if (card.status != ActionStatus.SAVED || !card.canUndo) return
        val button = undoButtons[messageId] ?: return
        val basic = getState().basicTrial
        if (basic && !button.basicTrial) return
        undoButtons.remove(messageId)
        val operation = button.operation
        updateCard(messageId) { it.copy(status = ActionStatus.UNDOING, canUndo = false) }
        execute(messageId, operation) {
            if (basic || operation !is PendingAction.Farm) loadContext()
            if (card.record == null) "Запись удалена." else "Действие отменено."
        }
    }

    private fun execute(messageId: Long, operation: PendingAction, successText: suspend () -> String) {
        val voiceOwner = if (getState().voiceDialog.active) {
            cancelInput()
            voiceDialog.waitForReply()
        } else null
        val undo = operation.undo
        val basic = getState().basicTrial
        val journal = operation.journal
        // Сначала погасить сохранённый черновик. После сбоя можно только прочитать результат.
        val pendingSave = checkpoint
        viewModelScope.launch {
            try {
                if (pendingSave?.await() != true) throw RecordProblem(HISTORY_ERROR)
                if (operation.sessionId != sessionId) return@launch
                val message = successText()
                if (operation.sessionId != sessionId) return@launch
                requireJournal(journal)
                val receipt = executor.confirm(operation, idPT, sessionId)
                val text = if (journal == Journal.TODO || journal == Journal.CALENDAR) receipt.recovery else message
                if (operation.sessionId != sessionId) return@launch
                // Сбой подготовки отмены не отменяет состоявшуюся запись.
                val button = if (undo) null else try {
                    executor.prepareUndo(operation)
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    null
                }
                if (operation.sessionId != sessionId) return@launch
                if (button != null) undoButtons[messageId] = UndoButton(button, basic)
                updateCard(messageId) {
                    it.copy(status = if (undo) ActionStatus.UNDONE else ActionStatus.SAVED, canUndo = button != null)
                }
                report(receipt, if (undo || button != null) text else "$text Отмена через чат недоступна.")
                voiceDialog.reply(voiceOwner, receipt.spoken(undo))
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (operation.sessionId != sessionId) return@launch
                if (e is UnknownOutcome) {
                    readyJournals.remove(journal)
                }
                val status = when {
                    e is UnknownOutcome -> ActionStatus.UNKNOWN
                    undo -> ActionStatus.SAVED
                    else -> ActionStatus.CANCELLED
                }
                updateCard(messageId) { it.copy(status = status, canUndo = false) }
                addError(if (undo && (e is FarmConflict || e is CrmConflict || e is TodoConflict || e is CalendarConflict))
                    UNDO_CONFLICT else problem(e))
            } finally {
                voiceDialog.endIfWaiting(voiceOwner, getState().voiceDialog)
            }
        }
    }

    private fun problem(error: Exception): String = when (error) {
        is UnknownOutcome -> UNKNOWN
        is RecordProblem -> error.explanation
        is FarmConflict, is CrmConflict, is TodoConflict, is CalendarConflict ->
            "Данные проекта изменились или срок подтверждения истёк. Повторите команду."
        is IllegalArgumentException -> "Проверьте значения, дату и единицы измерения. Повторите команду."
        else -> DB_ERROR
    }

    private fun report(receipt: Delivery, text: String) {
        addMessage(ChatMessage(nextId++, ChatAuthor.ASSISTANT, text, receiptId = receipt.id, journal = receipt.journal))
    }

    /** До показа результата Compose журнал остаётся источником для восстановления. */
    private fun acknowledge(messageId: Long) {
        val message = messages.firstOrNull { it.id == messageId } ?: return
        val receiptId = message.receiptId ?: return
        val owner = sessionId
        val pendingSave = checkpoint ?: return
        viewModelScope.launch {
            try {
                if (!pendingSave.await() || owner != sessionId) return@launch
                executor.acknowledge(idPT, receiptId, message.journal)
                if (owner != sessionId) return@launch
                val index = messages.indexOfFirst { it.id == messageId }
                if (index >= 0) {
                    messages[index] = messages[index].copy(receiptId = null)
                    publish()
                }
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                // При следующем открытии повторится только уведомление, не операция.
            }
        }
    }

    private fun clearChat() {
        sessionId = UUID.randomUUID().toString()
        prepared = null
        undoButtons.clear()
        session.reset()
        displayed = null
        messages.clear()
        val previous = historyWriter?.lease
        if (previous != null) {
            readOnlyHistory = false
            warnedAboutHistory = false
            historyWriter = HistoryWriter(sessionId)
            watch(memory.clear(idPT, previous, sessionId), clearing = true)
        }
        greet()
        if (previous == null) addError(CLEAR_ERROR)
    }

    private fun greet() {
        val context = ctx
        if (context == null) addError(DB_ERROR)
        else addAssistant(if (getState().basicTrial) basicHelp() else engine.greeting(context))
    }

    private fun basicHelp(reason: String? = null) = AssistantReply(
        text = if (reason == null) BASIC_HELP else "$reason\n\n$BASIC_HELP",
        suggestions = basicSuggestions
    )

    private fun basicReply(command: ParsedCommand): AssistantReply? = when (command) {
        ParsedCommand.Help, is ParsedCommand.Unknown, is ParsedCommand.Analysis, is ParsedCommand.AddAnimal -> basicHelp()
        is ParsedCommand.Unsupported -> basicHelp(command.reason)
        ParsedCommand.Confirm -> if (session.state.draft == null) basicHelp("Пока нечего подтверждать.") else null
        else -> null
    }

    private fun savedText(card: ActionCard): String = when (card.command) {
        null -> when (card.record?.arguments) {
            is RecordArgs.NoteDelete -> "Заметка удалена."
            is RecordArgs.NoteEdit -> "Заметка изменена."
            is RecordArgs.ClientNote -> "Заметка добавлена в историю клиента."
            else -> "Заметка сохранена."
        }
        is ParsedCommand.AddProduction -> "Записал продукцию: ${card.title.substringAfter(": ")}."
        is ParsedCommand.AddSale -> "Записал продажу."
        is ParsedCommand.AddExpense -> "Записал расход."
        is ParsedCommand.AddAnimal -> "Добавил в хозяйство."
    }

    // ---------- Правка карточки ----------

    private fun openEdit(messageId: Long) {
        val c = editablePreview(messageId)?.command ?: return
        val form = when (c) {
            is ParsedCommand.AddProduction -> ActionEditForm(
                messageId, c,
                title = c.title.orEmpty(), count = c.count?.assistantFormat().orEmpty(),
                unitSuffix = c.suffix ?: Suffix.PIECES, unitLabel = Units.label(c.suffix ?: Suffix.PIECES),
                animalName = c.animal?.name.orEmpty(), date = RuDates.display(c.date), note = c.note.orEmpty()
            )

            is ParsedCommand.AddSale -> ActionEditForm(
                messageId, c,
                title = c.title.orEmpty(), count = c.count?.assistantFormat().orEmpty(),
                unitSuffix = c.suffix ?: Suffix.PIECES, unitLabel = Units.label(c.suffix ?: Suffix.PIECES),
                price = (c.pricePerUnit ?: c.priceTotal)?.assistantFormat().orEmpty(), priceIsPerUnit = c.pricePerUnit != null,
                buyer = c.buyer.orEmpty(), date = RuDates.display(c.date), note = c.note.orEmpty()
            )

            is ParsedCommand.AddExpense -> ActionEditForm(
                messageId, c,
                title = c.title.orEmpty(), count = (c.count ?: 1.0).assistantFormat(),
                unitSuffix = c.suffix ?: Suffix.PIECES, unitLabel = Units.label(c.suffix ?: Suffix.PIECES),
                price = (c.priceTotal ?: c.pricePerUnit)?.assistantFormat().orEmpty(), priceIsPerUnit = c.priceTotal == null && c.pricePerUnit != null,
                category = c.category.orEmpty(), date = RuDates.display(c.date), note = c.note.orEmpty()
            )

            is ParsedCommand.AddAnimal -> ActionEditForm(
                messageId, c,
                animalName = c.name.orEmpty(), animalType = c.type.orEmpty(), count = c.count.toString(), unitLabel = "гол",
                price = (c.purchaseRate ?: c.priceTotal)?.assistantFormat().orEmpty(),
                priceIsPerUnit = c.purchaseRate != null,
                date = RuDates.display(c.date), note = c.note.orEmpty()
            )
        }
        sendIntent(AssistantChatIntent.EditFormChanged(form.copy(currencyLabel = ctx?.currency?.let(Units::label))))
    }

    private fun saveEdit(form: ActionEditForm) {
        val current = editablePreview(form.messageId) ?: return
        val context = ctx ?: return
        if (current.command != form.command) return
        val date = form.parsedDate() ?: return
        if (date.isAfter(context.nlu.today)) {
            addError("Для записи укажите сегодняшнюю или прошедшую дату.")
            return
        }
        val note = form.note.trim().ifEmpty { null }
        val count = form.count.toInputDouble()
        val price = form.price.toInputDouble()
        val basic = getState().basicTrial
        val basicPurchase = basic && form.command is ParsedCommand.AddExpense
        val countRequired = basicPurchase || form.command !is ParsedCommand.AddExpense || form.priceIsPerUnit
        if (basicPurchase && form.category.isBlank()) {
            emitEvent(AssistantUiEvent.Message(com.zaroslikov.assistant.R.string.assistant_edit_error_empty))
            return
        }
        val priceRequired = form.command is ParsedCommand.AddSale || form.command is ParsedCommand.AddExpense
        val invalidCount = (countRequired || form.count.isNotBlank()) && (count == null || count <= 0)
        val invalidPrice = (priceRequired || form.price.isNotBlank()) && (price == null || price <= 0)
        val invalidHeads = form.command is ParsedCommand.AddAnimal && form.count.trim().toIntOrNull() == null
        if (invalidCount || invalidPrice || invalidHeads) {
            emitEvent(AssistantUiEvent.Message(com.zaroslikov.assistant.R.string.assistant_edit_error_number))
            return
        }
        fun resolvedProduct(original: String?, unit: Suffix?, origin: ProductOrigin): Boolean {
            val name = form.title.trim()
            if (!basic || name.equals(original, ignoreCase = true) && form.unitSuffix == unit) return true
            return context.nlu.productTitles.any {
                it.origin == origin && it.title.equals(name, ignoreCase = true) && it.suffix == form.unitSuffix
            } || Lexicon.product(name)?.let {
                it.lemma.equals(name, ignoreCase = true) && it.defaultSuffix == form.unitSuffix
            } == true
        }
        val command: ParsedCommand.Write = when (val c = form.command) {
            is ParsedCommand.AddProduction -> c.copy(
                title = form.title.trim(), count = count ?: c.count, suffix = form.unitSuffix, date = date, note = note,
                titleResolved = resolvedProduct(c.title, c.suffix, ProductOrigin.ADD)
            )

            is ParsedCommand.AddSale -> {
                val title = form.title.trim()
                val products = context.nlu.productTitles.filter { it.title.equals(title, ignoreCase = true) }
                val matching = products.filter { it.suffix == form.unitSuffix }
                val unchanged = title.equals(c.title, ignoreCase = true) && form.unitSuffix == c.suffix
                if (!unchanged && products.isNotEmpty() && matching.size != 1) {
                    addError("Уточните товар и единицу измерения в новой команде.")
                    cancelPreview()
                    return
                }
                c.copy(
                    title = matching.singleOrNull()?.title ?: title, count = count, suffix = form.unitSuffix,
                    productOrigin = if (unchanged) c.productOrigin else matching.singleOrNull()?.origin,
                    date = date, note = note,
                    pricePerUnit = if (form.priceIsPerUnit) price else null,
                    priceTotal = if (form.priceIsPerUnit) null else price,
                    buyer = form.buyer.trim().ifEmpty { null },
                    titleResolved = true
                )
            }

            is ParsedCommand.AddExpense -> c.copy(
                title = form.title.trim(), count = count ?: c.count, suffix = form.unitSuffix, date = date, note = note,
                pricePerUnit = if (form.priceIsPerUnit) price else null,
                priceTotal = if (form.priceIsPerUnit) null else price,
                category = form.category.trim().ifEmpty { null },
                titleResolved = resolvedProduct(c.title, c.suffix, ProductOrigin.EXPENSES)
            )

            is ParsedCommand.AddAnimal -> {
                val type = form.animalType.trim()
                if ((prepared as? PendingAction.Farm)?.value?.change !is FarmChange.Animal) return
                val heads = form.count.trim().toInt()
                val rate = price?.takeIf { form.priceIsPerUnit }
                c.copy(
                    name = form.animalName.trim().ifEmpty { null },
                    type = type,
                    species = AnimalSpecies.resolve(type),
                    // «Корова» → «Бык»: пол берём из нового названия, если оно его задаёт
                    sex = AnimalSpecies.sexOf(type) ?: c.sex,
                    count = heads,
                    date = date,
                    priceTotal = rate?.times(heads) ?: price,
                    purchaseRate = rate,
                    note = note
                )
            }
        }
        if (basic) command.basicProblem(context.nlu)?.let {
            cancelPreview()
            addError(it.question)
            return
        }
        val scope = when (command) {
            is ParsedCommand.AddProduction -> ProductOrigin.ADD
            is ParsedCommand.AddExpense -> ProductOrigin.EXPENSES
            else -> null
        }
        if (scope != null) {
            val matches = context.nlu.productTitles.filter {
                it.origin == scope && it.title.equals(form.title.trim(), ignoreCase = true)
            }
            if (matches.isNotEmpty() && matches.none { it.suffix == form.unitSuffix }) {
                addError("Единица не совпадает с товаром. Повторите команду в единицах товара.")
                cancelPreview()
                return
            }
        }
        val missing = command.missingSlot()
        if (missing != null) {
            emitEvent(AssistantUiEvent.Message(com.zaroslikov.assistant.R.string.assistant_edit_error_empty))
            return
        }
        // Обновлённые параметры всегда получают новую кнопку с новым идентификатором.
        val edited = session.edit(displayed ?: return, command.toCommand()) ?: return
        retireCard()
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val operation = executor.prepare(edited.command, context, sessionId)
                if (session.preview !== edited) return@launch
                if (session.expire()) return@launch addError(EXPIRED)
                displayed = edited
                prepared = PendingAction.Farm(operation.copy(startedAtMs = edited.started))
                addAssistant(AssistantReply("Проверьте изменения.", action = engine.describe(command, context)))
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (session.preview === edited) {
                    cancelPreview()
                    addError(problem(e))
                }
            }
        }
    }

    // ---------- Сообщения ----------

    private fun addAssistant(reply: AssistantReply) {
        addMessage(
            ChatMessage(
                id = nextId++,
                author = ChatAuthor.ASSISTANT,
                text = reply.text,
                action = reply.action,
                analysis = reply.analysis,
                suggestions = reply.suggestions
            )
        )
    }

    private fun addError(text: String) {
        addMessage(ChatMessage(nextId++, ChatAuthor.ASSISTANT, text, isError = true))
    }

    private fun addMessage(message: ChatMessage) {
        messages += message
        publish()
        emitEvent(AssistantUiEvent.ScrollToBottom)
    }

    private fun updateCard(messageId: Long, transform: (ActionCard) -> ActionCard) {
        val index = messages.indexOfFirst { it.id == messageId }
        if (index < 0) return
        val message = messages[index]
        val card = message.action ?: return
        messages[index] = message.copy(action = transform(card))
        publish()
    }

    private fun publish(persist: Boolean = true) {
        val snapshot = messages.toList()
        val active = historyWriter
        if (persist && active != null && !readOnlyHistory) {
            if (getState().basicTrial) savedStateHandle[BASIC_TAIL] = snapshot.lastOrNull()?.id
            watch(memory.save(idPT, active, snapshot, checkNotNull(ctx).currency, session.state,
                session.draftStartedAt, executor.now()))
        }
        // Сохраняем исходную историю, а в интерфейсе оставляем только доступные сейчас кнопки.
        val basic = getState().basicTrial
        val visible = snapshot.map { message ->
            val card = message.action
            when {
                message.suggestions.isNotEmpty() && basic != (message.suggestions == basicSuggestions) ->
                    message.copy(suggestions = emptyList())
                basic && card?.canUndo == true && undoButtons[message.id]?.basicTrial != true ->
                    message.copy(action = card.copy(canUndo = false))
                else -> message
            }
        }
        sendIntent(AssistantChatIntent.MessagesChanged(visible))
    }

    internal suspend fun awaitHistory(): Boolean = checkpoint?.await() == true

    private fun watch(save: Deferred<Boolean>, clearing: Boolean = false) {
        checkpoint = save
        val owner = sessionId
        viewModelScope.launch {
            if (save.await() || owner != sessionId || warnedAboutHistory && !clearing) return@launch
            warnedAboutHistory = true
            emitEvent(AssistantUiEvent.Message(if (clearing) com.zaroslikov.assistant.R.string.assistant_clear_error
                else com.zaroslikov.assistant.R.string.assistant_history_error))
        }
    }

    private suspend fun loadContext(): ProjectContext =
        contextLoader.load(idPT).also {
            require(it.idPT == idPT && it.currency == it.nlu.currency)
            if (it.archived) throw RecordProblem("Помощник недоступен в архивном проекте.")
        }

    companion object {
        private const val BASIC_TAIL = "basicTrialLastMessageId"
        private const val BASIC_HELP = "Выберите начало фразы или напишите команду целиком. " +
            "Например, «Собрал 30 яиц», «Продал 10 яиц по 12 рублей» или «Купил 20 кг зерна за 800 рублей». " +
            "Проверьте карточку и нажмите «Записать»."
        private const val HISTORY_ERROR = "История недоступна. Закройте и снова откройте чат перед записью."
        private const val CLEAR_ERROR = "Не удалось очистить сохранённую историю. Откройте чат заново."
        /** Ограничение длины одной реплики: разбор нечётких совпадений квадратичен по длине. */
        const val MAX_INPUT_LENGTH = 500
        private const val EXPIRED = "Срок подтверждения истёк. Повторите команду."
        private const val UNKNOWN = "Не удалось проверить журнал. Откройте чат заново, прежде чем повторять операцию."
        private const val UNDO_CONFLICT = "Запись изменилась или время отмены истекло. Проверьте её в хозяйстве."
        private const val DB_ERROR = "Не получилось выполнить: ошибка базы данных. Попробуйте ещё раз."
    }
}
