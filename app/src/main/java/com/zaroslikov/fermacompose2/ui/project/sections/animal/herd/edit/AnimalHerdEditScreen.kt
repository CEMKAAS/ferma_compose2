@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.project.sections.animal.herd.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.enums.AppIcon
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaCardVariant
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.price_green_2
import com.zaroslikov.desing.components.GradientButton
import com.zaroslikov.fermacompose2.ui.elements.TextField.AnimalNameOutlinedTextNew
import com.zaroslikov.desing.components.TopAppBarBack
import com.zaroslikov.desing.components.CircularProgress
import com.zaroslikov.desing.components.modifierScreen
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.fermacompose2.ui.navigation.UiEvent
import com.zaroslikov.fermacompose2.ui.warehouse.MainSettingsCard

object AnimalHerdEditDestination : NavigationDestination {
    override val route = "animal_herd_edit"
    override val titleRes = R.string.app_name
    const val itemIdPT = "itemIdPT"
    const val itemId = "itemId"
    val routeWithArgs = "$route?$itemIdPT={$itemIdPT}&$itemId={$itemId}"
}

@Composable
fun AnimalHerdEditScreen(
    navigateBack: () -> Unit,
    viewModel: AnimalHerdEditViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    LaunchedEffect(Unit) {
        viewModel.navigation.collect { event ->
            if (event is UiEvent.NavigateBack) navigateBack()
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBarBack(
                intRes = R.string.animal_herd_edit_title,
                onNavigateBackClick = navigateBack,
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        if (state.isLoading)
            CircularProgress(modifier = Modifier.padding(innerPadding))
        else
            Column(
                modifier = Modifier.modifierScreen(innerPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                MainSettingsCard(
                    currentIcon = state.currentIcon ?: AppIcon.PETS,
                    imagePath = state.imagePath,
                    iconList = state.iconList,
                    iconBoxColor = fermaColors.container(price_green_2),
                    onImageSelected = { viewModel.onIntent(AnimalHerdEditIntent.ImagePathClicked(it)) },
                    onIconSelected = { viewModel.onIntent(AnimalHerdEditIntent.IconClicked(it)) },
                )
                AnimalNameOutlinedTextNew(
                    value = state.name,
                    onValueChange = { viewModel.onIntent(AnimalHerdEditIntent.NameChanged(it)) },
                    isAnimalGroup = true,
                    isErrorTitle = state.name.isBlank()
                )
                FermaCard(
                    title = stringResource(R.string.animal_composite_edit_title),
                    description = stringResource(R.string.animal_composite_edit_text),
                    variant = FermaCardVariant.Warning
                )
                GradientButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(DesingR.string.button_text_edit_title),
                    onClick = { viewModel.onIntent(AnimalHerdEditIntent.Save) },
                    colors = listOf(price_green, green_shamrock),
                    enabled = state.canSave,
                    paddingValues = PaddingValues(vertical = 14.dp)
                )
            }
    }
}
