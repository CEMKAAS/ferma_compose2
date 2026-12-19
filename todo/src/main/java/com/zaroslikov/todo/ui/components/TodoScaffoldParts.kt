package com.zaroslikov.todo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.zaroslikov.desing.theme.black_2
import com.zaroslikov.desing.theme.textBold_20
import com.zaroslikov.desing.theme.white

/** Нижний лист с заголовком; содержимое прокручивается. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    ),
    contentHorizontalPadding: Dp = 20.dp,
    headerActions: (@Composable RowScope.() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    hideFooterOnIme: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
        containerColor = white
    ) {
        val visibleFooter = if (hideFooterOnIme && WindowInsets.ime.getBottom(LocalDensity.current) > 0) {
            null
        } else {
            footer
        }
        Column(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .then(if (visibleFooter != null) Modifier.weight(1f, fill = false) else Modifier)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp)
                    .then(if (visibleFooter == null) Modifier.navigationBarsPadding() else Modifier),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (headerActions == null)
                    Text(text = title, style = textBold_20, color = black_2, modifier = Modifier.padding(horizontal = 20.dp))
                else
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = title, style = textBold_20, color = black_2, modifier = Modifier.weight(1f))
                        headerActions()
                    }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = contentHorizontalPadding),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content
                )
            }
            if (visibleFooter != null)
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    visibleFooter()
                }
        }
    }
}
