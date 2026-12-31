package com.zaroslikov.desing.components.feature

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.textBold_16
import com.zaroslikov.desing.theme.text_12

class TemplateFieldOption(
    @StringRes val labelRes: Int,
    val checked: Boolean,
    val enabled: Boolean = true,
    val hasFixedInput: Boolean = true,
    val onCheckedChange: (Boolean) -> Unit
)

@Composable
fun TemplateFieldPicker(
    @StringRes titleRes: Int,
    fields: List<TemplateFieldOption>,
    multiProject: TemplateFieldOption? = null,
    @StringRes multiProjectHintRes: Int? = null
) {
    val selected = fields.count { it.checked }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(titleRes), modifier = Modifier.weight(1f), style = textBold_16)
            Text(
                stringResource(R.string.template_selected_fields_count, selected, fields.size),
                style = text_12.copy(fontSize = 13.sp),
                color = fermaColors.secondaryText
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = when {
                maxWidth >= 312.dp * scale -> 3
                maxWidth >= 208.dp * scale -> 2
                else -> 1
            }
            Column {
                fields.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { field ->
                            TemplateFieldButton(field, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        // Многопроектность относится ко всему шаблону и не входит в счётчик полей.
        if (multiProject != null) {
            TemplateFieldButton(multiProject, Modifier.fillMaxWidth())
            if (multiProject.checked && multiProjectHintRes != null) {
                Text(stringResource(multiProjectHintRes), style = text_12, color = fermaColors.secondaryText)
            }
        }
        if (fields.any { !it.checked && it.hasFixedInput }) {
            Text(
                stringResource(R.string.template_fixed_fields),
                style = textBold_16,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun TemplateFieldButton(field: TemplateFieldOption, modifier: Modifier) {
    val color = if (field.checked) fermaColors.onAccent else fermaColors.pick(Color(0xFF171B20), fermaColors.text)
    val background = if (field.checked) fermaColors.pick(Color(0xFF101112), fermaColors.accent)
    else fermaColors.pick(Color(0xFFEDF0F1), fermaColors.control)
    Row(
        modifier = modifier
            .padding(vertical = 5.dp)
            .alpha(if (field.enabled) 1f else 0.5f)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .toggleable(
                value = field.checked,
                enabled = field.enabled,
                role = Role.Checkbox,
                onValueChange = field.onCheckedChange
            )
            .heightIn(min = 38.dp)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)
    ) {
        if (field.checked) {
            Icon(
                painterResource(R.drawable.icon_check),
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = color
            )
        }
        Text(
            stringResource(field.labelRes),
            style = text_12.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
            textAlign = TextAlign.Center,
            color = color
        )
    }
}
