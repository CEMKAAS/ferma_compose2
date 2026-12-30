package com.zaroslikov.fermacompose2.ui.project.mainScreen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.zaroslikov.desing.components.feature.FermaBottomBar
import com.zaroslikov.desing.components.feature.FermaBottomBarItem
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.toDrawRes
import com.zaroslikov.fermacompose2.supportFun.toNav
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.ui.finance.FinanceDestination
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.fermacompose2.ui.navigation.ProjectNavHost
import com.zaroslikov.fermacompose2.ui.project.sections.workspace.HomeDestination
import com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen.WarehouseDestination


object MainProjectsDestination : NavigationDestination {
    override val route = "MainProject"
    override val titleRes = R.string.app_name
    const val itemIdArg = "itemId"
    const val templateArg = "template"
    val routeWithArgs = "$route/{$itemIdArg}?$templateArg={$templateArg}"
}

@Composable
fun MainProjectScreen(
    rootNavController: NavController,
    itemPT: Long,
    ioOpenTemplate: Boolean
) {
    val projectNavController = rememberNavController()

    val startDestination = if (ioOpenTemplate) Destination.MAGAZINE else Destination.WAREHOUSE
    var selectedDestination by rememberSaveable { mutableStateOf(startDestination) }
    // Экран внутри проекта (доска продукции) может спрятать нижний бар — режим «на весь экран»
    val hideBottomBar = remember { mutableStateOf(false) }
    val entry by projectNavController.currentBackStackEntryAsState()
    val selectedTab = when (entry?.destination?.route) {
        HomeDestination.routeWithArgs -> Destination.MAGAZINE
        WarehouseDestination.routeWithArgs -> Destination.WAREHOUSE
        FinanceDestination.routeWithArgs -> Destination.FINANCE
        else -> selectedDestination
    }
    // После «Назад» вложенные экраны должны наследовать вкладку открывшегося раздела.
    LaunchedEffect(selectedTab) { selectedDestination = selectedTab }

    fun selectDestination(destination: Destination) {
        projectNavController.navigate(route = destination.toNav(itemPT)) {
            popUpTo(projectNavController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
        selectedDestination = destination
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            AnimatedVisibility(
                visible = !hideBottomBar.value,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                FermaBottomBar {
                    Destination.entries.forEach { destination ->
                        FermaBottomBarItem(
                            selected = destination == selectedTab,
                            iconRes = destination.toDrawRes(),
                            label = stringResource(destination.toResId()),
                            onClick = { selectDestination(destination) }
                        )
                    }
                }
            }
        }
    ) { contentPadding ->
        CompositionLocalProvider(LocalHideProjectBottomBar provides hideBottomBar) {
            ProjectNavHost(
                modifier = Modifier.padding(contentPadding),
                isOpenTemplate = ioOpenTemplate,
                rootNavController = rootNavController,
                navController = projectNavController,
                openRecycling = {
                    selectDestination(Destination.MAGAZINE)
                    if (projectNavController.currentDestination?.route != HomeDestination.routeWithArgs) {
                        projectNavController.popBackStack(HomeDestination.routeWithArgs, inclusive = false)
                    }
                    projectNavController.currentBackStackEntry?.savedStateHandle?.set(HomeDestination.openRecycling, true)
                },
                itemPT = itemPT
            )
        }
    }
}

/**
 * Флаг «спрятать нижний бар проекта». Экран внутри [ProjectNavHost] (доска продукции в режиме
 * «на весь экран») выставляет его в true и обязан сбросить при уходе с экрана.
 */
val LocalHideProjectBottomBar = compositionLocalOf<MutableState<Boolean>?> { null }


enum class Destination {
    MAGAZINE, WAREHOUSE, FINANCE
}
