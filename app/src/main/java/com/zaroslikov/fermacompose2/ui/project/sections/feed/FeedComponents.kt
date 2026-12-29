package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.toResId

internal val FeedGreen = Color(0xFF00765B)
internal val FeedInk = Color(0xFF17242A)
internal val FeedMuted = Color(0xFF616873)
internal val FeedOrange = Color(0xFFA64B00)
internal val FeedFieldBg = Color(0xFFF7F9FA)
internal val FeedLine = Color(0xFFE7EBEB)
internal val FeedOutline = Color(0xFFD4DCDD)
internal val FeedShape = RoundedCornerShape(14.dp)

internal enum class FeedKind(val tint: Color, val surface: Color, val icon: ImageVector) {
    Own(FeedGreen, Color(0xFFE3F6EE), Icons.Outlined.Inventory2),
    Buy(Color(0xFF2454AA), Color(0xFFEAF2FF), Icons.Outlined.ShoppingCart),
    Mix(FeedOrange, Color(0xFFFFF3DF), Icons.Outlined.Grass),
    Animal(Color(0xFFBB2358), Color(0xFFFFE6EE), Icons.Outlined.Pets),
    Time(Color(0xFF7044A9), Color(0xFFF2EBFC), Icons.Outlined.Schedule),
    Error(Color(0xFFAC233A), Color(0xFFFFEAED), Icons.Outlined.ErrorOutline)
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
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, FeedLine),
        color = Color.White, contentColor = FeedInk, shadowElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(
            role = Role.Button, onClick = onClick) else Modifier).padding(padding),
            verticalArrangement = Arrangement.spacedBy(gap), content = content)
    }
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
                Box(Modifier.size(20.dp).background(if (checked) FeedInk else Color.White, shape)
                    .border(1.dp, if (checked) FeedInk else FeedOutline, shape), Alignment.Center) {
                    if (checked) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = Color.White)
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
internal fun FeedBar(progress: Float, color: Color = Color(0xFF0BA878), modifier: Modifier = Modifier,
                     track: Color = Color(0xFFECECEC), brush: Brush = SolidColor(color)) {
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
    Row(Modifier.fillMaxWidth().selectableGroup().background(Color(0xFFEDF2F2), FeedShape)
        .padding(4.dp).height(IntrinsicSize.Min)) {
        listOf(first, second).forEachIndexed { index, text ->
            val selected = hasSelection && secondSelected == (index == 1)
            Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 40.dp).clip(RoundedCornerShape(11.dp))
                .background(if (selected) Color.White else Color.Transparent)
                .selectable(selected, enabled = selected || canChange, role = Role.RadioButton) { onChange(index == 1) }
                .padding(4.dp), Alignment.Center) {
                Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    color = if (selected) FeedInk else if (canChange) FeedMuted else FeedMuted.copy(alpha = .65f),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

private val decimalInput = Regex("[0-9]*[.,]?[0-9]*")

@Composable
internal fun FeedSearch(value: String, placeholder: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) =
    FeedInputBox(value, placeholder, modifier, search = true, onChange = onChange)

@Composable
internal fun FeedField(
    label: String, value: String, modifier: Modifier = Modifier, suffix: String = "",
    numeric: Boolean = false, error: Boolean = false, inputDescription: String? = null,
    textColor: Color = FeedInk, onChange: (String) -> Unit
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotBlank()) Text(label, color = FeedInk, style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold, fontSize = 13.sp)
        FeedInputBox(value, inputDescription ?: label.ifBlank { "Значение, $suffix" }, Modifier, suffix,
            numeric, error, inline = label.isBlank(), textColor = textColor, onChange = onChange)
    }
}

@Composable
internal fun FeedInputBox(
    value: String, label: String, modifier: Modifier, suffix: String = "", numeric: Boolean = false,
    error: Boolean = false, search: Boolean = false, inline: Boolean = false,
    required: Boolean = false, textColor: Color = FeedInk, onChange: (String) -> Unit
) {
    var focus by remember { mutableStateOf(false) }
    val border = when {
        focus -> FeedGreen
        inline -> Color.Transparent
        error -> FeedKind.Error.tint
        else -> FeedOutline
    }
    BasicTextField(
        value, onValueChange = { text ->
            when {
                !numeric -> onChange(text)
                suffix == "%" -> if (text.isPercentInput()) onChange(text.replace('.', ','))
                decimalInput.matches(text) -> onChange(text)
            }
        },
        modifier = modifier.fillMaxWidth().onFocusChanged { focus = it.isFocused }
            .semantics { contentDescription = label },
        singleLine = true,
        cursorBrush = SolidColor(FeedGreen),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (error) FeedKind.Error.tint else textColor,
            fontWeight = if (inline) FontWeight.Bold else FontWeight.Normal),
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text,
            imeAction = ImeAction.Done),
        decorationBox = { input ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .background(when {
                    error -> FeedKind.Error.surface
                    required -> Color(0xFFFFF5E7)
                    else -> FeedFieldBg
                }, FeedShape)
                .border(1.dp, border, FeedShape).padding(horizontal = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                if (search) Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = FeedMuted)
                Box(Modifier.weight(1f).padding(vertical = 9.dp)) {
                    if (required && value.isEmpty()) Text("Введите", color = FeedOrange,
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    if (search && value.isEmpty()) Text(label, color = FeedMuted,
                        style = MaterialTheme.typography.bodyLarge, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    input()
                }
                if (suffix.isNotEmpty()) Text(suffix, style = MaterialTheme.typography.bodySmall,
                    color = if (required) FeedOrange else FeedMuted)
                if (search && value.isNotEmpty()) IconButton(onClick = { onChange("") }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.Close, "Очистить поиск", Modifier.size(18.dp), tint = FeedMuted)
                }
            }
        }
    )
}
