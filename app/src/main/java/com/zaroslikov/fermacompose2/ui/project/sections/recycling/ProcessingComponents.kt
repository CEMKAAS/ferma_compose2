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
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.theme.alabaster
import com.zaroslikov.desing.theme.blue_16
import com.zaroslikov.desing.theme.blue_3
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.gray_7
import com.zaroslikov.desing.theme.red_1
import com.zaroslikov.desing.theme.red_3
import com.zaroslikov.desing.theme.white
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.fermacompose2.R

internal val ProcessingGreen = Color(0xFF00755F)
internal val ProcessingPurple = Color(0xFF6936C1)
internal val processingAccent: Color @Composable get() = fermaColors.pick(ProcessingGreen, fermaColors.accent)
internal val processingViolet: Color @Composable get() = fermaColors.pick(ProcessingPurple, fermaColors.purple)
internal val ProcessingMint: Color @Composable get() = fermaColors.pick(Color(0xFFE2F6EE), fermaColors.container(alabaster))
internal val ProcessingTrack: Color @Composable get() = fermaColors.pick(Color(0xFFE8EEEC), fermaColors.border)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberProcessingSheetState() = rememberBottomSheetState(
    initialValue = SheetValue.Hidden,
    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
)

@Composable
internal fun processingCompact(): Boolean =
    LocalDensity.current.fontScale >= 1.4f || LocalConfiguration.current.screenHeightDp <= 480

@Composable
internal fun ProcessingHeader(
    title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад", tint = fermaColors.text) }
        Text(title, Modifier.weight(1f), color = fermaColors.text, fontWeight = FontWeight.Bold,
            fontSize = 18.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
        Row(Modifier.widthIn(min = 48.dp), content = actions)
    }
    HorizontalDivider(color = fermaColors.border)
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
        !enabled -> fermaColors.pick(gray_7, fermaColors.inactive)
        outlined -> if (destructive) fermaColors.foreground(red_1) else processingAccent
        else -> white
    }
    val surface = when {
        !enabled -> Modifier.background(ProcessingTrack)
        outlined -> Modifier.background(fermaColors.pick(white, fermaColors.control))
            .border(1.dp, fermaColors.pick(Color(0xFFB6C5BF), fermaColors.border), shape)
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
    FermaCard(modifier = modifier, padding = PaddingValues(0.dp), onClick = onClick) {
        Column(Modifier.fillMaxWidth().then(interaction), content = content)
    }
}

@Composable
internal fun ProcessingProgress(value: Float, modifier: Modifier = Modifier, color: Color = fermaColors.accent) {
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
    Box(Modifier.size(36.dp).background(if (purchase) fermaColors.container(blue_3) else ProcessingMint, RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(if (purchase) R.drawable.icon_expenses else R.drawable.icon_add_product),
            if (purchase) "Покупка" else "Своя продукция", Modifier.size(19.dp),
            tint = if (purchase) fermaColors.foreground(blue_16) else processingAccent)
    }
}

@Composable
internal fun ProcessingHint(text: String, error: Boolean = false) {
    val tint = if (error) fermaColors.foreground(red_1) else processingAccent
    Row(Modifier.fillMaxWidth().background(if (error) fermaColors.container(red_3) else ProcessingMint, RoundedCornerShape(14.dp))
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
    HorizontalDivider(color = fermaColors.border)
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
