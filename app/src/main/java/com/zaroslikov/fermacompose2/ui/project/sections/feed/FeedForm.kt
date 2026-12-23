package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlin.math.roundToInt

private const val FeedSlideMillis = 280
private const val CreationPageCount = 6

internal class FeedFormPage(
    val order: Int, val title: String, val subtitle: String, val back: String, val next: String,
    val enabled: Boolean, val onBack: () -> Unit, val onNext: () -> Unit, val gap: Dp = 14.dp,
    val warning: String? = null,
    val snackbarHost: @Composable () -> Unit = {},
    val content: @Composable ColumnScope.() -> Unit
)

@Composable
internal fun FeedWizard(
    vm: FeedViewModel, page: FeedFormPage, showCreationProgress: Boolean = false, onClose: () -> Unit = { vm.open() }
) {
    FeedSheetFrame(vm.busy, page.onBack, showHandle = !showCreationProgress) {
        val focus = LocalFocusManager.current
        LaunchedEffect(page.order) { focus.clearFocus() }
        // Keep the outgoing page intact while edits to the current page update it in place.
        val current = key(page.order) { rememberUpdatedState(page) }
        if (showCreationProgress) {
            CreationHeader(current, vm.busy, onClose)
        }
        FeedPageSlide(current, Modifier.fillMaxSize()) { item ->
            FeedSheetContent(item.title, item.subtitle, vm.busy, onClose, {
                item.warning?.let { message ->
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        FeedNote(message, FeedKind.Mix)
                    }
                }
                FeedFooter(item.back, item.next, item.enabled, vm.busy, item.onBack, item.onNext)
            }, item.gap, item.snackbarHost, showHeader = !showCreationProgress) {
                vm.error?.let { ErrorText(it) }
                item.content(this)
            }
        }
    }
}

@Composable
private fun FeedPageSlide(
    current: State<FeedFormPage>, modifier: Modifier, content: @Composable (FeedFormPage) -> Unit
) {
    AnimatedContent(
        targetState = current,
        modifier = modifier.clipToBounds(),
        contentKey = { it.value.order },
        transitionSpec = {
            val direction = if (targetState.value.order > initialState.value.order)
                SlideDirection.Left else SlideDirection.Right
            (slideIntoContainer(direction, tween(FeedSlideMillis)) togetherWith
                slideOutOfContainer(direction, tween(FeedSlideMillis))).using(null)
        },
        label = "Feed wizard"
    ) { state ->
        Box {
            content(state.value)
            // A second tap must not activate a control sliding under the finger.
            if (transition.currentState != transition.targetState) {
                Spacer(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures {} })
            }
        }
    }
}

@Composable
private fun CreationHeader(current: State<FeedFormPage>, busy: Boolean, close: () -> Unit) {
    val progress by animateFloatAsState(
        targetValue = (current.value.order + 1).toFloat() / CreationPageCount,
        animationSpec = tween(FeedSlideMillis), label = "Feed creation progress"
    )
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Spacer(Modifier.align(Alignment.TopCenter).padding(top = 17.dp)
            .size(28.dp, 4.dp).background(Color(0xFF414644), CircleShape))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
            FeedPageSlide(current, Modifier.weight(1f)) { page ->
                Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
                    Text(page.title, style = MaterialTheme.typography.titleLarge, fontSize = 19.sp,
                        lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold)
                    Text(page.subtitle, style = MaterialTheme.typography.bodySmall, fontSize = 13.sp,
                        lineHeight = 20.sp, color = FeedMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                IconButton(onClick = close, enabled = !busy, modifier = Modifier.size(48.dp).offset(x = 6.dp)) {
                    Icon(Icons.Outlined.Close, "Закрыть", Modifier.size(24.dp).offset(y = 10.dp))
                }
                Text("${(progress * 100).roundToInt()} %", style = MaterialTheme.typography.labelLarge,
                    fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold, color = FeedGreen)
            }
        }
    }
    val green = Color(0xFF00996E)
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(20.dp), Alignment.CenterEnd) {
        FeedBar(progress, green, track = Color(0xFFE5EDEA))
        if (progress >= 1f) {
            Icon(Icons.Outlined.Check, null, Modifier.size(20.dp).shadow(2.dp, CircleShape)
                .background(Color.White, CircleShape).padding(2.dp)
                .background(green, CircleShape).padding(2.dp), tint = Color.White)
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
private fun FeedSheetHeader(
    title: String, subtitle: String, busy: Boolean, close: () -> Unit, compactHeader: Boolean = false
) {
    val titleSize = when {
        !compactHeader -> 20.sp
        LocalDensity.current.fontScale >= 1.5f -> 17.sp
        else -> 19.sp
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp,
        top = if (compactHeader) 0.dp else 10.dp, bottom = if (compactHeader) 4.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontSize = titleSize, lineHeight = 26.sp,
                fontWeight = FontWeight.ExtraBold)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = FeedMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = close, enabled = !busy) {
            Icon(Icons.Outlined.Close, "Закрыть", Modifier.size(21.dp))
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth()) else HorizontalDivider(color = FeedLine)
}

@Composable
internal fun FeedSheet(
    title: String, subtitle: String, busy: Boolean, close: () -> Unit, back: () -> Unit,
    footer: @Composable () -> Unit, gap: Dp = 14.dp, compactHeader: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    FeedSheetFrame(busy, back) {
        FeedSheetContent(title, subtitle, busy, close, footer, gap, compactHeader = compactHeader, content = content)
    }
}

@Composable
private fun FeedSheetFrame(
    busy: Boolean, back: () -> Unit, showHandle: Boolean = true, content: @Composable () -> Unit
) {
    Dialog(onDismissRequest = { if (!busy) back() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().statusBarsPadding().imePadding(), Alignment.BottomCenter) {
            Surface(Modifier.widthIn(max = 560.dp).fillMaxSize(), color = Color.White, contentColor = FeedInk,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
                Column(Modifier.navigationBarsPadding()) {
                    if (showHandle) Spacer(Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp, bottom = 8.dp)
                        .size(32.dp, 4.dp).background(Color(0xFF414644), RoundedCornerShape(2.dp)))
                    content()
                }
            }
        }
    }
}

@Composable
private fun FeedSheetContent(
    title: String, subtitle: String, busy: Boolean, close: () -> Unit,
    footer: @Composable () -> Unit, gap: Dp, snackbarHost: @Composable () -> Unit = {},
    showHeader: Boolean = true, compactHeader: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        if (showHeader) FeedSheetHeader(title, subtitle, busy, close, compactHeader)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(gap), content = content)
            snackbarHost()
        }
        footer()
    }
}

@Composable
internal fun FeedFooter(
    back: String, next: String, enabled: Boolean, busy: Boolean, onBack: () -> Unit, onNext: () -> Unit,
    destructive: Boolean = false
) {
    HorizontalDivider(color = FeedLine)
    val modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
    if (destructive && LocalDensity.current.fontScale >= 1.5f) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FeedButton(back, Modifier.fillMaxWidth(), !busy, outlined = true, onClick = onBack)
            if (next.isNotEmpty()) FeedButton(next, Modifier.fillMaxWidth(), enabled && !busy,
                destructive = true, onClick = onNext)
        }
    } else Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FeedButton(back, Modifier.weight(if (next.isEmpty()) 1f else .38f), !busy, outlined = true, onClick = onBack)
        if (next.isNotEmpty()) FeedButton(next, Modifier.weight(.62f), enabled && !busy,
            destructive = destructive, onClick = onNext)
    }
}

@Composable
internal fun FeedButton(
    text: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    outlined: Boolean = false, destructive: Boolean = false, onClick: () -> Unit
) {
    val fill = when {
        !enabled -> Modifier.background(Color(0xFFE2E9EA))
        outlined -> Modifier.border(1.dp, Color(0xFFB7C7C4), FeedShape)
        destructive -> Modifier.background(Color(0xFFBA3544))
        else -> Modifier.background(Brush.linearGradient(listOf(Color(0xFF008365), Color(0xFF006D53))))
    }
    Box(modifier.heightIn(min = 48.dp).clip(FeedShape).then(fill)
        .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            fontSize = 15.sp, textAlign = TextAlign.Center,
            color = if (!enabled) FeedMuted else if (outlined) FeedInk else Color.White)
    }
}

@Composable
internal fun FeedPage(
    title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (window != null) WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
        Surface(Modifier.fillMaxSize(), color = Color.White, contentColor = FeedInk) {
            Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Вернуться", Modifier.size(21.dp))
                        }
                        Text(title, Modifier.padding(horizontal = 48.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.titleMedium, fontSize = 19.sp,
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Box(Modifier.align(Alignment.CenterEnd)) { actions() }
                    }
                    HorizontalDivider(color = FeedLine)
                    content()
                }
            }
        }
    }
}
