package com.zaroslikov.fermacompose2.ui.project.sections.note.list_screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.domain.models.DomainNoteTable
import com.zaroslikov.fermacompose2.TopAppBarNewFilter
import com.zaroslikov.desing.theme.blue_1
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.grey_3
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_11
import com.zaroslikov.desing.theme.orang_12
import com.zaroslikov.desing.theme.orang_13
import com.zaroslikov.desing.theme.orang_14
import com.zaroslikov.desing.theme.orang_7
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.desing.components.CircularProgress
import com.zaroslikov.desing.components.IconAndTextNew
import com.zaroslikov.desing.components.IconTransaction2
import com.zaroslikov.desing.components.NeonGlowFab
import com.zaroslikov.fermacompose2.ui.elements.TextField.DropdownMenuEdit
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextNoteNew
import com.zaroslikov.desing.components.SearchBar
import com.zaroslikov.desing.components.modifierScreenLazy
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.fermacompose2.supportFun.dateBuilder
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.fermacompose2.ui.elements.сompositions.WarningDeleteBottomSheet
import com.zaroslikov.fermacompose2.supportFun.monthToResString
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.EmptyState
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.InventoryBody
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.DetailBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.EntryBottomSheet


object NoteDestination : NavigationDestination {
    override val route = "Note"
    override val titleRes = R.string.app_name
    const val itemIdArg = "itemId"
    val routeWithArgs = "$route/{$itemIdArg}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteScreen(
    modifier: Modifier = Modifier,
    navigateBack: () -> Unit,
    viewModel: NoteViewModel = hiltViewModel()
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val state by viewModel.state.collectAsStateWithLifecycle()

    val colors = listOf(orang_11, orang_12)

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBarNewFilter(
                title = stringResource(R.string.note_screen_title),
                navigateBack = navigateBack,
                scrollBehavior = scrollBehavior,
                content = {
                    SearchBar(
                        value = state.textSearch,
                        onValueChange = { viewModel.onIntent(NoteListIntent.SearchChanged(it)) },
                        intRes = R.string.note_screen_search_note
                    )
                }
            )
        },
        floatingActionButton = {
            if (!state.isArchive)
                NeonGlowFab(colors = colors,) {
                    viewModel.onIntent(NoteListIntent.OpenBottomSheetEntry(true))
                }
        },
    ) { innerPadding ->
        if (state.isLoading)
            CircularProgress(
                modifier = modifier.padding(innerPadding),
            )
        else
            NoteContainer(
                modifier = modifier
                    .modifierScreenLazy(innerPadding),
                itemList = state.list,
                color = fermaColors.foreground(colors.first()),
                searchList = state.searchList,
                isArchive = state.isArchive,
                onEditClick = { viewModel.onIntent(NoteListIntent.OpenBottomSheetEntry(true, it)) },
                onDeleteClick = { viewModel.onIntent(NoteListIntent.OpenBottomSheetDelete(it)) },
                onDetailClick = {
                    viewModel.onIntent(NoteListIntent.OpenBottomSheetDetail(it))
                }
            )
        if (state.isOpenBottomSheetEntry)
            NoteEntryBottomSheet(
                colors = colors,
                state = state.currentProduct,
                onIntent = viewModel::onIntent
            )
        if (state.isOpenBottomSheetDetail)
            NoteDetailBottomSheet(
                state = state.detailDomainNoteTable,
                colors = colors,
                isArchive = state.isArchive,
                onIntent = viewModel::onIntent
            )
        if (state.isOpenBottomSheetDelete)
            WarningDeleteNoteBottomSheet(
                state = state.detailDomainNoteTable,
                color = fermaColors.foreground(colors.first()),
                onDismissRequest = { viewModel.onIntent(NoteListIntent.OpenBottomSheetDelete(null)) },
                onDeleteClick = { viewModel.onIntent(NoteListIntent.Delete) }
            )
    }
}

@Composable
private fun NoteContainer(
    modifier: Modifier = Modifier,
    color: Color = fermaColors.foreground(blue_1),
    isArchive: Boolean,
    itemList: List<DomainNoteTable>,
    searchList: List<DomainNoteTable>,
    onEditClick: (DomainNoteTable) -> Unit,
    onDeleteClick: (Long) -> Unit,
    onDetailClick: (Long) -> Unit,
) {
    InventoryBody(
        modifier = modifier,
        details = true,
        itemList = itemList,
        searchList = searchList,
        brieflyList = emptyList<Int>(), searchBrieflyList = emptyList(),
        detailCard = { index, item ->
            NoteCard(
                title = item.title,
                note = item.note,
                date = item.date,
                color = color,
                isArchive = isArchive,
                onEditClick = { onEditClick(item) },
                onDeleteClick = { onDeleteClick(item.id) },
                onDetailClick = { onDetailClick(item.id) }
            )
        },
        brieflyCard = {},
        detailEmptyState = EmptyState(
            title = R.string.message_no_data_title_note,
            message = R.string.message_no_data_message_note,
            icon = R.drawable.baseline_sticky_note_2_24
        ),
        iconColor = fermaColors.foreground(orang_7),
        backgroundColor = fermaColors.container(orang_13), isArchive = isArchive
    )
}

@Composable
private fun WarningDeleteNoteBottomSheet(
    state: DomainNoteTable,
    color: Color,
    onDismissRequest: () -> Unit,
    onDeleteClick: () -> Unit
) {
    WarningDeleteBottomSheet(
        onDismissRequest = onDismissRequest,
        onDeleteClick = onDeleteClick,
        titleRes = R.string.base_section_delete_note,
        supportRes = R.string.base_section_delete_support_note,
        textRes = R.string.base_section_warning_note,
        textButtonRes = R.string.base_section_button_delete_note
    ) {
        NoteCard(
            title = state.title,
            note = state.note,
            date = state.date,
            color = color,
            isArchive = true,
        )
    }
}


@Composable
fun NoteCard(
    title: String,
    note: String,
    date: String,
    color: Color,
    isArchive: Boolean,
    onDetailClick: (() -> Unit)? = null,
    onEditClick: () -> Unit = {},
    onDeleteClick: () -> Unit = {}
) {
    val date = date.split(".")
    val monthText = stringResource(id = monthToResString(date[1].toInt()))
    val date2 = dateBuilder(date[0].toInt(), monthText, date[2].toInt())
    val cardField: @Composable () -> Unit = {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconTransaction2(
                        icon = R.drawable.baseline_sticky_note_2_24,
                        iconColor = color,
                        boxColor = fermaColors.container(orang_13)
                    )
                    Text(
                        text = title,
                        style = text_16,
                        color = fermaColors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isArchive)
                    DropdownMenuEdit(
                        onEditClick = onEditClick,
                        onDeleteClick = onDeleteClick
                    )
            }
            Text(
                text = note, style = text_16, color = fermaColors.foreground(marengo), maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            IconAndTextNew(
                iconRes = DesingR.drawable.baseline_calendar_month_24,
                valueString = date2,
                iconColor = color
            )
        }
    }
    if (onDetailClick != null)
        CardFieldNew(
            onClick = onDetailClick
        ) { cardField() }
    else BorderCard { cardField() }

}

@Composable
private fun NoteEntryBottomSheet(
    colors: List<Color>,
    state: NoteEntryState2,
    onIntent: (NoteListIntent) -> Unit
) {
    EntryBottomSheet(
        titleEntryRes = R.string.note_screen_title_entry,
        titleEditRes = R.string.note_screen_title_edit,
        isEntry = state.isEntry,
        enabledButton = state.hasAnyError,
        colors = colors,
        onDismissRequest = {
            onIntent(
                NoteListIntent.OpenBottomSheetEntry(
                    false,
                    isSaveStateForBottomSheet = true
                )
            )
        },
        onSecondDismissRequest = {
            onIntent(NoteListIntent.OpenBottomSheetEntry(false))
        },
        onInsertClick = { onIntent(NoteListIntent.Insert) },
        onUpdateClick = { onIntent(NoteListIntent.Update) }
    ) {
        OutlinedTextNew(
            value = state.title,
            onValueChange = { onIntent(NoteListIntent.TitleChanged(it)) },
            isError = state.error.isErrorTitle,
            labelIntRes = R.string.note_screen_note_title,
            isNecessarily = true,
            supportingText = R.string.note_screen_note_support_title
        )
        OutlinedTextNoteNew(
            value = state.note,
            onValueChange = { onIntent(NoteListIntent.NoteChanged(it)) },
            labelIntRes = R.string.note_screen_note_text,
            supportingText = R.string.note_screen_note_support_text,
            minLines = 6
        )
    }
}

@Composable
private fun NoteDetailBottomSheet(
    state: DomainNoteTable,
    isArchive: Boolean,
    colors: List<Color>,
    onIntent: (NoteListIntent) -> Unit
) {
    val date = state.date.split(".")
    val monthText = stringResource(id = monthToResString(date[1].toInt()))

    DetailBottomSheet(
        title = state.title,
        colors = colors,
        isArchive = isArchive,
        onUpdateClick = { onIntent(NoteListIntent.OpenBottomSheetEntry(true, state)) },
        onDeleteClick = {
            onIntent(NoteListIntent.OpenBottomSheetDelete(state.id))
            onIntent(NoteListIntent.OpenBottomSheetDetail(null))
        },
        onDismissRequest = {
            onIntent(NoteListIntent.OpenBottomSheetDetail(null))
        }
    ) {
        Text(
            text = dateBuilder(date[0].toInt(), monthText, date[2].toInt()),
            style = text_14,
            color = fermaColors.foreground(grey_3)
        )
        BorderCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(26.dp),
            shape = RoundedCornerShape(16.dp),
            borderWidth = 2.dp,
            borderColor = fermaColors.pick(orang_14, fermaColors.border),
            containerColor = fermaColors.container(orang_13).copy(alpha = 0.5f)
        ) {
            Text(text = state.note, style = text_16, color = fermaColors.foreground(dark), textAlign = TextAlign.Justify)
        }
    }
}




