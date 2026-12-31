package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.fermacompose2.R

private const val ActionsTitle = "Действия с кормом"
private val ActionBand: Color @Composable get() = fermaColors.pick(Color(0xFFF4F6F7), fermaColors.control)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedActions(batch: FeedBatch, vm: FeedViewModel, give: () -> Unit) {
    var expanded by remember(batch.id) { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }, enabled = !vm.busy) {
        Icon(Icons.Outlined.Settings, ActionsTitle, Modifier.size(22.dp))
    }
    if (!expanded) return

    val close = { expanded = false }
    val available = batch.remaining > 0
    val isMix = batch.ingredients.map { it.input.key }.distinct().size > 1
    val schedule = batch.plan?.takeIf { it.automatic }
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        sheetMaxWidth = 560.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = fermaColors.card,
        contentColor = FeedInk,
        scrimColor = Color.Black.copy(alpha = .38f),
        dragHandle = {
            Spacer(Modifier.padding(vertical = 13.dp).size(28.dp, 4.dp)
                .background(fermaColors.pick(Color(0xFF444444), fermaColors.inactive), RoundedCornerShape(2.dp)))
        }
    ) {
        // The modal already draws its scrim over the feed details dialog.
        val sheetWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { sheetWindow?.setDimAmount(0f) }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(ActionsTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, lineHeight = 26.sp)
            IconButton(onClick = close) {
                Icon(Icons.Outlined.Close, "Закрыть", Modifier.size(21.dp))
            }
        }
        HorizontalDivider(color = FeedLine)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
            if (available) {
                ActionRow("Покормить", "Выдать корм сейчас", ImageVector.vectorResource(R.drawable.feed_bowl),
                    FeedGreen, FeedKind.Own.surface) { close(); give() }
                ActionDivider()
            }
            ActionRow("Изменить корм", if (isMix) "Состав и вес кормосмеси" else "Продукт и вес",
                Icons.Outlined.Edit, fermaColors.pick(Color(0xFF255DE0), FeedKind.Buy.tint),
                fermaColors.pick(Color(0xFFE7F1FF), FeedKind.Buy.surface)) {
                close()
                vm.open(FeedAction.EDIT_RECIPE, batch)
            }
            if (available) {
                ActionDivider()
                when {
                    schedule == null -> ActionRow("Приостановить выдачу", "Установлен ручной режим",
                        Icons.Outlined.PauseCircleOutline, fermaColors.pick(Color(0xFF74818C), fermaColors.inactive),
                        ActionBand, onClick = null)
                    schedule.paused -> ActionRow("Возобновить выдачу", "Вернуть прежнее расписание",
                        Icons.Outlined.PlayCircleOutline, FeedGreen, FeedKind.Own.surface) {
                        close()
                        vm.savePlan(batch.id, schedule.copy(paused = false))
                    }
                    else -> ActionRow("Приостановить выдачу", "Остановить выдачу по расписанию",
                        Icons.Outlined.PauseCircleOutline, fermaColors.pick(Color(0xFF7042CC), FeedKind.Time.tint),
                        fermaColors.pick(Color(0xFFF1EBFF), FeedKind.Time.surface)) {
                        close()
                        vm.savePlan(batch.id, schedule.copy(paused = true))
                    }
                }
            }
            if (batch.ingredients.isNotEmpty()) {
                ActionDivider()
                ActionRow("Приготовить повторно", "Создать партию по этому рецепту",
                    ImageVector.vectorResource(R.drawable.feed_repeat), fermaColors.pick(Color(0xFF008F85), FeedGreen),
                    fermaColors.pick(Color(0xFFDEF6F4), FeedKind.Own.surface)) {
                    close()
                    vm.open(FeedAction.RECIPE, batch)
                }
            }
            Spacer(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(8.dp).background(ActionBand))
            if (available) {
                ActionRow("Утилизировать", "Списать остаток в утиль", Icons.Outlined.Inventory2,
                    FeedOrange, FeedKind.Mix.surface) {
                    close()
                    vm.open(FeedAction.DISPOSE, batch)
                }
                ActionDivider()
            }
            ActionRow("Удалить", "Отменить выдачи и вернуть сырьё", Icons.Outlined.DeleteOutline,
                fermaColors.pick(Color(0xFFC32034), fermaColors.error), FeedKind.Error.surface, destructive = true) {
                close()
                vm.open(FeedAction.DELETE, batch)
            }
        }
        FeedButton("Закрыть", Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            outlined = true, onClick = close)
    }
}

@Composable
private fun ActionDivider() {
    HorizontalDivider(Modifier.padding(start = 67.dp, end = 16.dp), color = FeedLine)
}

@Composable
private fun ActionRow(
    title: String, subtitle: String, icon: ImageVector, tint: Color, surface: Color,
    destructive: Boolean = false, onClick: (() -> Unit)?
) {
    val enabled = onClick != null
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button) { onClick?.invoke() }
        .heightIn(min = 67.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Box(Modifier.size(38.dp).background(surface, RoundedCornerShape(12.dp)), Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = tint)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.ExtraBold, color = if (destructive || !enabled) tint else FeedInk)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, fontSize = 13.sp,
                lineHeight = 20.sp, color = FeedMuted)
        }
        if (enabled) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp),
            tint = if (destructive) tint else FeedMuted)
    }
}
