package com.zaroslikov.desing.components.feature

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.nunitoSemiBold
import com.zaroslikov.desing.theme.nunitoWithWeights
import com.zaroslikov.desing.theme.orang_3
import com.zaroslikov.desing.theme.textBold_16
import com.zaroslikov.desing.theme.textBold_18
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.white

enum class FermaCardVariant { Base, Gradient, Warning }

object FermaCardDefaults {
    val shape = RoundedCornerShape(20.dp)
    val padding = PaddingValues(20.dp)
    val elevation = 1.dp
    internal val shadow = Shadow(
        radius = 3.dp, color = Color(0x10000000), offset = DpOffset(0.dp, elevation)
    )
    val borderColor: Color
        @Composable get() = fermaColors.pick(Color(0xFFEEF1F2), fermaColors.border)
    val border: BorderStroke
        @Composable get() = BorderStroke(1.dp, borderColor)
    val titleColor: Color
        @Composable get() = fermaColors.pick(Color(0xFF19262A), fermaColors.text)
    val descriptionColor: Color
        @Composable get() = fermaColors.pick(Color(0xFF5D696E), fermaColors.secondaryText)
    val warningBackground: Color
        @Composable get() = fermaColors.pick(Color(0xFFFFF2DF), fermaColors.container(orang_3))
    val warningContent: Color
        @Composable get() = fermaColors.pick(Color(0xFFA5530B), fermaColors.warning)
    internal val gradientColors = listOf(Color(0xFF008565), Color(0xFF006050))

    val titleStyle: TextStyle
        @Composable get() = textBold_16.copy(
            fontFamily = nunitoWithWeights, fontWeight = FontWeight.ExtraBold,
            lineHeight = 22.sp, letterSpacing = 0.sp
        )

    val descriptionStyle: TextStyle
        @Composable get() = text_14.copy(
            fontFamily = nunitoSemiBold, fontWeight = FontWeight.SemiBold,
            lineHeight = 20.sp, letterSpacing = 0.sp
        )
}

/** Короткая карточка с переносом строк. Высоту определяет содержимое. */
@Composable
fun FermaCard(
    title: String?,
    description: String,
    modifier: Modifier = Modifier,
    variant: FermaCardVariant = FermaCardVariant.Base,
    onClick: (() -> Unit)? = null
) {
    FermaCard(
        modifier = modifier,
        variant = variant,
        onClick = onClick,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (!title.isNullOrBlank()) Text(title, style = FermaCardDefaults.titleStyle)
        Text(
            text = description,
            style = FermaCardDefaults.descriptionStyle,
            color = if (variant == FermaCardVariant.Base) FermaCardDefaults.descriptionColor else LocalContentColor.current
        )
    }
}

/** Карточка со свободным содержимым для сводок, списков и форм. */
@Composable
fun FermaCard(
    modifier: Modifier = Modifier,
    variant: FermaCardVariant = FermaCardVariant.Base,
    containerColor: Color = when (variant) {
        FermaCardVariant.Base -> fermaColors.card
        FermaCardVariant.Gradient -> FermaCardDefaults.gradientColors.first()
        FermaCardVariant.Warning -> FermaCardDefaults.warningBackground
    },
    padding: PaddingValues = FermaCardDefaults.padding,
    elevation: Dp = if (variant == FermaCardVariant.Warning) 0.dp else FermaCardDefaults.elevation,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    onClick: (() -> Unit)? = null,
    shape: Shape = FermaCardDefaults.shape,
    border: BorderStroke? = if (variant == FermaCardVariant.Base && containerColor == fermaColors.card)
        FermaCardDefaults.border else null,
    content: @Composable ColumnScope.() -> Unit
) {
    val contentColor = when (variant) {
        FermaCardVariant.Base -> FermaCardDefaults.titleColor
        FermaCardVariant.Gradient -> white
        FermaCardVariant.Warning -> FermaCardDefaults.warningContent
    }
    FermaCardSurface(
        modifier = modifier, containerColor = containerColor, contentColor = contentColor,
        shape = shape, elevation = elevation, border = border, onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .then(if (variant == FermaCardVariant.Gradient) Modifier.cardGradient() else Modifier)
                .padding(padding),
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}

// В макете половина перехода приходится на ширину и половина на высоту карточки.
private fun Modifier.cardGradient() = drawWithCache {
    val (width, height) = size
    val scale = 2f * width * height / (width * width + height * height).coerceAtLeast(1f)
    val brush = Brush.linearGradient(
        colors = FermaCardDefaults.gradientColors,
        end = Offset(height * scale, width * scale)
    )
    onDrawBehind { drawRect(brush) }
}

/** Общая поверхность. Ширину и размещение содержимого задаёт конкретный компонент. */
@Composable
internal fun FermaCardSurface(
    modifier: Modifier = Modifier,
    containerColor: Color = fermaColors.card,
    contentColor: Color = FermaCardDefaults.titleColor,
    shape: Shape = FermaCardDefaults.shape,
    elevation: Dp = FermaCardDefaults.elevation,
    border: BorderStroke? = FermaCardDefaults.border,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val useCardShadow = elevation == FermaCardDefaults.elevation && shape == FermaCardDefaults.shape
    val surface = if (useCardShadow) modifier.dropShadow(shape, FermaCardDefaults.shadow) else modifier
    val materialElevation = if (useCardShadow) 0.dp else elevation
    if (onClick == null) {
        Surface(
            modifier = surface, shape = shape, color = containerColor, contentColor = contentColor,
            shadowElevation = materialElevation, border = border, content = content
        )
    } else {
        Surface(
            onClick = onClick, modifier = surface, shape = shape, color = containerColor,
            contentColor = contentColor, shadowElevation = materialElevation, border = border, content = content
        )
    }
}

/** Иконка в тонированном круге. */
@Composable
fun FermaIconCircle(
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    contentDescription: String? = null
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = color,
            modifier = Modifier.size(size * 0.55f)
        )
    }
}

/** Заголовок секции с необязательным действием справа (по умолчанию «Все»). */
@Composable
fun FermaSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = textBold_18,
            color = fermaColors.text,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (onAction != null)
            TextButton(onClick = onAction) {
                Text(
                    text = actionText ?: stringResource(R.string.desing_all),
                    style = text_14,
                    color = fermaColors.accent
                )
            }
    }
}

/** Пустое состояние: иконка, заголовок, текст и необязательная кнопка. */
@Composable
fun FermaEmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    buttonText: String? = null,
    onButtonClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(fermaColors.control),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fermaColors.secondaryText,
                modifier = Modifier.size(36.dp)
            )
        }
        Text(text = title, style = textBold_16, color = fermaColors.text, textAlign = TextAlign.Center)
        Text(text = text, style = text_14, color = fermaColors.secondaryText, textAlign = TextAlign.Center)
        if (buttonText != null && onButtonClick != null)
            Button(
                onClick = onButtonClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = fermaColors.pick(green_6, fermaColors.accent),
                    contentColor = fermaColors.onAccent
                )
            ) {
                Text(text = buttonText, style = textBold_16)
            }
    }
}
