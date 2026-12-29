package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.desing.theme.black_2
import com.zaroslikov.desing.theme.blue_16
import com.zaroslikov.desing.theme.blue_3
import com.zaroslikov.desing.theme.gray_7
import com.zaroslikov.desing.theme.gray_8
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.grey_2
import com.zaroslikov.desing.theme.red_1
import com.zaroslikov.desing.theme.red_3
import com.zaroslikov.desing.theme.white
import com.zaroslikov.fermacompose2.R

internal val ProcessingGreen = Color(0xFF00755F)
internal val ProcessingPurple = Color(0xFF6936C1)
internal val ProcessingMint = Color(0xFFE2F6EE)
internal val ProcessingTrack = Color(0xFFE8EEEC)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberProcessingSheetState() = rememberBottomSheetState(
    initialValue = SheetValue.Hidden,
    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
)

@Composable
internal fun processingCompact(): Boolean =
    LocalDensity.current.fontScale >= 1.4f || LocalConfiguration.current.screenHeightDp <= 480

/** При крупном шрифте оставляем полную ширину для каждого поля. */
@Composable
internal fun ProcessingPair(
    firstWeight: Float = 1f,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit
) {
    if (processingCompact()) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            first(Modifier.weight(firstWeight))
            second(Modifier.weight(1f))
        }
    }
}

@Composable
internal fun ProcessingHeader(
    title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад", tint = black_2) }
        Text(title, Modifier.weight(1f), color = black_2, fontWeight = FontWeight.Bold,
            fontSize = 18.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
        Row(Modifier.widthIn(min = 48.dp), content = actions)
    }
    HorizontalDivider(color = grey_2)
}

@Composable
internal fun ProcessingButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
    destructive: Boolean = false
) {
    val shape = RoundedCornerShape(14.dp)
    val color = when {
        !enabled -> gray_7
        outlined -> if (destructive) red_1 else ProcessingGreen
        else -> white
    }
    val surface = when {
        !enabled -> Modifier.background(ProcessingTrack)
        outlined -> Modifier.background(white).border(1.dp, Color(0xFFB6C5BF), shape)
        destructive -> Modifier.background(red_1)
        else -> Modifier.background(Brush.linearGradient(listOf(Color(0xFF008267), Color(0xFF006A57))))
    }
    Box(modifier.clip(shape).then(surface).clickable(enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = if (processingCompact()) 5.dp else 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = color, textAlign = TextAlign.Center, fontSize = 15.sp,
            fontWeight = FontWeight.Bold, lineHeight = 19.sp)
    }
}

@Composable
internal fun ProcessingCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    interaction: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.fillMaxWidth().shadow(3.dp, shape, ambientColor = gray_8, spotColor = gray_8)
        .clip(shape).background(white).border(1.dp, grey_2, shape).then(interaction)
        .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)), content = content)
}

@Composable
internal fun ProcessingProgress(value: Float, modifier: Modifier = Modifier, color: Color = green_shamrock) {
    val fraction = value.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(50)
    Box(modifier.fillMaxWidth().height(6.dp).clip(shape).background(ProcessingTrack)
        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(color, shape))
    }
}

@Composable
internal fun ProcessingIcon(origin: ProductOrigin = ProductOrigin.ADD) {
    val purchase = origin == ProductOrigin.EXPENSES
    Box(Modifier.size(36.dp).background(if (purchase) blue_3 else ProcessingMint, RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(if (purchase) R.drawable.icon_expenses else R.drawable.icon_add_product),
            if (purchase) "Покупка" else "Своя продукция", Modifier.size(19.dp),
            tint = if (purchase) blue_16 else ProcessingGreen)
    }
}

@Composable
internal fun ProcessingHint(text: String, error: Boolean = false) {
    val tint = if (error) red_1 else ProcessingGreen
    Row(Modifier.fillMaxWidth().background(if (error) red_3 else ProcessingMint, RoundedCornerShape(14.dp))
        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (error) Icons.Outlined.WarningAmber else Icons.Outlined.Info, null, Modifier.size(17.dp), tint)
        Text(text, color = tint, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun ProcessingFooter(
    primary: String, onConfirm: () -> Unit, enabled: Boolean = true, onCancel: (() -> Unit)? = null,
    destructive: Boolean = false, cancelText: String = "Отмена", cancelEnabled: Boolean = true
) {
    HorizontalDivider(color = grey_2)
    val compact = processingCompact()
    val padding = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp)
    if (compact && onCancel != null && primary.length > 9) {
        Column(padding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ProcessingButton(primary, onConfirm, Modifier.fillMaxWidth(), enabled, destructive = destructive)
            ProcessingButton(cancelText, onCancel, Modifier.fillMaxWidth(), cancelEnabled, outlined = true)
        }
    } else {
        Row(padding, horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val secondaryWeight = if (compact) 0.45f else 0.38f
            if (onCancel != null) ProcessingButton(cancelText, onCancel, Modifier.weight(secondaryWeight),
                enabled = cancelEnabled, outlined = true)
            ProcessingButton(primary, onConfirm, Modifier.weight(1f - secondaryWeight),
                enabled = enabled, destructive = destructive)
        }
    }
}
