@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.start.settings

import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaCardVariant
import com.zaroslikov.desing.components.feature.FermaSwitch
import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.TopAppBarNew
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.blue_13
import com.zaroslikov.desing.theme.blue_3
import com.zaroslikov.desing.theme.blue_6
import com.zaroslikov.desing.theme.blue_7
import com.zaroslikov.desing.theme.blue_8
import com.zaroslikov.desing.theme.blue_9
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.error_base
import com.zaroslikov.desing.theme.green_11
import com.zaroslikov.desing.theme.green_2
import com.zaroslikov.desing.theme.green_8
import com.zaroslikov.desing.theme.green_9
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_17
import com.zaroslikov.desing.theme.orang_5
import com.zaroslikov.desing.theme.orang_6
import com.zaroslikov.desing.theme.price_green_2
import com.zaroslikov.desing.theme.red_11
import com.zaroslikov.desing.theme.red_13
import com.zaroslikov.desing.theme.red_14
import com.zaroslikov.desing.theme.red_15
import com.zaroslikov.fermacompose2.supportFun.file
import com.zaroslikov.desing.components.AlertDialogBase
import com.zaroslikov.desing.components.BaseBottomSheet
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.CardNewWithTitle
import com.zaroslikov.desing.components.GradientButton
import com.zaroslikov.desing.components.IconTransaction2
import com.zaroslikov.desing.components.TextMiniCard
import com.zaroslikov.desing.components.modifierScreen
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.textBold_20
import com.zaroslikov.fermacompose2.ui.navigation.EventFile
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.fermacompose2.ui.project.finance.category.WarningCard
import com.zaroslikov.fermacompose2.ui.theme.LocalThemeSelection
import com.zaroslikov.fermacompose2.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object SettingsDestination : NavigationDestination {
    override val route = "settings_project"
    override val titleRes = R.string.app_name
}

@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val eventFlow = viewModel.events
    LaunchedEffect(Unit) {
        eventFlow.collect { event ->
            when (event) {
                is EventFile.FileUri -> {
                    if (viewModel.state.value.backupDataText !== event.value) return@collect
                    try {
                        file(context, event.value)
                        viewModel.onIntent(SettingsIntent.OpenExportBottomSheetClick(false))
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        viewModel.exportFailed()
                    }
                }
                else -> Unit
            }
        }
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBarNew(
                title = stringResource(R.string.settings_screen_title),
                navigateBack = onNavigateBack,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        SettingsContainer(
            modifier = Modifier.modifierScreen(innerPadding),
            state = state,
            onIntent = viewModel::onIntent
        )
    }
    if (state.isOpenExportBottomSheet)
        ExportChoice(
            backupDataText = state.backupDataText,
            onExportFailure = viewModel::exportFailed,
            onDismissRequest = { viewModel.onIntent(SettingsIntent.OpenExportBottomSheetClick(false)) },
            onShapeFile = { viewModel.onIntent(SettingsIntent.ExportDatabasePress) }
        )

    if (state.isOpenImportBottomSheet)
        ImportWarning(
            onDismissRequest = { viewModel.onIntent(SettingsIntent.OpenImportBottomSheetClick(false)) },
            onImportDatabase = {
                viewModel.onIntent(SettingsIntent.ImportDatabasePress(it, context))
            }
        )
    if (state.isOpenDeleteBottomSheet)
        DeleteWarning(
            onDismissRequest = { viewModel.onIntent(SettingsIntent.OpenDeleteBottomSheetClick(false)) },
            onDeleteDatabaseClick = { viewModel.onIntent(SettingsIntent.DeleteDatabasePress) }
        )
}


@Composable
private fun SettingsContainer(
    modifier: Modifier = Modifier,
    state: SettingsState,
    onIntent: (SettingsIntent) -> Unit
) {
    Column(
        modifier = modifier.padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        val selection = LocalThemeSelection.current
        AppearanceCard(selection.mode, selection.onSelect)
        NotificationCard()
        /* LanguageCard()*/
        DataManagementCard(
            onExportDatabaseClick = { onIntent(SettingsIntent.OpenExportBottomSheetClick(true)) },
            onImportDatabaseClick = { onIntent(SettingsIntent.OpenImportBottomSheetClick(true)) },
            onDeleteDatabaseClick = { onIntent(SettingsIntent.OpenDeleteBottomSheetClick(true)) }
        )
        DataStorageCard()
    }
}

private val ThemeMode.label: Int
    @StringRes get() = when (this) {
        ThemeMode.SYSTEM -> R.string.settings_theme_system
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.DARK -> R.string.settings_theme_dark
    }

@Composable
internal fun AppearanceCard(current: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    CardNewWithTitle(
        titleRes = R.string.settings_screen_appearance
    ) {
        SD(
            titleRes = R.string.settings_screen_theme,
            supportText = stringResource(current.label),
            icon = R.drawable.outline_bedtime_24,
            color = blue_6,
            iconColor = blue_7,
            onClick = { choosing = true }
        )
    }
    if (choosing) {
        AlertDialogBase(onDismissRequest = { choosing = false }) {
            val actionColor = fermaColors.foreground(green_2)
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.settings_screen_theme), style = textBold_20, color = fermaColors.text)
                Column(Modifier.selectableGroup().padding(top = 8.dp)) {
                    ThemeMode.entries.forEach { option ->
                        val selected = option == current
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = {
                                        choosing = false
                                        if (!selected) onSelect(option)
                                    }
                                )
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(selectedColor = actionColor)
                            )
                            Text(stringResource(option.label), style = text_16, color = fermaColors.text)
                        }
                    }
                }
                TextButton(onClick = { choosing = false }, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.button_text_cancel), color = actionColor)
                }
            }
        }
    }
}

@Composable
private fun NotificationCard() {

    val context = LocalContext.current

    var enabled by remember {
        mutableStateOf(
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        enabled = isGranted
    }

    CardNewWithTitle(
        titleRes = R.string.settings_screen_notification
    ) {
        SD(
            titleRes = R.string.settings_screen_push_notification,
            supportText = stringResource(
                if (enabled) R.string.settings_screen_on_s
                else R.string.settings_screen_off_s
            ),
            icon = R.drawable.baseline_notifications_none_24,
            color = orang_5,
            iconColor = orang_6
        ) {
            FermaSwitch(
                checked = enabled,
                onCheckedChange = {
                    if (enabled) {
                        openNotificationSettings(context)
                    } else {
                        if (Build.VERSION.SDK_INT >= 33) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openNotificationSettings(context)
                        }
                    }
                }
            )
        }
    }
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    context.startActivity(intent)
}

@Composable
private fun LanguageCard() {
    CardNewWithTitle(
        titleRes = R.string.settings_screen_language
    ) {
        SD(
            titleRes = R.string.settings_screen_language_interface,
            supportText = stringResource(R.string.settings_screen_language_russian),
            icon = R.drawable.baseline_notifications_none_24,
            color = blue_9,
            iconColor = blue_8
        ) {
            TextMiniCard(
                value = "RU",
                textColor = blue_8,
                backgroundColor = blue_3
            )
        }
    }
}

@Composable
private fun DataManagementCard(
    onExportDatabaseClick: () -> Unit,
    onImportDatabaseClick: () -> Unit,
    onDeleteDatabaseClick: () -> Unit
) {
    CardNewWithTitle(
        titleRes = R.string.settings_screen_data_management
    ) {
        SD(
            titleRes = R.string.settings_screen_exporting_data,
            supportText = stringResource(R.string.settings_screen_upload_all_projects),
            icon = R.drawable.outline_upload_24,
            color = green_8,
            iconColor = green_9,
            onClick = onExportDatabaseClick
        )
        SD(
            titleRes = R.string.settings_screen_importing_data,
            supportText = stringResource(R.string.settings_screen_upload_projects_from_file),
            icon = R.drawable.outline_download_24,
            color = blue_9,
            iconColor = blue_8,
            onClick = onImportDatabaseClick
        )
        HorizontalDivider(thickness = 1.dp, color = fermaColors.control)
        SD(
            titleRes = R.string.settings_screen_clear_all_data,
            supportText = stringResource(R.string.settings_screen_delete_all_projects_and_settings),
            icon = DesingR.drawable.baseline_delete_24,
            color = red_15,
            iconColor = red_14,
            titleColor = fermaColors.error,
            onClick = onDeleteDatabaseClick
        )
    }
}

@Composable
private fun DataStorageCard() {
    FermaCard(
        title = stringResource(R.string.settings_screen_data_storage),
        description = stringResource(R.string.settings_screen_data_storage_text),
        variant = FermaCardVariant.Warning
    )
}

@Composable
fun SD(
    @StringRes titleRes: Int,
    supportText: String? = null,
    @DrawableRes icon: Int,
    color: Color,
    iconColor: Color,
    titleColor: Color = fermaColors.text,
    onClick: (() -> Unit)? = null,
    content: (@Composable RowScope.() -> Unit)? = null
) {
    val stackAction = content != null &&
        LocalConfiguration.current.screenWidthDp.dp < 172.dp + 120.dp * LocalDensity.current.fontScale
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                onClick?.let {
                    Modifier
                        .clip(shape = RoundedCornerShape(10.dp))
                        .clickable { it() }
                } ?: Modifier
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconTransaction2(
                sizeCard = 36.dp,
                icon = icon,
                iconColor = fermaColors.foreground(iconColor),
                boxColor = fermaColors.container(color)
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    stringResource(titleRes),
                    style = if (stackAction) text_16.copy(lineBreak = LineBreak.Heading) else text_16,
                    color = titleColor
                )
                supportText?.let {
                    Text(it, style = text_14, color = fermaColors.secondaryText)
                }
                if (stackAction) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, content = content)
                }
            }
        }
        if (!stackAction) content?.invoke(this)
    }
}

@Composable
private fun ExportChoice(
    backupDataText: String?,
    onExportFailure: () -> Unit,
    onDismissRequest: () -> Unit,
    onShapeFile: () -> Unit
) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let {
            val text = backupDataText ?: return@let
            try {
                checkNotNull(context.contentResolver.openOutputStream(uri)).use { stream ->
                    stream.write(text.toByteArray())
                }
                onDismissRequest()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                onExportFailure()
            }
        }
    }
    BaseBottomSheet(
        title = stringResource(R.string.settings_screen_export_data),
        supText = if (backupDataText == null) null else stringResource(R.string.settings_screen_choice_save_data),
        skipPartiallyExpanded = false,
        onDismissRequest = onDismissRequest,
    ) {
        if (backupDataText == null) {
            Text("Подготовка резервной копии…")
            return@BaseBottomSheet
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ChoiceProjectCard(
                titleRes = R.string.settings_screen_save_in_device,
                supportText = R.string.settings_screen_save_in_device_data,
                icon = R.drawable.outline_file_save_24,
                color = green_8,
                colorIcon = green_9,
                borderColor = green_11,
                containerColor = price_green_2
            ) {
                try {
                    launcher.launch("ferma_data.json")
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    onExportFailure()
                }
            }
            ChoiceProjectCard(
                titleRes = R.string.settings_screen_send_file,
                supportText = R.string.settings_screen_send_file_data,
                icon = R.drawable.outline_share_24,
                color = blue_13,
                colorIcon = blue_8,
                borderColor = blue_13,
                containerColor = blue_3
            ) {
                onShapeFile()
            }
        }
    }
}


@Composable
fun ImportWarning(
    onDismissRequest: () -> Unit,
    onImportDatabase: (String?) -> Unit
) {

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val loadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val importedText = try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader().readText()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
            onImportDatabase(importedText)
        }
    }
    BaseBottomSheet(
        title = stringResource(R.string.settings_screen_warning),
        supText = stringResource(R.string.settings_screen_confirm_action),
        onDismissRequest = onDismissRequest,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            FermaCard(
                title = stringResource(R.string.settings_screen_import_data_title),
                description = stringResource(R.string.settings_screen_import_data_text),
                variant = FermaCardVariant.Warning
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GradientButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(R.string.settings_screen_confirm_and_select_file),
                    onClick = { loadLauncher.launch("application/json") },
                    prefixIconRes = R.drawable.outline_check_circle_24,
                    paddingValues = PaddingValues(16.dp),
                    colors = listOf(Color(0xFF00A63E), Color(0xFF009966))
                )
                GradientButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(R.string.button_text_cancel),
                    onClick = onDismissRequest,
                    paddingValues = PaddingValues(16.dp),
                    colors = listOf(fermaColors.control, fermaColors.control), textColor = fermaColors.foreground(dark)
                )
            }
        }
    }
}


@Composable
fun DeleteWarning(
    onDismissRequest: () -> Unit,
    onDeleteDatabaseClick: () -> Unit
) {
    BaseBottomSheet(
        title = stringResource(R.string.settings_screen_warning_delete),
        supText = stringResource(R.string.settings_screen_confirm_delete),
        skipPartiallyExpanded = true,
        onDismissRequest = onDismissRequest
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            WarningCard(
                colorBackground = red_11,
                colorBorder = red_15,
                colorIcon = orang_17,
                colorTitle = orang_17,
                colorText = red_14,
                icon = DesingR.drawable.baseline_delete_24,
                title = R.string.settings_screen_delete_data_title,
                text = R.string.settings_screen_delete_data_text
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GradientButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(R.string.settings_screen_delete_all_data),
                    onClick = { onDeleteDatabaseClick() },
                    prefixIconRes = DesingR.drawable.baseline_delete_24,
                    paddingValues = PaddingValues(16.dp),
                    colors = listOf(red_13, error_base)
                )
                GradientButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(R.string.button_text_cancel),
                    onClick = onDismissRequest,
                    paddingValues = PaddingValues(16.dp),
                    colors = listOf(fermaColors.control, fermaColors.control), textColor = fermaColors.foreground(dark)
                )
            }
        }
    }
}


@Composable
private fun ChoiceProjectCard(
    @StringRes titleRes: Int,
    @StringRes supportText: Int,
    @DrawableRes icon: Int,
    color: Color,
    colorIcon: Color,
    borderColor: Color,
    containerColor: Color,
    onClick: () -> Unit
) {
    BorderCard(
        borderColor = fermaColors.container(borderColor),
        containerColor = fermaColors.container(containerColor),
        padding = PaddingValues(16.dp),
        shape = RoundedCornerShape(16.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            IconTransaction2(
                sizeCard = 48.dp,
                icon = icon,
                iconColor = fermaColors.foreground(colorIcon),
                boxColor = fermaColors.container(color)
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(stringResource(titleRes), style = text_16, color = fermaColors.text)
                Text(stringResource(supportText), style = text_12, color = fermaColors.foreground(marengo))
            }
        }
    }
}
