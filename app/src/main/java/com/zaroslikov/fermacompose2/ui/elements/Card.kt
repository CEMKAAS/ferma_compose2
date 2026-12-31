package com.zaroslikov.fermacompose2.ui.elements

import android.annotation.SuppressLint
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.compose.Banner
import com.yandex.mobile.ads.compose.BannerEvents
import com.yandex.mobile.ads.compose.BannerSize
import com.yandex.mobile.ads.compose.rememberBannerAdState
import com.zaroslikov.data.room.dto.animal.AnimalExpensesDomain
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.BaseSlider
import com.zaroslikov.desing.components.BigColorCard
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.CardClips
import com.zaroslikov.desing.components.CardField
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.desing.components.CardOutlined
import com.zaroslikov.desing.components.CheckboxTextIcon
import com.zaroslikov.desing.components.HeadingAnimalCard
import com.zaroslikov.desing.components.IconAndTextNew
import com.zaroslikov.desing.components.IconFinance
import com.zaroslikov.desing.components.IconText
import com.zaroslikov.desing.components.TextLine
import com.zaroslikov.desing.theme.black_1
import com.zaroslikov.desing.theme.black_3
import com.zaroslikov.desing.theme.blue_1
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.green_1
import com.zaroslikov.desing.theme.green_2
import com.zaroslikov.desing.theme.green_3
import com.zaroslikov.desing.theme.green_4
import com.zaroslikov.desing.theme.green_g_1
import com.zaroslikov.desing.theme.green_g_2
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.textBold_16
import com.zaroslikov.desing.theme.textBold_20
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_20
import com.zaroslikov.desing.theme.white
import com.zaroslikov.domain.models.dto.shared.DomainCountSuffix
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.enums.supportUi.TypeProduct
import com.zaroslikov.fermacompose2.BuildConfig
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.dateBuilder
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.supportFun.monthToResString
import com.zaroslikov.fermacompose2.supportFun.toCardDrawRes
import com.zaroslikov.fermacompose2.supportFun.toCardResId
import com.zaroslikov.fermacompose2.supportFun.toColorList
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.ui.elements.TextField.DropdownMenuEdit
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextDateNew
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.ValueItem
import com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen.Food
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CardFinance(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    @StringRes titleRes: Int,
    value: Double
) {
    CardField(
        modifier = modifier.clickable {
            onClick()
        }
    ) {
        TextColumn(
            titleRes = titleRes,
            value = value
        )
    }
}

@Composable
fun CardFinanceNew(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    @DrawableRes icon: Int,
    @StringRes titleRes: Int,
    colors: List<Color>,
    value: Double,
    suffix: Suffix = Suffix.RUBLE,
    @StringRes titleRes2: Int? = null
) {
    BigColorCard(
        modifier = modifier,
        colors = colors,
        padding = PaddingValues(16.dp),
        onDetailClick = onClick,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconFinance(
                    icon = icon,
                    color = Color(0x20FFFFFF)
                )
                Text(
                    text = stringResource(titleRes),
                    style = text_12,
                    color = fermaColors.pick(Color(0x80FFFFFF), Color.White)
                )
            }
            Text(
                text = "${value.formatNumber()} ${stringResource(suffix.toResId())}",
                style = text_20,
                color = white
            )
            titleRes2?.let {
                Text(
                    text = stringResource(it),
                    style = text_12,
                    color = fermaColors.pick(Color(0x70FFFFFF), Color.White)
                )
            }
        }
    )
}

@Composable
fun CardFinance(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    titleRes: String,
    value: Double
) {
    CardField(
        modifier = Modifier.clickable {
            onClick()
        }
    ) {
        TextColumn(
            titleRes = titleRes,
            value = value
        )
    }
}

@Composable
fun CardFinanceOutlined(
    modifier: Modifier = Modifier,
    @StringRes titleRes: Int,
    value: Double
) {
    CardOutlined(
        modifier = modifier
    ) {
        TextColumn(
            titleRes = titleRes,
            value = value
        )
    }
}

@Composable
fun CardFinanceOutlinedRow(
    modifier: Modifier = Modifier,
    @StringRes oneIntRes: Int,
    @StringRes twoIntRes: Int,
    oneValue: Double,
    twoValue: Double,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CardFinanceOutlined(
            modifier = modifier.weight(1f),
            titleRes = oneIntRes,
            value = oneValue,
        )
        CardFinanceOutlined(
            modifier = modifier.weight(1f),
            titleRes = twoIntRes,
            value = twoValue,
        )
    }
}

@SuppressLint("NewApi")
@Composable
fun CardFinanceRow(
    modifier: Modifier = Modifier,
    title: String,
    value: Double
) {
    CardField(
        modifier = modifier
    ) {
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth(0.7f),
            style = textBold_16
        )
        Text(
            text = stringResource(R.string.card_ruble_s, value.formatNumber()),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth(1f),
            style = textBold_16
        )
    }
}

@Composable
fun DetailProductCardNew(
    modifier: Modifier = Modifier,
    title: String? = null,
    count: Double,
    suffix: Suffix,
    price: Double? = null,
    priceSuffix: Suffix = Suffix.PIECES,
    category: String? = null,
    statusWriteOff: Boolean? = null,
    isFeedWriteOff: Boolean = false,
    /** Сырьё переработки: вместо причины списания — «Переработка → продукция». */
    recyclingTitle: String? = null,
    /** Кратко о продукции переработки после даты; тогда вместо «Переработка → …» — «В переработку». */
    recyclingContent: (@Composable () -> Unit)? = null,
    /** Товар получен переработкой: строка со значком переработки и сырьём. */
    recyclingSource: (@Composable () -> Unit)? = null,
    note: String,
    animal: String? = null,
    productOrigin: ProductOrigin? = null,
    color: Color,
    day: Int,
    month: Int,
    year: Int,
    buyer: String? = null,
    food: Food? = null,
    purchaseFeedLabel: String? = null,
    typeProduct: TypeProduct? = null,
    animalVaccinationId: Long? = null,
    animalCountId: Long? = null,
    animalId: Long? = null,
    isArchive: Boolean,
    onClick: () -> Unit = {},
    onEditClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
    isCardField: Boolean = true
) {
    val monthText = stringResource(id = monthToResString(month))
    val date = dateBuilder(day, monthText, year)

    val onDeleteProductClick =
        if (animalVaccinationId != null || animalCountId != null || animalId != null) null else onDeleteClick

    val cardField: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    title?.let {
                        Text(
                            text = it,
                            style = textBold_16,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    CountColorCard(count, suffix, suffix.toColorList())
                    price?.let {
                        CountColorCard(it, priceSuffix, price_green)
                    }
                }
                if (!isArchive)
                    DropdownMenuEdit(
                        onEditClick = onEditClick,
                        onDeleteClick = onDeleteProductClick
                    )
            }
            recyclingSource?.invoke()
            purchaseFeedLabel?.let {
                IconAndTextNew(iconRes = R.drawable.feed_bowl, valueString = it, iconColor = fermaColors.accent)
            }
            if (recyclingTitle != null)
                IconAndTextNew(
                    iconRes = R.drawable.baseline_autorenew_24,
                    valueString = if (recyclingContent != null) stringResource(R.string.write_off_type_recycling)
                    else stringResource(R.string.recycling_label, recyclingTitle),
                    iconColor = fermaColors.accent,
                )
            else if (isFeedWriteOff)
                IconAndTextNew(
                    iconRes = R.drawable.feed_bowl,
                    valueString = stringResource(R.string.write_off_type_feed),
                    iconColor = fermaColors.accent,
                )
            else statusWriteOff?.let { status ->
                val (iconRes, valueString) = if (status)
                    R.drawable.baseline_cottage_24 to R.string.ration_button_own_needs
                else
                    DesingR.drawable.baseline_delete_24 to R.string.ration_button_disposal
                IconAndTextNew(
                    iconRes = iconRes,
                    valueString = stringResource(valueString),
                    iconColor = if (status) fermaColors.purple else fermaColors.error,
                )
            }
            productOrigin?.let {
                IconAndTextNew(
                    iconRes = it.toCardDrawRes(),
                    valueString = stringResource(it.toCardResId()),
                    iconColor = color
                )
            }
            category?.takeUnless { isFeedWriteOff }?.let {
                IconAndTextNew(
                    iconRes = R.drawable.baseline_format_list_bulleted_24,
                    valueString = it,
                    iconColor = color
                )
            }
            buyer?.let {
                IconAndTextNew(
                    iconRes = R.drawable.baseline_person_24,
                    valueString = it,
                    iconColor = color
                )
            }
            IconAndTextNew(
                iconRes = DesingR.drawable.baseline_calendar_month_24,
                valueString = date,
                iconColor = color
            )
            recyclingContent?.invoke()
            if (animal != null)
                IconAndTextNew(
                    iconRes = R.drawable.baseline_pets_24,
                    valueString = animal,
                    iconColor = color
                )
            food?.let { food ->
                SliderFood(
                    feedFood = food.feedFood,
                    feedFoodSuffix = food.feedFoodSuffix,
                    daysEnd = food.daysEnd,
                    weightAll = food.weightAll,
                    weightSuffix = food.weightSuffix,
                    percentFloat = food.percentFloat,
                    animalList = food.animalList
                )
            }
            if (note != "") NoteColorCard(note, color)
        }
    }

    if (isCardField)
        CardFieldNew(
            modifier = modifier,
            colors = typeProduct?.toColorList(),
            onClick = onClick
        ) { cardField() }
    else BorderCard { cardField() }
}

@Composable
private fun SliderFood(
    feedFood: Double,
    feedFoodSuffix: Suffix,
    daysEnd: Int,
    weightAll: Double,
    weightSuffix: Suffix,
    percentFloat: Float,
    animalList: List<AnimalExpensesDomain>
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            animalList.forEach {
                AnimalFoodClips(it.name)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconAndTextNew(
                iconRes = R.drawable.weight_24dp_000000_fill0_wght400_grad0_opsz24,
                valueString = "${weightAll.formatNumber()} ${stringResource(weightSuffix.toResId())}",
                iconColor = fermaColors.foreground(blue_1),
                iconSize = 14.dp,
                textColor = fermaColors.text,
                textStyle = text_12
            )
            IconAndTextNew(
                iconRes = R.drawable.outline_restaurant_24,
                valueString = "${feedFood.formatNumber()} ${stringResource(feedFoodSuffix.toResId())}",
                iconColor = fermaColors.accent,
                iconSize = 14.dp,
                textColor = fermaColors.text,
                textStyle = text_12
            )
            IconAndTextNew(
                iconRes = R.drawable.baseline_access_time_24,
                valueString = "${daysEnd.formatNumber()} ${stringResource(R.string.expenses_screen_days)}",
                iconColor = fermaColors.purple,
                iconSize = 14.dp,
                textColor = fermaColors.text,
                textStyle = text_12
            )
        }
        BaseSlider(
            modifier = Modifier,
            percentFloat = percentFloat,
            color = fermaColors.foreground(black_3),
        )
    }
}

@Composable
fun BrieflyCountCardNew(
    modifier: Modifier = Modifier,
    title: String,
    price: Pair<Double, Suffix>?,
    weight: ValueItem?,
    linear: ValueItem?,
    volume: ValueItem?,
    pieces: ValueItem?,
    rowCount: Int,
    color: Color,
    colorSecondary: Color,
    @DrawableRes icon: Int,
    onClick: () -> Unit
) {
    CardFieldNew(
        modifier = modifier,
        onClick = onClick,
        contentColumn = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = colorSecondary
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            painterResource(icon),
                            contentDescription = null,
                            tint = color,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        TextLine(
                            valueString = title,
                            textStyle = textBold_20
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOfNotNull(weight, volume, linear, pieces).forEach {
                                CountColorCard(
                                    it.value.first,
                                    it.value.second,
                                    it.value.second.toColorList()
                                )
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        price?.let {
                            CountColorCard(it.first, it.second, price_green)
                        }
                        Text(
                            text = "${rowCount.formatNumber()} ${stringResource(R.string.briefly_card_row)}",
                            style = text_12,
                            color = fermaColors.secondaryText
                        )
                    }
                    Icon(
                        painterResource(R.drawable.outline_keyboard_arrow_right_24),
                        contentDescription = null,
                        tint = fermaColors.inactive
                    )
                }
            }
        }
    )
}

@Composable
fun AnimalFoodClips(
    nameAnimal: String
) {
    BorderCard(
        borderColor = green_3,
        containerColor = fermaColors.container(green_g_1),
        shape = RoundedCornerShape(99.dp),
        padding = PaddingValues(vertical = 4.dp, horizontal = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.baseline_pets_24),
                contentDescription = null,
                tint = fermaColors.accent,
                modifier = Modifier.size(12.dp)
            )
            Text(nameAnimal, style = text_12, color = fermaColors.foreground(green_2))
        }
    }
}

@Composable
fun CountColorCard(
    count: Double,
    suffix: Suffix,
    colorCard: Color
) {
    val countString = count.formatNumber()
    val suffixString = stringResource(suffix.toResId())
    Card(
        colors = CardDefaults.cardColors(
            containerColor = colorCard
        ),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = "$countString $suffixString",
            style = text_12,
            modifier = Modifier.padding(vertical = 2.dp, horizontal = 8.dp),
            color = white
        )
    }
}

@Composable
fun CountColorGradientCard(
    modifier: Modifier = Modifier,
    sex: Boolean
) {
    val (colorGradient, icon) = if (sex)
        listOf(Color(0xFF2B7FFF), Color(0xFF615FFF)) to R.drawable.baseline_male_24
    else listOf(Color(0xFFF6339A), Color(0xFFFF2056)) to R.drawable.baseline_female_24

    val gradient = Brush.linearGradient(
        colors = colorGradient,
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, 0f)
    )
    Box(
        modifier = modifier
            .background(brush = gradient, shape = RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(icon),
            contentDescription = "Пол",
            tint = Color.White,
            modifier = Modifier
                .size(12.dp),
            /*.padding(8.dp)*/
        )
    }
}

@Composable
fun NoteColorCard(
    note: String,
    color: Color
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = fermaColors.pick(ghostly_white, fermaColors.control)
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        IconAndTextNew(
            iconRes = R.drawable.baseline_sticky_note_2_24,
            valueString = note,
            modifier = Modifier.padding(12.dp),
            iconColor = color
        )
    }
}

@Composable
fun WarehouseCountCard(
    title: String,
    warehouseList: List<DomainCountSuffix>
) {
    if (title.isNotBlank() && warehouseList.isNotEmpty())
        BorderCard {
            Text(
                text = stringResource(R.string.support_text_count_warehouse_s)
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                warehouseList.forEachIndexed { index, item ->
                    CountColorCard(item.count, item.suffix, item.suffix.toColorList())
                }
            }
        }
}

@Composable
fun CardIndicationChange(
    value: String,
    suffix: Suffix,
) {
    CardClips(
        colorBackground = fermaColors.container(green_g_2),
        colorBorder = fermaColors.container(green_1),
        colorText = fermaColors.foreground(green_2),
        value = "$value ${stringResource(suffix.toResId())}",
    )
}

@Composable
fun DateFactoryCardNew(
    isDateFactory: Boolean,
    @StringRes intTitle: Int,
    @StringRes intTooltip: Int,
    @StringRes intRes: Int,
    @StringRes intResSup: Int,
    dateBoring: String,
    dateFactory: String,
    dateFactoryClicked: (Boolean) -> Unit,
    dateFactoryChanged: (String) -> Unit
) {
    BorderCard {
        Column {
            CheckboxTextIcon(
                checked = isDateFactory,
                onCheckedChange = {
                    dateFactoryClicked(it)
                },
                intTitle = intTitle,
                isTooltipShow = true,
                intTooltip = intTooltip
            )
            AnimatedVisibility(
                modifier = Modifier.fillMaxWidth(),
                visible = !isDateFactory,
            ) {
                Column {
                    Spacer(Modifier.padding(vertical = 4.dp))
                    OutlinedTextDateNew(
                        value = dateFactory,
                        intRes = intRes,
                        intResSup = intResSup,
                        drawableRes = R.drawable.baseline_event_24,
                        onValueChange = { dateFactoryChanged(it) },
                        isBorderCard = false,
                        minDate = dateBoring
                    )
                }
            }
        }
    }
}

@Composable
fun ProductKillInfoCard(
    number: Int,
    name: String,
    value: String,
    suffix: Suffix
) {
    BorderCard(
        padding = PaddingValues(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconText(
                    number = number.toString(),
                    colorBackground = fermaColors.container(green_4),
                    colorText = fermaColors.foreground(green_2)
                )
                Text(name, style = text_14, color = fermaColors.foreground(black_1))
            }

            CountColorCard(
                count = value.toDouble(),
                suffix = suffix,
                colorCard = suffix.toColorList()
            )
        }
    }
}

@Composable
fun ProductKillInfoCard(
    number: Int,
    name: String,
    weight: ValueItem?,
    linear: ValueItem?,
    volume: ValueItem?,
    pieces: ValueItem?,
) {
    BorderCard(
        padding = PaddingValues(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconText(
                    number = number.toString(),
                    colorBackground = fermaColors.container(green_4),
                    colorText = fermaColors.foreground(green_2)
                )
                Text(name, style = text_14, color = fermaColors.foreground(black_1))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOfNotNull(weight, volume, linear, pieces).forEach {
                    CountColorCard(
                        it.value.first,
                        it.value.second,
                        it.value.second.toColorList()
                    )
                }

            }
        }
    }
}

@Composable
fun SecondAnimalCard(
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int,
    @StringRes intRes: Int,
    content: @Composable ColumnScope.() -> Unit
) {
    CardFieldNew {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            HeadingAnimalCard(icon, intRes)
            content()
        }
    }
}

@Composable
fun WhiteTenCard(
    modifier: Modifier,
    @StringRes titleRes: Int,
    value: Double,
    suffix: Suffix
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = Color(0x10FFFFFF)
        ),
        shape = RoundedCornerShape(10.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(stringResource(titleRes), style = text_12, color = white)
            Text(
                "${value.formatNumber()} ${stringResource(suffix.toResId())}",
                style = text_20,
                color = white
            )
        }
    }
}

@Composable
fun AdsCard(
    maxHeight: Dp = 100.dp
) {
    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp.dp
    val horizontalPadding = dimensionResource(id = DesingR.dimen.padding_medium)
    val availableWidth = screenWidthDp - (horizontalPadding * 2 + 20.dp)
    val adUnitId = stringResource(R.string.yandex_banner_ads)
    // Счетчик попыток перезагрузки
    val coroutineScope = rememberCoroutineScope()
    var retryCount by rememberSaveable { mutableIntStateOf(0) }
    val maxRetries = 3

    val bannerState = rememberBannerAdState(
        adSize = BannerSize.Inline(width = availableWidth, maxHeight = maxHeight),
        events = BannerEvents(
            onAdLoaded = { retryCount = 0 },
            onAdFailedToLoad = { error ->
                if (retryCount < maxRetries) {
                    retryCount++
                    coroutineScope.launch {
                        delay(3000L)
                    }
                }
            },
            onAdClicked = { },
            onImpression = { },
        )
    )
    LaunchedEffect(Unit) {
        bannerState.loadAd(AdRequest.Builder(adUnitId).build())
    }

    Log.i("yandex_ads", "AdsCard: $retryCount")
    if (!BuildConfig.BUILD_TYPE.contentEquals("debug") && retryCount == 0)
        Banner(
            state = bannerState,
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 5.dp,
                    shape = RoundedCornerShape(14.dp),
                    clip = false
                )
                .background(
                    color = fermaColors.card,
                    shape = RoundedCornerShape(14.dp)
                )
//            .padding(vertical = 15.dp, horizontal = 20.dp) // внешний отступ карточки
        )
}
