@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.project.sections.baseComposable

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.data.room.dto.animal.AnimalExpensesDomain
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.theme.animal_1
import com.zaroslikov.desing.theme.animal_3
import com.zaroslikov.desing.theme.animal_4
import com.zaroslikov.desing.theme.blue_1
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.green_15
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.green_g_4
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_17
import com.zaroslikov.desing.theme.orang_6
import com.zaroslikov.desing.theme.orang_9
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.red_11
import com.zaroslikov.desing.theme.red_12
import com.zaroslikov.desing.theme.red_14
import com.zaroslikov.desing.theme.red_15
import com.zaroslikov.fermacompose2.supportFun.toColorList
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.desing.components.BaseBottomSheet
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaCardDefaults
import com.zaroslikov.desing.components.GradientButton
import com.zaroslikov.desing.components.IconTransaction2
import com.zaroslikov.desing.components.MessageNoData2
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.text_20
import com.zaroslikov.desing.components.BaseSlider
import com.zaroslikov.desing.components.ButtonPanelNew
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.supportFun.toCardDrawRes
import com.zaroslikov.fermacompose2.supportFun.toCardResId
import com.zaroslikov.fermacompose2.ui.elements.AdsCard
import com.zaroslikov.desing.components.EmptyListNew
import com.zaroslikov.fermacompose2.ui.project.finance.category.WarningCard
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.DetailBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen.Food
import com.zaroslikov.desing.theme.violet_3
import com.zaroslikov.desing.theme.violet_5
import com.zaroslikov.desing.theme.violet_6
import com.zaroslikov.desing.theme.violet_8
import com.zaroslikov.desing.theme.violet_9
import com.zaroslikov.desing.theme.white

@Composable
internal fun <T, B> InventoryBody(
    modifier: Modifier = Modifier,
    listState: LazyListState? = null,
    details: Boolean,
    itemList: List<T>,
    searchList: List<T>,
    brieflyList: List<B>,
    searchBrieflyList: List<B>,
    // карточки передаются как composable-функции
    detailCard: @Composable (Int, T) -> Unit,
    brieflyCard: @Composable (B) -> Unit,
    // ресурсы строк для пустого состояния
    isArchive: Boolean,
    detailEmptyState: EmptyState,
    brieflyEmptyState: EmptyState? = null,
    iconColor: Color,
    backgroundColor: Color,
    isBorderCard: Boolean = true,
    // Запас снизу, чтобы FAB не перекрывал последнюю карточку.
    // Значение зависит от высоты FAB конкретного экрана, поэтому задаётся вызывающим;
    // дефолт сохраняет прежнее поведение.
    bottomContentPadding: Dp = 8.dp,
    journalDays: JournalDays<T>? = null,
    /** Первым элементом списка — например, блок «В переработке» списаний и «Продукции». */
    header: (@Composable () -> Unit)? = null
) {
    val currentListIsNotEmpty = if (details) {
        itemList.isNotEmpty()
    } else {
        brieflyList.isNotEmpty()
    }

    val currentList = if (details) searchList else searchBrieflyList

    if (currentListIsNotEmpty) {
        if (currentList.isNotEmpty())
            InventoryList(
                listState = listState,
                modifier = modifier,
                details = details,
                itemList = searchList,
                journalDays = journalDays,
                brieflyList = searchBrieflyList,
                detailCard = detailCard,
                brieflyCard = brieflyCard,
                bottomContentPadding = bottomContentPadding,
                header = header,
            )
        else {
            val nothingFound: @Composable (Modifier) -> Unit = {
                MessageNoData2(
                    modifier = it.padding(bottom = 16.dp),
                    titleRes = R.string.search_section_search_nothing,
                    messageRes = R.string.search_section_search_nothing_sup,
                    supportSecondText = R.string.search_section_search_nothing_sup_2,
                    iconRes = R.drawable.icon_search_off,
                    iconColor = iconColor,
                    backgroundColor = backgroundColor,
                )
            }
            if (header == null) nothingFound(modifier)
            else Column(
                modifier = modifier
                    .verticalScroll(rememberScrollState())
                    .padding(top = 8.dp, bottom = bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                header()
                nothingFound(Modifier)
            }
        }
    } else {
        val (titleRes, messageRes, support, icon, iconSize) =
            if (details) detailEmptyState else brieflyEmptyState ?: detailEmptyState

        val supportSecondTextArchive =
            if (isArchive) R.string.message_no_data_message_archive_project else support
        val emptyState: @Composable (Modifier) -> Unit = {
            MessageNoData2(
                modifier = it.padding(bottom = 16.dp),
                titleRes = titleRes,
                messageRes = messageRes,
                supportSecondText = supportSecondTextArchive,
                iconRes = icon,
                iconSize = iconSize,
                iconColor = iconColor,
                backgroundColor = backgroundColor,
                isBorderCard = isBorderCard
            )
        }
        // Шапка видна и в пустом списке: продукция «В переработке» есть ещё до первой записи
        if (header == null) emptyState(modifier)
        else Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            header()
            emptyState(Modifier)
        }
    }
}

data class EmptyState(
    @StringRes val title: Int,
    @StringRes val message: Int,
    @StringRes val support: Int? = null,
    @DrawableRes val icon: Int,
    val iconSize: Dp = 64.dp
)

@Composable
private fun <T, B> InventoryList(
    listState: LazyListState?,
    modifier: Modifier = Modifier,
    details: Boolean,
    itemList: List<T>,
    journalDays: JournalDays<T>?,
    brieflyList: List<B>,
    detailCard: @Composable (Int, T) -> Unit,
    brieflyCard: @Composable (B) -> Unit,
    bottomContentPadding: Dp = 8.dp,
    header: (@Composable () -> Unit)? = null,
) {
    AnimatedContent(
        targetState = details to listState,
        contentKey = { it.first },
        transitionSpec = {

            val enter = fadeIn(
                animationSpec = spring(
                    dampingRatio = 0.8f, // было ~0.5–0.6 → меньше bounce
                    stiffness = 500f
                )
            ) + scaleIn(
                initialScale = 0.97f, // было 0.9 → теперь почти незаметно
                animationSpec = spring(
                    dampingRatio = 0.8f,
                    stiffness = 500f
                )
            ) + slideInVertically(
                initialOffsetY = { it / 24 } // было /3 → теперь слабее
            )

            val exit = fadeOut(
                animationSpec = tween(150)
            ) + scaleOut(
                targetScale = 0.95f
            )

            enter togetherWith exit
        },
        label = ""
    ) { (targetDetails, targetListState) ->
        val byDay = targetDetails && journalDays != null
        LazyColumn(
            state = targetListState ?: rememberLazyListState(),
            modifier = if (byDay) modifier.fillMaxHeight() else modifier,
            contentPadding = PaddingValues(
                top = if (byDay && header == null) journalDayGap else 8.dp,
                bottom = bottomContentPadding
            ),
            verticalArrangement = Arrangement.spacedBy(if (byDay) journalDayGap else 16.dp)
        ) {
            header?.let { item(key = "header") { it() } }
            if (targetDetails) {
                val row: @Composable (Int, Int, T) -> Unit = { index, lastIndex, item ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        detailCard(index, item)
                        if (shouldShowAd(index = index, lastIndex = lastIndex)) AdsCard()
                    }
                }
                if (journalDays != null) {
                    journalDayItems(journalDays, cardSpacing = 16.dp, content = row)
                } else {
                    itemsIndexed(itemList) { index, item -> row(index, itemList.lastIndex, item) }
                }
            } else {
                itemsIndexed(brieflyList) { index, item ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        brieflyCard(item)
                        if (shouldShowAd(index = index, lastIndex = itemList.lastIndex)) AdsCard()
                    }
                }
            }
        }
    }
}

fun shouldShowAd(
    index: Int,
    lastIndex: Int,
    firstAdAfter: Int = 3,
    adInterval: Int = 5
): Boolean {
    if (index == lastIndex) return false

    val itemNumber = index + 1

    // Первая реклама после firstAdAfter-го элемента
    if (itemNumber == firstAdAfter) return true

    // Затем каждые adInterval элементов
    return itemNumber > firstAdAfter &&
            (itemNumber - firstAdAfter) % adInterval == 0
}

@Composable
fun <T> BrieflyBottomSheetUniversal(
    list: List<T>,
    title: String,
    price: Pair<Double, Suffix>?,
    weight: ValueItem?,
    linear: ValueItem?,
    volume: ValueItem?,
    pieces: ValueItem?,
    @DrawableRes iconRes: Int,
    onDismissRequest: () -> Unit,
    onAnalysisClick: ((Suffix) -> Unit)? = null,
    /** Перед карточками списка — например, тот же товар «В переработке» в «Продукции». */
    header: (@Composable () -> Unit)? = null,
    itemCard: @Composable ((T) -> Unit),
) {
    BaseBottomSheet(
        title = title,
        onDismissRequest = onDismissRequest,
        isScroll = false
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val valuesCount = listOfNotNull(weight, volume, linear, pieces)
                valuesCount.forEach { valueItem ->
                    Card2(
                        iconRes, valueItem.value, valueItem.price,
                        onAnalysisClick = if (valuesCount.size >= 2 && onAnalysisClick != null) {
                            { onAnalysisClick(valueItem.value.second) }
                        } else null)
                    if (valuesCount.size == 1)
                        onAnalysisClick?.let { AnalysisButton { it(valueItem.value.second) } }
                }
                if (valuesCount.size >= 2) {
                    price?.let {
                        HorizontalDivider(
                            modifier = Modifier.fillMaxWidth(),
                            thickness = 1.dp,
                            color = fermaColors.border
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                stringResource(R.string.briefly_detail_card_total_price),
                                style = text_14,
                                color = fermaColors.foreground(marengo)
                            )
                            Text(
                                "${it.first.formatNumber()} ${stringResource(it.second.toResId())}",
                                color = fermaColors.foreground(price_green),
                                style = text_20
                            )
                        }
                    }
                }

            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                header?.let { item(key = "header") { it() } }
                items(list) { item ->
                    itemCard(item)
                }
            }
        }
    }
}


@Composable
private fun Card2(
    @DrawableRes iconRes: Int,
    value: Pair<Double, Suffix>,
    price: Pair<Double, Suffix>? = null,
    onAnalysisClick: (() -> Unit)? = null
) {
    Card(
        shape = RoundedCornerShape(15.dp),
        colors = CardDefaults.cardColors(containerColor = fermaColors.container(ghostly_white)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f, false),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconTransaction2(
                    icon = iconRes,
                    boxColor = value.second.toColorList(),
                    iconColor = white
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "${value.first.formatNumber()} ${stringResource(value.second.toResId())}",
                        style = text_16,
                        color = fermaColors.text
                    )
                    onAnalysisClick?.let {
                        Text(
                            stringResource(R.string.briefly_detail_card_analysis),
                            style = text_14,
                            color = fermaColors.foreground(price_green)
                        )
                    }
                }
            }
            price?.let {
                Text(
                    "${price.first.formatNumber()} ${stringResource(price.second.toResId())}",
                    color = fermaColors.foreground(price_green),
                    style = text_16
                )
            }
            onAnalysisClick?.let {
                IconButton(onClick = it) {
                    Icon(
                        painter = painterResource(R.drawable.baseline_chevron_right_24),
                        contentDescription = null,
                        tint = fermaColors.inactive,
                    )
                }
            }
        }
    }
}

@Composable
private fun AnalysisButton(onAnalysisClick: () -> Unit) {
    GradientButton(
        modifier = Modifier.fillMaxWidth(),
        text = stringResource(R.string.briefly_detail_card_analysis),
        onClick = onAnalysisClick,
        colors = listOf(price_green, green_shamrock),
        prefixIconRes = R.drawable.baseline_analytics_24,
        paddingValues = PaddingValues(vertical = 14.dp)
    )
}

@Composable
fun EntryIndicationBottomSheet(
    @DrawableRes iconRes: Int,
    @StringRes titleRes: Int,
    isEntry: Boolean,
    enabledButton: Boolean,
    colors: List<Color>,
    onDismissRequest: () -> Unit,
    onSecondDismissRequest: () -> Unit = {},
    onInsertClick: () -> Unit,
    onUpdateClick: () -> Unit,
    scrollableContent: @Composable ColumnScope.() -> Unit,
) {
    BaseBottomSheet(
        title = stringResource(titleRes),
        supText = if (isEntry) null else stringResource(R.string.animal_indicators_mode_edit),
        iconRes = iconRes,
        colors = colors,
        onDismissRequest = onDismissRequest,
        onSecondDismissRequest = onSecondDismissRequest,
        contentBottom = {
            ButtonPanelNew(
                modifier = Modifier
                    .fillMaxWidth(),
                isEntry = isEntry,
                enable = enabledButton,
                colors = colors,
                onClickInsert = onInsertClick,
                onClickUpdate = onUpdateClick,
                onClickClose = onDismissRequest
            )
        }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            scrollableContent()
        }
    }
}


@Composable
fun DetailSectionBottomSheet(
    title: String,
    count: Double,
    countSuffix: Suffix,
    price: Double? = null,
    priceAll: Double? = null,
    priceSuffix: Suffix = Suffix.RUBLE,
    category: String?,
    productOrigin: ProductOrigin? = null,
    buyer: String? = null,
    date: String,
    animal: String? = null,
    note: String,
    statusWriteOff: Boolean? = null,
    isFeedWriteOff: Boolean = false,
    /** Сырьё, из которого товар получен переработкой. */
    recyclingRaw: String? = null,
    iconColor: Color,
    boxColor: Color,
    colors: List<Color>,
    food: Food? = null,
    purchaseFeedLabel: String? = null,
    animalId: Long? = null,
    animalVaccinationId: Long? = null,
    animalCountId: Long? = null,
    isArchive: Boolean,
    onUpdateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onDismissRequest: () -> Unit
) {
    DetailBottomSheet(
        title = title,
        colors = colors,
        enabledButton = !(animalVaccinationId != null || animalCountId != null),
        onUpdateClick = onUpdateClick,
        onDeleteClick = onDeleteClick,
        isArchive = isArchive,
        onDismissRequest = onDismissRequest
    ) {
        if (animalVaccinationId != null)
            VaccinationWarningCard()
        if (animalCountId != null)
            AnimalWarningCard()
        if (animalId != null)
            KillAnimalWarningCard()
        purchaseFeedLabel?.let {
            ValueStandardCard(
                titleRes = R.string.purchase_feed_link,
                value = it,
                iconRes = R.drawable.feed_bowl,
                iconColor = iconColor,
                boxColor = boxColor
            )
        }

        statusWriteOff?.let { status ->
            val (iconRes, valueString) = when {
                isFeedWriteOff -> R.drawable.feed_bowl to R.string.write_off_type_feed
                status -> R.drawable.baseline_cottage_24 to R.string.ration_button_own_needs
                else -> DesingR.drawable.baseline_delete_24 to R.string.ration_button_disposal
            }
            ValueStandardCard(
                titleRes = R.string.detail_card_status_write_off,
                value = stringResource(valueString),
                iconRes = iconRes,
                iconColor = iconColor,
                boxColor = boxColor
            )
        }
        recyclingRaw?.let {
            ValueStandardCard(
                titleRes = R.string.detail_card_recycling,
                value = it,
                iconRes = R.drawable.baseline_autorenew_24,
                iconColor = iconColor,
                boxColor = boxColor
            )
        }
        ValueStandardCard(
            titleRes = R.string.detail_card_count,
            value = "${count.formatNumber()} ${stringResource(countSuffix.toResId())}",
            iconRes = R.drawable.baseline_spoke_24,
            iconColor = iconColor,
            boxColor = boxColor
        )
        if (price != null) {
            val priceSuffixString = stringResource(priceSuffix.toResId())
            val priceSting = price.formatNumber()
            val priceOne = "$priceSting $priceSuffixString"
            val value =
                if (priceAll == null) priceOne else
                    "$priceOne x ${count.formatNumber()} ${stringResource(countSuffix.toResId())} " +
                            "= ${priceAll.formatNumber()} $priceSuffixString"
            ValueStandardCard(
                titleRes = R.string.detail_card_price,
                value = value,
                iconRes = R.drawable.icon_money,
                iconColor = iconColor,
                boxColor = boxColor
            )
        }
        if (!isFeedWriteOff) {
            ValueStandardCard(
                titleRes = R.string.detail_card_category,
                value = category ?: stringResource(R.string.support_text_no_category),
                iconRes = DesingR.drawable.icon_list,
                iconColor = iconColor,
                boxColor = boxColor
            )
        }
        productOrigin?.let {
            ValueStandardCard(
                titleRes = R.string.detail_card_product_category,
                value = stringResource(it.toCardResId()),
                iconRes = it.toCardDrawRes(),
                iconColor = iconColor,
                boxColor = boxColor
            )
        }
        if (buyer != null)
            ValueStandardCard(
                titleRes = R.string.detail_card_buyer,
                value = buyer,
                iconRes = R.drawable.baseline_person_24,
                iconColor = iconColor,
                boxColor = boxColor
            )
        ValueStandardCard(
            titleRes = R.string.detail_card_date,
            value = date,
            iconRes = DesingR.drawable.baseline_calendar_month_24,
            iconColor = iconColor,
            boxColor = boxColor
        )
        if (animal != null)
            ValueStandardCard(
                titleRes = R.string.detail_card_animal,
                value = animal,
                iconRes = R.drawable.baseline_pets_24,
                iconColor = iconColor,
                boxColor = boxColor
            )
        if (food != null)
            ValueFood(
                boxColor,
                iconColor,
                food.feedFood,
                food.feedFoodSuffix,
                food.daysEnd,
                food.weightAll,
                food.weightSuffix,
                food.percentFloat,
                food.remainingFood,
                food.animalList
            )
        if (note.isNotBlank())
            ValueStandardCard(
                titleRes = R.string.detail_card_note,
                value = note,
                iconRes = R.drawable.baseline_sticky_note_2_24,
                iconColor = iconColor,
                boxColor = boxColor
            )
    }
}

@Composable
private fun VaccinationWarningCard() {
    WarningCard(
        colorBackground = fermaColors.container(violet_3),
        colorBorder = fermaColors.pick(violet_5, fermaColors.border),
        colorIcon = fermaColors.purple,
        colorIconBackground = fermaColors.container(violet_8),
        colorTitle = fermaColors.foreground(violet_6),
        colorText = fermaColors.foreground(violet_9),
        icon = R.drawable.vaccines_24dp_000000_fill0_wght400_grad0_opsz24,
        title = R.string.detail_card_animal_vaccination,
        text = R.string.detail_card_animal_vaccination_text
    )
}

@Composable
private fun AnimalWarningCard() {
    WarningCard(
        colorBackground = fermaColors.container(green_15),
        colorBorder = fermaColors.pick(green_g_4, fermaColors.border),
        colorIcon = fermaColors.foreground(animal_1),
        colorIconBackground = fermaColors.container(animal_3),
        colorTitle = fermaColors.foreground(animal_4),
        colorText = fermaColors.foreground(animal_1),
        icon = R.drawable.baseline_pets_24,
        title = R.string.detail_card_animal_warning,
        text = R.string.detail_card_animal_warning_text
    )
}

@Composable
private fun KillAnimalWarningCard() {
    WarningCard(
        colorBackground = fermaColors.container(red_11),
        colorBorder = fermaColors.pick(red_15, fermaColors.border),
        colorIcon = fermaColors.error,
        colorIconBackground = fermaColors.container(red_12),
        colorTitle = fermaColors.pick(orang_17, fermaColors.error),
        colorText = fermaColors.foreground(red_14),
        icon = R.drawable.baseline_pets_24,//
        title = R.string.detail_card_animal_kill_warning,
        text = R.string.detail_card_animal_kill_warning_text
    )
}

@Composable
private fun ValueFood(
    boxColor: Color, iconColor: Color,
    feedFood: Double,
    feedFoodSuffix: Suffix,
    daysEnd: Int,
    weightAll: Double,
    weightSuffix: Suffix,
    percentFloat: Float,
    remainingFood: Double,
    animalList: List<AnimalExpensesDomain>
) {

    val colorOfResidue = when {
        percentFloat > 0.45f -> fermaColors.foreground(green_6)
        percentFloat < 0.45f && percentFloat > 0.25f -> fermaColors.foreground(orang_9)
        else -> fermaColors.error
    }

    BorderCard(
        borderColor = fermaColors.border,
        containerColor = fermaColors.card,
        shape = RoundedCornerShape(16.dp),
        padding = PaddingValues(17.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconTransaction2(
                icon = R.drawable.wheat_24dp_000000_fill0_wght400_grad0_opsz24,
                boxColor = boxColor,
                iconColor = iconColor
            )
            Text(stringResource(R.string.detail_card_food), color = fermaColors.secondaryText, style = text_12)
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                stringResource(R.string.detail_card_food_animals),
                style = text_14,
                color = fermaColors.foreground(marengo)
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                animalList.forEach {
                    AnimalFoodCard(
                        name = it.name,
                        type = it.type,
                        value = it.foodDay,
                        valueSuffix = it.foodDaySuffix,
                        countAnimal = it.countAnimal
                    )
                }
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                stringResource(R.string.detail_card_food_indicators),
                style = text_14,
                color = fermaColors.foreground(marengo)
            )
            TwoBorderValueCard(
                firstTitleRes = R.string.detail_card_weight,
                firstValue = "${weightAll.formatNumber()} ${stringResource(weightSuffix.toResId())}",
                firstIconRes = R.drawable.weight_24dp_000000_fill0_wght400_grad0_opsz24,
                firstIconColor = fermaColors.foreground(blue_1),
                secondIconColor = colorOfResidue,
                secondIconRes = R.drawable.weight_24dp_000000_fill0_wght400_grad0_opsz24,
                secondValue = "${remainingFood.formatNumber()} ${stringResource(weightSuffix.toResId())}",
                secondTitleRes = R.string.detail_card_rest_weight
            )
            TwoBorderValueCard(
                firstTitleRes = R.string.detail_card_food_feel,
                firstValue = "${feedFood.formatNumber()} ${stringResource(feedFoodSuffix.toResId())}",
                firstIconRes = R.drawable.outline_restaurant_24,
                firstIconColor = fermaColors.foreground(orang_6),

                secondIconColor = fermaColors.purple,
                secondIconRes = R.drawable.baseline_access_time_24,
                secondValue = "${daysEnd.formatNumber()} ${stringResource(R.string.expenses_screen_days)}",
                secondTitleRes = R.string.detail_card_day_end
            )
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    stringResource(R.string.detail_card_rest_food),
                    style = text_14,
                    color = fermaColors.foreground(marengo)
                )
                Text(
                    "${(percentFloat * 100).toDouble().formatNumber()} %",
                    style = text_14,
                    color = fermaColors.text
                )
            }
            BaseSlider(
                modifier = Modifier,
                percentFloat = percentFloat,
                color = colorOfResidue
            )
        }
    }
}

@Composable
private fun AnimalFoodCard(
    modifier: Modifier = Modifier,
    name: String,
    value: Double,
    valueSuffix: Suffix,
    countAnimal: Int,
    type: String
) {
    val totalCount = value * countAnimal
    val suffix = stringResource(valueSuffix.toResId())
    BorderCard(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        padding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.baseline_pets_24), contentDescription = null,
                tint = fermaColors.text, modifier = Modifier.size(16.dp)
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("$name • $type", style = text_12, color = fermaColors.text)
                Text(
                    "${value.formatNumber()} $suffix x $countAnimal = ${totalCount.formatNumber()} $suffix",
                    style = text_16,
                    color = fermaColors.foreground(marengo)
                )
            }
        }
    }
}


@Composable
private fun TwoBorderValueCard(
    firstTitleRes: Int,
    firstValue: String,
    firstIconRes: Int,
    firstIconColor: Color,
    secondIconColor: Color,
    secondIconRes: Int,
    secondValue: String,
    secondTitleRes: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BorderValueCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            titleRes = firstTitleRes,
            value = firstValue,
            iconRes = firstIconRes,
            iconColor = firstIconColor
        )
        BorderValueCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            titleRes = secondTitleRes,
            value = secondValue,
            iconRes = secondIconRes,
            iconColor = secondIconColor
        )
    }
}


@Composable
private fun BorderValueCard(
    modifier: Modifier = Modifier,
    @StringRes titleRes: Int, value: String,
    @DrawableRes iconRes: Int, iconColor: Color
) {
    BorderCard(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        padding = PaddingValues(12.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(iconRes), contentDescription = null,
                tint = iconColor, modifier = Modifier.size(16.dp)
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(stringResource(titleRes), style = text_12, color = fermaColors.foreground(marengo))
                Text(value, style = text_16, color = fermaColors.text)
            }
        }
    }
}

@Composable
private fun ValueCard(
    @StringRes titleRes: Int,
    textColor: Color,
    value: String,
    valueColor: Color,
    @DrawableRes iconRes: Int,
    iconColor: Color,
    borderColor: Color, containerColor: Color
) {
    BorderCard(
        borderColor = borderColor,
        containerColor = containerColor,
        shape = RoundedCornerShape(16.dp),
        padding = PaddingValues(17.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconTransaction2(
                icon = iconRes,
                boxColor = fermaColors.card,
                iconColor = iconColor
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(stringResource(titleRes), color = textColor, style = text_12)
                Text(value, color = valueColor, style = text_16)
            }
        }
    }
}

@Composable
fun ValueStandardCard(
    @StringRes titleRes: Int,
    value: String,
    @DrawableRes iconRes: Int,
    iconColor: Color,
    boxColor: Color
) {
    FermaCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconTransaction2(
                icon = iconRes,
                boxColor = boxColor,
                iconColor = iconColor
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(stringResource(titleRes), style = FermaCardDefaults.titleStyle)
                Text(value, color = FermaCardDefaults.descriptionColor, style = FermaCardDefaults.descriptionStyle)
            }
        }
    }
}
