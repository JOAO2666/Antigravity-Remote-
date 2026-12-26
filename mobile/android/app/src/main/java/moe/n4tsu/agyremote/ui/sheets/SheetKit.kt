package moe.n4tsu.agyremote.ui.sheets

import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.togetherWith
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import moe.n4tsu.agyremote.ui.components.glassSource
import moe.n4tsu.agyremote.ui.components.ProvideGlass
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.n4tsu.agyremote.R
import moe.n4tsu.agyremote.ui.components.GlassCircleButton
import moe.n4tsu.agyremote.ui.components.GlassDoneButton
import moe.n4tsu.agyremote.ui.components.glass
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

/** Sheet background and grouped-row card colours. */
object SheetColors {
    val background: Color @Composable get() = LocalAppColors.current.let { if (it.isDark) it.surfaceContainerHigh else it.surfaceContainerLow }
    val card: Color @Composable get() = LocalAppColors.current.let { if (it.isDark) it.surfaceContainerHighest else it.surface }
}

/**
 * The system sheet style with a grabber and iOS detents. By default the sheet opens at the
 * .medium detent (half height) and drags up to .large; [large] = true is a .large-only sheet
 * (Settings). The content always lays out at full height so dragging between detents only moves
 * the sheet, and a scroll inside a medium sheet grows it first. A [fitContent] picker instead
 * opens just tall enough to show the options, bounded by the space above the navigation bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    onDismiss: () -> Unit,
    large: Boolean = false,
    fitContent: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = large || fitContent)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latest = androidx.compose.runtime.rememberUpdatedState(onDismiss)
    // Closing from inside (Done, ×, picking a row) slides the sheet down first, then removes it,
    // instead of making it vanish (iOS dismiss()).
    val close: () -> Unit = remember(state) {
        { scope.launch { state.hide() }.invokeOnCompletion { latest.value() } }
    }
    // Slide down first, then run something else (e.g. present the next sheet).
    val hideThen: (() -> Unit) -> Unit = remember(state) {
        { after -> scope.launch { state.hide() }.invokeOnCompletion { after() } }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalCloseSheet provides close, LocalHideSheetThen provides hideThen) {
    ModalBottomSheet(
        onDismiss, sheetState = state, containerColor = SheetColors.background,
        // Like an iOS large sheet: keep a gap under the status bar.
        modifier = Modifier.statusBarsPadding().padding(top = 10.dp),
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        // A slim grabber close to the top edge like iOS; Material's default pads it by 22dp each side.
        dragHandle = {
            Box(Modifier.padding(top = 6.dp, bottom = 2.dp).size(width = 36.dp, height = 5.dp)
                .background(LocalAppColors.current.onSurfaceMuted.copy(alpha = 0.5f), RoundedCornerShape(50)))
        },
    ) {
        // Sheet glass refracts the sheet's own surface: a sibling layer behind the content.
        ProvideGlass(null) {
            // A large sheet keeps its full height (iOS .large detent) so pushing a short sub-page
            // or filtering a list doesn't make the sheet jump.
            val bounds = if (fitContent) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().fillMaxHeight()
            Box(bounds) {
                Box(Modifier.matchParentSize().glassSource().background(SheetColors.background))
                moe.n4tsu.agyremote.ui.components.AppMenuHost(bounds, base = SheetColors.background) {
                    Column(bounds, content = content)
                }
            }
        }
    }
    }
}

/** Hides the enclosing [AppSheet] with its slide-down animation, then dismisses it. */
val LocalCloseSheet = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

/** Hides the enclosing [AppSheet] with its animation, then runs the given block instead of dismissing. */
val LocalHideSheetThen = androidx.compose.runtime.staticCompositionLocalOf<((() -> Unit) -> Unit)?> { null }

/** The animated close of the enclosing sheet, or [fallback] outside one. */
@Composable
fun rememberCloseSheet(fallback: () -> Unit): () -> Unit = LocalCloseSheet.current ?: fallback

/**
 * Pages inside a sheet with iOS NavigationStack motion: a page pushed from the main page slides in
 * from the trailing edge while the old one slides partly out and dims; going back reverses it.
 * [isRoot] tells which page is the root (going to it is a pop).
 */
@Composable
fun <T> SheetPages(page: T, isRoot: (T) -> Boolean, pop: (T, T) -> Boolean = { _, to -> isRoot(to) }, content: @Composable ColumnScope.(T) -> Unit) {
    androidx.compose.animation.AnimatedContent(
        page,
        transitionSpec = { pageMotion(pop(initialState, targetState)) },
        label = "sheetPage",
    ) { p -> Column(Modifier.fillMaxWidth().background(SheetColors.background)) { content(p) } }
}

internal fun pageMotion(pop: Boolean): androidx.compose.animation.ContentTransform {
    val spec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(350, easing = androidx.compose.animation.core.CubicBezierEasing(0.3f, 0f, 0.15f, 1f))
    val fade = androidx.compose.animation.core.tween<Float>(300)
    return if (!pop) {
        (androidx.compose.animation.slideInHorizontally(spec) { it } togetherWith
            (androidx.compose.animation.slideOutHorizontally(spec) { -it / 3 } + androidx.compose.animation.fadeOut(fade)))
    } else {
        ((androidx.compose.animation.slideInHorizontally(spec) { -it / 3 } + androidx.compose.animation.fadeIn(fade)) togetherWith
            androidx.compose.animation.slideOutHorizontally(spec) { it })
    }.apply { targetContentZIndex = if (pop) 0f else 1f }
}

/** Sheet title bar: optional leading × or back (or refresh), centred title, optional trailing "Done". */
@Composable
fun SheetBar(
    title: String,
    onClose: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onDone: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    refreshing: Boolean = false,
) {
    val c = LocalAppColors.current
    val animatedClose = LocalCloseSheet.current
    @Suppress("NAME_SHADOWING") val onClose = onClose?.let { animatedClose ?: it }
    @Suppress("NAME_SHADOWING") val onDone = onDone?.let { animatedClose ?: it }
    val hasLeading = onBack != null || onClose != null || onRefresh != null
    val hasTrailingDone = onDone != null
    val hasTrailingRefresh = !hasTrailingDone && onRefresh != null && (onBack != null || onClose != null)
    val hasTrailing = hasTrailingDone || hasTrailingRefresh
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when {
            onBack != null -> GlassCircleButton(40.dp, onBack, contentDescription = stringResource(R.string.navigate_back)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, Modifier.size(26.dp), tint = c.onSurface)
            }
            onClose != null -> GlassCircleButton(40.dp, onClose, contentDescription = stringResource(R.string.close)) {
                Icon(Icons.Filled.Close, null, Modifier.size(19.dp), tint = c.onSurface)
            }
            onRefresh != null -> GlassCircleButton(40.dp, { if (!refreshing) onRefresh() }, contentDescription = stringResource(R.string.retry)) {
                if (refreshing) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.primary)
                } else {
                    Icon(Icons.Filled.Refresh, null, Modifier.size(19.dp), tint = c.onSurface)
                }
            }
        }
        Text(
            title,
            style = AppType.sans(17f, FontWeight.SemiBold, c.onSurface),
            textAlign = if (hasLeading) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
            modifier = Modifier.weight(1f).padding(start = if (!hasLeading) 4.dp else 0.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        when {
            hasTrailingDone -> GlassDoneButton(stringResource(R.string.done), onDone)
            hasTrailingRefresh -> GlassCircleButton(40.dp, { if (!refreshing) onRefresh() }, contentDescription = stringResource(R.string.retry)) {
                if (refreshing) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.primary)
                } else {
                    Icon(Icons.Filled.Refresh, null, Modifier.size(19.dp), tint = c.onSurface)
                }
            }
            hasLeading && !hasTrailing -> Spacer(Modifier.size(40.dp))
        }
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(text, style = AppType.sans(15f, FontWeight.SemiBold, LocalAppColors.current.onSurfaceVariant), modifier = Modifier.padding(start = 36.dp, end = 36.dp, top = 18.dp, bottom = 8.dp))
}

@Composable
fun SectionFooter(text: String) {
    Text(text, style = AppType.sans(13f, color = LocalAppColors.current.onSurfaceVariant), modifier = Modifier.padding(start = 36.dp, end = 36.dp, top = 8.dp))
}

/** An inset grouped card; rows are separated by hairlines. */
@Composable
fun Group(rows: List<@Composable () -> Unit>, inset: Dp = 60.dp) {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(24.dp)
    val glint = if (c.isDark) Color.White.copy(alpha = 0.115f) else c.connectedGreen.copy(alpha = 0.16f)
    Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(shape).background(SheetColors.card)
        .background(Brush.linearGradient(listOf(glint.copy(alpha = 0.035f), Color.Transparent)))
        .border(0.75.dp, Brush.linearGradient(listOf(glint, Color.Transparent, glint)), shape)) {
        rows.forEachIndexed { i, row ->
            row()
            if (i < rows.lastIndex) HorizontalDivider(Modifier.padding(start = inset, end = 20.dp), color = c.outlineVariant, thickness = 0.5.dp)
        }
    }
}

/** A 29 dp rounded icon tile, as in the Settings rows. */
@Composable
fun IconTile(icon: ImageVector, tint: Color = LocalAppColors.current.onSurface) {
    val c = LocalAppColors.current
    Box(Modifier.size(29.dp).background(c.onSurface.copy(alpha = 0.08f), RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(16.dp), tint = tint)
    }
}

@Composable
fun SheetRow(
    title: String,
    icon: ImageVector? = null,
    value: String? = null,
    titleColor: Color = LocalAppColors.current.onSurface,
    chevron: Boolean = false,
    minHeight: Dp = 56.dp,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = LocalAppColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = minHeight).then(if (onClick != null) Modifier.plainClickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
        else if (icon != null) { IconTile(icon, if (titleColor == c.onSurface) c.onSurface else titleColor); Spacer(Modifier.width(12.dp)) }
        if (value == null) {
            Text(
                title,
                style = AppType.sans(17f, color = titleColor),
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            androidx.compose.ui.layout.Layout(
                modifier = Modifier.weight(1f),
                content = {
                    Text(
                        title,
                        style = AppType.sans(16.5f, color = titleColor),
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        value,
                        style = AppType.sans(15.5f, color = c.onSurfaceVariant),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    )
                },
            ) { measurables, constraints ->
                val gap = 10.dp.roundToPx()
                val avail = constraints.maxWidth
                val titleMax = measurables[0].maxIntrinsicWidth(constraints.maxHeight)
                val valueMax = measurables[1].maxIntrinsicWidth(constraints.maxHeight)
                val (titleW, valueW) = if (titleMax + gap + valueMax <= avail) {
                    titleMax to valueMax
                } else {
                    val tW = minOf(titleMax, (avail * 0.56f).toInt()).coerceAtLeast(0)
                    val vW = (avail - tW - gap).coerceAtLeast(0)
                    tW to vW
                }
                val tPlaceable = measurables[0].measure(constraints.copy(minWidth = 0, maxWidth = titleW))
                val vPlaceable = measurables[1].measure(constraints.copy(minWidth = 0, maxWidth = valueW))
                val h = maxOf(tPlaceable.height, vPlaceable.height)
                layout(avail, h) {
                    tPlaceable.placeRelative(0, (h - tPlaceable.height) / 2)
                    vPlaceable.placeRelative(avail - vPlaceable.width, (h - vPlaceable.height) / 2)
                }
            }
        }
        trailing?.invoke(this)
        if (chevron) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.padding(start = 4.dp).size(20.dp), tint = c.onSurfaceVariant.copy(alpha = 0.6f))
    }
}

