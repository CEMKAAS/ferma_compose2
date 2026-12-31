package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpOffset
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.domain.models.enums.WarehouseCard
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.black_2
import com.zaroslikov.desing.theme.gray_6
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.white
import kotlin.math.PI
import kotlin.math.sin

private val CardGap = 14.dp
private val ContentInset = 16.dp
private val CardShape = RoundedCornerShape(21.dp)
private val CalendarShape = RoundedCornerShape(23.dp)
private val CompactShape = RoundedCornerShape(16.dp)
private val IconShape = RoundedCornerShape(10.dp)
private val EditButtonBackground = Modifier
    .dropShadow(
        CircleShape,
        Shadow(radius = 4.dp, color = Color.Black.copy(alpha = 0.20f), offset = DpOffset(0.dp, 2.dp)),
    )
    .background(Color(0xFF363636), CircleShape)
    .border(1.5.dp, white, CircleShape)
    .clip(CircleShape)
private val CardTextLocales = LocaleList("ru-RU")

@Composable
internal fun WarehouseCards(
    layout: WarehouseCardLayout,
    state: WarehouseState,
    records: WarehouseWidgetRecords,
    calendar: WarehouseCalendarPreview?,
    editing: Boolean,
    canChangeLayout: Boolean,
    onStartEditing: () -> Unit,
    onOpenCard: (WarehouseCard) -> Unit,
    onLayoutChange: (WarehouseCardLayout) -> Unit,
    modifier: Modifier = Modifier,
    footerContent: @Composable () -> Unit = {},
) {
    val scrollState = rememberScrollState()
    val layoutDirection = LocalLayoutDirection.current
    val drag = remember(layoutDirection) { WarehouseCardDrag(layoutDirection) }
    val density = LocalDensity.current
    val canEdit = editing && canChangeLayout
    val source = drag.source
    val cards = layout.cards
    val durationScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val motion = remember { MutableTransitionState(false) }
    motion.targetState = editing && durationScale?.scaleFactor != 0f
    val editTransition = rememberTransition(motion, label = "warehouseEditMotion")
    val phase = if (motion.currentState || motion.targetState) {
        rememberInfiniteTransition(label = "warehouseEdit").animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(384, easing = LinearEasing)),
            label = "warehouseTilePhase",
        )
    } else null
    LaunchedEffect(editing, canChangeLayout) {
        if (!editing || !canChangeLayout) drag.clear()
    }
    LaunchedEffect(source, scrollState, canEdit, layout, density) {
        if (source == null || !canEdit) return@LaunchedEffect
        val (edge, maxStep) = with(density) { 60.dp.toPx() to 14.dp.toPx() }
        while (drag.source == source) {
            withFrameNanos { }
            val step = drag.autoScrollStep(edge, maxStep)
            if (step != 0f) scrollState.scrollBy(step)
            drag.updateTarget(layout)
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onGloballyPositioned { drag.viewport = it },
    ) {
        val renderCard: @Composable (WarehouseCard) -> Unit = { card ->
            val above = if (canEdit) layout.adjacentDrop(card, -1) else null
            val below = if (canEdit) layout.adjacentDrop(card, 1) else null
            val onHide: () -> Unit = { onLayoutChange(layout.hide(card)) }
            val size = layout.sizeOf(card)
            val isSource = source == card
            val amplitude = editTransition.animateFloat(
                transitionSpec = { if (isSource) snap() else tween(120) },
                label = "warehouseTileAmplitude",
            ) { active ->
                if (!active || isSource) 0f else when (size) {
                    WarehouseCardSize.SMALL -> 0.95f
                    WarehouseCardSize.MEDIUM -> 0.8f
                    WarehouseCardSize.LARGE -> 0.4f
                }
            }
            // Координаты переноса остаются неподвижными, а кнопки качаются вместе с карточкой.
            Box(
                Modifier.fillMaxWidth()
                    .then(warehouseCardDragSource(
                        card, layout, drag,
                        enabled = canChangeLayout,
                        editing = editing,
                        onActivate = onStartEditing,
                        onMove = onLayoutChange,
                    ))
                    .graphicsLayer {
                        alpha = if (isSource) 0.35f else 1f
                        rotationZ = if (isSource || phase == null) 0f else {
                            amplitude.value * sin(phase.value + card.ordinal * 1.9f)
                        }
                    },
            ) {
                WarehouseTile(
                    card = card,
                    size = size,
                    state = state,
                    records = records,
                    calendar = calendar,
                    modifier = Modifier.fillMaxWidth(),
                    dropTarget = drag.target == card && source != null && source != card,
                    onOpen = if (editing) null else { { onOpenCard(card) } },
                    onStartEditing = if (!editing && canChangeLayout) onStartEditing else null,
                    onMoveUp = above?.let { { onLayoutChange(layout.move(card, it)) } },
                    onMoveDown = below?.let { { onLayoutChange(layout.move(card, it)) } },
                    onHide = onHide.takeIf { canEdit },
                )
                if (editing && !isSource) {
                    WarehouseEditButtons(
                        size = size,
                        label = card.localizedWarehouseLabel(),
                        enabled = canEdit && source == null,
                        onHide = onHide,
                        onResize = { onLayoutChange(layout.resize(card)) },
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = ContentInset)
                .padding(top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            if (cards.isEmpty()) {
                Text(
                    modifier = Modifier.padding(vertical = 12.dp),
                    text = stringResource(R.string.warehouse_cards_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!editing) {
                    OutlinedButton(onClick = onStartEditing, enabled = canChangeLayout) {
                        Text(stringResource(R.string.warehouse_cards_edit))
                    }
                }
            }
            for ((index, section) in layout.sections.withIndex()) {
                if (index > 0) {
                    val wide = layout.wideCards[index - 1]
                    key(wide) { renderCard(wide) }
                }
                if (section.left.isNotEmpty() || section.right.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(CardGap),
                    ) {
                        for (column in 0..1) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(CardGap),
                            ) {
                                for (card in section[column]) key(card) { renderCard(card) }
                            }
                        }
                    }
                }
            }

            if (!editing && cards.isNotEmpty()) {
                footerContent()
            }
        }
        if (source != null) {
            WarehouseTile(
                card = source,
                size = layout.sizeOf(source),
                state = state,
                records = records,
                calendar = calendar,
                dragging = true,
                modifier = Modifier
                    .width(with(density) { drag.sourceBounds.width.toDp() })
                    .heightIn(min = with(density) { drag.sourceBounds.height.toDp() })
                    .graphicsLayer {
                        translationX = drag.ghostOffset.x
                        translationY = drag.ghostOffset.y
                        alpha = 0.96f
                    }
                    .clearAndSetSemantics { },
            )
        }
    }
}

@Composable
internal fun WarehouseTile(
    card: WarehouseCard,
    size: WarehouseCardSize,
    state: WarehouseState,
    records: WarehouseWidgetRecords,
    calendar: WarehouseCalendarPreview?,
    modifier: Modifier = Modifier,
    previewInteraction: InteractionSource? = null,
    dropTarget: Boolean = false,
    dragging: Boolean = false,
    onOpen: (() -> Unit)? = null,
    onStartEditing: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
) {
    val visuals = card.visuals()
    val label = stringResource(visuals.title)
    val action = if (card == WarehouseCard.CALENDAR) stringResource(R.string.warehouse_cards_open_calendar) else null
    val moves = listOfNotNull(
        onMoveUp?.let { stringResource(R.string.warehouse_cards_move_up) to it },
        onMoveDown?.let { stringResource(R.string.warehouse_cards_move_down) to it },
        onHide?.let { stringResource(R.string.warehouse_cards_hide) to it },
    )
    val shape = when {
        size == WarehouseCardSize.SMALL -> CompactShape
        card == WarehouseCard.CALENDAR -> CalendarShape
        else -> CardShape
    }
    val outline = when {
        dropTarget -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
        visuals.gradient == null -> Modifier.border(1.dp, fermaColors.border.copy(alpha = 0.8f), shape)
        else -> Modifier
    }
    val gradient = remember(visuals.gradient) { visuals.gradient?.let { Brush.linearGradient(it) } }
    val fill = if (gradient == null) Modifier.background(fermaColors.card) else Modifier.background(gradient)
    val interaction = if (onOpen != null) remember { MutableInteractionSource() } else null
    val editLabel = stringResource(R.string.warehouse_cards_edit)
    val pressAnimation = if (interaction != null) {
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) 0.98f else 1f, tween(150), label = "warehouseTilePress")
        Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    } else Modifier
    val previewFeedback = if (previewInteraction == null) Modifier else
        Modifier.indication(previewInteraction, ripple(color = visuals.foreground))
    val openCard = if (onOpen == null) Modifier else Modifier
        .clickable(
            interactionSource = interaction,
            indication = ripple(color = visuals.foreground),
            role = Role.Button,
            onClickLabel = action,
            onClick = onOpen,
        )
        .then(if (action == null) Modifier else Modifier.semantics { contentDescription = action })
        .then(
            if (onStartEditing == null) Modifier else Modifier.semantics {
                onLongClick(label = editLabel) {
                    onStartEditing()
                    true
                }
            },
        )

    Column(
        modifier
            .then(pressAnimation)
            .dropShadow(
                shape,
                Shadow(
                    radius = if (dragging) 12.dp else if (visuals.isPrimary) 7.dp else 9.dp,
                    color = visuals.shadowColor.copy(alpha = if (dragging) 0.27f else if (visuals.isPrimary) 0.14f else 0.09f),
                    spread = (-1).dp,
                    offset = DpOffset(0.dp, 5.dp),
                ),
            )
            .clip(shape)
            .then(fill)
            .then(outline)
            .then(previewFeedback)
            .then(openCard),
    ) {
        val cardSemantics = if (moves.isEmpty()) Modifier else Modifier.semantics(mergeDescendants = true) {
            if (card == WarehouseCard.CALENDAR) contentDescription = label
            customActions = moves.map { (title, move) ->
                CustomAccessibilityAction(title) {
                    move()
                    true
                }
            }
        }
        Box(Modifier.fillMaxWidth().then(cardSemantics)) {
            if (card == WarehouseCard.CALENDAR) {
                WarehouseCalendarPreviewCardContent(calendar, size)
            } else {
                WarehouseWidgetContent(card, size, visuals, state, records)
            }
        }
    }
}

internal val WarehouseFeedGradient = listOf(Color(0xFFFF9918), Color(0xFFF45A05))
internal val WarehouseFeedForeground = Color(0xFF321900)

internal data class WarehouseSummaryMetric(
    val label: String,
    val value: String,
    val note: String? = null,
    val prominent: Boolean = false,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WarehouseSectionSummary(
    card: WarehouseCard,
    metrics: List<WarehouseSummaryMetric>,
    modifier: Modifier = Modifier,
    note: String? = null,
) {
    val visuals = card.visuals()
    val gradient = remember(visuals.gradient) { visuals.gradient?.let { Brush.linearGradient(it) } }
    val fill = if (gradient == null) Modifier.background(fermaColors.card) else Modifier.background(gradient)
    val foreground = if (card == WarehouseCard.FEED) WarehouseFeedForeground else visuals.foreground
    val labelStyle = MaterialTheme.typography.labelMedium.copy(localeList = CardTextLocales)
    val noteStyle = MaterialTheme.typography.bodySmall.copy(localeList = CardTextLocales)

    Row(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .then(fill)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        WarehouseTileIcon(visuals)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = if (metrics.size == 4) 2 else 3,
            ) {
                metrics.forEach { metric ->
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Text(metric.label, style = labelStyle, color = foreground)
                        Text(
                            text = metric.value,
                            style = if (metric.prominent) MaterialTheme.typography.headlineSmall
                            else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = foreground,
                        )
                        metric.note?.let { Text(it, style = noteStyle, color = foreground) }
                    }
                }
            }
            note?.let { Text(it, style = noteStyle, color = foreground) }
        }
    }
}

@Composable
internal fun WarehouseTileIcon(visuals: WarehouseCardVisuals, small: Boolean = false) {
    val tint = if (visuals.gradient == null) fermaColors.foreground(visuals.iconTint) else visuals.iconTint
    val background = if (visuals.gradient == null) fermaColors.control else visuals.iconBackground
    Box(
        Modifier.size(if (small) 30.dp else if (visuals.isPrimary) 36.dp else 32.dp).background(background, IconShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(visuals.icon), null, Modifier.size(if (small) 17.dp else 19.dp), tint = tint)
    }
}

@Composable
internal fun WarehouseCardSize.localizedLabel(): String = stringResource(when (this) {
    WarehouseCardSize.SMALL -> R.string.warehouse_size_small
    WarehouseCardSize.MEDIUM -> R.string.warehouse_size_medium
    WarehouseCardSize.LARGE -> R.string.warehouse_size_large
})

@Composable
private fun BoxScope.WarehouseEditButtons(
    size: WarehouseCardSize,
    label: String,
    enabled: Boolean,
    onHide: () -> Unit,
    onResize: () -> Unit,
) {
    val sizeLabel = size.localizedLabel()
    val compact = size == WarehouseCardSize.SMALL
    val hideInteraction = remember { MutableInteractionSource() }
    val resizeInteraction = remember { MutableInteractionSource() }
    val feedback = ripple(bounded = false, color = white)
    Box(
        Modifier.align(Alignment.TopStart).offset((-12).dp, (-4).dp)
            .size(48.dp)
            .clickable(
                interactionSource = hideInteraction, indication = null,
                enabled = enabled, role = Role.Button, onClick = onHide,
            ),
        contentAlignment = Alignment.TopStart,
    ) {
        Icon(
            Icons.Default.Remove,
            stringResource(R.string.warehouse_cards_hide_named, label),
            Modifier.size(26.dp).then(EditButtonBackground)
                .indication(hideInteraction, feedback).padding(5.dp),
            tint = white,
        )
    }
    Box(
        Modifier.align(Alignment.BottomEnd).offset(12.dp, 12.dp)
            .size(if (compact) 40.dp else 48.dp)
            .semantics { stateDescription = sizeLabel }
            .clickable(
                interactionSource = resizeInteraction, indication = null,
                enabled = enabled, role = Role.Button, onClick = onResize,
            ),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Icon(
            if (size == WarehouseCardSize.LARGE) Icons.Default.CloseFullscreen else Icons.Default.OpenInFull,
            stringResource(R.string.warehouse_cards_resize, label),
            Modifier.size(26.dp).then(EditButtonBackground)
                .indication(resizeInteraction, feedback).padding(4.dp),
            tint = white,
        )
    }
}

@Composable
internal fun WarehouseCard.localizedWarehouseLabel(): String = stringResource(visuals().title)

internal data class WarehouseCardVisuals(
    @StringRes val title: Int,
    @DrawableRes val icon: Int,
    @StringRes val subtitle: Int? = null,
    val gradient: List<Color>? = null,
    val isPrimary: Boolean = false,
    val iconTint: Color = if (isPrimary) white else marengo,
    val iconBackground: Color = if (gradient != null) white.copy(alpha = 0.22f) else gray_6,
) {
    val foreground: Color @Composable get() = when {
        isPrimary -> white
        gradient != null -> black_2
        else -> fermaColors.text
    }
    val shadowColor: Color get() = gradient?.last() ?: black_2
}

private fun WarehouseCard.visuals(): WarehouseCardVisuals = when (this) {
    WarehouseCard.CALENDAR -> WarehouseCardVisuals(
        R.string.warehouse_cards_calendar, DesingR.drawable.baseline_calendar_month_24,
    )
    WarehouseCard.PRODUCTION -> WarehouseCardVisuals(
        R.string.add_screen_title2, R.drawable.icon_add_product,
        R.string.warehouse_count_positions,
        gradient = listOf(Color(0xFF13B76B), Color(0xFF059669)),
        isPrimary = true,
    )
    WarehouseCard.FEED -> WarehouseCardVisuals(
        R.string.warehouse_cards_feed, R.drawable.wheat_24dp_000000_fill0_wght400_grad0_opsz24,
        R.string.warehouse_count_feed_entries,
        gradient = listOf(Color(0xFFF99008), Color(0xFFD84300)),
        isPrimary = true,
    )
    WarehouseCard.GOODS -> WarehouseCardVisuals(
        R.string.warehouse_screen_products, R.drawable.baseline_shopping_basket_24,
        R.string.warehouse_count_in_stock,
        gradient = listOf(Color(0xFF347DF7), Color(0xFF1D4ED8)),
        isPrimary = true,
    )
    WarehouseCard.RECYCLING -> WarehouseCardVisuals(
        R.string.warehouse_cards_recycling, R.drawable.baseline_autorenew_24,
        R.string.warehouse_count_in_progress,
        gradient = listOf(Color(0xFF8855F4), Color(0xFF6825DB)),
        isPrimary = true,
    )
    WarehouseCard.TASKS -> WarehouseCardVisuals(
        R.string.warehouse_cards_tasks, R.drawable.outline_check_circle_24,
    )
    WarehouseCard.NOTES -> WarehouseCardVisuals(
        R.string.warehouse_cards_notes, R.drawable.baseline_sticky_note_2_24,
        R.string.warehouse_count_notes,
        gradient = listOf(Color(0xFFFFE58A), Color(0xFFFFCB16)),
        iconTint = Color(0xFF795900),
        iconBackground = white.copy(alpha = 0.38f),
    )
}
