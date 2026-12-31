package com.zaroslikov.assistant.ui.packs

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.assistant.R
import com.zaroslikov.assistant.speech.AssistantVoice
import com.zaroslikov.assistant.speech.VoiceSettings
import com.zaroslikov.assistant.data.packs.InstalledPack
import com.zaroslikov.assistant.data.packs.PackSource
import com.zaroslikov.assistant.ui.components.AssistantConfirmDialog
import com.zaroslikov.assistant.ui.theme.assistantAccentContainer
import com.zaroslikov.assistant.ui.theme.textBold_16
import com.zaroslikov.assistant.ui.theme.textBold_20
import com.zaroslikov.assistant.ui.theme.text_14
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaTextField

@Composable
internal fun PacksDialog(onDismiss: () -> Unit, viewModel: PacksViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val send = viewModel::onIntent
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) send(PacksIntent.Install(PackSource.Local(uri)))
    }
    var pendingRemoval by remember { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(viewModel, expanded) {
        if (expanded) send(PacksIntent.Refresh)
    }

    Dialog(onDismissRequest = { if (!state.busy) onDismiss() }) {
        Surface(shape = RoundedCornerShape(20.dp), color = fermaColors.card, contentColor = fermaColors.text) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.assistant_packs), style = textBold_20)
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VoiceChoice()
                    Text(stringResource(R.string.assistant_packs_hint), style = text_14, color = fermaColors.foreground(marengo))
                    TextButton(onClick = { expanded = !expanded }, enabled = !state.busy) {
                        val label = if (expanded) R.string.assistant_hide_extra_packs else R.string.assistant_extra_packs
                        Text(stringResource(label))
                    }
                    if (expanded) {
                        val demos = state.demos
                        state.additionalPacks.forEach { pack ->
                            InstalledCard(
                                pack = pack,
                                enabled = !state.busy && !pack.busy,
                                remove = { pendingRemoval = pack.packId },
                                rollback = { send(PacksIntent.Rollback(pack.packId)) }
                            )
                        }
                        OutlinedButton(
                            onClick = { picker.launch(arrayOf("*/*")) },
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(stringResource(R.string.assistant_pack_import)) }
                        DownloadForm(enabled = !state.busy) {
                            send(PacksIntent.Install(PackSource.Download(it)))
                        }
                        if (demos.isNotEmpty()) {
                            Text(stringResource(R.string.assistant_pack_kit), style = textBold_16)
                            Text(stringResource(R.string.assistant_pack_kit_hint), style = text_14)
                            demos.forEach { name ->
                                OutlinedButton(
                                    onClick = { send(PacksIntent.Install(PackSource.Bundled(name))) },
                                    enabled = !state.busy,
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(stringResource(R.string.assistant_pack_install, name)) }
                            }
                        }
                    }
                }
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (expanded) state.message?.let { Text(stringResource(it), style = text_14, color = fermaColors.foreground(marengo)) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (state.canCancel) {
                        TextButton(onClick = { send(PacksIntent.Cancel) }) {
                            Text(stringResource(R.string.assistant_cancel))
                        }
                    } else {
                        TextButton(enabled = !state.busy, onClick = onDismiss) {
                            Text(stringResource(R.string.assistant_pack_close))
                        }
                    }
                }
            }
        }
    }
    pendingRemoval?.let { id ->
        AssistantConfirmDialog(
            title = stringResource(R.string.assistant_pack_delete_title, id),
            text = stringResource(R.string.assistant_pack_delete_hint),
            confirmText = stringResource(R.string.assistant_delete),
            onConfirm = {
                pendingRemoval = null
                send(PacksIntent.Remove(id))
            },
            onDismiss = { pendingRemoval = null }
        )
    }
}

@Composable
private fun InstalledCard(pack: InstalledPack, enabled: Boolean, remove: () -> Unit, rollback: () -> Unit) {
    FermaCard(
        containerColor = assistantAccentContainer,
        padding = PaddingValues(16.dp),
        elevation = 0.dp,
        shape = RoundedCornerShape(14.dp),
        border = null,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(pack.packId, style = textBold_16, color = fermaColors.text)
        if (pack.packId.startsWith("demo-")) {
            Text(stringResource(R.string.assistant_demo_only), style = text_14)
        }
        val size = Formatter.formatShortFileSize(LocalContext.current, pack.installedBytes)
        Text(stringResource(R.string.assistant_pack_details, pack.kind, pack.version, size), style = text_14)
        if (!pack.healthy) Text(stringResource(R.string.assistant_pack_corrupt), color = fermaColors.error)
        if (pack.busy) Text(stringResource(R.string.assistant_pack_in_use), color = fermaColors.foreground(marengo))
        pack.previousVersion?.let {
            TextButton(onClick = rollback, enabled = enabled) {
                Text(stringResource(R.string.assistant_pack_rollback, it))
            }
        }
        TextButton(onClick = remove, enabled = enabled) {
            Text(stringResource(R.string.assistant_delete), color = fermaColors.error)
        }
    }
}

@Composable
private fun DownloadForm(enabled: Boolean, download: (String) -> Unit) {
    // URL может содержать временный ключ. Не сохраняем его в состоянии Activity или чата.
    var url by remember { mutableStateOf<String?>(null) }
    if (url == null) {
        OutlinedButton(onClick = { url = "" }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.assistant_pack_link))
        }
    } else {
        val address = url.orEmpty().trim()
        val valid = address.startsWith("https://", ignoreCase = true) && address.length > 8
        FermaTextField(
            value = url.orEmpty(),
            onValueChange = { url = it },
            label = stringResource(R.string.assistant_pack_url),
            placeholder = stringResource(DesingR.string.field_url_hint),
            enabled = enabled
        )
        Row {
            TextButton(onClick = { url = null }, enabled = enabled) {
                Text(stringResource(R.string.assistant_cancel))
            }
            TextButton(onClick = { url = null; download(address) }, enabled = enabled && valid) {
                Text(stringResource(R.string.assistant_pack_download))
            }
        }
    }
}

@Composable
private fun VoiceChoice() {
    val context = LocalContext.current
    val settings = remember(context) { VoiceSettings(context) }
    var selected by remember(settings) { mutableStateOf(settings.selected) }

    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistantVoice.entries.forEach { voice ->
            val checked = voice == selected
            val (name, description) = when (voice) {
                AssistantVoice.DENIS -> R.string.assistant_voice_denis to R.string.assistant_voice_male
                AssistantVoice.IRINA -> R.string.assistant_voice_irina to R.string.assistant_voice_female
            }
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (checked) assistantAccentContainer else fermaColors.card)
                    .selectable(
                        selected = checked,
                        role = Role.RadioButton,
                        onClick = {
                            settings.selected = voice
                            selected = voice
                        }
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RadioButton(selected = checked, onClick = null)
                Column {
                    Text(stringResource(name), style = textBold_16, color = fermaColors.text)
                    Text(stringResource(description), style = text_14, color = fermaColors.foreground(marengo))
                }
            }
        }
    }
}
