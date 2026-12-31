package com.zaroslikov.fermacompose2.ui.finance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.domain.models.dto.finance.DomainIncomeExpenses
import com.zaroslikov.domain.models.enums.FinanceCategory
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.TopAppBarNew
import com.zaroslikov.desing.components.feature.FermaAdaptiveRow
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.blue_10
import com.zaroslikov.desing.theme.blue_11
import com.zaroslikov.desing.theme.blue_12
import com.zaroslikov.desing.theme.blue_16
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.green_7
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.red_10
import com.zaroslikov.desing.theme.red_7
import com.zaroslikov.fermacompose2.supportFun.toColorList
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.desing.components.BigColorCard
import com.zaroslikov.desing.components.CardClips
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.fermacompose2.ui.elements.CardFinanceNew
import com.zaroslikov.desing.components.CircularProgress
import com.zaroslikov.fermacompose2.ui.elements.CountColorCard
import com.zaroslikov.desing.components.IconFinance
import com.zaroslikov.desing.components.modifierScreen
import com.zaroslikov.desing.theme.textBold_16
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.text_18
import com.zaroslikov.desing.theme.text_36
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.supportFun.monthToResString2
import com.zaroslikov.fermacompose2.supportFun.monthToResString3
import com.zaroslikov.fermacompose2.ui.elements.AdsCard
import com.zaroslikov.desing.theme.white
import io.appmetrica.analytics.AppMetrica
import java.time.LocalDate

object FinanceDestination : NavigationDestination {
    override val route = "finance"
    override val titleRes = R.string.app_name
    const val itemIdArg = "itemId"
    val routeWithArgs = "$route/{$itemIdArg}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceScreen(
    navigateToIncomeExpenses: (Pair<Long, FinanceCategory>) -> Unit,
    navigateToCrm: () -> Unit,
    viewModel: FinanceViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val idProject = state.idPT

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBarNew(
                title = stringResource(R.string.finance_screen_title),
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        if (state.isLoading)
            CircularProgress(
                modifier = Modifier.padding(innerPadding),
            )
        else
            FinanceBody(
                modifier = Modifier
                    .modifierScreen(innerPadding),
                currentBalance = state.currentBalance,
                income = state.income,
                expenses = state.expenses,
                ownNeed = state.ownNeed,
                scrap = state.scrap,
                profit = state.profit,
                incomeMount = state.incomeMount,
                expensesMount = state.expensesMount,
                incomeExpensesList = state.domainIncomeExpenseList,
                suffix = state.currencySuffix,
                navigate = { navigateToIncomeExpenses(idProject to it) },
                navigateToCrm = navigateToCrm,
            )
    }
}

@Composable
private fun FinanceBody(
    modifier: Modifier = Modifier,
    currentBalance: Double,
    income: Double,
    expenses: Double,
    ownNeed: Double,
    scrap: Double,
    profit: Double,
    incomeMount: Double,
    expensesMount: Double,
    incomeExpensesList: List<DomainIncomeExpenses>,
    suffix: Suffix,
    navigate: (FinanceCategory) -> Unit,
    navigateToCrm: () -> Unit
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        CurrentBalance(
            currentBalance = currentBalance,
            expensesMount = expensesMount,
            incomeMount = incomeMount,
            suffix = suffix,
            onDetailClick = {
                navigate(FinanceCategory.PROFIT)
                AppMetrica.reportEvent("Переход в полный анализ текущего баланса")
            }
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            IncomeExpensesCards(
                income = income,
                expenses = expenses,
                suffix = suffix
            ) { navigate(it) }
            WriteOffFinanceCards(
                scrap = scrap,
                ownNeed = ownNeed,
                suffix = suffix
            ) { navigate(it) }
        }
        AdsCard()
        CrmCard(
            onClick = {
                navigateToCrm()
                AppMetrica.reportEvent("Переход в CRM")
            }
        )
        TransactionList(incomeExpensesList, suffix)
    }
}

/** Кнопка-карточка перехода в раздел CRM (клиенты, контакты, история покупок). */
@Composable
private fun CrmCard(onClick: () -> Unit) {
    CardFieldNew(
        padding = PaddingValues(16.dp),
        onClick = onClick,
        contentColumn = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconFinance(
                    icon = R.drawable.baseline_groups_24,
                    color = blue_16
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.finance_crm_button),
                        style = textBold_16,
                        color = fermaColors.text
                    )
                    Text(
                        text = stringResource(R.string.finance_crm_button_sup),
                        style = text_14,
                        color = fermaColors.secondaryText
                    )
                }
                Icon(
                    painterResource(R.drawable.baseline_chevron_right_24),
                    contentDescription = null,
                    tint = fermaColors.secondaryText
                )
            }
        }
    )
}

@Composable
private fun CurrentBalance(
    currentBalance: Double,
    incomeMount: Double,
    expensesMount: Double,
    suffix: Suffix,
    onDetailClick: (() -> Unit)? = null
) {
    val positive = currentBalance >= 0
    val month = LocalDate.now().monthValue
    val currentBalanceMount = incomeMount - expensesMount
    val positiveMount = currentBalanceMount > 0
    val currencySuffix = " ${stringResource(suffix.toResId())}"
    BigColorCard(
        colors = listOf(blue_10, blue_11, blue_12),
        borderStroke = BorderStroke(1.dp, Color.Black),
        onDetailClick = onDetailClick
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FermaAdaptiveRow(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconFinance(
                        icon = R.drawable.icon_money,
                        color = Color(0x20FFFFFF)
                    )
                    Text(
                        text = stringResource(R.string.support_text_current_balance),
                        style = text_14,
                        color = fermaColors.pick(Color(0x70FFFFFF), Color(0xCCFFFFFF))
                    )
                }
                CardClips(
                    colorBackground = if (positive) Color(0x2000C950) else Color(0x20F17B7B),
                    colorBorder = if (positive) Color(0x3000C950) else Color(0x30F17B7B),
                    colorText = if (positive) Color(0xFF7BF1A8) else Color(0xFFF17B7B),
                    colorIcon = if (positive) Color(0xFF7BF1A8) else Color(0xFFF17B7B),
                    icon = if (positive) R.drawable.icon_arrow_up else R.drawable.icon_arrow_down,
                    value = stringResource(if (positive) R.string.finance_height else R.string.finance_recession),
                )
            }
            Text(
                text = currentBalance.formatNumber() + currencySuffix,
                style = text_36,
                color = white
            )
            Text(
                text = stringResource(R.string.support_text_current_balance_),
                style = text_14,
                color = fermaColors.pick(Color(0x60FFFFFF), Color(0xCCFFFFFF))
            )
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HorizontalDivider(thickness = 1.dp, color = Color(0x10FFFFFF))
            val labels = listOf(monthToResString3(month), R.string.finance_income, R.string.finance_expenses)
            val amounts = listOf(
                (if (positiveMount) "+" else "") + currentBalanceMount.formatNumber() + currencySuffix to white,
                incomeMount.formatNumber() + currencySuffix to green_7,
                expensesMount.formatNumber() + currencySuffix to red_10
            )
            val labelColor = fermaColors.pick(Color(0x50FFFFFF), Color(0xCCFFFFFF))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 245.dp * LocalDensity.current.fontScale) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        labels.forEachIndexed { index, label ->
                            val (amount, color) = amounts[index]
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    stringResource(label),
                                    modifier = Modifier.padding(end = 8.dp),
                                    style = text_12,
                                    color = labelColor
                                )
                                Text(amount, style = text_14, color = color)
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            labels.forEach { label ->
                                Text(
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center,
                                    text = stringResource(label),
                                    style = text_12,
                                    color = labelColor
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            amounts.forEach { (amount, color) ->
                                Text(
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center,
                                    text = amount,
                                    style = text_14,
                                    color = color
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IncomeExpensesCards(
    income: Double,
    expenses: Double,
    suffix: Suffix,
    navigate: (FinanceCategory) -> Unit
) {
    FermaAdaptiveRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CardFinanceNew(
            modifier = Modifier.weight(1f),
            onClick = {
                navigate(FinanceCategory.SALE)
                AppMetrica.reportEvent("Переход в анализ дохода")
            },
            titleRes = R.string.card_income,
            value = income,
            icon = R.drawable.icon_arrow_up,
            colors = listOf(green_6, green_shamrock),
            suffix = suffix,
            titleRes2 = R.string.finance_income_sup
        )
        CardFinanceNew(
            modifier = Modifier.weight(1f),
            onClick = {
                navigate(FinanceCategory.EXPENSES)
                AppMetrica.reportEvent("Переход в полный анализ расходов")
            },
            titleRes = R.string.card_expenditure,
            value = expenses,
            icon = R.drawable.icon_arrow_down,
            colors = listOf(Color(0xFFFB2C36), red_7),
            suffix = suffix,
            titleRes2 = R.string.finance_expenses_sup
        )
    }
}

@Composable
private fun WriteOffFinanceCards(
    ownNeed: Double,
    scrap: Double,
    suffix: Suffix,
    navigation: (FinanceCategory) -> Unit
) {
    FermaAdaptiveRow(
        modifier = Modifier.fillMaxWidth(),
        equalHeight = true,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CardFinanceNew(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            onClick = {
                navigation(FinanceCategory.OWN_NEED)
                AppMetrica.reportEvent("Переход в полный анализ сэкономленно")
            },
            titleRes = R.string.card_own_need,
            value = ownNeed,
            icon = R.drawable.outline_savings_24,
            colors = listOf(Color(0xFFFE9A00), Color(0xFFFF6900)),
            suffix = suffix,
            titleRes2 = R.string.finance_onw_need
        )
        CardFinanceNew(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            onClick = {
                navigation(FinanceCategory.SCRAP)
                AppMetrica.reportEvent("Переход в полный анализ списаний")
            },
            titleRes = R.string.card_scrap,
            value = scrap,
            icon = DesingR.drawable.baseline_delete_24,
            colors = listOf(Color(0xFF4A5565), Color(0xFF364153)),
            suffix = suffix,
            titleRes2 = R.string.finance_scrap
        )
    }
}

@Composable
private fun TransactionList(
    incomeExpensesList: List<DomainIncomeExpenses>,
    suffixCurrency: Suffix,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (incomeExpensesList.isNotEmpty()) {
            Text(
                text = stringResource(R.string.support_text_transactions_now_month),
                style = text_18,
                color = fermaColors.text
            )
            Column(
                modifier = Modifier.padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                incomeExpensesList.forEach {
                    TransactionFinanceCard(
                        title = it.title,
                        count = it.count,
                        suffix = it.suffix,
                        category = it.category,
                        price = it.price,
                        suffixCurrency = suffixCurrency,
                        date = it.date,
                        positive = it.price > 0
                    )
                }
            }
        } else Text(
            text = stringResource(R.string.no_item_finance),
            style = textBold_16,
            modifier = Modifier,
        )
    }
}


@Composable
fun TransactionFinanceCard(
    title: String,
    count: Double? = null,
    suffix: Suffix = Suffix.PIECES,
    category: FinanceCategory,
    price: Double,
    suffixCurrency: Suffix,
    date: String? = null,
    positive: Boolean,
    onDetailClick: () -> Unit = {}
) {
    CardFieldNew(
        padding = PaddingValues(16.dp),
        onClick = onDetailClick,
        contentColumn = {
            Row {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {

                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = title,
                                style = text_16,
                                color = fermaColors.text
                            )
                            count?.let {
                                CountColorCard(
                                    count = it,
                                    suffix = suffix,
                                    colorCard = suffix.toColorList()
                                )
                            }
                        }
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val (sign, color) = if (positive) "+" to fermaColors.foreground(price_green) else "" to fermaColors.error
                        Text(
                            "$sign${price.formatNumber()} ${stringResource(suffixCurrency.toResId())}",
                            textAlign = TextAlign.Center,
                            style = textBold_16,
                            color = color
                        )
                        date?.let {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    painterResource(DesingR.drawable.baseline_calendar_month_24),
                                    modifier = Modifier.size(12.dp),
                                    contentDescription = null,
                                    tint = fermaColors.secondaryText
                                )
                                val dateList = it.split(".")
                                Text(
                                    text = "${dateList[0]} ${
                                        stringResource(
                                            monthToResString2(
                                                dateList[1].toInt()
                                            )
                                        )
                                    }",
                                    style = text_14,
                                    color = fermaColors.secondaryText
                                )
                            }
                        }
                    }
                }
            }
        }
    )
}
