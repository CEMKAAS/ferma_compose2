package com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.elements.TextField.PriceFields
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextBuyerNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextCategoryNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextCountNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextDateNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextNoteNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextTitleAddNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextTitleSaleNew
import com.zaroslikov.fermacompose2.ui.elements.WarehouseCountCard
import com.zaroslikov.fermacompose2.ui.elements.bottomSheet.BaseEnterInPatternBottomSheet
import com.zaroslikov.fermacompose2.ui.elements.сompositions.card.InfoPatternCard
import com.zaroslikov.fermacompose2.ui.project.sections.sale.list_screen.SaleListIntent
import com.zaroslikov.fermacompose2.ui.project.sections.sale.list_screen.SaleProductState

@Composable
fun ExpensesEnterInPatternBottomSheet(
    colors: List<Color>,
    state: ExpensesProductState,
    onDismissRequest: () -> Unit,
    onIntent: (ExpensesListIntent) -> Unit,
    onInsertAndScannerAgain: () -> Unit,
    onInsertClick: () -> Unit
) {
    val template = state.template.activeField
    val product = state.product
    val showFixedPrice = template.isCount && !template.isPrice && product.price.isNotBlank()
    val errors = state.errors

    val isAllFieldsHidden =
        template.isTitle && template.isCount && template.isSuffix && template.isPrice &&
                template.isPriceAll && template.isCategory && template.isNote
    val fontSize = if (isAllFieldsHidden) 16.sp else 36.sp

    BaseEnterInPatternBottomSheet(
        colors = colors,
        name = state.template.name,
        hasAnyError = errors.hasAnyError,
        onDismissRequest = onDismissRequest,
        onInsertAndScannerAgain = onInsertAndScannerAgain,
        onInsertClick = onInsertClick,
    ) {
        val focusRequester = remember { FocusRequester() }
        var focusAssigned = false
        fun takeFocusRequester(): FocusRequester? =
            if (!focusAssigned) {
                focusAssigned = true
                focusRequester
            } else null

        if (!isAllFieldsHidden)
            InfoPatternCard(
                title = if (template.isTitle) null else product.title,
                count = if (template.isCount) null else product.count,
                countSuffix = if (template.isSuffix) null else product.countSuffix,
                price = if (template.isPrice || showFixedPrice) null else product.price,
                priceAll = if (template.isPriceAll || showFixedPrice) null else product.priceAll,
                priceSuffix = product.priceSuffix,
                category = if (template.isCategory) null else product.category,
                note = if (template.isNote || product.note.isBlank()) null else product.note,
            )
        WarehouseCountCard(
            title = product.title,
            warehouseList = state.pickList.warehouseList
        )
        if (template.isTitle)
            OutlinedTextTitleAddNew(
                value = product.title,
                onValueChange = {
                    onIntent(ExpensesListIntent.TitleChanged(it))
                },
                onValueChangeSuffix = {
                    onIntent(ExpensesListIntent.TitleAndSuffixClicked(it.first, it.second))
                },
                titleList = state.pickList.titles,
                isErrorTitle = errors.isErrorTitle,
                isErrorSlash = errors.isErrorSlash,
                readOnly = product.hasIndicators,
                enable = !product.hasIndicators,
            )
        if (template.isCount || template.isSuffix)
            OutlinedTextCountNew(
                value = if (template.isCount) product.count else null,
                onValueChange = { onIntent(ExpensesListIntent.CountChanged(it)) },
                suffix = if (template.isSuffix) product.countSuffix else null,
                onSuffixChange = { onIntent(ExpensesListIntent.SuffixClicked(it)) },
                isError = errors.isErrorCount,
                intResError = R.string.price_quantity_error,
                intResSup = R.string.support_text_count_product,
                focusRequester = if (template.isCount) takeFocusRequester() else null, fontSize = fontSize
            )
        if (template.isPrice || showFixedPrice)
            PriceFields(
                readOnly = showFixedPrice,
                price = product.price,
                priceAll = product.priceAll,
                isAutoPrice = product.isAutoPrice,
                count = product.count,
                countSuffix = product.countSuffix,
                priceSuffix = product.priceSuffix,
                totalLabelRes = R.string.purchase_amount,
                isError = errors.isErrorPrice,
                onPriceChange = { value, perUnit -> onIntent(ExpensesListIntent.PriceChanged(value, perUnit)) },
                focusRequester = if (showFixedPrice) null else takeFocusRequester()
            )
        if (template.isCategory)
            OutlinedTextCategoryNew(
                value = product.category,
                onValueChange = { onIntent(ExpensesListIntent.CategoryChanged(it)) },
                titleList = state.pickList.categories,
                focusRequester = takeFocusRequester(), fontSize = fontSize
            )
        if (template.isDate)
            OutlinedTextDateNew(
                value = product.date,
                onValueChange = {
                    onIntent(ExpensesListIntent.DateClicked(it))
                },
                focusRequester = takeFocusRequester(), fontSize = fontSize
            )
        if (template.isNote)
            OutlinedTextNoteNew(
                value = product.note,
                onValueChange = { onIntent(ExpensesListIntent.NoteChanged(it)) },
                focusRequester = takeFocusRequester(), fontSize = fontSize
            )
        if (focusAssigned) LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
    }
}
