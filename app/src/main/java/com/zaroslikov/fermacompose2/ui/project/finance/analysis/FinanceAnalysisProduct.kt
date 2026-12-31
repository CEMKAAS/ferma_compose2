@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.project.finance.analysis

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.components.feature.FermaSegmentedButtons
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.domain.models.dto.finance.DomainTransaction
import com.zaroslikov.domain.models.enums.AppIcon
import com.zaroslikov.domain.models.enums.FinanceCategory
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.TopAppBarNewFilter
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.gray_6
import com.zaroslikov.desing.theme.green_1
import com.zaroslikov.desing.theme.green_2
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.green_9
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.price_green_2
import com.zaroslikov.fermacompose2.supportFun.DomainChartPoint
import com.zaroslikov.fermacompose2.supportFun.dateToday
import com.zaroslikov.fermacompose2.supportFun.toColorIconBorderSecond
import com.zaroslikov.fermacompose2.supportFun.toColorIconSecond
import com.zaroslikov.fermacompose2.supportFun.toColorList
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.supportFun.toTransactionDrawRes
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaCardDefaults
import com.zaroslikov.desing.components.feature.FermaCardVariant
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.desing.components.CardNewWithTitle
import com.zaroslikov.desing.components.CategoryBorderCard
import com.zaroslikov.desing.components.CircularProgress
import com.zaroslikov.fermacompose2.ui.elements.CountColorCard
import com.zaroslikov.desing.components.IconAndTextNew
import com.zaroslikov.desing.components.IconCircle
import com.zaroslikov.desing.components.IconCircleText
import com.zaroslikov.desing.components.IconFinance
import com.zaroslikov.desing.components.IconTransaction2
import com.zaroslikov.desing.components.TextMiniCard
import com.zaroslikov.fermacompose2.ui.elements.WhiteTenCard
import com.zaroslikov.desing.components.modifierScreen
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.text_18
import com.zaroslikov.desing.theme.text_36
import com.zaroslikov.desing.components.CircleShape
import com.zaroslikov.fermacompose2.ui.elements.сompositions.CustomLineChart
import com.zaroslikov.fermacompose2.ui.elements.сompositions.FilterDateElement
import com.zaroslikov.desing.components.BaseSlider
import com.zaroslikov.desing.components.DateRangePickerModal
import com.zaroslikov.desing.components.SliderGradient
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.supportFun.monthToResString2
import com.zaroslikov.fermacompose2.ui.elements.AdsCard
import com.zaroslikov.desing.components.BorderShowAllButton
import com.zaroslikov.fermacompose2.ui.project.sections.animal.list_screen.IconAnimal
import com.zaroslikov.desing.theme.violet_1
import com.zaroslikov.desing.theme.violet_4
import com.zaroslikov.desing.theme.violet_5
import com.zaroslikov.desing.theme.violet_6
import com.zaroslikov.desing.theme.white


object FinanceAnalysisDestination : NavigationDestination {
    override val route = "financeAnalysis"
    override val titleRes = R.string.app_name
    const val itemIdArg = "itemId"
    const val itemIdArgTwo = "itemProduct"
    const val itemIdArgTree = "itemSuffix"
    val routeWithArgs =
        "$route/{$itemIdArg}/{$itemIdArgTwo}/{$itemIdArgTree}"
}

@Composable
fun FinanceAnalysisProduct(
    navigateBack: () -> Unit,
    navigateToTraceBoard: (Triple<Long, String, Suffix>) -> Unit,
    viewModel: FinanceAnalysisViewModel = hiltViewModel()
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBarNewFilter(
                title = stringResource(R.string.analysis_screen_title_s, state.titleProduct),
                navigateBack = navigateBack,
                scrollBehavior = scrollBehavior,
                content = {
                    FilterDateElement(
                        value = state.dateFilter.filterDate,
                        currentPeriod = state.dateFilter.currentPeriod,
                        onValueChange = {
                            viewModel.onIntent(FinanceAnalysisIntent.FilterDateClicked(it))
                        }
                    )
                }
            )
        }) { innerPadding ->
        if (state.isLoading)
            CircularProgress(
                modifier = Modifier.padding(innerPadding),
            )
        else
            FinanceAnalysisContainer(
                modifier = Modifier
                    .modifierScreen(innerPadding),
                state = state,
                onTraceBoardClick = {
                    navigateToTraceBoard(Triple(state.idPT, state.titleProduct, state.baseSuffix))
                },
                onCharSelectionClick = {
                    viewModel.onIntent(FinanceAnalysisIntent.CharSelectionClicked(it))
                }
            )
        if (state.dateFilter.isOpenCalendarDialog)
            DateRangePickerModal(
                dateBegin = state.dateFilter.dateBegin.second,
                dateEnd = state.dateFilter.dateEnd.second,
                onDateRangeSelected = {
                    viewModel.onIntent(FinanceAnalysisIntent.CurrentPeriodClicked(it))
                },
                onDismissRequest = {
                    viewModel.onIntent(FinanceAnalysisIntent.OpenCalendarDialogClicked(false))
                }
            )
    }
}

@Composable
fun FinanceAnalysisContainer(
    modifier: Modifier,
    state: FinanceAnalysisState,
    priceSuffix: Suffix = state.settings.currencySuffix,
    onTraceBoardClick: () -> Unit,
    onCharSelectionClick: (FinanceAnalysisEnum) -> Unit
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(24.dp)) {
        AnalysisMainCard(
            currentBalance = state.countProduct,
            stock = state.stock,
            suffix = state.baseSuffix,
            averagePrice = state.averagePrice,
            priceSuffix = priceSuffix,
            onTraceBoardClick = onTraceBoardClick
        )
        FinanceAnalysisCard(
            financeCategory2 = state.financeAnalysis,
            totalPrice = state.totalPrice,
            suffixPrice = priceSuffix,
            realizedPrice = state.realizedPrice,
            potentialBalance = state.potentialBalance,
            soldLost = state.soldLost
        )
        ProductDistribution(state.financeAnalysis)
        AnimalProducers(state.animalProducer)
        RecyclingProducts(state.recyclingProducts)
        TopBuyers(state.buyers)
        Chart(
            state.charFilter,
            charSelection = state.charSelection,
            onClick = onCharSelectionClick,
            suffix = state.baseSuffix
        )
        AdsCard()
        TransactionSection(
            R.string.analysis_screen_history_transaction,
            priceSuffix,
            state.transactionList,
        )
    }
}

@Composable
private fun AnalysisMainCard(
    currentBalance: Double,
    stock: Double,
    suffix: Suffix,
    averagePrice: Double,
    priceSuffix: Suffix,
    onTraceBoardClick: () -> Unit
) {
    FermaCard(
        variant = FermaCardVariant.Gradient,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconFinance(
                icon = R.drawable.icon_add_product,
                color = Color(0x20FFFFFF)
            )
            Text(
                text = stringResource(R.string.analysis_screen_total_produced),
                style = FermaCardDefaults.titleStyle
            )
        }
        Text(
            text = "${currentBalance.formatNumber()} ${stringResource(suffix.toResId())}",
            style = text_36,
            color = white
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WhiteTenCard(
                modifier = Modifier.weight(1f),
                titleRes = R.string.analysis_screen_in_stock,
                value = stock,
                suffix = suffix
            )
            WhiteTenCard(
                modifier = Modifier.weight(1f),
                titleRes = R.string.analysis_screen_average_price,
                value = averagePrice,
                suffix = priceSuffix
            )
        }
        // Переход на доску продукции: откуда продукт пришёл и куда ушёл
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x33FFFFFF))
                .clickable { onTraceBoardClick() }
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(DesingR.drawable.icon_group),
                contentDescription = null,
                tint = white,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.trace_board_button),
                style = text_14,
                color = white
            )
            Icon(
                painter = painterResource(R.drawable.baseline_arrow_outward_24),
                contentDescription = null,
                tint = white,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}


@Composable
private fun FinanceAnalysisCard(
    totalPrice: Double,
    realizedPrice: Double,
    potentialBalance: Double,
    soldLost: Double,
    suffixPrice: Suffix,
    financeCategory2: List<FinanceAnalysis>
) {
    CardNewWithTitle(
        titleRes = R.string.analysis_screen_finance_analysis
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                stringResource(R.string.analysis_screen_total_price_product),
                modifier = Modifier.weight(1f),
                style = text_14,
                color = fermaColors.foreground(marengo)
            )
            Text(
                "${totalPrice.formatNumber()} ${stringResource(suffixPrice.toResId())}",
                style = text_16,
                color = fermaColors.text
            )
        }
        HorizontalDivider(thickness = 1.dp, color = fermaColors.pick(gray_6, fermaColors.border))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            financeCategory2.forEach {
                FinanceAnalysisRowCard(
                    totalCount = it.totalCount,
                    suffixCount = it.suffixCount,
                    totalPrice = it.totalPrice,
                    suffixPrice = it.suffixPrice,
                    averagePrice = it.averagePrice,
                    percent = it.percentDouble,
                    financeAnalysis = it.financeAnalysis
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = fermaColors.pick(gray_6, fermaColors.border))
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val financeRow = listOf(
                Triple(
                    R.string.analysis_screen_realized_product, realizedPrice,
                    FinanceAnalysisEnum.SALE.textColor
                ),
                Triple(
                    R.string.analysis_screen_potential_balance, potentialBalance,
                    FinanceAnalysisEnum.STOCK.textColor
                ),
                Triple(
                    R.string.analysis_screen_sold_lost_profits, soldLost,
                    FinanceAnalysisEnum.SCRAP.textColor
                )
            )
            financeRow.forEach {
                FinanceAnalysisRow(
                    title = it.first,
                    count = it.second,
                    suffixPrice = suffixPrice,
                    textColor = fermaColors.foreground(it.third),
                )
            }
        }
    }
}

@Composable
private fun FinanceAnalysisRowCard(
    totalCount: Double,
    suffixCount: Suffix,
    totalPrice: Double,
    suffixPrice: Suffix,
    averagePrice: Double,
    percent: Double,
    financeAnalysis: FinanceAnalysisEnum
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = fermaColors.container(financeAnalysis.colorBackground)
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconCircle(
                    icon = financeAnalysis.icon,
                    colorBackground = financeAnalysis.iconBackground
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(stringResource(financeAnalysis.title), style = text_14, color = fermaColors.text)
                    Text(
                        totalCount.formatNumber() +
                                " ${stringResource(suffixCount.toResId())}" + " • " +
                                "${percent.formatNumber()} %",
                        style = text_12,
                        color = fermaColors.secondaryText
                    )
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = "${financeAnalysis.sign}${totalPrice.formatNumber()} " +
                            stringResource(suffixPrice.toResId()),
                    style = text_16,
                    color = fermaColors.foreground(financeAnalysis.textColor)
                )
                Text(
                    text = "${averagePrice.formatNumber()} " +
                            stringResource(suffixPrice.toResId()) + "/" + stringResource(suffixCount.toResId()),
                    style = text_12,
                    color = fermaColors.secondaryText
                )
            }
        }
    }
}

@Composable
private fun FinanceAnalysisRow(
    @StringRes title: Int,
    count: Double,
    suffixPrice: Suffix,
    textColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            stringResource(title),
            style = text_14,
            color = fermaColors.foreground(marengo),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${count.formatNumber()} " +
                    stringResource(suffixPrice.toResId()),
            style = text_16,
            color = textColor
        )
    }
}

@Composable
private fun ProductDistribution(
    financeAnalysis: List<FinanceAnalysis>
) {
    CardNewWithTitle(
        titleRes = R.string.analysis_screen_product_distribution
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            financeAnalysis.forEach {
                FinanceCategorySlider(
                    count = it.totalCount,
                    suffix = it.suffixCount,
                    percentDouble = it.percentDouble,
                    percentFloat = it.percentFloat,
                    financeAnalysisEnum = it.financeAnalysis,
                )
            }
        }
    }
}

@Composable
private fun FinanceCategorySlider(
    count: Double,
    suffix: Suffix,
    percentDouble: Double,
    percentFloat: Float,
    financeAnalysisEnum: FinanceAnalysisEnum
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircleShape(fermaColors.foreground(financeAnalysisEnum.iconBackground))
                Text(stringResource(financeAnalysisEnum.title), style = text_14, color = fermaColors.foreground(dark))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "${count.formatNumber()} ${stringResource(suffix.toResId())}",
                    style = text_14, color = fermaColors.text
                )
                TextMiniCard(
                    "${percentDouble.formatNumber()}%",
                    textColor = fermaColors.foreground(financeAnalysisEnum.colorTextPercent),
                    backgroundColor = fermaColors.container(financeAnalysisEnum.colorBackground)
                )
            }
        }
        BaseSlider(
            percentFloat = percentFloat,
            color = fermaColors.foreground(financeAnalysisEnum.iconBackground)
        )
    }
}

@Composable
private fun AnimalProducers(
    animalProducer: List<AnimalProducer>
) {
    var expanded by remember { mutableStateOf(false) }
    val visibleList = if (expanded) animalProducer else animalProducer.take(3)

    if (visibleList.isNotEmpty())
        CardNewWithTitle(
            titleRes = R.string.analysis_screen_animal_producers
        ) {
            visibleList.forEachIndexed { index, producer ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    AnimalProducerSlider(
                        name = producer.name,
                        type = producer.type,
                        count = producer.count,
                        suffix = producer.suffix,
                        percentDouble = producer.percentDouble,
                        percentFloat = producer.percentFloat,
                        currentIcon = producer.currentIcon,
                        imagePath = producer.imagePath,
                    )
                    producer.feedCharges.forEach { (currency, total) ->
                        val cost = total.cost
                        val money = stringResource(currency.toResId())
                        val unit = stringResource(producer.suffix.toResId())
                        val rate = if (producer.count > 0) {
                            " · ${(cost / producer.count).formatNumber()} $money/$unit"
                        } else ""
                        Text(
                            "Корм за период · ${cost.formatNumber()} $money$rate",
                            style = text_14,
                            color = fermaColors.text,
                        )
                        Text(
                            "Из них новых начислений · ${total.charged.formatNumber()} $money",
                            style = text_14,
                            color = fermaColors.text,
                        )
                    }
                    if (index == visibleList.lastIndex && animalProducer.size > 2)
                        BorderShowAllButton(
                            listSize = animalProducer.size,
                            textColor = fermaColors.foreground(green_2),
                            borderColor = fermaColors.container(green_1),
                            isShowMore = expanded
                        ) { expanded = !expanded }
                }
            }
        }
}

@Composable
private fun AnimalProducerSlider(
    name: String,
    type: String,
    count: Double,
    suffix: Suffix,
    percentDouble: Double,
    percentFloat: Float,
    currentIcon: AppIcon,
    imagePath: String?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconAnimal(
                    sex = null, sizeIcon = 40.dp,
                    imagePath = imagePath,
                    currentIcon = currentIcon
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(name, style = text_14, color = fermaColors.text)
                    Text(type, style = text_12, color = fermaColors.secondaryText)
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    "${count.formatNumber()} ${stringResource(suffix.toResId())}",
                    style = text_14,
                    color = fermaColors.text
                )
                TextMiniCard(
                    "${percentDouble.formatNumber()}%",
                    textColor = fermaColors.foreground(FinanceAnalysisEnum.SALE.colorTextPercent),
                    backgroundColor = fermaColors.container(FinanceAnalysisEnum.SALE.colorBackground)
                )
            }
        }
        SliderGradient(
            percentFloat = percentFloat,
            colors = listOf(green_6, green_shamrock)
        )
    }
}

/** Что получили, переработав этот продукт, — по образцу «Продукции от животных». */
@Composable
private fun RecyclingProducts(
    products: List<RecyclingProduct>
) {
    var expanded by remember { mutableStateOf(false) }
    val visibleList = if (expanded) products else products.take(3)

    if (visibleList.isNotEmpty())
        CardNewWithTitle(
            titleRes = R.string.analysis_screen_recycling_products
        ) {
            visibleList.forEachIndexed { index, product ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    RecyclingProductSlider(product)
                    if (index == visibleList.lastIndex && products.size > 3)
                        BorderShowAllButton(
                            listSize = products.size,
                            textColor = fermaColors.foreground(violet_6),
                            borderColor = fermaColors.container(violet_5),
                            isShowMore = expanded
                        ) { expanded = !expanded }
                }
            }
        }
}

@Composable
private fun RecyclingProductSlider(product: RecyclingProduct) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconCircle(
                    icon = R.drawable.icon_add_product,
                    colorBackground = FinanceAnalysisEnum.RECYCLING.iconBackground
                )
                Text(product.title, style = text_14, color = fermaColors.text)
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    "${product.count.formatNumber()} ${stringResource(product.suffix.toResId())}",
                    style = text_14,
                    color = fermaColors.text
                )
                TextMiniCard(
                    "${product.percentDouble.formatNumber()}%",
                    textColor = fermaColors.foreground(FinanceAnalysisEnum.RECYCLING.colorTextPercent),
                    backgroundColor = fermaColors.container(FinanceAnalysisEnum.RECYCLING.colorBackground)
                )
            }
        }
        SliderGradient(
            percentFloat = product.percentFloat,
            colors = listOf(violet_4, violet_1)
        )
    }
}

@Composable
private fun TopBuyers(
    buyersList: List<Buyer>
) {
    var expanded by remember { mutableStateOf(false) }
    val visibleList = if (expanded) buyersList else buyersList.take(3)

    if (visibleList.isNotEmpty())
        CardNewWithTitle(
            titleRes = R.string.analysis_screen_byers
        ) {
            visibleList.forEachIndexed { index, buyer ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    BuyerCard(
                        number = index + 1,
                        buyer = buyer.buyer,
                        count = buyer.count,
                        suffix = buyer.suffix,
                        price = buyer.price,
                        priceSuffix = buyer.priceSuffix,
                        countTransaction = buyer.countTransaction
                    )
                    if (index == visibleList.lastIndex && buyersList.size > 2)
                        BorderShowAllButton(
                            listSize = buyersList.size,
                            textColor = fermaColors.foreground(green_2),
                            borderColor = fermaColors.container(green_1),
                            isShowMore = expanded
                        ) { expanded = !expanded }
                }
            }
        }
}

@Composable
private fun BuyerCard(
    number: Int,
    buyer: String,
    count: Double,
    suffix: Suffix,
    price: Double,
    priceSuffix: Suffix,
    countTransaction: Int
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = fermaColors.container(ghostly_white)
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconCircleText(
                    number = number.toString(),
                    colorBackground = fermaColors.container(violet_5),
                    colorText = fermaColors.foreground(violet_6),
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(buyer, style = text_12, color = fermaColors.text)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CountColorCard(count, suffix, suffix.toColorList())
                        Text(
                            "$countTransaction ${stringResource(R.string.analysis_screen_buy)}",
                            style = text_12,
                            color = fermaColors.secondaryText
                        )
                    }
                }
            }
            Text(
                text = "${price.formatNumber()} " +
                        stringResource(priceSuffix.toResId()),
                style = text_14,
                color = fermaColors.foreground(price_green)
            )
        }
    }
}

@Composable
private fun Chart(
    chartFilter: List<Pair<List<DomainChartPoint>, FinanceAnalysisEnum>>,
    charSelection: FinanceAnalysisEnum,
    suffix: Suffix,
    onClick: (FinanceAnalysisEnum) -> Unit
) {
    val valuesList = chartFilter
        .find { it.second == charSelection }?.first
        ?.map { it.value } ?: emptyList()
    val labelsList = chartFilter
        .find { it.second == charSelection }?.first
        ?.map { it.date } ?: emptyList()

    CardNewWithTitle(
        titleRes = charSelection.titleChar
    ) {
        val chartColor = fermaColors.foreground(charSelection.iconBackground)
        CustomLineChart(
            values = valuesList,
            labels = labelsList,
            lineColor = chartColor,
            pointColor = chartColor,
            fillColor = chartColor.copy(alpha = 0.25f),
            suffix = stringResource(suffix.toResId()),
            modifier = Modifier
                .fillMaxWidth()
                .background(fermaColors.card)
                .padding(bottom = 20.dp)
        )
        // Равные сегменты по самой широкой подписи, на узком экране доступна прокрутка.
        val charts = FinanceAnalysisEnum.entries
        FermaSegmentedButtons(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .width(IntrinsicSize.Max),
            options = charts.map { stringResource(it.titleButton) },
            selectedIndex = charSelection.ordinal,
            onSelect = { onClick(charts[it]) }
        )
    }
}

@Composable
private fun TransactionSection(
    @StringRes title: Int,
    priceSuffix: Suffix,
    transactionList: List<DomainTransaction>
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            itemVerticalAlignment = Alignment.CenterVertically,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(title),
                style = text_16,
                color = fermaColors.text
            )
            TextMiniCard(
                "${transactionList.size} " +
                        stringResource(R.string.analysis_screen_entries),
                textColor = fermaColors.foreground(green_9),
                backgroundColor = fermaColors.container(price_green_2)
            )
        }
        Column(
            modifier = Modifier.padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            transactionList.forEach {
                TransitionCard(
                    count = it.value,
                    suffix = it.suffix,
                    category = it.category,
                    price = it.price,
                    date = it.data,
                    priceAll = it.priceAll,
                    priceSuffix = priceSuffix,
                    buyer = it.buyer,
                    animal = it.animal,
                    categoryFinance = it.categoryFinance
                )
            }
        }
    }
}

@Composable
private fun TransitionCard(
    count: Double,
    suffix: Suffix,
    price: Double?,
    priceAll: Double? = null,
    priceSuffix: Suffix = Suffix.PIECES,
    category: String? = null,
    animal: String? = null,
    date: String = dateToday(),
    buyer: String? = null,
    categoryFinance: FinanceCategory
) {
    val priceFinal = priceAll ?: price
    val categoryNoNull = category ?: stringResource(R.string.support_text_no_category)
    val (colorPrice, positive) = when (categoryFinance) {
        FinanceCategory.SALE -> fermaColors.foreground(price_green) to "+"
        FinanceCategory.OWN_NEED -> fermaColors.warning to ""
        FinanceCategory.RECYCLING -> fermaColors.foreground(violet_6) to ""
        else -> fermaColors.error to "-"
    }
    val dateList = date.split("-")
    CardFieldNew(
        padding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconTransaction2(
                icon = categoryFinance.toTransactionDrawRes(),
                boxColor = fermaColors.container(categoryFinance.toColorIconBorderSecond()),
                iconColor = fermaColors.foreground(categoryFinance.toColorIconSecond())
            )
            Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CategoryBorderCard(categoryNoNull)
                        CountColorCard(count, suffix, suffix.toColorList())
                    }
                    priceFinal?.let {
                        Text(
                            text = "$positive${it.formatNumber()} " +
                                    stringResource(priceSuffix.toResId()),
                            style = text_18,
                            color = colorPrice
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    animal?.let {
                        IconAndTextNew(
                            iconRes = R.drawable.baseline_pets_24,
                            valueString = it,
                            iconColor = fermaColors.inactive
                        )
                    }
                    price?.let {
                        IconAndTextNew(
                            iconRes = R.drawable.baseline_currency_ruble_24,
                            valueString = "${it.formatNumber()} " +
                                    "${stringResource(priceSuffix.toResId())}/" +
                                    stringResource(suffix.toResId()),
                            iconColor = fermaColors.inactive
                        )
                    }
                    if (FinanceCategory.SALE == categoryFinance)
                        IconAndTextNew(
                            iconRes = R.drawable.baseline_person_24,
                            valueString = buyer
                                ?: stringResource(R.string.animal_card_screen_sale_note_no_buyer),
                            iconColor = fermaColors.inactive
                        )
                    IconAndTextNew(
                        iconRes = DesingR.drawable.baseline_calendar_month_24,
                        valueString = "${dateList[2]} ${stringResource(monthToResString2(dateList[1].toInt()))} ${dateList[0]}",
                        iconColor = fermaColors.inactive
                    )
                }
            }
        }
    }
}
