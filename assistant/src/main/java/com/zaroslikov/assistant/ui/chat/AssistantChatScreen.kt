package com.zaroslikov.assistant.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.assistant.BuildConfig
import com.zaroslikov.assistant.R
import com.zaroslikov.assistant.speech.SpeechState
import com.zaroslikov.assistant.ui.base.AssistantUiEvent
import com.zaroslikov.assistant.ui.components.ActionEditSheet
import com.zaroslikov.assistant.ui.components.AssistantConfirmDialog
import com.zaroslikov.assistant.ui.components.AssistantMenu
import com.zaroslikov.assistant.ui.components.AssistantTopBar
import com.zaroslikov.assistant.ui.components.ChatBubble
import com.zaroslikov.assistant.ui.components.ChatInputBar
import com.zaroslikov.assistant.ui.components.ThinkingIndicator
import com.zaroslikov.assistant.ui.packs.PacksDialog
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.green_6

private const val THINKING_KEY = "thinking"

@Composable
fun AssistantChatScreen(
    navigateBack: () -> Unit,
    viewModel: AssistantChatViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val onIntent = viewModel::onIntent
    val helpQuery = stringResource(R.string.assistant_help_query)
    var showPacks by rememberSaveable { mutableStateOf(false) }

    // Последний элемент списка: индикатор «думает» или последнее сообщение
    fun lastIndex(): Int = state.messages.size + (if (state.isThinking) 1 else 0) - 1

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                AssistantUiEvent.NavigateBack -> navigateBack()
                is AssistantUiEvent.Message -> snackbarHostState.showSnackbar(context.getString(event.resId))
                AssistantUiEvent.ScrollToBottom -> {
                    val index = lastIndex()
                    if (index >= 0) listState.animateScrollToItem(index)
                }
            }
        }
    }

    LaunchedEffect(state.messages.size, state.isThinking) {
        val index = lastIndex()
        if (index >= 0) listState.animateScrollToItem(index)
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var requestDialog by remember { mutableStateOf(false) }
    var requestingMic by remember { mutableStateOf(false) }
    var startOnResume by remember { mutableStateOf(false) }

    fun startIfResumed() {
        if (startOnResume && lifecycle.currentState == Lifecycle.State.RESUMED) {
            startOnResume = false
            onIntent(if (requestDialog) AssistantChatIntent.StartVoiceDialog else AssistantChatIntent.MicClicked)
        }
    }

    DisposableEffect(lifecycle, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> startIfResumed()
                Lifecycle.Event.ON_PAUSE -> onIntent(AssistantChatIntent.StopListening)
                Lifecycle.Event.ON_STOP -> {
                    requestingMic = false
                    startOnResume = false
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            onIntent(AssistantChatIntent.StopListening)
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        // После ухода с экрана старый запрос уже не разрешает начать запись.
        if (requestingMic) {
            requestingMic = false
            if (granted) {
                startOnResume = true
                startIfResumed()
            } else onIntent(AssistantChatIntent.MicPermissionDenied)
        }
    }

    fun requestMic(dialog: Boolean) {
        if (lifecycle.currentState != Lifecycle.State.RESUMED || requestingMic) return
        requestDialog = dialog
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startOnResume = true
            startIfResumed()
        } else {
            requestingMic = true
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Scaffold(
        // Панель ввода поднимается над клавиатурой вместе со всем экраном
        modifier = Modifier.imePadding(),
        topBar = {
            AssistantTopBar(
                title = stringResource(R.string.assistant_title),
                subtitle = stringResource(if (state.basicTrial) R.string.assistant_basic_commands else R.string.assistant_subtitle_offline),
                navigateBack = {
                    onIntent(AssistantChatIntent.StopListening)
                    navigateBack()
                },
                onMenuClick = { onIntent(AssistantChatIntent.MenuToggled(true)) },
                menuContent = {
                    AssistantMenu(
                        expanded = state.showMenu,
                        basicTrial = state.basicTrial,
                        canChangeTrial = state.canChangeTrial,
                        onChangeTrial = { onIntent(AssistantChatIntent.BasicTrialChanged(!state.basicTrial)) },
                        onDismiss = { onIntent(AssistantChatIntent.MenuToggled(false)) },
                        onHelp = {
                            onIntent(AssistantChatIntent.MenuToggled(false))
                            onIntent(AssistantChatIntent.Send(text = helpQuery))
                        },
                        dialogEnabled = state.speechAvailable && !state.isThinking && !state.isLoading,
                        onVoiceDialog = {
                            onIntent(AssistantChatIntent.MenuToggled(false))
                            requestMic(dialog = true)
                        },
                        onPacks = {
                            onIntent(AssistantChatIntent.MenuToggled(false))
                            onIntent(AssistantChatIntent.StopListening)
                            showPacks = true
                        },
                        onClear = {
                            onIntent(AssistantChatIntent.MenuToggled(false))
                            onIntent(AssistantChatIntent.ClearDialogToggled(true))
                        }
                    )
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            ChatInputBar(
                value = state.input,
                basicTrial = state.basicTrial,
                onValueChange = { onIntent(AssistantChatIntent.InputChanged(it)) },
                onSend = { onIntent(AssistantChatIntent.Send()) },
                onMic = {
                    if (lifecycle.currentState == Lifecycle.State.RESUMED && !requestingMic) {
                        if (state.voiceDialog.active || state.speech is SpeechState.Listening) {
                            onIntent(AssistantChatIntent.MicClicked)
                        } else requestMic(dialog = false)
                    }
                },
                onCancelVoice = { onIntent(AssistantChatIntent.StopListening) },
                onPacks = {
                    onIntent(AssistantChatIntent.StopListening)
                    showPacks = true
                },
                onRequestMic = { requestMic(dialog = requestDialog) },
                dialog = state.voiceDialog,
                speech = state.speech,
                speechAvailable = BuildConfig.DEBUG && state.speechAvailable,
                micEnabled = !state.isThinking,
                enabled = !state.isLoading
            )
        },
        containerColor = fermaColors.background,
        // Отступы под системные панели уже даёт внешний Scaffold проекта
        contentWindowInsets = WindowInsets(0)
    ) { innerPadding ->
        if (state.isLoading)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = fermaColors.foreground(green_6))
            }
        else
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.messages, key = { it.id }) { message ->
                    if (message.receiptId != null) {
                        LaunchedEffect(message.receiptId) {
                            onIntent(AssistantChatIntent.ReceiptShown(message.id))
                        }
                    }
                    ChatBubble(
                        message = message,
                        onSuggestion = { onIntent(AssistantChatIntent.SuggestionClicked(it)) },
                        onConfirm = { onIntent(AssistantChatIntent.ConfirmCard(it)) },
                        onCancel = { onIntent(AssistantChatIntent.CancelCard(it)) },
                        onEdit = { onIntent(AssistantChatIntent.EditCard(it)) },
                        onUndo = { onIntent(AssistantChatIntent.UndoCard(it)) }
                    )
                }
                if (state.isThinking)
                    item(key = THINKING_KEY) { ThinkingIndicator() }
            }
    }

    if (BuildConfig.DEBUG && showPacks) PacksDialog(onDismiss = { showPacks = false })

    state.editForm?.let { form ->
        ActionEditSheet(
            form = form,
            basicTrial = state.basicTrial,
            onChange = { onIntent(AssistantChatIntent.EditFormChanged(it)) },
            onDismiss = { onIntent(AssistantChatIntent.EditFormDismissed) },
            onSave = { onIntent(AssistantChatIntent.EditFormSaved) }
        )
    }

    if (state.showClearDialog)
        AssistantConfirmDialog(
            title = stringResource(R.string.assistant_clear_title),
            text = stringResource(R.string.assistant_clear_text),
            confirmText = stringResource(R.string.assistant_clear_confirm),
            onConfirm = { onIntent(AssistantChatIntent.ClearChat) },
            onDismiss = { onIntent(AssistantChatIntent.ClearDialogToggled(false)) }
        )
}
