@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.start.first

import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.domain.models.enums.AppIcon
import com.zaroslikov.domain.models.table.DomainProjectTable
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.TopAppBarStart2
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaCardVariant
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.error_base
import com.zaroslikov.desing.theme.gray_7
import com.zaroslikov.desing.theme.gray_8
import com.zaroslikov.desing.theme.green_11
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.green_8
import com.zaroslikov.desing.theme.green_9
import com.zaroslikov.desing.theme.green_g_1
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.grey
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_15
import com.zaroslikov.desing.theme.orang_17
import com.zaroslikov.desing.theme.orang_2
import com.zaroslikov.desing.theme.orang_3
import com.zaroslikov.desing.theme.orang_4
import com.zaroslikov.desing.theme.orang_5
import com.zaroslikov.desing.theme.orang_6
import com.zaroslikov.desing.theme.orang_8
import com.zaroslikov.desing.theme.orang_9
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.price_green_2
import com.zaroslikov.desing.theme.red_11
import com.zaroslikov.desing.theme.red_13
import com.zaroslikov.desing.theme.red_14
import com.zaroslikov.desing.theme.red_15
import com.zaroslikov.desing.components.BaseBottomSheet
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.CardClips
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.desing.components.CircularProgress
import com.zaroslikov.fermacompose2.ui.elements.DrawerSheetNew
import com.zaroslikov.desing.components.GradientButton
import com.zaroslikov.desing.components.IconAndTextNew
import com.zaroslikov.fermacompose2.ui.elements.ProjectIcon
import com.zaroslikov.desing.components.IconTransaction2
import com.zaroslikov.desing.components.NeonGlowFab
import com.zaroslikov.fermacompose2.ui.elements.TextField.DropdownMenuEdit
import com.zaroslikov.fermacompose2.ui.elements.bottomSheet.ChoiceProjectBottomSheet
import com.zaroslikov.fermacompose2.ui.elements.bottomSheet.IncubatorChicksBottomSheet
import com.zaroslikov.fermacompose2.ui.elements.bottomSheet.QrCodeWarningType
import com.zaroslikov.fermacompose2.ui.elements.bottomSheet.QrCodeWarningBottomSheet
import com.zaroslikov.fermacompose2.ui.elements.bottomSheet.QrScannerScreen
import com.zaroslikov.desing.components.modifierScreenLazy
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.fermacompose2.ui.navigation.UiEvent
import com.zaroslikov.fermacompose2.ui.project.finance.category.WarningCard
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.EmptyState
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.InventoryBody
import io.appmetrica.analytics.AppMetrica
import kotlinx.coroutines.launch

object FirstDestination : NavigationDestination {
    override val route = "First"
    override val titleRes = R.string.app_name
    const val itemIdArg = "itemId"
    val routeWithArgs = "$route/{$itemIdArg}"
}

@Composable
fun FirstScreen(
    navigateToItemProject: (Pair<Long, Boolean>) -> Unit,
    navigateToItemIncubator: (Long) -> Unit,
    navigateToProject: (Long) -> Unit,
    navigateToIncubator: (Long) -> Unit,
    navigateToProfile: () -> Unit,
    navigateToAboutApp: () -> Unit,
    navigateToSettings: () -> Unit,
    viewModel: FirstViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val eventFlow = viewModel.navigation
    val colors = listOf(price_green, green_9)
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var showBottomSheet by remember { mutableStateOf(false) }
    val drawerClose = {
        scope.launch {
            drawerState.apply {
                if (isClosed) open() else close()
            }
        }
    }

    LaunchedEffect(Unit) {
        eventFlow.collect { event ->
            when (event) {
                is UiEvent.Navigate -> navigateToItemProject(event.value to true)
                else -> Unit
            }
        }
    }

    if (state.isLoading) CircularProgress()
    else
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                DrawerSheetNew(
                    onProfileClick = {
                        navigateToProfile()
                        AppMetrica.reportEvent("Переход в профиль")
                    },
                    onSettingsClick = {
                        navigateToSettings()
                        AppMetrica.reportEvent("Переход в настройки")
                    },
                    onAboutAppClick = {
                        navigateToAboutApp()
                        AppMetrica.reportEvent("Переход в о приложении")
                    },
                    onCloseClick = { drawerClose() }
                )
            }
        ) {
            Scaffold(
                topBar = {
                    TopAppBarStart2(
                        title = R.string.start_screen_title,
                        isArchive = state.isArchive,
                        infoBottomSheet = { drawerClose() },
                        onArchiveClick = { viewModel.onIntent(FirstIntent.ArchiveModeClicked) }
                    )
                },
                floatingActionButtonPosition = FabPosition.Center,
                floatingActionButton = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = dimensionResource(DesingR.dimen.padding_medium)),
                        horizontalArrangement = if (state.list.isNotEmpty()) Arrangement.SpaceBetween else Arrangement.End
                    ) {
                        if (state.list.isNotEmpty())
                            NeonGlowFab(
                                iconRes = R.drawable.outline_qr_code_scanner_24,
                                colors = colors,
                            ) { viewModel.onIntent(FirstIntent.OpenQrCodeScanner(true)) }
                        NeonGlowFab(
                            colors = colors,
                        ) { showBottomSheet = true }
                    }
                }
            ) { innerPadding ->
                if (state.isLoading)
                    CircularProgress(
                        modifier = Modifier.padding(innerPadding),
                    )
                else
                    StartScreenContainer2(
                        modifier = Modifier.modifierScreenLazy(innerPadding),
                        itemList = state.list,
                        brieflyList = state.archiveList,
                        isArchiveMode = state.isArchive,
                        onEditProjectClick = { navigateToProject(it) },
                        onEditIncubatorClick = { navigateToIncubator(it) },
                        onArchiveClick = { viewModel.onIntent(FirstIntent.ArchiveClicked(it)) },
                        onArchiveIncubatorClick = {
                            viewModel.onIntent(
                                FirstIntent.OpenArchiveIncubatorBottomSheetClicked(
                                    true,
                                    it
                                )
                            )
                        },
                        onUnarchiveClick = {
                            viewModel.onIntent(FirstIntent.UnarchiveClicked(it))
                        },
                        onDeleteClick = {
                            viewModel.onIntent(
                                FirstIntent.OpenDeleteBottomSheetClicked(
                                    true,
                                    it
                                )
                            )
                        },
                        onNavigationProject = { navigateToItemProject(it to false) },
                        onNavigationIncubator = { navigateToItemIncubator(it) })

                if (showBottomSheet)
                    ChoiceProjectBottomSheet(
                        onDismissRequest = { showBottomSheet = false },
                        onIncubatorProject = { navigateToIncubator(-1) },
                        onAddProject = { navigateToProject(-1) }
                    )

                if (state.isOpenQrScannerBottomSheet)
                    QrScannerScreen(
                        onQrDetected = { viewModel.onIntent(FirstIntent.QrCodeScanner(it)) },
                        onDismissRequest = {
                            viewModel.onIntent(FirstIntent.OpenQrCodeScanner(false))
                        }
                    )

                if (state.isOpenArchiveIncubatorBottomSheet)
                    WarningArchiveBottomSheet(
                        onDismissRequest = {
                            viewModel.onIntent(
                                FirstIntent.OpenArchiveIncubatorBottomSheetClicked(
                                    false
                                )
                            )
                        },
                        onArchiveIncubatorClick = {
                            viewModel.onIntent(FirstIntent.ArchiveClicked(null))
                        }
                    )

                if (state.isOpenDeleteBottomSheet)
                    WarningDeleteBottomSheet(
                        isProject = state.currentProjectTable?.mode ?: true,
                        onDismissRequest = {
                            viewModel.onIntent(
                                FirstIntent.OpenDeleteBottomSheetClicked(
                                    false
                                )
                            )
                        },
                        onDeleteDatabaseClick = { viewModel.onIntent(FirstIntent.DeleteClicked) }
                    )
                if (state.isOpenWaringQrCode)
                    QrCodeWarningBottomSheet(
                        qrCodeWarningType = QrCodeWarningType.GLOBAL,
                        onDismissRequest = {
                            viewModel.onIntent(FirstIntent.OpenWarningQrCodeClick(false))
                        },
                        onScannerClick = {
                            viewModel.onIntent(
                                FirstIntent.OpenQrCodeScanner(
                                    true
                                )
                            )
                        },
                    )
                if (state.isOpenChoiceProjectBottomSheet)
                    ChoiceProjectBottomSheet(
                        list = state.projectListForTemplate,
                        onDismissRequest = {
                            viewModel.onIntent(
                                FirstIntent.OpenMultiProjectBottomSheetClick(false)
                            )
                        }
                    ) { viewModel.onIntent(FirstIntent.ChoiceProjectForTemplateClick(it)) }
                state.incubatorChicks?.let { chicks ->
                    IncubatorChicksBottomSheet(
                        chicks = chicks,
                        projects = state.chicksProjects,
                        onDismissRequest = { viewModel.onIntent(FirstIntent.IncubatorChicksDismiss) },
                        onNewProjectClick = { viewModel.onIntent(FirstIntent.IncubatorChicksToNewProject) },
                        onProjectClick = { viewModel.onIntent(FirstIntent.IncubatorChicksToProject(it)) },
                    )
                }
            }
        }
}

@Composable
private fun StartScreenContainer2(
    modifier: Modifier = Modifier,
    isArchiveMode: Boolean,
    itemList: List<DomainProjectTable>,
    brieflyList: List<DomainProjectTable>,
    onEditProjectClick: (Long) -> Unit,
    onEditIncubatorClick: (Long) -> Unit,
    onDeleteClick: (DomainProjectTable) -> Unit,
    onArchiveClick: (DomainProjectTable) -> Unit,
    onArchiveIncubatorClick: (DomainProjectTable) -> Unit,
    onNavigationProject: (Long) -> Unit,
    onNavigationIncubator: (Long) -> Unit,
    onUnarchiveClick: (DomainProjectTable) -> Unit
) {
    InventoryBody(
        modifier = modifier,
        details = !isArchiveMode,
        // NeonGlowFab 64dp + отступ FAB от низа Scaffold 16dp + 8dp запаса,
        // иначе FAB перекрывает кнопки последней карточки
        bottomContentPadding = 88.dp,
        itemList = itemList,
        searchList = itemList,
        brieflyList = brieflyList,
        detailCard = { index, item ->
            ProjectCard(
                projectTable = item,
                onEditClick = {
                    if (item.mode) onEditProjectClick(item.id)
                    else onEditIncubatorClick(item.id)

                    Log.i("edit", "StartScreenContainer2: ${item.id}")
                },
                onArchiveClick = {
                    if (item.mode) onArchiveClick(item)
                    else onArchiveIncubatorClick(item)
                },
                onDeleteClick = { onDeleteClick(item) },
                onNavigationProject = {
                    if (item.mode) onNavigationProject(item.id)
                    else onNavigationIncubator(item.id)
                }
            )
        },
        brieflyCard = { item ->
            ProjectCard(
                projectTable = item,
                onUnarchiveClick = { onUnarchiveClick(item) },
                onDeleteClick = { onDeleteClick(item) },
                onNavigationProject = {
                    if (item.mode) onNavigationProject(item.id)
                    else onNavigationIncubator(item.id)
                }
            )
        },
        detailEmptyState = EmptyState(
            title = R.string.start_screen_no_data_title,
            message = R.string.start_screen_no_data_message,
            icon = R.drawable.ic_new_logo_2,
            iconSize = 164.dp
        ),
        brieflyEmptyState = EmptyState(
            title = R.string.start_screen_no_data_archive_title,
            message = R.string.start_screen_no_data_archive_message,
            support = R.string.is_empty,
            icon = DesingR.drawable.baseline_archive_24
        ),
        iconColor = fermaColors.accent,
        backgroundColor = fermaColors.container(green_g_1),
        isArchive = false,
        isBorderCard = false, searchBrieflyList = brieflyList,
    )
}

@Composable
private fun ProjectCard(
    projectTable: DomainProjectTable,
    onEditClick: (() -> Unit)? = null,
    onDeleteClick: () -> Unit,
    onArchiveClick: (() -> Unit)? = null,
    onUnarchiveClick: (() -> Unit)? = null,
    onNavigationProject: () -> Unit
) {
    val (iconProject, iconColor) = if (projectTable.mode) AppIcon.LIVESTOCK to price_green_2 else AppIcon.EGG to orang_8

    val colors = if (projectTable.archive) listOf(grey, gray_7) else
        if (projectTable.mode) listOf(green_6, green_shamrock)
        else listOf(orang_9, orang_15)

    // Учитываем поля карточки, значок проекта и меню. Дата должна помещаться целиком.
    val detailsWidth = LocalConfiguration.current.screenWidthDp.dp - 206.dp
    val stackDetails = detailsWidth < 104.dp * LocalDensity.current.fontScale
    CardFieldNew(
        onClick = onNavigationProject,
        colors = colors
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                ProjectIcon(
                    imagePath = projectTable.imagePath,
                    currentIcon = projectTable.currentIcon ?: iconProject,
                    color = iconColor,
                    isArchive = projectTable.archive,
                    sizeCard = 64.dp,
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = projectTable.title,
                        style = text_16,
                        color = fermaColors.text
                    )
                    if (!stackDetails) ProjectDetails(projectTable)
                }
            }
            DropdownMenuEdit(
                onEditClick = onEditClick,
                onArchiveClick = onArchiveClick,
                onUnarchiveClick = onUnarchiveClick,
                onDeleteClick = onDeleteClick
            )
        }
        if (stackDetails) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProjectDetails(projectTable)
            }
        }
    }
}

@Composable
private fun ProjectDetails(project: DomainProjectTable) {
    val foreground = when {
        project.archive -> fermaColors.foreground(marengo)
        project.mode -> fermaColors.foreground(green_9)
        else -> fermaColors.foreground(orang_6)
    }
    CardClips(
        colorBackground = if (project.archive) fermaColors.control
            else fermaColors.container(if (project.mode) price_green_2 else orang_4),
        colorBorder = fermaColors.container(when {
            project.archive -> gray_8
            project.mode -> green_11
            else -> orang_5
        }),
        colorText = foreground,
        value = stringResource(if (project.mode) R.string.start_screen_common_project else R.string.bottom_bar_incubator),
        icon = when {
            project.archive -> DesingR.drawable.baseline_archive_24
            project.mode -> R.drawable.outline_work_24
            else -> R.drawable.outline_egg_24
        },
        colorIcon = foreground
    )
    IconAndTextNew(
        iconRes = DesingR.drawable.baseline_calendar_month_24,
        valueString = project.date,
        iconColor = fermaColors.secondaryText
    )
}

@Composable
private fun ChoiceProjectBottomSheet(
    onDismissRequest: () -> Unit,
    onAddProject: () -> Unit,
    onIncubatorProject: () -> Unit
) {
    val bottomSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = bottomSheetState,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    stringResource(R.string.start_screen_create_new_project),
                    style = text_16,
                    color = fermaColors.text
                )
                Text(
                    stringResource(R.string.start_screen_choice_type_project),
                    style = text_14,
                    color = fermaColors.secondaryText
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChoiceProjectCard(
                    titleRes = R.string.start_screen_common_project,
                    supportText = stringResource(R.string.start_screen_common_project_support),
                    icon = R.drawable.outline_work_24,
                    color = fermaColors.container(green_8),
                    colorIcon = fermaColors.foreground(green_9),
                    borderColor = fermaColors.container(green_11),
                    containerColor = fermaColors.container(price_green_2)
                ) { onAddProject() }
                ChoiceProjectCard(
                    titleRes = R.string.start_screen_incubator_project,
                    supportText = stringResource(R.string.start_screen_incubator_project_support),
                    icon = R.drawable.outline_egg_24,
                    color = fermaColors.container(orang_5),
                    colorIcon = fermaColors.foreground(orang_6),
                    borderColor = fermaColors.container(orang_5),
                    containerColor = fermaColors.container(orang_3)
                ) { onIncubatorProject() }
            }
        }
    }
}

@Composable
private fun ChoiceProjectCard(
    @StringRes titleRes: Int,
    supportText: String,
    @DrawableRes icon: Int,
    color: Color,
    colorIcon: Color,
    borderColor: Color,
    containerColor: Color,
    onClick: () -> Unit
) {
    BorderCard(
        borderColor = borderColor,
        containerColor = containerColor,
        padding = PaddingValues(16.dp),
        shape = RoundedCornerShape(16.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTransaction2(
                    sizeCard = 48.dp,
                    icon = icon,
                    iconColor = colorIcon,
                    boxColor = color
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(stringResource(titleRes), style = text_16, color = fermaColors.text)
                    Text(
                        supportText, style = text_12, color = fermaColors.secondaryText
                    )
                }
            }
            Icon(
                painterResource(R.drawable.baseline_chevron_right_24),
                contentDescription = null,
                tint = fermaColors.inactive,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}


@Composable
private fun WarningArchiveBottomSheet(
    onDismissRequest: () -> Unit,
    onArchiveIncubatorClick: () -> Unit
) {
    BaseBottomSheet(
        title = stringResource(R.string.settings_screen_warning),
        supText = stringResource(R.string.start_screen_archive_incubator),
        skipPartiallyExpanded = false,
        onDismissRequest = onDismissRequest,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            FermaCard(
                title = stringResource(R.string.start_screen_archive_incubator_title),
                description = stringResource(R.string.start_screen_archive_incubator_text),
                variant = FermaCardVariant.Warning
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GradientButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(R.string.start_screen_in_archive),
                    onClick = { onArchiveIncubatorClick() },
                    paddingValues = PaddingValues(16.dp),
                    colors = listOf(orang_2, orang_2)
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
private fun WarningDeleteBottomSheet(
    isProject: Boolean,
    onDismissRequest: () -> Unit,
    onDeleteDatabaseClick: () -> Unit
) {
    BaseBottomSheet(
        title = stringResource(R.string.settings_screen_warning_delete),
        supText = stringResource(if (isProject) R.string.start_screen_delete_project else R.string.start_screen_delete_incubator),
        skipPartiallyExpanded = false,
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
                title = R.string.start_screen_delete_title,
                text = if (isProject) R.string.start_screen_delete_project_text else R.string.start_screen_delete_incubator_text
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GradientButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(R.string.start_screen_delete),
                    onClick = { onDeleteDatabaseClick() },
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
