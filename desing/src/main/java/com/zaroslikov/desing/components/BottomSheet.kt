@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.desing.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.gray_6
import com.zaroslikov.desing.theme.textBold_20
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.white

@Composable
fun BaseBottomSheet(
    modifier: Modifier = Modifier,
    paddingValues: PaddingValues = PaddingValues(
        start = dimensionResource(id = R.dimen.padding_medium),
        end = dimensionResource(id = R.dimen.padding_medium),
        top = dimensionResource(R.dimen.padding_small)
    ),
    title: String? = null,
    supText: String? = null,
    @DrawableRes iconRes: Int? = null,
    colors: List<Color> = List(2) { fermaColors.pick(white, fermaColors.control) },
    isScroll: Boolean = true,
    skipPartiallyExpanded: Boolean = true,
    onDismissRequest: () -> Unit,
    onSecondDismissRequest: (() -> Unit)? = null,
    contentBottom: @Composable (ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
    val bottomPadding = if (contentBottom != null) 80.dp else 0.dp
    ModalBottomSheet(
        modifier = modifier,
        onDismissRequest = onDismissRequest,
        sheetState = sheetState
    ) {
        Box {
            Column(
                modifier = Modifier
                    .modifierBottomSheet(paddingValues = paddingValues)
                    .padding(bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (title != null) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                iconRes?.let {
                                    IconIndicatorsAnimal(
                                        icon = it,
                                        colors = colors
                                    )
                                }
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    TextLine(
                                        valueString = title,
                                        textStyle = textBold_20,
                                        maxLines = if (LocalDensity.current.fontScale > 1.3f) 3 else 1
                                    )
                                    supText?.let {
                                        Text(it, style = text_12, color = fermaColors.secondaryText)
                                    }
                                }
                            }
                            IconButton(onClick = onSecondDismissRequest ?: onDismissRequest) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close"
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.fillMaxWidth(),
                        thickness = 1.dp,
                        color = fermaColors.pick(gray_6, fermaColors.border)
                    )
                }
                Column(
                    modifier = Modifier
                        .then(
                            if (isScroll)
                                Modifier.verticalScroll(rememberScrollState())
                            else Modifier.fillMaxSize()
                        )
                ) {
                    content()
                }
            }
            contentBottom?.let {
                Column(
                    modifier = Modifier
                        .align(alignment = Alignment.BottomCenter)
                        .padding(horizontal = dimensionResource(id = R.dimen.padding_medium))
                ) {
                    it()
                }
            }
        }
    }
}
