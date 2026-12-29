package com.zaroslikov.fermacompose2.ui.navigation

import android.net.Uri
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.zaroslikov.assistant.ui.navigation.AssistantDestination
import com.zaroslikov.assistant.ui.navigation.assistantNavGraph
import com.zaroslikov.calendar.ui.calendarNavGraph
import com.zaroslikov.calendar.ui.calendarRoute
import com.zaroslikov.crm.ui.navigation.CrmDestination
import com.zaroslikov.crm.ui.navigation.crmNavGraph
import com.zaroslikov.domain.models.enums.WarehouseCard
import com.zaroslikov.todo.ui.navigation.TodoDestination
import com.zaroslikov.todo.ui.navigation.todoNavGraph
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.ui.finance.FinanceDestination
import com.zaroslikov.fermacompose2.ui.finance.FinanceScreen
import com.zaroslikov.fermacompose2.ui.project.finance.analysis.FinanceAnalysisDestination
import com.zaroslikov.fermacompose2.ui.project.finance.analysis.FinanceAnalysisProduct
import com.zaroslikov.fermacompose2.ui.project.finance.category.FinanceCategoryScreen2
import com.zaroslikov.fermacompose2.ui.project.finance.traceBoard.TraceBoardDestination
import com.zaroslikov.fermacompose2.ui.project.finance.traceBoard.TraceBoardScreen
import com.zaroslikov.fermacompose2.ui.project.finance.category.FinanceIncomeExpensesDestination
import com.zaroslikov.fermacompose2.ui.project.mainScreen.MainProjectsDestination
import com.zaroslikov.fermacompose2.ui.project.sections.workspace.HomeDestination
import com.zaroslikov.fermacompose2.ui.project.sections.workspace.SectionWorkspaceScreen
import com.zaroslikov.fermacompose2.ui.project.sections.animal.animalCard.AnimalCardDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.herd.card.AnimalHerdCardDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.herd.card.AnimalHerdCardScreen
import com.zaroslikov.fermacompose2.ui.project.sections.animal.herd.count.AnimalHerdCountDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.herd.count.AnimalHerdCountScreen
import com.zaroslikov.fermacompose2.ui.project.sections.animal.herd.edit.AnimalHerdEditDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.herd.edit.AnimalHerdEditScreen
import com.zaroslikov.fermacompose2.ui.project.sections.animal.animalCard.AnimalCardProduct
import com.zaroslikov.fermacompose2.ui.project.sections.animal.edit.AnimalEditDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.edit.AnimalEditProduct
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.count.AnimalCountDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.pregnancy.AnimalPregnancyDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.pregnancy.AnimalPregnancyScreen
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.count.AnimalCountScreen
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.size.AnimalSizeDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.size.AnimalSizeScreen
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.vaccination.AnimalVaccinationDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.vaccination.AnimalVaccinationScreen
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.weight.AnimalWeightDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.weight.AnimalWeightScreen
import com.zaroslikov.fermacompose2.ui.project.sections.animal.list_screen.AnimalDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.list_screen.AnimalListScreen
import com.zaroslikov.fermacompose2.ui.project.sections.note.list_screen.NoteDestination
import com.zaroslikov.fermacompose2.ui.project.sections.note.list_screen.NoteScreen
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.RecyclingListDestination
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.RecyclingListScreen
import com.zaroslikov.fermacompose2.ui.warehouse.WarehouseEditDestination
import com.zaroslikov.fermacompose2.ui.warehouse.WarehouseEditScreen
import com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen.WarehouseDestination
import com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen.WarehouseBalanceDestination
import com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen.WarehouseBalanceScreen
import com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen.WarehouseScreen
import com.zaroslikov.fermacompose2.ui.start.first.FirstDestination
import io.appmetrica.analytics.AppMetrica


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectNavHost(
    navController: NavHostController,
    itemPT: Long,
    modifier: Modifier = Modifier,
    rootNavController: NavController,
    isOpenTemplate: Boolean,
    openRecycling: () -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = if (isOpenTemplate) "${HomeDestination.route}/$itemPT" else "${WarehouseDestination.route}/${itemPT}",
        modifier = modifier
    ) {
        composable(
            route = WarehouseDestination.routeWithArgs,
            arguments = listOf(navArgument(WarehouseDestination.itemIdArg) {
                type = NavType.LongType
            })
        ) { entry ->
            val warehouseProjectId = entry.arguments?.getLong(WarehouseDestination.itemIdArg) ?: itemPT
            WarehouseScreen(
                navigateToStart = {
                    rootNavController.navigate(FirstDestination.route) {
                        popUpTo(0) {
                            inclusive = true
                        }
                        launchSingleTop = true
                    }
                },
                navigateToEdit = { rootNavController.navigate(nav(WarehouseEditDestination.route, it.toString())) },
                navigateToAssistant = {
                    navController.navigate(AssistantDestination.routeFor(warehouseProjectId)) { launchSingleTop = true }
                    AppMetrica.reportEvent("Переход в помощник")
                },
                navigateToCard = { card ->
                    val id = warehouseProjectId.toString()
                    val route = when (card) {
                        WarehouseCard.CALENDAR -> calendarRoute(warehouseProjectId)
                        WarehouseCard.TASKS -> nav(TodoDestination.route, id)
                        WarehouseCard.NOTES -> nav(NoteDestination.route, id)
                        WarehouseCard.RECYCLING -> nav(RecyclingListDestination.route, id)
                        WarehouseCard.PRODUCTION, WarehouseCard.FEED, WarehouseCard.GOODS ->
                            nav(WarehouseBalanceDestination.route, id, card.code)
                    }
                    navController.navigate(route) { launchSingleTop = true }
                }
            )
        }
        composable(
            route = WarehouseBalanceDestination.routeWithArgs,
            arguments = listOf(
                navArgument(WarehouseDestination.itemIdArg) { type = NavType.LongType },
                navArgument(WarehouseBalanceDestination.cardArg) { type = NavType.StringType }
            )
        ) { entry ->
            val balanceCard = WarehouseCard.entries.first {
                it.code == entry.arguments?.getString(WarehouseBalanceDestination.cardArg)
            }
            val warehouseEntry = remember(entry) {
                navController.getBackStackEntry(WarehouseDestination.routeWithArgs)
            }
            WarehouseBalanceScreen(
                card = balanceCard,
                navigateBack = { navController.popBackStack() },
                navigateToAnalysis = { navController.navigateToAnalysis(it) },
                viewModel = hiltViewModel(warehouseEntry)
            )
        }
        composable(
            route = RecyclingListDestination.routeWithArgs,
            arguments = listOf(navArgument(WarehouseDestination.itemIdArg) { type = NavType.LongType })
        ) {
            RecyclingListScreen(
                navigateBack = { navController.popBackStack() },
                openRecycling = {
                    navController.popBackStack()
                    openRecycling()
                }
            )
        }
        composable(
            route = WarehouseEditDestination.routeWithArgs,
            arguments = listOf(navArgument(WarehouseEditDestination.itemIdArg) {
                type = NavType.LongType
            })
        ) {
            WarehouseEditScreen(
                navigateBack = navController::popBackStack
            )
        }

        composable(
            route = FinanceDestination.routeWithArgs,
            arguments = listOf(navArgument(FinanceDestination.itemIdArg) {
                type = NavType.IntType
            })
        ) {
            FinanceScreen(
                navigateToIncomeExpenses = {
                    navController.navigate(
                        navNull(
                            FinanceIncomeExpensesDestination.route,
                            FinanceIncomeExpensesDestination.itemIdArg,
                            it.first.toString(),
                            FinanceIncomeExpensesDestination.itemIdArgTwo,
                            it.second.toString()
                        )
                    )
                },
                navigateToCrm = {
                    navController.navigate("${CrmDestination.route}/$itemPT")
                }
            )
        }

        // Раздел CRM живёт в модуле :crm, граф экранов подключается целиком
        crmNavGraph(navController)
        // Задачи проекта — модуль :todo, вход со склада
        todoNavGraph(navController)
        calendarNavGraph(navController)
        assistantNavGraph(navController)

        composable(
            route = FinanceIncomeExpensesDestination.routeWithArgs,
            arguments = listOf(navArgument(FinanceIncomeExpensesDestination.itemIdArg) {
                type = NavType.LongType
            }, navArgument(FinanceIncomeExpensesDestination.itemIdArgTwo) {
                type = NavType.StringType
            })
        ) {
            FinanceCategoryScreen2(navigateBack = { navController.popBackStack() })
        }
        composable(
            route = FinanceAnalysisDestination.routeWithArgs,
            arguments = listOf(
                navArgument(FinanceAnalysisDestination.itemIdArg) {
                    type = NavType.LongType
                }, navArgument(FinanceAnalysisDestination.itemIdArgTwo) {
                    type = NavType.StringType
                },
                navArgument(FinanceAnalysisDestination.itemIdArgTree) {
                    type = NavType.StringType
                })
        ) {
            FinanceAnalysisProduct(
                navigateBack = { navController.popBackStack() },
                navigateToTraceBoard = { navController.navigateToTraceBoard(it) }
            )
        }
        composable(
            route = TraceBoardDestination.routeWithArgs,
            arguments = listOf(
                navArgument(TraceBoardDestination.itemIdArg) {
                    type = NavType.LongType
                }, navArgument(TraceBoardDestination.itemIdArgTwo) {
                    type = NavType.StringType
                },
                navArgument(TraceBoardDestination.itemIdArgTree) {
                    type = NavType.StringType
                })
        ) {
            TraceBoardScreen(
                navigateBack = { navController.popBackStack() },
                navigateToTraceBoard = { navController.navigateToTraceBoard(it) }
            )
        }

        // Section
        composable(
            route = HomeDestination.routeWithArgs,
            arguments = listOf(
                navArgument(HomeDestination.itemIdArg) {
                    type = NavType.LongType
                })
        ) {
            val handle = it.savedStateHandle
            val requested by handle.getStateFlow(HomeDestination.openRecycling, false).collectAsStateWithLifecycle()
            SectionWorkspaceScreen(
                openRecycling = requested,
                onRecyclingOpened = { handle[HomeDestination.openRecycling] = false },
                navigationToFirstScreen = { rootNavController.navigate(FirstDestination.route) },
                navigateToItemCard = {
                    navController.navigate(
                        navNull(
                            route = AnimalCardDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString(),
                        )
                    )
                },
                navigateToHerdCard = {
                    navController.navigate(
                        navNull(
                            route = AnimalHerdCardDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString(),
                        )
                    )
                },
                navigationToAnalysis = { navController.navigateToAnalysis(it) },
                navigateToItemProject = { navController.navigate("${MainProjectsDestination.route}/${it.first}?${MainProjectsDestination.templateArg}=${it.second}") },
            )
        }

        //Note
        composable(
            route = NoteDestination.routeWithArgs,
            arguments = listOf(navArgument(NoteDestination.itemIdArg) {
                type = NavType.LongType
            })
        ) {
            NoteScreen(navigateBack = navController::popBackStack)
        }

        // Animal
        composable(
            route = AnimalDestination.routeWithArgs,
            arguments = listOf(navArgument(AnimalDestination.itemIdArg) {
                type = NavType.LongType
            })
        ) {
            AnimalListScreen()
        }

        composable(
            route = AnimalEditDestination.routeWithArgs,
            arguments = listOf(
                navArgument(AnimalEditDestination.itemIdPT) {
                    type = NavType.LongType
                },
                navArgument(AnimalEditDestination.itemId) {
                    type = NavType.LongType
                    defaultValue = -1
                })
        ) {
            AnimalEditProduct(
                navigateBack = { navController.popBackStack() })
        }

        // Сборная группа
        composable(
            route = AnimalHerdCountDestination.routeWithArgs,
            arguments = listOf(navArgument(AnimalHerdCountDestination.itemIdPT) {
                type = NavType.LongType
            }, navArgument(AnimalHerdCountDestination.itemId) {
                type = NavType.LongType
            })
        ) {
            AnimalHerdCountScreen(
                navigateBack = { navController.popBackStack() },
                onNavigateAnimalCard = {
                    navController.navigate(
                        navNull(
                            route = AnimalCardDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString()
                        )
                    )
                }
            )
        }

        composable(
            route = AnimalHerdCardDestination.routeWithArgs,
            arguments = listOf(navArgument(AnimalHerdCardDestination.itemIdPT) {
                type = NavType.LongType
            }, navArgument(AnimalHerdCardDestination.itemId) {
                type = NavType.LongType
            })
        ) {
            AnimalHerdCardScreen(
                navigateBack = { navController.popBackStack() },
                onNavigateEdit = {
                    navController.navigate(
                        navNull(
                            route = AnimalHerdEditDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString()
                        )
                    )
                },
                onNavigateCount = {
                    navController.navigate(
                        navNull(
                            route = AnimalHerdCountDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString()
                        )
                    )
                },
                onNavigateAnimalCard = {
                    navController.navigate(
                        navNull(
                            route = AnimalCardDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString()
                        )
                    )
                }
            )
        }

        composable(
            route = AnimalHerdEditDestination.routeWithArgs,
            arguments = listOf(navArgument(AnimalHerdEditDestination.itemIdPT) {
                type = NavType.LongType
            }, navArgument(AnimalHerdEditDestination.itemId) {
                type = NavType.LongType
            })
        ) {
            AnimalHerdEditScreen(navigateBack = { navController.popBackStack() })
        }

        composable(
            route = AnimalCardDestination.routeWithArgs,
            arguments = listOf(navArgument(AnimalCardDestination.itemIdPT) {
                type = NavType.LongType
            }, navArgument(AnimalCardDestination.itemId) {
                type = NavType.LongType
            })
        ) {
            AnimalCardProduct(
                navigateBack = { navController.popBackStack() },
                onNavigateSetting = {
                    navController.navigate(
                        navNull(
                            route = AnimalEditDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString()
                        )
                    )
                },
                onNavigateSize = {
                    navController.navigate(
                        navNull(
                            route = AnimalSizeDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString()
                        )
                    )
                },
                onNavigateWeight = {
                    navController.navigate(
                        navNull(
                            route = AnimalWeightDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString()
                        )
                    )
                },
                onNavigateCount = {
                    navController.navigate(
                        navNull(
                            route = AnimalCountDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString()
                        )
                    )
                },
                onNavigateVaccination = {
                    navController.navigate(
                        navNull(
                            route = AnimalVaccinationDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString()
                        )
                    )
                },
                onNavigateAnimalCard = {
                    navController.navigate(
                        navNull(
                            route = AnimalCardDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString()
                        )
                    )
                },
                onNavigateHerdCard = {
                    navController.navigate(
                        navNull(
                            route = AnimalHerdCardDestination.route,
                            itemOne = it.first.toString(),
                            itemTwo = it.second.toString()
                        )
                    )
                },
                onNavigatePregnancy = {
                    navController.navigate(
                        navNull(
                            route = AnimalPregnancyDestination.route,
                            itemOneRoute = AnimalPregnancyDestination.itemIdPT,
                            itemOne = it.first.toString(),
                            itemTwoRoute = AnimalPregnancyDestination.itemId,
                            itemTwo = it.second.toString()
                        )
                    )
                }
            )
        }

        composable(
            route = AnimalSizeDestination.routeWithArgs,
            arguments = listOf(navArgument(AnimalSizeDestination.itemIdPT) {
                type = NavType.LongType
            }, navArgument(AnimalSizeDestination.itemId) {
                type = NavType.LongType
            })
        ) {
            AnimalSizeScreen(
                navigateBack = { navController.popBackStack() },
            )
        }
        composable(
            route = AnimalWeightDestination.routeWithArgs,
            arguments = listOf(navArgument(AnimalWeightDestination.itemIdPT) {
                type = NavType.LongType
            }, navArgument(AnimalWeightDestination.itemId) {
                type = NavType.LongType
            })
        ) {
            AnimalWeightScreen(
                navigateBack = { navController.popBackStack() },
            )
        }
        composable(
            route = AnimalVaccinationDestination.routeWithArgs,
            arguments = listOf(navArgument(AnimalVaccinationDestination.itemIdPT) {
                type = NavType.LongType
            }, navArgument(AnimalVaccinationDestination.itemId) {
                type = NavType.LongType
            })
        ) {
            AnimalVaccinationScreen(
                navigateBack = { navController.popBackStack() },
            )
        }
        composable(
            route = AnimalCountDestination.routeWithArgs,
            arguments = listOf(navArgument(AnimalCountDestination.itemIdPT) {
                type = NavType.LongType
            }, navArgument(AnimalCountDestination.itemId) {
                type = NavType.LongType
            })
        ) {
            AnimalCountScreen(
                navigateBack = { navController.popBackStack() }
            )
        }
        composable(
            route = AnimalPregnancyDestination.routeWithArgs,
            arguments = listOf(navArgument(AnimalPregnancyDestination.itemIdPT) {
                type = NavType.LongType
            }, navArgument(AnimalPregnancyDestination.itemId) {
                type = NavType.LongType
            })
        ) {
            AnimalPregnancyScreen(
                navigateBack = { navController.popBackStack() },
                onNavigateAnimalCard = {
                    navController.navigate(
                        navNull(
                            route = AnimalCardDestination.route,
                            itemOneRoute = AnimalCardDestination.itemIdPT,
                            itemOne = it.first.toString(),
                            itemTwoRoute = AnimalCardDestination.itemId,
                            itemTwo = it.second.toString()
                        )
                    )
                }
            )
        }
    }
}


/** Анализ продукта: название кодируется — в нём могут быть «/», «?», «%» и т. п. */
private fun NavController.navigateToAnalysis(product: Triple<Long, String, Suffix>) {
    if (product.second.isBlank()) return
    navigate(
        nav(
            FinanceAnalysisDestination.route,
            product.first.toString(),
            Uri.encode(product.second),
            product.third.toString()
        )
    )
}

/** Доска продукции: название продукта кодируется — в нём могут быть «/», пробелы и т. п. */
private fun NavController.navigateToTraceBoard(product: Triple<Long, String, Suffix>) {
    // Пустое название дало бы маршрут «traceBoard/1//KG», который не совпадает ни с одним экраном
    if (product.second.isBlank()) return
    navigate(
        nav(
            TraceBoardDestination.route,
            product.first.toString(),
            Uri.encode(product.second),
            product.third.toString()
        )
    )
}
