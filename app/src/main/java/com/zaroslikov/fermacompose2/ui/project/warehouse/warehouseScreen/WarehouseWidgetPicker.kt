package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.theme.alabaster
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.domain.models.enums.WarehouseCard
import com.zaroslikov.fermacompose2.R

internal val WidgetInk: Color @Composable get() = fermaColors.pick(Color(0xFF19262A), fermaColors.text)
internal val WidgetAccent: Color @Composable get() = fermaColors.pick(Color(0xFF00785F), fermaColors.accent)
internal val WidgetMint: Color @Composable get() = fermaColors.pick(Color(0xFFE5F6F1), fermaColors.container(alabaster))
private const val PickerSlideMillis = 280

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WarehouseWidgetPicker(
    available: List<WarehouseCard>,
    state: WarehouseState,
    records: WarehouseWidgetRecords,
    calendar: WarehouseCalendarPreview?,
    onAdd: (WarehouseCard, WarehouseCardSize) -> Unit,
    onDismiss: () -> Unit,
) {
    var selection by rememberSaveable { mutableStateOf<WarehouseCard?>(null) }
    val gridScroll = rememberScrollState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        sheetMaxWidth = 600.dp,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = fermaColors.pick(Color(0xFFF7F9FA), fermaColors.card),
        contentColor = WidgetInk,
        scrimColor = fermaColors.pick(WidgetInk, Color.Black).copy(alpha = 0.44f),
        dragHandle = {
            Spacer(Modifier.padding(top = 10.dp, bottom = 6.dp).size(40.dp, 4.dp)
                .background(fermaColors.pick(Color(0xFFCAD0D2), fermaColors.inactive), CircleShape))
        },
    ) {
        val page = updateTransition(targetState = selection, label = "Widget picker")
        val pageReady = page.currentState == page.targetState
        PickerTitle(
            showBack = selection != null,
            backEnabled = pageReady,
            onBack = { selection = null },
            onDismiss = onDismiss,
        )
        page.AnimatedContent(
            modifier = Modifier.fillMaxWidth().clipToBounds(),
            transitionSpec = {
                val direction = if (targetState == null) SlideDirection.Right else SlideDirection.Left
                (slideIntoContainer(direction, tween(PickerSlideMillis)) togetherWith
                    slideOutOfContainer(direction, tween(PickerSlideMillis)))
                    .using(SizeTransform { _, _ -> tween(PickerSlideMillis) })
            },
        ) { card ->
            val preview: @Composable (WarehouseCard, WarehouseCardSize, InteractionSource) -> Unit = { item, size, source ->
                WarehouseTile(
                    item, size, state, records, calendar,
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
                    previewInteraction = source,
                )
            }
            when {
                card != null -> SizeOptions(
                    enabled = pageReady,
                    onSelect = { onAdd(card, it) },
                    preview = { size, source -> preview(card, size, source) },
                )
                available.isEmpty() -> AllWidgetsAdded()
                else -> Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        .verticalScroll(gridScroll).padding(top = 8.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    for (row in available.chunked(2)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            for (item in row) {
                                val widgetName = item.localizedWarehouseLabel()
                                val label = stringResource(R.string.warehouse_widget_add_named, widgetName)
                                val source = remember(item) { MutableInteractionSource() }
                                Column(
                                    Modifier.weight(1f)
                                        .semantics { contentDescription = label }
                                        .clickable(source, indication = null, enabled = pageReady, role = Role.Button) {
                                            selection = item
                                        },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    preview(item, WarehouseCardSize.MEDIUM, source)
                                    Text(
                                        widgetName,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp,
                                        color = fermaColors.foreground(marengo),
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerTitle(showBack: Boolean, backEnabled: Boolean, onBack: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            targetState = showBack,
            modifier = Modifier.weight(1f),
            transitionSpec = { fadeIn(tween(160, delayMillis = 120)) togetherWith fadeOut(tween(120)) },
            label = "Widget picker title",
        ) { sizes ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = if (sizes) 4.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (sizes) {
                    IconButton(onClick = onBack, enabled = backEnabled) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(DesingR.string.desing_back), tint = WidgetInk)
                    }
                }
                Text(
                    text = stringResource(if (sizes) R.string.warehouse_widget_size else R.string.warehouse_widget_add),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                )
            }
        }
        val closeSource = remember { MutableInteractionSource() }
        Box(
            Modifier.size(48.dp).clickable(closeSource, indication = null, role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.Close, stringResource(R.string.button_close),
                Modifier.size(34.dp).clip(CircleShape).background(fermaColors.pick(Color(0xFFE8EDEE), fermaColors.control))
                    .indication(closeSource, ripple(bounded = false)).padding(7.dp),
            )
        }
    }
}

@Composable
private fun SizeOptions(
    enabled: Boolean,
    onSelect: (WarehouseCardSize) -> Unit,
    preview: @Composable (WarehouseCardSize, InteractionSource) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).verticalScroll(rememberScrollState())
            .padding(top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val option: @Composable (WarehouseCardSize, Modifier) -> Unit = { size, modifier ->
            val source = remember(size) { MutableInteractionSource() }
            Column(
                modifier.clickable(source, indication = null, enabled = enabled, role = Role.Button) { onSelect(size) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    size.localizedLabel(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (LocalDensity.current.fontScale > 1.2f) 13.sp else 14.sp,
                    letterSpacing = 0.sp,
                    textAlign = TextAlign.Center,
                )
                if (size == WarehouseCardSize.SMALL) {
                    val palette = fermaColors
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 134.dp).drawBehind {
                            val radius = CornerRadius(20.dp.toPx())
                            drawRoundRect(palette.pick(Color(0xFFF0F3F5), palette.background), cornerRadius = radius)
                            drawRoundRect(
                                palette.pick(Color(0xFFD8DFE1), palette.border), cornerRadius = radius,
                                style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(5.dp.toPx(), 4.dp.toPx())
                                )),
                            )
                        },
                        contentAlignment = Alignment.Center,
                    ) { preview(size, source) }
                } else {
                    preview(size, source)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            option(WarehouseCardSize.SMALL, Modifier.weight(1f))
            option(WarehouseCardSize.MEDIUM, Modifier.weight(1f))
        }
        option(WarehouseCardSize.LARGE, Modifier.fillMaxWidth())
    }
}

@Composable
private fun AllWidgetsAdded() {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            Icons.Default.Check, null,
            Modifier.size(48.dp).background(WidgetMint, CircleShape).padding(10.dp),
            tint = WidgetAccent,
        )
        Text(
            stringResource(R.string.warehouse_widgets_all_added),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.warehouse_widgets_all_added_hint),
            style = MaterialTheme.typography.bodyMedium, color = fermaColors.foreground(marengo), textAlign = TextAlign.Center,
        )
    }
}
