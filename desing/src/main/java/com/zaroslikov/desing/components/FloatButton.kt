@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.zaroslikov.desing.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.white

@Composable
fun FloatButton(
    onClick: () -> Unit
) {

    FloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = Color.Transparent,
        modifier = Modifier
            .padding(
                end = WindowInsets.safeDrawing.asPaddingValues()
                    .calculateEndPadding(LocalLayoutDirection.current)
            )
            .drawBehind {
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF009966), Color(0xFF00A63E)),
                        start = Offset.Zero,
                        end = Offset(size.width, 0f)
                    ),
                    radius = size.minDimension / 2
                )
            }
    ) {
        Icon(
            imageVector = Icons.Default.Add,
            contentDescription = stringResource(R.string.item_entry_title),
            tint = white
        )
    }
}

@Composable
fun NeonGlowFab(
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int = R.drawable.icon_add,
    onLongClick: (() -> Unit)? = null,
    colors: List<Color>,
    onClick: () -> Unit,
) {
    val glowColor = colors.first()
    Box(
        modifier = modifier
            .size(64.dp)

            .graphicsLayer {
                // имитация неонового свечения
                shadowElevation = 20f
                shape = CircleShape
                clip = false
                ambientShadowColor = glowColor.copy(alpha = 0.8f)
                spotShadowColor = glowColor.copy(alpha = 0.8f)
            }
            .drawBehind {
                val gradient = Brush.linearGradient(
                    colors = colors,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
                drawRoundRect(
                    brush = gradient,
                    cornerRadius = CornerRadius(99.dp.toPx())
                )
            }
            .clip(CircleShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = "Добавить",
            tint = Color.White,
            modifier = Modifier.size(32.dp)
        )
    }
}

@Composable
fun TemplateFab(
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int = R.drawable.outline_description_24,
    color: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .graphicsLayer {
                // имитация неонового свечения
                shadowElevation = 20f
                shape = CircleShape
                clip = false
            }
            .clip(CircleShape)
            .background(fermaColors.pick(Color.White, fermaColors.control))
            .clickable(
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = "Добавить",
            tint = color,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Пункт меню FAB: название, иконка, градиент и действие. */
data class FabMenuEntry(
    val title: String,
    @DrawableRes val iconRes: Int,
    val colors: List<Color>,
    val onClick: () -> Unit
)

/** Меню FAB с произвольными пунктами. */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun FabMenuEntries(items: List<FabMenuEntry>) {
    var fabMenuExpanded by rememberSaveable { mutableStateOf(false) }

    FloatingActionButtonMenu(
        expanded = fabMenuExpanded,
        button = {
            NeonToggleFloatingActionButton(
                checked = fabMenuExpanded,
                onCheckedChange = { fabMenuExpanded = !fabMenuExpanded }
            )
        },
        content = {
            items.forEachIndexed { i, item ->
                AnimatedVisibility(
                    visible = fabMenuExpanded,
                    enter = fadeIn(animationSpec = tween(200, delayMillis = i * 50)) +
                            slideInVertically(
                                animationSpec = tween(300, delayMillis = i * 50),
                                initialOffsetY = { full -> full / 2 }
                            ),
                    exit = fadeOut(animationSpec = tween(150, delayMillis = 20)) +
                            slideOutVertically(
                                animationSpec = tween(200),
                                targetOffsetY = { full -> full / 2 }
                            )
                ) {
                    NeonMenuItem(
                        modifier = Modifier,
                        title = item.title,
                        icon = painterResource(item.iconRes),
                        colors = item.colors,
                        onClick = {
                            item.onClick()
                            fabMenuExpanded = false
                        }
                    )
                }

                // Отступ тоже анимируем (исчезает вместе с элементом)
                AnimatedVisibility(
                    visible = fabMenuExpanded,
                    enter = expandVertically(expandFrom = Alignment.Top) +
                            fadeIn(tween(200)),
                    exit = shrinkVertically() + fadeOut(tween(150))
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }
    )
}

@Composable
fun NeonToggleFloatingActionButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    iconAdd: ImageVector = Icons.Default.Add,
    iconClose: ImageVector = Icons.Default.Close,
    colorsCollapsed: List<Color> = listOf(Color(0xFF00E280), price_green),
    colorsExpanded: List<Color> = listOf(Color(0xFF4A5565), Color(0xFF314158))
) {
    // анимированный прогресс (0..1)
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 350, easing = LinearOutSlowInEasing)
    )

    // анимируем размер (явно через lerp Dp)
    val sizeCollapsed: Dp = 64.dp
    val sizeExpanded: Dp = 64.dp
    // lerp для Dp: используем стандартную функцию lerp из Dp (явно с типом)
    val size: Dp = lerp(sizeCollapsed, sizeExpanded, progress)

    // аккуратно формируем анимированные цвета: zip двух списков и для каждой пары делаем lerp(color)
    // явные типы в лямбде убирают проблемы вывода типа
    val animatedColors: List<Color> = colorsCollapsed
        .zip(colorsExpanded) { a: Color, b: Color ->
            androidx.compose.ui.graphics.lerp(a, b, progress)
        }

    val glowColor: Color = animatedColors.firstOrNull() ?: colorsCollapsed.first()

    val gradient = Brush.linearGradient(
        colors = animatedColors,
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
    )

    val icon = if (progress > 0.5f) iconClose else iconAdd

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                shadowElevation = 30f
                shape = CircleShape
                clip = false // тень должна выйти за границы
                ambientShadowColor = glowColor.copy(alpha = 0.9f)
                spotShadowColor = glowColor.copy(alpha = 0.9f)
            }
            .clip(CircleShape)
            .background(brush = gradient, shape = CircleShape)
            .clickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(lerp(32.dp, 32.dp, progress))
                .graphicsLayer { rotationZ = progress * 180f }
        )
    }
}

@Composable
fun NeonMenuItem(
    modifier: Modifier = Modifier,
    title: String,
    icon: Painter,
    colors: List<Color>,
    onClick: () -> Unit
) {
    val gradient = Brush.linearGradient(colors)

    Box(
        modifier = modifier
            .size(width = 180.dp, height = 48.dp)   // единый размер
            .clip(RoundedCornerShape(16.dp))
            .background(gradient)
            .clickable(onClick = onClick)
            .graphicsLayer {
                shadowElevation = 20f
                shape = RoundedCornerShape(16.dp)
                clip = false
                ambientShadowColor = colors.first().copy(alpha = 0.8f)
                spotShadowColor = colors.last().copy(alpha = 0.8f)
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = title,
                color = Color.White,
                style = text_16
            )
        }
    }
}
