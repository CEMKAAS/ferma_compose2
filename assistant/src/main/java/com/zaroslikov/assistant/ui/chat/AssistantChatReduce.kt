package com.zaroslikov.assistant.ui.chat

import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.speech.SpeechState

/** Чистый переход состояния экрана чата. Побочные эффекты — во ViewModel. */
fun assistantChatReduce(state: AssistantChatState, intent: AssistantChatIntent): AssistantChatState = when (intent) {
    is AssistantChatIntent.Loaded -> state.copy(
        isLoading = false,
        projectTitle = intent.projectTitle,
        speechAvailable = intent.speechAvailable
    )

    is AssistantChatIntent.InputChanged -> state.copy(input = intent.value)
    is AssistantChatIntent.SuggestionClicked -> state
    is AssistantChatIntent.BasicTrialChanged -> state.copy(basicTrial = intent.enabled, showMenu = false)
    is AssistantChatIntent.Send -> if (intent.text == null &&
        state.input.trim().length <= AssistantChatViewModel.MAX_INPUT_LENGTH) state.copy(input = "") else state
    is AssistantChatIntent.MessagesChanged -> state.copy(messages = intent.messages)
    is AssistantChatIntent.Thinking -> state.copy(isThinking = intent.value)

    is AssistantChatIntent.SpeechChanged -> state.copy(speech = intent.state)
    AssistantChatIntent.StartVoiceDialog, AssistantChatIntent.MicClicked, AssistantChatIntent.MicPermissionDenied, AssistantChatIntent.StopListening -> state

    is AssistantChatIntent.ConfirmCard, is AssistantChatIntent.CancelCard, is AssistantChatIntent.UndoCard -> state
    is AssistantChatIntent.EditCard, is AssistantChatIntent.ReceiptShown -> state

    is AssistantChatIntent.EditFormChanged -> {
        val old = state.editForm
        val form = intent.form
        // Категорию предыдущей покупки нельзя автоматически переносить на другой товар.
        val resetCategory = state.basicTrial && form.command is ParsedCommand.AddExpense &&
            old != null && old.messageId == form.messageId && old.category == form.category &&
            !old.title.trim().equals(form.title.trim(), ignoreCase = true)
        state.copy(editForm = if (resetCategory) form.copy(category = "") else form)
    }
    AssistantChatIntent.EditFormDismissed -> state.copy(editForm = null)
    AssistantChatIntent.EditFormSaved -> state

    is AssistantChatIntent.MenuToggled -> state.copy(showMenu = intent.show)
    is AssistantChatIntent.ClearDialogToggled -> state.copy(showClearDialog = intent.show, showMenu = false)
    AssistantChatIntent.ClearChat -> state.copy(input = "", showClearDialog = false, editForm = null, speech = SpeechState.Idle)
}
