package moe.n4tsu.agyremote.ui.chat

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.sp
import moe.n4tsu.agyremote.R
import moe.n4tsu.agyremote.ui.components.LiquidSegmented
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.n4tsu.agyremote.net.Mode
import kotlin.math.roundToInt
import moe.n4tsu.agyremote.state.WorkspaceViewModel
import moe.n4tsu.agyremote.ui.components.glass
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import moe.n4tsu.agyremote.ui.theme.Motion
import moe.n4tsu.agyremote.ui.workspace.modeIcon
import moe.n4tsu.agyremote.ui.workspace.glyph
import moe.n4tsu.agyremote.ui.workspace.stackLabel

/**
 * Empty chat (spec 5.1): Gemini-style personalized greeting and inspiring headline.
 * Folder/workspace navigation and chat history live in the menu drawer.
 */
@Composable
fun ZeroStateView(
    vm: WorkspaceViewModel,
    draftEmpty: Boolean,
    @Suppress("UNUSED_PARAMETER") onProject: () -> Unit,
    modifier: Modifier = Modifier,
    keyboardUp: Boolean = false,
) {
    val c = LocalAppColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val entered = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entered.animateTo(1f, Motion.spring(0.52f, 0.92f)) }
    val isPt = remember(context, vm.appLanguage) {
        com.androidworkspace.ui.i18n.AppLocalization.isPortuguese(context)
    }
    val name = remember(vm.userDisplayName) {
        HomePrompts.formatShortDisplayName(
            vm.userDisplayName?.takeIf { com.androidworkspace.runtime.AccountProfileResolver.isValidAccountDisplayName(it) }
        )
    }
    val prompt = remember(vm.homePromptIndex, isPt) { HomePrompts.resolve(vm.homePromptIndex, null, isPt) }
    val greetingFont = remember {
        FontFamily(Font(R.font.product_sans_regular), Font(R.font.product_sans_bold, FontWeight.Bold))
    }
    val greetingBrush = remember(c.isDark, c.connectedGreen) {
        androidx.compose.ui.graphics.Brush.linearGradient(
            if (c.isDark) {
                listOf(c.connectedGreen, moe.n4tsu.agyremote.ui.theme.Brand.mint, Color(0xFFA7F3D0))
            } else {
                listOf(c.connectedGreen, Color(0xFF0F766E), Color(0xFF10B981))
            }
        )
    }
    val bottomPad by animateDpAsState(if (keyboardUp) 10.dp else 22.dp, Motion.inputMorph(), label = "zeroBottom")
    val headlineSize by animateFloatAsState(if (keyboardUp) 25f else 32f, Motion.inputMorph(), label = "headlineSize")
    val headlineLineHeight by animateFloatAsState(if (keyboardUp) 30f else 38f, Motion.inputMorph(), label = "headlineLine")
    AnimatedVisibility(
        draftEmpty, modifier,
        enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 40 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 40 },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().clipToBounds().padding(horizontal = 20.dp)
            .padding(bottom = bottomPad), contentAlignment = Alignment.Center) {
            val compact = maxHeight.value < 155f * LocalDensity.current.fontScale
            val maxSp = maxHeight.value / LocalDensity.current.fontScale
            val titleSp = minOf(headlineSize, maxSp / 4.2f).coerceAtLeast(11f)
            val nameSp = minOf(22f, titleSp * 0.85f)
            Column(
                Modifier.fillMaxWidth().graphicsLayer {
                    alpha = entered.value
                    translationY = (1f - entered.value) * 14.dp.toPx()
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 10.dp),
            ) {
                Text(
                    text = prompt.headline, textAlign = TextAlign.Center,
                    maxLines = if (keyboardUp || compact) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                    style = AppType.sans(titleSp, FontWeight.Bold, c.onSurface).copy(
                        fontFamily = greetingFont,
                        lineBreak = LineBreak.Heading,
                        lineHeight = minOf(headlineLineHeight, titleSp * 1.18f).sp,
                        letterSpacing = (-0.022f * titleSp).sp,
                    ),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(androidx.compose.material.icons.Icons.Outlined.AutoAwesome, null,
                        Modifier.size(if (compact) 14.dp else 18.dp), tint = c.connectedGreen)
                    Text(
                        text = name ?: prompt.greeting, textAlign = TextAlign.Center,
                        style = AppType.sans(nameSp, FontWeight.Bold).copy(
                            fontFamily = greetingFont, brush = greetingBrush, letterSpacing = (-0.25).sp,
                        ),
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

internal fun modeAt(x: Float, edges: IntArray, width: Int, rtl: Boolean): Int {
    val logical = if (rtl) width - x else x
    return edges.indexOfFirst { logical < it }.takeIf { it >= 0 } ?: edges.lastIndex
}

/**
 * Default / Accept edits / Auto / Plan / Turbo in one glass pill. The selected mode sits on a dark
 * thumb (the same in both themes) that slides between chips and shows the mode's symbol; Turbo's
 * symbol is amber since it skips approvals.
 */
@Composable
fun ModePill(modes: List<Mode>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalAppColors.current
    if (modes.isEmpty()) return
    // Hit-test the measured labels, not five equal widths. Freeze boundaries under
    // the pointer so the expanding active icon cannot oscillate between neighbours.
    val ids = modes.map { it.id }
    val bounds = remember(ids) { IntArray(ids.size) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val commit by rememberUpdatedState(onSelect)
    val current by rememberUpdatedState(selected)
    var preview by remember(ids) { mutableStateOf<Int?>(null) }
    val selectedIndex = preview ?: ids.indexOf(selected).coerceAtLeast(0)
    val stretch = animateFloatAsState(if (preview != null) 1.055f else 1f, Motion.segmented(), label = "modeStretch")
    val feedback = androidx.compose.ui.platform.LocalHapticFeedback.current
    val drag = Modifier.pointerInput(ids, rtl) {
        var targets = bounds
        fun update(x: Float) {
            val next = modeAt(x, targets, size.width, rtl)
            if (preview != next) {
                if (preview != null) feedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                preview = next
            }
        }
        try {
            detectHorizontalDragGestures(
                onDragStart = { targets = bounds.copyOf(); update(it.x) },
                onHorizontalDrag = { change, _ -> change.consume(); update(change.position.x) },
                onDragCancel = { preview = null },
                onDragEnd = {
                    val chosen = preview?.let(ids::get)
                    preview = null
                    // In particular, do not enable Turbo just because a finger passes over it.
                    if (chosen != null && chosen != current) commit(chosen)
                },
            )
        } finally { preview = null }
    }
    val progress = remember { Animatable(1f) }
    val from = remember { floatArrayOf(Float.NaN, 0f, 0f, 0f) } // start x, start w, last x, last w
    var shown by remember { mutableStateOf(selectedIndex) }
    LaunchedEffect(selectedIndex) {
        if (shown == selectedIndex) return@LaunchedEffect
        from[0] = from[2]; from[1] = from[3]
        shown = selectedIndex
        progress.snapTo(0f)
        progress.animateTo(1f, Motion.segmented())
    }
    val thumbFill = Color.Black.copy(alpha = 0.86f)
    Layout(
        modifier = modifier.glass(CircleShape).padding(3.dp).then(drag),
        content = {
            Box(Modifier.graphicsLayer { scaleX = stretch.value; scaleY = stretch.value }.background(thumbFill, CircleShape))
            modes.forEachIndexed { index, m ->
                val on = index == selectedIndex
                // Read in layout / draw only, so the slide doesn't recompose the chips every frame.
                val pad = animateDpAsState(if (on) 10.5.dp else 8.5.dp, Motion.segmented(), label = "pad")
                val shownIcon = androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, Motion.segmented(), label = "icon")
                val ink = androidx.compose.animation.animateColorAsState(if (on) Color.White else c.onSurface.copy(alpha = 0.84f), Motion.segmented(), label = "ink")
                Row(
                    Modifier.height(28.dp).plainClickable { if (!on) onSelect(m.id) }
                        .layout { measurable, constraints ->
                            val px = pad.value.roundToPx()
                            val p = measurable.measure(constraints.offset(-2 * px, 0))
                            layout(p.width + 2 * px, p.height) { p.placeRelative(px, 0) }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The symbol shows only on the selected mode, fading in as the chip widens. It stays
                    // composed (alpha 0, zero width) so a switch never composes new content mid-slide.
                    Icon(
                        modeIcon(m.id), null,
                        Modifier
                            .layout { measurable, constraints ->
                                val f = shownIcon.value
                                val p = measurable.measure(constraints)
                                val w = ((p.width + 4.dp.roundToPx()) * f).roundToInt()
                                layout(w, p.height) { p.placeRelative(0, 0) }
                            }
                            .graphicsLayer { alpha = shownIcon.value; clip = false }
                            .size(11.dp),
                        tint = if (m.id == "turbo") c.warningAmber else Color.White,
                    )
                    androidx.compose.foundation.text.BasicText(m.name, style = AppType.sans(12.4f, if (on) FontWeight.Medium else FontWeight.Normal), maxLines = 1, softWrap = false, color = { ink.value })
                }
            }
        },
    ) { measurables, constraints ->
        val gap = 1.5.dp.roundToPx()
        val chips = measurables.drop(1).map { it.measure(androidx.compose.ui.unit.Constraints()) }
        val xs = IntArray(chips.size)
        var x = 0
        chips.forEachIndexed { i, p -> xs[i] = x; x += p.width + (if (i < chips.lastIndex) gap else 0) }
        val width = x.coerceIn(constraints.minWidth, constraints.maxWidth)
        val scale = (width.toFloat() / x.coerceAtLeast(1)).coerceAtMost(1f)
        val inset = (width - x * scale) / 2f
        for (i in chips.indices) bounds[i] = (inset + (xs[i] + chips[i].width + gap / 2f) * scale).roundToInt()
        val h = chips.maxOfOrNull { it.height } ?: 0
        val sel = shown.coerceIn(0, (chips.size - 1).coerceAtLeast(0))
        val tx = inset + xs[sel] * scale; val tw = chips[sel].width * scale
        val t = progress.value
        val (cx, cw) = if (from[0].isNaN()) tx to tw else (from[0] + (tx - from[0]) * t) to (from[1] + (tw - from[1]) * t)
        from[2] = cx; from[3] = cw
        val thumb = measurables[0].measure(androidx.compose.ui.unit.Constraints.fixed(cw.toInt().coerceAtLeast(0), h))
        layout(width, h) {
            thumb.placeRelative(cx.toInt(), 0)
            chips.forEachIndexed { i, p ->
                p.placeRelativeWithLayer((inset + xs[i] * scale - p.width * (1 - scale) / 2).roundToInt(), 0) {
                    scaleX = scale
                }
            }
        }
    }
}
