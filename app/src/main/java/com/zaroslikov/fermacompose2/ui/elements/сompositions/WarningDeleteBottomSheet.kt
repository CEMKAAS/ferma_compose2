package com.zaroslikov.fermacompose2.ui.elements.сompositions

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.error_base
import com.zaroslikov.desing.theme.orang_17
import com.zaroslikov.desing.theme.red_11
import com.zaroslikov.desing.theme.red_13
import com.zaroslikov.desing.theme.red_14
import com.zaroslikov.desing.theme.red_15
import com.zaroslikov.desing.components.BaseBottomSheet
import com.zaroslikov.desing.components.GradientButton
import com.zaroslikov.fermacompose2.ui.project.finance.category.WarningCard

@Composable
fun WarningDeleteBottomSheet(
    @StringRes titleRes: Int = R.string.base_section_delete_add,
    @StringRes supportRes: Int = R.string.base_section_delete_support_add,
    @StringRes textButtonRes: Int = R.string.base_section_button_delete_add,
    @StringRes textRes: Int = R.string.base_section_warning_text,
    onDismissRequest: () -> Unit,
    onDeleteClick: () -> Unit,
    itemCard: @Composable ColumnScope.() -> Unit
) {
    BaseBottomSheet(
        title = stringResource(titleRes),
        supText = stringResource(supportRes),
        skipPartiallyExpanded = true,
        onDismissRequest = onDismissRequest
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemCard()
            WarningCard(
                colorBackground = fermaColors.container(red_11),
                colorBorder = fermaColors.container(red_15),
                colorIcon = fermaColors.pick(orang_17, fermaColors.error),
                colorTitle = fermaColors.pick(orang_17, fermaColors.error),
                colorText = fermaColors.foreground(red_14),
                icon = R.drawable.outline_info_24,
                title = R.string.base_section_warning,
                text = textRes
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GradientButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(textButtonRes),
                    onClick = { onDeleteClick() },
                    paddingValues = PaddingValues(16.dp),
                    colors = listOf(red_13, error_base)
                )
                GradientButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(R.string.button_text_cancel),
                    onClick = onDismissRequest,
                    paddingValues = PaddingValues(16.dp),
                    colors = listOf(fermaColors.control, fermaColors.control), textColor = fermaColors.foreground(dark)
                )
            }
        }
    }
}