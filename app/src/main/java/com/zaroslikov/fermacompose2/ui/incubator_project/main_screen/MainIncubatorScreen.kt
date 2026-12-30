package com.zaroslikov.fermacompose2.ui.incubator_project.main_screen

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.zaroslikov.fermacompose2.ui.incubator_project.AddIncubator.AddIncubatorDestination
import com.zaroslikov.fermacompose2.ui.incubator_project.finance.FinanceIncubatorDestination
import com.zaroslikov.fermacompose2.ui.incubator_project.journal.JournalDestination
import com.zaroslikov.fermacompose2.ui.navigation.IncubatorNavHost
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination

object MainIncubatorDestination : NavigationDestination {
    override val route = "MainIncubatorProject"
    override val titleRes = R.string.app_name
    const val itemIdArg = "itemId"
    val routeWithArgs = "$route/{$itemIdArg}"
}

@Composable
fun MainIncubatorScreen(
    rootNavController: NavController,
    itemPT: Long
) {
    val projectNavController = rememberNavController()
    val entry by projectNavController.currentBackStackEntryAsState()
    val selectedTab = when (entry?.destination?.route) {
        JournalDestination.routeWithArgs, AddIncubatorDestination.routeWithArgs -> DestinationIncubator.JOURNAL
        FinanceIncubatorDestination.routeWithArgs -> DestinationIncubator.FINANCE
        else -> DestinationIncubator.BOOKMARK
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            FermaBottomBar {
                DestinationIncubator.entries.forEach { destination ->
                    FermaBottomBarItem(
                        selected = destination == selectedTab,
                        iconRes = destination.toDrawRes(),
                        label = stringResource(destination.toResId()),
                        onClick = {
                            projectNavController.navigate(route = destination.toNav(itemPT)) {
                                popUpTo(projectNavController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
            }
        }
    ) { contentPadding ->
        IncubatorNavHost(
            navController = projectNavController,
            rootNavController = rootNavController,
            itemPT = itemPT,
            modifier = Modifier.padding(contentPadding)
        )
    }
}

enum class DestinationIncubator {
    JOURNAL, BOOKMARK, FINANCE
}
