package moe.n4tsu.agyremote.ui.chat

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
    val prompt = remember(vm.homePromptIndex, vm.userDisplayName, isPt) {
        HomePrompts.resolve(vm.homePromptIndex, vm.userDisplayName, isPt)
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
    val headlineSize by animateFloatAsState(if (keyboardUp) 24f else 30f, Motion.inputMorph(), label = "headlineSize")
    val headlineLineHeight by animateFloatAsState(if (keyboardUp) 30f else 36f, Motion.inputMorph(), label = "headlineLine")
    AnimatedVisibility(
        draftEmpty, modifier,
        enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 40 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 40 },
    ) {
        Column(
            Modifier.clipToBounds().padding(start = 28.dp, end = 28.dp, bottom = bottomPad),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            Column(
                Modifier.graphicsLayer {
                    val e = entered.value
                    alpha = e
                    translationY = (1f - e) * 14.dp.toPx()
                },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        androidx.compose.material.icons.Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = c.connectedGreen,
                    )
                    Text(
                        text = prompt.greeting,
                        style = AppType.sans(20f, FontWeight.Medium).copy(brush = greetingBrush),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = prompt.headline,
                    maxLines = if (keyboardUp) 2 else 4,
                    overflow = TextOverflow.Ellipsis,
                    style = AppType.sans(headlineSize, FontWeight.SemiBold, c.onSurface.copy(alpha = 0.94f)).copy(
                        lineHeight = androidx.compose.ui.unit.TextUnit(headlineLineHeight, androidx.compose.ui.unit.TextUnitType.Sp),
                        letterSpacing = androidx.compose.ui.unit.TextUnit(-0.4f, androidx.compose.ui.unit.TextUnitType.Sp),
                    ),
                )
            }
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1.15f))
        }
    }
}

/**
 * Default / Accept edits / Auto / Plan / Turbo in one glass pill. The selected mode sits on a dark
 * thumb (the same in both themes) that slides between chips and shows the mode's symbol; Turbo's
 * symbol is amber since it skips approvals.
 */
@Composable
fun ModePill(modes: List<Mode>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalAppColors.current
    // iOS: tap only (no drag, no stretch). The thumb is a matched-geometry slide: it moves from where
    // it was to the selected chip's live bounds on the .pill spring (0.28 s, 0.84), while the chips
    // resize on the same spring. Everything runs in the layout phase, so no per-frame recomposition.
    val selectedIndex = modes.indexOfFirst { it.id == selected }.coerceAtLeast(0)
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
        modifier = modifier.glass(CircleShape).padding(3.dp),
        content = {
            Box(Modifier.background(thumbFill, CircleShape))
            modes.forEach { m ->
                val on = m.id == selected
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
    ) { measurables, _ ->
        val gap = 1.5.dp.roundToPx()
        val chips = measurables.drop(1).map { it.measure(androidx.compose.ui.unit.Constraints()) }
        val xs = IntArray(chips.size)
        var x = 0
        chips.forEachIndexed { i, p -> xs[i] = x; x += p.width + (if (i < chips.lastIndex) gap else 0) }
        val h = chips.maxOfOrNull { it.height } ?: 0
        val sel = shown.coerceIn(0, (chips.size - 1).coerceAtLeast(0))
        val tx = xs.getOrElse(sel) { 0 }.toFloat(); val tw = chips.getOrNull(sel)?.width?.toFloat() ?: 0f
        val t = progress.value
        val (cx, cw) = if (from[0].isNaN()) tx to tw else (from[0] + (tx - from[0]) * t) to (from[1] + (tw - from[1]) * t)
        from[2] = cx; from[3] = cw
        val thumb = measurables[0].measure(androidx.compose.ui.unit.Constraints.fixed(cw.toInt().coerceAtLeast(0), h))
        layout(x, h) {
            thumb.placeRelative(cx.toInt(), 0)
            chips.forEachIndexed { i, p -> p.placeRelative(xs[i], 0) }
        }
    }
}
