package com.zaroslikov.desing.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaCardDefaults
import com.zaroslikov.desing.components.feature.FermaCardSurface
import com.zaroslikov.desing.theme.black
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.green_1
import com.zaroslikov.desing.theme.green_g_2
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.white

@Deprecated(
    message = "Используй CardFieldNew()",
    replaceWith = ReplaceWith("CardFieldNew()"),
    level = DeprecationLevel.WARNING
)
@Composable
fun CardField(
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    isNecessarily: Boolean = false,
    padding: PaddingValues = FermaCardDefaults.padding,
    elevation: Dp = FermaCardDefaults.elevation,
    shape: Shape = FermaCardDefaults.shape,
    contentColumn: @Composable ColumnScope.() -> Unit
) {
    val border = when {
        isError -> BorderStroke(2.dp, MaterialTheme.colorScheme.error)
        isNecessarily -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        else -> FermaCardDefaults.border
    }
    FermaCard(
        modifier = modifier.padding(vertical = 6.dp),
        shape = shape,
        elevation = elevation,
        padding = padding,
        border = border,
        verticalArrangement = Arrangement.Top,
        content = contentColumn
    )
}

/** Цветная полоса обозначает тип записи и не зависит от возможности нажатия. */
@Composable
fun CardFieldNew(
    modifier: Modifier = Modifier,
    containerColor: Color = fermaColors.card,
    colors: List<Color>? = null,
    padding: PaddingValues = FermaCardDefaults.padding,
    elevation: Dp = FermaCardDefaults.elevation,
    shape: Shape = FermaCardDefaults.shape,
    onClick: (() -> Unit)? = null,
    contentColumn: @Composable ColumnScope.() -> Unit
) {
    FermaCardSurface(
        modifier = modifier,
        containerColor = containerColor,
        border = if (containerColor == fermaColors.card) FermaCardDefaults.border else null,
        shape = shape,
        elevation = elevation,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .then(if (colors.isNullOrEmpty()) Modifier else Modifier.recordStripe(colors))
                .padding(padding),
            content = contentColumn
        )
    }
}

private fun Modifier.recordStripe(colors: List<Color>): Modifier {
    val stripe = 6.dp
    return drawWithCache {
        val width = stripe.toPx()
        val left = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
        val brush = Brush.verticalGradient(if (colors.size == 1) colors + colors else colors)
        onDrawBehind {
            drawRect(brush, topLeft = Offset(left, 0f), size = Size(width, size.height))
        }
    }.padding(start = stripe)
}

@Composable
fun CardOutlined(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    BorderCard(
        modifier = modifier.padding(vertical = 6.dp),
        padding = PaddingValues(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content()
        }
    }
}

@Composable
fun BorderCard(
    modifier: Modifier = Modifier,
    containerColor: Color = fermaColors.card,
    padding: PaddingValues = FermaCardDefaults.padding,
    shape: Shape = FermaCardDefaults.shape,
    elevation: Dp = if (shape == FermaCardDefaults.shape && containerColor == fermaColors.card)
        FermaCardDefaults.elevation else 0.dp,
    borderWidth: Dp = FermaCardDefaults.border.width,
    borderColor: Color = if (containerColor == fermaColors.card && shape == FermaCardDefaults.shape)
        FermaCardDefaults.borderColor else fermaColors.border,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    FermaCardSurface(
        modifier = modifier,
        containerColor = containerColor,
        shape = shape,
        elevation = elevation,
        border = BorderStroke(borderWidth, borderColor),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(padding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
fun ColorCard(
    modifier: Modifier = Modifier,
    containerColor: Color = fermaColors.card,
    padding: PaddingValues = PaddingValues(20.dp),
    shape: Shape = RoundedCornerShape(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = containerColor
        )
    ) {
        Column(
            Modifier
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            content()
        }
    }
}

@Composable
fun CategoryBorderCard(
    text: String
) {
    BorderCard(
        modifier = Modifier,
        padding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(text, style = text_12, color = fermaColors.foreground(black))
    }
}

@Composable
fun CardClips(
    modifier: Modifier = Modifier,
    colorBackground: Color,
    colorBorder: Color,
    colorText: Color,
    colorIcon: Color? = null,
    @DrawableRes icon: Int? = null,
    value: String
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = colorBackground
        ),
        border = BorderStroke(
            width = 1.dp,
            color = colorBorder
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            icon?.let {
                colorIcon?.let { contentDescription ->
                    Icon(
                        painterResource(it),
                        modifier = Modifier.size(12.dp),
                        tint = contentDescription,
                        contentDescription = null
                    )
                }
            }
            Text(
                text = value,
                color = colorText,
                style = text_12
            )
        }
    }
}

@Composable
fun GreenCard(
    padding: PaddingValues = PaddingValues(),
    onClick: () -> Unit = {},
    containerColor: Color = fermaColors.container(green_g_2),
    borderColor: Color = fermaColors.container(green_1),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(padding),
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor
        ),
        border = BorderStroke(
            width = 1.dp,
            color = borderColor
        )
    ) {
        content()
    }
}

@Composable
fun BigColorCard(
    modifier: Modifier = Modifier,
    colors: List<Color>,
    padding: PaddingValues = FermaCardDefaults.padding,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(16.dp),
    borderStroke: BorderStroke? = null,
    onDetailClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    FermaCardSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = colors.first(),
        contentColor = white,
        border = borderStroke,
        onClick = onDetailClick
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().background(Brush.linearGradient(colors)).padding(padding),
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}

@Composable
fun CardNewWithTitle(
    @DrawableRes iconRes: Int? = null,
    @StringRes titleRes: Int,
    textColor: Color = FermaCardDefaults.titleColor,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    CardFieldNew {
        Column(
            verticalArrangement = verticalArrangement
        ) {
            Row(
                modifier = Modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                iconRes?.let {
                    Icon(
                        painter = painterResource(it),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = fermaColors.secondaryText
                    )
                }
                Text(
                    stringResource(titleRes),
                    style = FermaCardDefaults.titleStyle,
                    color = textColor
                )
            }
            content()
        }
    }
}


@Composable
fun TextMiniCard(
    value: String,
    textColor: Color,
    backgroundColor: Color
) {
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = backgroundColor,
        ),
    ) {
        Text(
            value,
            style = text_12,
            color = textColor,
            modifier = Modifier.padding(vertical = 2.dp, horizontal = 8.dp)
        )
    }
}

@Composable
fun InfoCard(
    colorBackground: Color,
    colorBorder: Color,
    colorIcon: Color,
    colorIconBackground: Color,
    colorTitle: Color,
    @DrawableRes icon: Int,
    @StringRes title: Int,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = colorBackground
        ),
        border = BorderStroke(
            width = 1.dp,
            color = colorBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTransaction2(
                    icon = icon,
                    boxColor = colorIconBackground,
                    iconColor = colorIcon,
                    sizeCard = 32.dp
                )
                Text(stringResource(title), style = text_14, color = colorTitle)
            }
            Column {
                content()
            }
        }
    }
}
