package com.zaroslikov.desing.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.theme.black
import com.zaroslikov.desing.theme.black_2
import com.zaroslikov.desing.theme.gray_7
import com.zaroslikov.desing.theme.green_1
import com.zaroslikov.desing.theme.green_g_2
import com.zaroslikov.desing.theme.grey_2
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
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
    padding: PaddingValues = PaddingValues(20.dp),
    elevation: Dp = 2.dp,
    shape: Shape = RoundedCornerShape(14.dp),
    contentColumn: @Composable (ColumnScope.() -> Unit)
) {
    val border = when {
        isError -> BorderStroke(width = 2.dp, color = MaterialTheme.colorScheme.error)
        isNecessarily -> BorderStroke(width = 1.dp, color = MaterialTheme.colorScheme.primary)
        else -> null
    }
    Card(
        modifier = modifier.padding(vertical = 6.dp),
        shape = shape,
        elevation = CardDefaults.cardElevation(elevation),
        colors = CardDefaults.cardColors(),
        border = border
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(paddingValues = padding),
        ) {
            contentColumn()
        }
    }
}


@Composable
fun CardFieldNew(
    modifier: Modifier = Modifier,
    containerColor: Color = white,
    colors: List<Color>? = null,
    padding: PaddingValues = PaddingValues(20.dp),
    elevation: Dp = 5.dp,
    shape: Shape = RoundedCornerShape(14.dp),
    onClick: (() -> Unit)? = null,
    contentColumn: @Composable ColumnScope.() -> Unit
) {
    if (onClick != null)
        Card(
            onClick = { onClick() },
            colors = CardDefaults.cardColors(
                containerColor = containerColor
            ),
            shape = shape,
            modifier = modifier,
            elevation = CardDefaults.cardElevation(
                defaultElevation = elevation
            )
        ) {
            if (colors != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                ) {
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .fillMaxHeight()
                            .background(
                                brush = Brush.verticalGradient(colors),
                                shape = RoundedCornerShape(
                                    topStart = 14.dp,
                                    bottomStart = 14.dp
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(padding)
                    ) {
                        contentColumn()
                    }
                }
            } else
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(padding)
                ) {
                    contentColumn()
                }
        }
    else
        Card(
            colors = CardDefaults.cardColors(
                containerColor = containerColor
            ),
            shape = shape,
            modifier = modifier,
            elevation = CardDefaults.cardElevation( // Добавляем тень
                defaultElevation = elevation
            )
        ) {
            Box(
                Modifier.then(
                    colors?.let { colors ->
                        val gradient = Brush.linearGradient(
                            colorStops = arrayOf(
                                0.0f to colors[0],
                                0.7f to colors[0],
                                1.0f to colors[1]
                            )
                        )
                        Modifier.background(gradient, shape = shape)
                    } ?: Modifier
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(padding)
                ) {
                    contentColumn()
                }
            }
        }

}

@Composable
fun CardOutlined(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    OutlinedCard(
        modifier = modifier.padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(3.dp, CardDefaults.cardColors().containerColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content()
        }
    }
}

@Composable
fun BorderCard(
    modifier: Modifier = Modifier,
    containerColor: Color = white,
    padding: PaddingValues = PaddingValues(20.dp),
    shape: Shape = RoundedCornerShape(14.dp),
    elevation: Dp = 0.dp,
    borderWidth: Dp = 1.dp,
    borderColor: Color = grey_2,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (onClick != null)
        Card(
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(
                containerColor = containerColor
            ),
            elevation = CardDefaults.cardElevation(
                defaultElevation = elevation
            ),
            border = BorderStroke(
                width = borderWidth,
                color = borderColor
            ), onClick = onClick
        ) {
            Column(
                Modifier
                    .padding(padding),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                content()
            }
        }
    else
        Card(
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(
                containerColor = containerColor
            ),
            elevation = CardDefaults.cardElevation(
                defaultElevation = elevation
            ),
            border = BorderStroke(
                width = borderWidth,
                color = borderColor
            ),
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
fun ColorCard(
    modifier: Modifier = Modifier,
    containerColor: Color = white,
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
        Text(text, style = text_12, color = black)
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
    containerColor: Color = green_g_2,
    borderColor: Color = green_1,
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
    glowColor: Color,
    colors: List<Color>,
    padding: PaddingValues = PaddingValues(24.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(16.dp),
    borderStroke: BorderStroke? = null,
    onDetailClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape2 = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                shadowElevation = 20f
                shape = shape2
                clip = false
                ambientShadowColor = glowColor.copy(alpha = 0.8f)
                spotShadowColor = glowColor.copy(alpha = 0.8f)
            }
            .then(
                if (borderStroke != null) Modifier.border(borderStroke, shape2) else Modifier
            )
            .drawBehind {
                val gradient = Brush.linearGradient(
                    colors = colors,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
                drawRoundRect(
                    brush = gradient,
                    cornerRadius = CornerRadius(14.dp.toPx())
                )
            }
            .then(
                if (onDetailClick != null)
                    Modifier
                        .clip(shape2)
                        .clickable { onDetailClick() }
                else Modifier
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = verticalArrangement,
            modifier = Modifier.padding(padding)
        ) {
            content()
        }
    }
}

@Composable
fun CardNewWithTitle(
    @DrawableRes iconRes: Int? = null,
    @StringRes titleRes: Int,
    textColor: Color = black_2,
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
                        tint = gray_7
                    )
                }
                Text(
                    stringResource(titleRes),
                    style = text_16,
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
