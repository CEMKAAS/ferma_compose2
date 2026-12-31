package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.theme.gray_6
import com.zaroslikov.desing.theme.green_15
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_6
import com.zaroslikov.desing.theme.orang_9
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.violet_1
import com.zaroslikov.desing.theme.violet_2
import com.zaroslikov.desing.theme.violet_3
import com.zaroslikov.fermacompose2.supportFun.dateBuilder
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.supportFun.formatterTime
import com.zaroslikov.fermacompose2.supportFun.monthToResString
import com.zaroslikov.fermacompose2.supportFun.toColorList
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.desing.components.BaseBottomSheet
import com.zaroslikov.desing.components.BorderButton
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.CardClips
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.fermacompose2.ui.elements.CountColorCard
import com.zaroslikov.fermacompose2.ui.elements.DetailProductCardNew
import com.zaroslikov.desing.components.GradientButton
import com.zaroslikov.desing.components.IconAndTextNew
import com.zaroslikov.fermacompose2.ui.elements.NoteColorCard
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.textBold_16
import com.zaroslikov.desing.components.BaseSlider
import com.zaroslikov.desing.components.SliderGradient
import com.zaroslikov.desing.components.ButtonPanelDetailNew
import com.zaroslikov.fermacompose2.ui.elements.сompositions.WarningDeleteBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.ValueStandardCard

private val recyclingGradient = listOf(green_shamrock, price_green)

private const val MINUTES_IN_HOUR = 60L
private const val MINUTES_IN_DAY = 24 * MINUTES_IN_HOUR

/**
 * Продукция «В переработке» над списком «Продукции»: каждая позиция, которая ещё не поступила
 * на склад, — обычной карточкой товара с пометкой переработки, сырьём и полоской оставшегося срока.
 * Клик открывает детали — [onClick] получает id переработки и id нажатого товара.
 */
@Composable
fun RecyclingInProgressBlock(
    items: List<RecyclingItem>,
    /** Какую продукцию показать: например, только с названием группы товара. */
    filter: (DomainRecyclingProduct) -> Boolean = { true },
    /** В шторке группы товара: рамочные карточки без названия, как записи группы. */
    inGroup: Boolean = false,
    onClick: (recyclingId: Long, productId: Long) -> Unit
) {
    val inProgress = items
        .flatMap { item ->
            item.products
                .filter { !it.product.isCompleted && filter(it.product) }
                .map { item to it }
        }
        .sortedBy { (_, product) -> product.minutesLeft ?: 0L }
    if (inProgress.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(if (inGroup) 12.dp else 16.dp)) {
        inProgress.forEach { (item, product) ->
            RecyclingProgressCard(
                item = item,
                productItem = product,
                inGroup = inGroup,
                onClick = { onClick(item.recycling.id, product.product.id) }
            )
        }
    }
}

/** Есть ли в партиях продукция, которая ещё в переработке, — показывать ли блок. */
fun List<RecyclingItem>.hasInProgress(
    filter: (DomainRecyclingProduct) -> Boolean = { true }
): Boolean = any { item -> item.products.any { !it.product.isCompleted && filter(it.product) } }

/**
 * Карточка в стиле обычной карточки товара «Продукции» (полоса слева — признак переработки);
 * [inGroup] — как записи в шторке группы: рамка, без полосы и названия (оно в заголовке).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecyclingProgressCard(
    item: RecyclingItem,
    productItem: RecyclingProductItem,
    inGroup: Boolean,
    onClick: () -> Unit
) {
    val product = productItem.product
    val recycling = item.recycling
    val content: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!inGroup)
                        Text(
                            text = product.title,
                            style = textBold_16,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    if (product.count > 0) CountColorCard(product.count, product.countSuffix, product.countSuffix.toColorList())
                    else Text("—", style = text_14)
                }
            }
            product.category?.takeIf { it.isNotBlank() }?.let {
                IconAndTextNew(
                    iconRes = R.drawable.baseline_format_list_bulleted_24,
                    valueString = it,
                    iconColor = fermaColors.accent
                )
            }
            // Когда будет готово — пока скрыто
            // ReadyAtText(product)
            // Срок переносится целиком, когда рядом с ним уже не помещается сырьё.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RecyclingRawLine(item, if (productItem.minutesLeft != null) Modifier.padding(end = 8.dp) else Modifier)
                productItem.minutesLeft?.let { TimeLeftClip(it) }
            }
            SliderGradient(percentFloat = productItem.progress, colors = recyclingGradient)
            if (recycling.note.isNotBlank()) NoteColorCard(recycling.note, fermaColors.accent)
        }
    }
    if (inGroup)
        BorderCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) { content() }
    else CardFieldNew(
        modifier = Modifier.fillMaxWidth(),
        colors = recyclingGradient,
        onClick = onClick
    ) { content() }
}

/** Сырьё партии одной строкой: «Молоко 2 шт., Соль 1 кг»; null — сырья уже нет (списано в утиль). */
@Composable
fun RecyclingItem.rawText(): String? =
    ingredients.takeIf { it.isNotEmpty() }?.map { it.ingredientText() }?.joinToString()

/**
 * Строка карточки товара, полученного переработкой: значок переработки и сырьё — название
 * с цветной плашкой количества; без сырья (списано в утиль) — просто «Переработка».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecyclingRawLine(item: RecyclingItem, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painterResource(R.drawable.baseline_autorenew_24),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = fermaColors.accent
        )
        if (item.ingredients.isEmpty())
            Text(text = stringResource(R.string.recycling_detail_title), style = text_14, color = fermaColors.foreground(marengo))
        else FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item.ingredients.forEach { raw ->
                FlowRow(
                    itemVerticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(text = raw.title, style = text_14, color = fermaColors.foreground(marengo))
                    CountColorCard(raw.count, raw.countSuffix, raw.countSuffix.toColorList())
                }
            }
        }
    }
}

/** «Готово 28 окт. 2026, 14:00» — когда товар поступит на склад. */
@Composable
private fun ReadyAtText(product: DomainRecyclingProduct) {
    val readyYear = product.readyYear ?: return
    val dateTime = stringResource(
        R.string.recycling_date_time,
        formatDate(product.readyDay ?: 1, product.readyMonth ?: 1, readyYear),
        formatterTime(product.readyHour ?: 0, product.readyMinute ?: 0)
    )
    IconAndTextNew(
        iconRes = R.drawable.baseline_access_time_24,
        valueString = stringResource(R.string.recycling_ready_at, dateTime),
        iconColor = fermaColors.accent
    )
}

/**
 * Кратко о продукции партии для обычной карточки списания сырья: что и сколько получится,
 * сколько осталось и полоска процесса у ещё не готовых товаров.
 */
@Composable
fun RecyclingProductsBrief(item: RecyclingItem) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item.products.forEach { productItem ->
            val product = productItem.product
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.icon_add_product),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = fermaColors.purple
                    )
                    Text(
                        text = product.title,
                        style = text_14,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (product.count > 0) CountColorCard(product.count, product.countSuffix, product.countSuffix.toColorList())
                    else Text("—", style = text_14)
                }
                if (product.isCompleted)
                    CardClips(
                        colorBackground = fermaColors.container(green_15),
                        colorBorder = fermaColors.accent,
                        colorText = fermaColors.accent,
                        colorIcon = fermaColors.accent,
                        icon = DesingR.drawable.icon_check,
                        value = stringResource(R.string.recycling_status_done)
                    )
                else productItem.minutesLeft?.let { TimeLeftClip(it) }
            }
            if (!product.isCompleted)
                BaseSlider(percentFloat = productItem.progress, color = fermaColors.purple)
        }
    }
}

/** Остаток до готовности: от суток — в днях, от часа — в часах, иначе «меньше часа». */
@Composable
private fun TimeLeftClip(minutesLeft: Long) {
    CardClips(
        colorBackground = fermaColors.foreground(orang_9).copy(alpha = 0.12f),
        colorBorder = fermaColors.foreground(orang_9),
        colorText = fermaColors.foreground(orang_6),
        colorIcon = fermaColors.foreground(orang_9),
        icon = R.drawable.baseline_access_time_24,
        value = when {
            minutesLeft >= MINUTES_IN_DAY ->
                stringResource(R.string.recycling_days_left, (minutesLeft / MINUTES_IN_DAY).toInt())

            minutesLeft >= MINUTES_IN_HOUR ->
                stringResource(R.string.recycling_hours_left, (minutesLeft / MINUTES_IN_HOUR).toInt())

            else -> stringResource(R.string.recycling_less_hour)
        }
    )
}

@Composable
private fun ReadyDateText(product: DomainRecyclingProduct) {
    val readyYear = product.readyYear ?: return
    val date = stringResource(
        R.string.recycling_date_time,
        formatDate(product.readyDay ?: 1, product.readyMonth ?: 1, readyYear),
        formatterTime(product.readyHour ?: 0, product.readyMinute ?: 0)
    )
    IconAndTextNew(
        iconRes = DesingR.drawable.baseline_calendar_month_24,
        valueString = date,
        iconColor = fermaColors.purple
    )
}

@Composable
private fun formatDate(day: Int, month: Int, year: Int): String =
    dateBuilder(day, stringResource(monthToResString(month)), year)

@Composable
private fun DomainWriteOffTable.ingredientText(): String =
    "$title ${count.formatNumber()} ${stringResource(countSuffix.toResId())}"

/**
 * Детали партии — по образцу деталей обычного списания: сырьё с количествами, дата и время начала,
 * примечание; ниже — продукция со статусами («Готово сейчас» — по позиции, [onCompleteClick] получает
 * её id). Внизу — удаление, правка ([onEditClick] = null — без кнопки «Изменить») и «Списать в утиль»,
 * пока в партии есть неготовая продукция ([onDisposeClick] = null — без неё).
 * [productId] — показать только эту позицию продукции (клик по товару в «Продукции»).
 */
@Composable
fun RecyclingDetailBottomSheet(
    item: RecyclingItem,
    isArchive: Boolean,
    onCompleteClick: (Long) -> Unit,
    onDeleteClick: () -> Unit,
    onDisposeClick: (() -> Unit)?,
    onDismissRequest: () -> Unit,
    onEditClick: (() -> Unit)? = null,
    productId: Long? = null
) {
    val recycling = item.recycling
    val products = item.products.filter { productId == null || it.product.id == productId }
    val canDispose = onDisposeClick != null && !isArchive && item.products.any { !it.product.isCompleted }
    BaseBottomSheet(
        title = stringResource(R.string.recycling_detail_title),
        onDismissRequest = onDismissRequest,
        contentBottom = if (isArchive) null else {
            {
                RecyclingButtonPanel(
                    canDispose = canDispose,
                    onEditClick = onEditClick,
                    onDeleteClick = onDeleteClick,
                    onDisposeClick = onDisposeClick ?: {}
                )
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ValueStandardCard(
                titleRes = R.string.recycling_detail_raw,
                value = item.ingredients.map { it.ingredientText() }.joinToString("\n"),
                iconRes = R.drawable.baseline_autorenew_24,
                iconColor = fermaColors.purple,
                boxColor = fermaColors.container(violet_3)
            )
            val date = formatDate(recycling.day, recycling.month, recycling.year)
            ValueStandardCard(
                titleRes = R.string.recycling_detail_date,
                value = recycling.startHour?.let { hour ->
                    stringResource(
                        R.string.recycling_date_time,
                        date,
                        formatterTime(hour, recycling.startMinute ?: 0)
                    )
                } ?: date,
                iconRes = DesingR.drawable.baseline_calendar_month_24,
                iconColor = fermaColors.purple,
                boxColor = fermaColors.container(violet_3)
            )
            if (recycling.note.isNotBlank())
                ValueStandardCard(
                    titleRes = R.string.detail_card_note,
                    value = recycling.note,
                    iconRes = R.drawable.baseline_sticky_note_2_24,
                    iconColor = fermaColors.purple,
                    boxColor = fermaColors.container(violet_3)
                )
            Text(text = stringResource(R.string.recycling_detail_product), style = textBold_16)
            products.forEach { productItem ->
                RecyclingProductCard(
                    productItem = productItem,
                    onCompleteClick = if (isArchive || productItem.product.isCompleted) null
                    else {
                        { onCompleteClick(productItem.product.id) }
                    }
                )
            }
            // BaseBottomSheet оставляет место под одну строку кнопок, «Списать в утиль» — вторая
            if (canDispose) Spacer(modifier = Modifier.height(56.dp))
        }
    }
}

/** «Удалить» и «Изменить» (или только «Удалить»), под ними — «Списать в утиль» при [canDispose]. */
@Composable
private fun RecyclingButtonPanel(
    canDispose: Boolean,
    onEditClick: (() -> Unit)?,
    onDeleteClick: () -> Unit,
    onDisposeClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(fermaColors.card)
    ) {
        if (onEditClick != null)
            ButtonPanelDetailNew(
                modifier = Modifier.fillMaxWidth(),
                colors = listOf(violet_1, violet_2),
                onClickUpdate = onEditClick,
                onClickDelete = onDeleteClick
            )
        else {
            HorizontalDivider(modifier = Modifier.fillMaxWidth(), thickness = 1.dp, color = fermaColors.pick(gray_6, fermaColors.border))
            BorderButton(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                iconRes = DesingR.drawable.baseline_delete_24,
                iconColor = fermaColors.error,
                text = stringResource(DesingR.string.button_delete),
                textColor = fermaColors.error,
                onClick = onDeleteClick
            )
        }
        if (canDispose)
            BorderButton(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                iconRes = DesingR.drawable.baseline_delete_24,
                iconColor = fermaColors.foreground(orang_9),
                borderColor = fermaColors.foreground(orang_9),
                text = stringResource(R.string.recycling_dispose_button),
                textColor = fermaColors.foreground(orang_6),
                onClick = onDisposeClick
            )
    }
}

/** Позиция продукции партии; [onCompleteClick] = null — без кнопки «Готово сейчас». */
@Composable
private fun RecyclingProductCard(
    productItem: RecyclingProductItem,
    onCompleteClick: (() -> Unit)?
) {
    val product = productItem.product
    BorderCard(modifier = Modifier.fillMaxWidth(), onClick = null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = product.title,
                    style = textBold_16,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                CountColorCard(product.count, product.countSuffix, product.countSuffix.toColorList())
            }
            if (product.isCompleted)
                CardClips(
                    colorBackground = fermaColors.container(green_15),
                    colorBorder = fermaColors.accent,
                    colorText = fermaColors.accent,
                    colorIcon = fermaColors.accent,
                    icon = DesingR.drawable.icon_check,
                    value = stringResource(R.string.recycling_status_done)
                )
        }
        ReadyDateText(product)
        if (!product.isCompleted)
            BaseSlider(percentFloat = productItem.progress, color = fermaColors.purple)
        onCompleteClick?.let {
            GradientButton(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(R.string.recycling_complete_now),
                prefixIconRes = DesingR.drawable.icon_check,
                colors = recyclingGradient,
                onClick = it
            )
        }
    }
}

@Composable
fun RecyclingDeleteBottomSheet(
    item: RecyclingItem,
    onDismissRequest: () -> Unit,
    onDeleteClick: () -> Unit,
    /** Карточки партии как в разделе (в списаниях — строки сырья); null — карточки продукции. */
    itemCard: (@Composable () -> Unit)? = null
) {
    WarningDeleteBottomSheet(
        titleRes = R.string.recycling_delete_title,
        supportRes = R.string.recycling_delete_support,
        textButtonRes = R.string.recycling_delete_button,
        onDismissRequest = onDismissRequest,
        onDeleteClick = onDeleteClick
    ) {
        if (itemCard != null) itemCard()
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item.products.forEach { RecyclingProductCard(productItem = it, onCompleteClick = null) }
        }
    }
}

/**
 * Удаление одного товара партии [productId], ещё не поступившего на склад: единственный
 * товар — сырьё уйдёт в утиль, иначе удаляется только он.
 */
@Composable
fun RecyclingProductDeleteBottomSheet(
    item: RecyclingItem,
    productId: Long,
    onDismissRequest: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val isSingle = item.products.size == 1
    WarningDeleteBottomSheet(
        supportRes = if (isSingle) R.string.recycling_delete_product_single_support
        else R.string.recycling_delete_product_support,
        textRes = if (isSingle) R.string.recycling_delete_progress_single_warning_text
        else R.string.recycling_delete_progress_warning_text,
        onDismissRequest = onDismissRequest,
        onDeleteClick = onDeleteClick
    ) {
        item.products.find { it.product.id == productId }?.let {
            RecyclingProductCard(productItem = it, onCompleteClick = null)
        }
        if (isSingle && item.ingredients.isNotEmpty()) RecyclingDisposeRawCards(item)
    }
}

/**
 * Сырьё, которое уйдёт в утиль при удалении единственного товара переработки: заголовок
 * и карточки списаний уже со статусом «На утилизацию».
 */
@Composable
fun RecyclingDisposeRawCards(item: RecyclingItem) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        IconAndTextNew(
            iconRes = DesingR.drawable.baseline_delete_24,
            valueString = stringResource(R.string.recycling_delete_product_raw_title),
            iconColor = fermaColors.error,
            textStyle = textBold_16
        )
        item.ingredients.forEach { raw ->
            DetailProductCardNew(
                title = raw.title,
                count = raw.count,
                suffix = raw.countSuffix,
                statusWriteOff = false,
                productOrigin = raw.productOrigin,
                category = raw.category,
                note = raw.note,
                color = fermaColors.purple,
                day = raw.day,
                month = raw.month,
                year = raw.year,
                isArchive = true,
                isCardField = false,
            )
        }
    }
}

/** Подтверждение «Списать в утиль»: сырьё партии уходит в утиль, неготовая продукция отменяется. */
@Composable
fun RecyclingDisposeBottomSheet(
    item: RecyclingItem,
    onDismissRequest: () -> Unit,
    onDisposeClick: () -> Unit
) {
    WarningDeleteBottomSheet(
        titleRes = R.string.recycling_dispose_title,
        supportRes = R.string.recycling_dispose_support,
        textButtonRes = R.string.recycling_dispose_button,
        textRes = R.string.recycling_dispose_warning_text,
        onDismissRequest = onDismissRequest,
        onDeleteClick = onDisposeClick
    ) {
        ValueStandardCard(
            titleRes = R.string.recycling_detail_raw,
            value = item.ingredients.map { it.ingredientText() }.joinToString("\n"),
            iconRes = R.drawable.baseline_autorenew_24,
            iconColor = fermaColors.purple,
            boxColor = fermaColors.container(violet_3)
        )
    }
}
