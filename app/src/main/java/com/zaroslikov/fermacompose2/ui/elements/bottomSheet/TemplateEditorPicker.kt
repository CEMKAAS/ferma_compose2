package com.zaroslikov.fermacompose2.ui.elements.bottomSheet

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import com.zaroslikov.desing.components.feature.TemplateFieldOption
import com.zaroslikov.desing.components.feature.TemplateFieldPicker
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.TemplateFieldsState

@Composable
internal fun TemplateEditorPicker(
    @StringRes titleRes: Int,
    fields: TemplateFieldsState,
    onTitleChange: (Boolean) -> Unit,
    onCountChange: (Boolean) -> Unit,
    onSuffixChange: (Boolean) -> Unit,
    onCategoryChange: (Boolean) -> Unit,
    onDateChange: (Boolean) -> Unit,
    onNoteChange: (Boolean) -> Unit,
    onMultiProjectChange: (Boolean) -> Unit,
    onPriceChange: ((Boolean) -> Unit)? = null,
    onBuyerChange: ((Boolean) -> Unit)? = null,
    onAnimalChange: ((Boolean) -> Unit)? = null,
    onWriteOffStatusChange: ((Boolean) -> Unit)? = null
) {
    val multiProject = fields.isMultiProjectTemplate
    val writeOff = onWriteOffStatusChange != null
    TemplateFieldPicker(
        titleRes = titleRes,
        fields = buildList {
            add(TemplateFieldOption(
                R.string.outlined_text_product, fields.isTitle,
                enabled = !writeOff || !multiProject, onCheckedChange = onTitleChange
            ))
            add(TemplateFieldOption(
                R.string.outlined_text_field_quantity, fields.isCount, onCheckedChange = onCountChange
            ))
            add(TemplateFieldOption(
                R.string.outlined_text_suffix, fields.isSuffix,
                enabled = !writeOff || !fields.isTitle, onCheckedChange = onSuffixChange
            ))
            onPriceChange?.let {
                add(TemplateFieldOption(R.string.outlined_text_price, fields.isPrice, onCheckedChange = it))
            }
            add(TemplateFieldOption(
                R.string.outlined_text_field_category, fields.isCategory, onCheckedChange = onCategoryChange
            ))
            onBuyerChange?.let {
                add(TemplateFieldOption(R.string.outlined_text_buyer, fields.isBuyer, onCheckedChange = it))
            }
            onAnimalChange?.let {
                add(TemplateFieldOption(
                    R.string.outlined_text_animals, fields.isAnimal,
                    enabled = !multiProject, onCheckedChange = it
                ))
            }
            // Без запроса даты запись получает дату применения шаблона.
            add(TemplateFieldOption(
                R.string.outlined_text_date, fields.isDate, hasFixedInput = false, onCheckedChange = onDateChange
            ))
            onWriteOffStatusChange?.let {
                add(TemplateFieldOption(
                    R.string.outlined_text_status_write_off, fields.isWriteOffStatus, onCheckedChange = it
                ))
            }
            add(TemplateFieldOption(R.string.outlined_text_note, fields.isNote, onCheckedChange = onNoteChange))
        },
        multiProject = TemplateFieldOption(
            R.string.outlined_text_multi_project_template, multiProject, onCheckedChange = onMultiProjectChange
        ),
        multiProjectHintRes = when {
            writeOff -> R.string.support_text_multi_project_template_write_off
            onAnimalChange != null -> R.string.support_text_multi_project_template_add
            else -> R.string.support_text_multi_project_template
        }
    )
}
