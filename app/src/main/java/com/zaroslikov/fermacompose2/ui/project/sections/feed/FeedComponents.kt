package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaSegmentedButtons
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.desing.theme.blue_1
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.red_18
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.toResId

internal val FeedGreen: Color @Composable get() = FeedKind.Own.tint
internal val FeedInk: Color @Composable get() = fermaColors.pick(Color(0xFF17242A), fermaColors.text)
internal val FeedMuted: Color @Composable get() = fermaColors.pick(Color(0xFF616873), fermaColors.secondaryText)
internal val FeedOrange: Color @Composable get() = FeedKind.Mix.tint
internal val FeedFieldBg: Color @Composable get() = fermaColors.pick(Color(0xFFF7F9FA), fermaColors.control)
internal val FeedLine: Color @Composable get() = fermaColors.pick(Color(0xFFE7EBEB), fermaColors.border)
internal val FeedOutline: Color @Composable get() = fermaColors.pick(Color(0xFFD4DCDD), fermaColors.border)
internal val FeedShape = RoundedCornerShape(14.dp)

internal enum class FeedKind(private val lightTint: Color, private val lightSurface: Color, val icon: ImageVector) {
    Own(Color(0xFF00765B), Color(0xFFE3F6EE), Icons.Outlined.Inventory2),
    Buy(Color(0xFF2454AA), Color(0xFFEAF2FF), Icons.Outlined.ShoppingCart),
    Mix(Color(0xFFA64B00), Color(0xFFFFF3DF), Icons.Outlined.Grass),
    Animal(Color(0xFFBB2358), Color(0xFFFFE6EE), Icons.Outlined.Pets),
    Time(Color(0xFF7044A9), Color(0xFFF2EBFC), Icons.Outlined.Schedule),
    Error(Color(0xFFAC233A), Color(0xFFFFEAED), Icons.Outlined.ErrorOutline);

    val tint: Color
        @Composable get() = if (!fermaColors.isDark) lightTint else when (this) {
            Own -> fermaColors.accent
            Buy -> fermaColors.foreground(blue_1)
            Mix -> fermaColors.warning
            Animal -> fermaColors.foreground(red_18)
            Time -> fermaColors.purple
            Error -> fermaColors.error
        }

    val surface: Color
        @Composable get() = if (fermaColors.isDark) tint.copy(alpha = 0.1f).compositeOver(fermaColors.card) else lightSurface
}

@Composable
internal fun Suffix.unitText(): String {
    val unit = stringResource(toResId())
    return when (this) {
        Suffix.GRAM, Suffix.KILOGRAM, Suffix.LITERS, Suffix.MILLILITRES,
        Suffix.MILLIMETERS, Suffix.CENTIMETERS, Suffix.METERS -> unit.removeSuffix(".")
        else -> unit
    }
}

@Composable
internal fun WheatIcon(color: Color, modifier: Modifier = Modifier) {
    Icon(painterResource(R.drawable.wheat_24dp_000000_fill0_wght400_grad0_opsz24),
        contentDescription = null, modifier = modifier.size(20.dp), tint = color)
}

@Composable
internal fun FeedTile(
    kind: FeedKind, wheat: Boolean = kind == FeedKind.Mix,
    icon: ImageVector = kind.icon, contentDescription: String? = null
) {
    Box(Modifier.size(36.dp).background(kind.surface, RoundedCornerShape(11.dp)), Alignment.Center) {
        if (wheat) WheatIcon(kind.tint)
        else Icon(icon, contentDescription, Modifier.size(19.dp), tint = kind.tint)
    }
}

@Composable
internal fun Heading(text: String) {
    Text(text, Modifier.semantics { heading() }, color = FeedInk,
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
}

@Composable
internal fun FeedLink(text: String, onClick: () -> Unit) {
    Text(text, Modifier.clip(FeedShape).clickable(role = Role.Button, onClick = onClick)
        .padding(vertical = 5.dp), color = FeedGreen,
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
}

@Composable
internal fun FeedNote(text: String, kind: FeedKind = FeedKind.Own, icon: ImageVector = Icons.Outlined.Info) {
    Row(Modifier.fillMaxWidth().background(kind.surface, FeedShape).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(17.dp), tint = kind.tint)
        Text(text, style = MaterialTheme.typography.bodySmall, fontSize = 13.sp, color = kind.tint)
    }
}

@Composable
internal fun ErrorText(text: String) = FeedNote(text, FeedKind.Error)

@Composable
internal fun FeedAmountText(
    value: String, modifier: Modifier = Modifier, color: Color = FeedMuted,
    style: TextStyle = MaterialTheme.typography.bodySmall
) {
    val arrow = value.lastIndexOf('→')
    if (arrow < 0) {
        Text(value, modifier, color = color, style = style)
        return
    }
    // Keep the text alternative, but center the arrow independently of the font's glyph.
    val label = buildAnnotatedString {
        append(value, 0, arrow)
        appendInlineContent("conversion", "→")
        append(value, arrow + 1, value.length)
    }
    val inline = remember(color) {
        mapOf("conversion" to InlineTextContent(Placeholder(1.em, 1.em, PlaceholderVerticalAlign.TextCenter)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.fillMaxSize(), tint = color)
        })
    }
    Text(label, modifier, color = color, style = style, inlineContent = inline)
}

@Composable
internal fun FeedPair(label: String, value: String, color: Color = FeedInk) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), color = FeedMuted, style = MaterialTheme.typography.bodyMedium)
        FeedAmountText(value, Modifier.weight(1f), color = color,
            style = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.End, fontWeight = FontWeight.Bold))
    }
}

@Composable
internal fun FeedCard(
    modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
    padding: Dp = 12.dp, gap: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit
) {
    FermaCard(
        modifier = if (onClick == null) modifier else modifier.semantics { role = Role.Button },
        padding = PaddingValues(padding),
        verticalArrangement = Arrangement.spacedBy(gap),
        onClick = onClick,
        content = content
    )
}

@Composable
internal fun FeedRow(
    kind: FeedKind, title: String, subtitle: String = "", value: String = "", detail: String = "",
    checked: Boolean? = null, showChevron: Boolean = true, tile: @Composable () -> Unit = { FeedTile(kind) },
    onClick: (() -> Unit)? = null
) {
    val modifier = if (checked == null) Modifier else Modifier.semantics(mergeDescendants = true) {
        toggleableState = androidx.compose.ui.state.ToggleableState(checked)
    }
    FeedCard(modifier, onClick) {
        FeedRowContent(title, subtitle, value, detail, tile) {
            if (checked != null) {
                val shape = RoundedCornerShape(5.dp)
                val selected = fermaColors.pick(FeedInk, fermaColors.accent)
                Box(Modifier.size(20.dp).background(if (checked) selected else fermaColors.card, shape)
                    .border(1.dp, if (checked) selected else fermaColors.pick(FeedOutline, fermaColors.inactive), shape), Alignment.Center) {
                    if (checked) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = fermaColors.onAccent)
                }
            } else if (onClick != null && showChevron) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                null, Modifier.size(17.dp), tint = FeedMuted)
        }
    }
}

@Composable
internal fun FeedRowContent(
    title: String, subtitle: String, value: String, detail: String,
    tile: @Composable () -> Unit, trailing: @Composable () -> Unit = {}
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        tile()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = FeedMuted)
        }
        if (value.isNotEmpty() || detail.isNotEmpty()) {
            Column(Modifier.widthIn(max = 112.dp), horizontalAlignment = Alignment.End) {
                Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                if (detail.isNotEmpty()) Text(detail, color = FeedMuted,
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End)
            }
        }
        trailing()
    }
}

@Composable
internal fun FeedBar(progress: Float, color: Color = fermaColors.pick(Color(0xFF0BA878), fermaColors.accent), modifier: Modifier = Modifier,
                     track: Color = fermaColors.pick(Color(0xFFECECEC), fermaColors.border), brush: Brush = SolidColor(color)) {
    val ratio = progress.coerceIn(0f, 1f)
    val rail = RoundedCornerShape(50)
    Box(modifier.fillMaxWidth().height(6.dp).background(track, rail).semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(ratio, 0f..1f)
    }) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(ratio).background(brush, rail))
    }
}

@Composable
internal fun FeedSegments(first: String, second: String, secondSelected: Boolean,
                          hasSelection: Boolean = true, canChange: Boolean = true, onChange: (Boolean) -> Unit) {
    val selected = when {
        !hasSelection -> -1
        secondSelected -> 1
        else -> 0
    }
    FermaSegmentedButtons(
        options = listOf(first, second),
        selectedIndex = selected,
        optionEnabled = { canChange || it == selected },
        onSelect = { onChange(it == 1) }
    )
}

private val decimalInput = Regex("[0-9]*[.,]?[0-9]*")

@Composable
internal fun FeedField(
    label: String, value: String, modifier: Modifier = Modifier, suffix: String = "",
    numeric: Boolean = false, error: Boolean = false, inputDescription: String? = null,
    required: Boolean = false, textColor: Color = Color.Unspecified, onChange: (String) -> Unit
) {
    FermaTextField(
        value = value,
        onValueChange = { text ->
            when {
                !numeric -> onChange(text)
                suffix == "%" -> if (text.isPercentInput()) onChange(text.replace('.', ','))
                decimalInput.matches(text) -> onChange(text)
            }
        },
        modifier = modifier.semantics {
            contentDescription = inputDescription ?: label.ifBlank { "Значение, $suffix" }
        },
        label = if (required) "$label *" else label,
        placeholder = when {
            required || numeric -> stringResource(R.string.outlined_text_count)
            else -> "Введите название"
        },
        suffix = suffix.ifBlank { null },
        isError = error,
        textColor = textColor,
        singleLineLabel = false,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text,
            imeAction = ImeAction.Done)
    )
}
