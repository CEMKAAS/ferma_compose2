package com.zaroslikov.fermacompose2.ui.project.sections.workspace

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.zaroslikov.desing.components.feature.FermaJournalTab
import com.zaroslikov.desing.components.feature.FermaJournalTabs
import com.zaroslikov.desing.theme.violet_13
import com.zaroslikov.desing.theme.violet_15
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.toColorList
import com.zaroslikov.fermacompose2.supportFun.toDrawRes
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.AddScreen
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.Page
import com.zaroslikov.fermacompose2.ui.project.sections.animal.list_screen.AnimalListScreen
import com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen.ExpensesScreen
import com.zaroslikov.fermacompose2.ui.project.sections.feed.FeedScreen
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingScreen
import com.zaroslikov.fermacompose2.ui.project.sections.sale.list_screen.SaleScreen
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffScreen
import kotlinx.coroutines.launch

object HomeDestination : NavigationDestination {
    override val route = "home"
    override val titleRes = R.string.app_name
    const val itemIdArg = "itemId"
    const val templateArg = "template"
    const val openRecycling = "openRecycling"
    val routeWithArgs = "$route/{$itemIdArg}?$templateArg={$templateArg}"
}

@Composable
fun SectionWorkspaceScreen(
    navigationToFirstScreen: () -> Unit,
    navigateToItemProject: (Pair<Long, Boolean>) -> Unit,
    navigateToItemCard: (Pair<Long, Long>) -> Unit,
    navigateToHerdCard: (Pair<Long, Long>) -> Unit,
    navigationToAnalysis: (Triple<Long, String, Suffix>) -> Unit,
    openRecycling: Boolean,
    onRecyclingOpened: () -> Unit,
    viewModel: SectionWorkspaceViewModel = hiltViewModel()
) {
    val pages = Page.entries

    val pagerState = rememberPagerState(
        pageCount = { pages.size },
        initialPage = if (openRecycling) Page.RECYCLING.ordinal else Page.ADD.ordinal
    )

    val pageRequest = viewModel.pageRequest
    LaunchedEffect(pageRequest, openRecycling) {
        if (openRecycling) {
            pagerState.scrollToPage(Page.RECYCLING.ordinal)
            onRecyclingOpened()
        } else if (pageRequest != null) {
            pagerState.animateScrollToPage(pageRequest)
            viewModel.onPageRequestHandled()
        }
    }

    val scope = rememberCoroutineScope()
    Column {
        JournalSectionTabs(
            selectedIndex = pagerState.currentPage,
            onTabSelected = { index -> scope.launch { pagerState.animateScrollToPage(index) } }
        )
        HorizontalPager(
            state = pagerState
        ) { pageIndex ->
            when (pages[pageIndex]) {
                Page.ADD -> AddScreen(
                    navigationToAnalysis = { navigationToAnalysis(it) },
                    navigateToItemProject = { navigateToItemProject(it) },
                    navigateToFirstScreen = { navigationToFirstScreen() }
                )

                Page.SALE -> SaleScreen(
                    navigateToItemProject = { navigateToItemProject(it) },
                    navigateToFirstScreen = { navigationToFirstScreen() }
                )

                Page.EXPENSES -> ExpensesScreen(
                    navigateToItemProject = { navigateToItemProject(it) },
                    navigateToFirstScreen = { navigationToFirstScreen() }
                )

                Page.WRITE_OFF -> WriteOffScreen(
                    navigateToItemProject = { navigateToItemProject(it) },
                    navigateToFirstScreen = { navigationToFirstScreen() }
                )

                Page.FEED -> FeedScreen()
                Page.RECYCLING -> RecyclingScreen()

                Page.ANIMAL -> AnimalListScreen(
                    navigateToItemCard = navigateToItemCard,
                    navigateToHerdCard = navigateToHerdCard
                )
            }
        }
    }
}

@Composable
internal fun JournalSectionTabs(selectedIndex: Int, onTabSelected: (Int) -> Unit) {
    val tabs = Page.entries.map { page ->
        val color = page.toColorList()
        FermaJournalTab(
            iconRes = page.toDrawRes(),
            label = stringResource(page.toResId()),
            color = color,
            selectedBackground = if (page == Page.RECYCLING) {
                Brush.linearGradient(listOf(violet_13, violet_15))
            } else SolidColor(color)
        )
    }
    FermaJournalTabs(tabs, selectedIndex, onTabSelected)
}
