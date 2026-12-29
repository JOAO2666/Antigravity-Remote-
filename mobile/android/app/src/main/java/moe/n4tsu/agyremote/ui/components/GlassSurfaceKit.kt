package moe.n4tsu.agyremote.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.launch
import moe.n4tsu.agyremote.R
import moe.n4tsu.agyremote.ui.components.liquid.LiquidButton
import moe.n4tsu.agyremote.ui.theme.AppColors
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import moe.n4tsu.agyremote.ui.theme.Metrics

/** Frosted translucent card surface matching AGY's Liquid Glass aesthetic. */
@Composable
fun glassCardColor(alphaOverride: Float? = null): Color {
    val c = LocalAppColors.current
    val defaultAlpha = if (c.isDark) 0.68f else 0.78f
    val base = if (c.isDark) c.surfaceContainerHigh else c.surface
    return base.copy(alpha = alphaOverride ?: defaultAlpha)
}

/** Hairline border tint matching AGY's glass rims. */
@Composable
fun glassBorderColor(): Color {
    val c = LocalAppColors.current
    return if (c.isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
}

/** Background tint for AGY Remote bottom sheets. */
@Composable
fun glassSheetBackground(): Color {
    val c = LocalAppColors.current
    return if (c.isDark) c.surfaceContainerHigh else c.surfaceContainerLow
}

/** Card surface tint inside AGY Remote bottom sheets. */
@Composable
fun glassSheetCardColor(): Color {
    val c = LocalAppColors.current
    return if (c.isDark) c.surfaceContainerHighest else c.surface
}

/** A cohesive translucent frosted glass card used across all integrated tool screens. */
@Composable
fun GlassSectionCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    alpha: Float? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val bg = glassCardColor(alpha)
    val rim = glassBorderColor()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg, shape)
            .border(0.75.dp, rim, shape)
            .then(if (onClick != null) Modifier.plainClickable(onClick = onClick) else Modifier),
        content = content,
    )
}

/** Single unified Liquid Glass top bar for full-screen tool overlays. */
@Composable
fun GlassTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backIcon: ImageVector = Icons.AutoMirrored.Outlined.ArrowBack,
    backDescription: String? = null,
    leading: (@Composable () -> Unit)? = null,
    titleContent: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = LocalAppColors.current
    val resolvedDesc = backDescription ?: stringResource(R.string.navigate_back)
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when {
            leading != null -> leading()
            onBack != null -> GlassCircleButton(
                size = Metrics.HEADER_BUTTON.dp,
                onClick = onBack,
                contentDescription = resolvedDesc,
            ) {
                Icon(
                    backIcon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = c.onSurface,
                )
            }
        }
        Box(Modifier.weight(1f)) {
            if (titleContent != null) {
                titleContent()
            } else {
                Column {
                    Text(
                        text = title,
                        style = AppType.headerBrand.copy(fontWeight = FontWeight.SemiBold, color = c.onSurface),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = AppType.smallLabel.copy(color = c.onSurfaceVariant),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = actions,
        )
    }
}

/** A glass circular header action button matching AGY's header icons. */
@Composable
fun GlassHeaderAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = LocalAppColors.current.onSurface,
    size: Dp = 38.dp,
    onClick: () -> Unit,
) {
    GlassCircleButton(
        size = size,
        onClick = onClick,
        contentDescription = contentDescription,
    ) {
        Icon(icon, null, Modifier.size(19.dp), tint = tint)
    }
}

/** Capsule button with true Liquid Glass refraction and squish feedback matching AGY's visual language. */
@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    filled: Boolean = false,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
) {
    val c = LocalAppColors.current
    val hasLiveBackdrop = LocalGlassBackdrop.current != null
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val fg = when {
        !enabled -> c.onSurfaceMuted
        filled && tint != Color.Unspecified -> Color.White
        filled -> c.onAccentFill
        else -> c.onSurface
    }
    val surfaceMod = when {
        !enabled -> Modifier
            .clip(CircleShape)
            .background(c.onSurface.copy(alpha = 0.08f), CircleShape)
        filled -> Modifier
            .clip(CircleShape)
            .background(if (tint != Color.Unspecified) tint else c.accentFill, CircleShape)
        hasLiveBackdrop -> Modifier
            .glass(CircleShape, interaction = interaction)
        else -> Modifier
            .clip(CircleShape)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    if (c.isDark) {
                        listOf(Color.White.copy(alpha = 0.14f), Color(0xFF1B2428).copy(alpha = 0.42f))
                    } else {
                        listOf(Color.White.copy(alpha = 0.80f), Color(0xFFEFF6F4).copy(alpha = 0.62f))
                    },
                ),
                CircleShape,
            )
            .border(
                0.85.dp,
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    if (c.isDark) {
                        listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f))
                    } else {
                        listOf(Color.White.copy(alpha = 0.92f), Color.Black.copy(alpha = 0.09f))
                    },
                ),
                CircleShape,
            )
    }
    Row(
        modifier = modifier
            .heightIn(min = 38.dp)
            .liquidSquish(enabled)
            .then(surfaceMod)
            .then(
                if (enabled) {
                    Modifier.clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
                } else Modifier,
            )
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(16.dp), tint = fg)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = AppType.sans(13.5f, FontWeight.SemiBold, fg),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Slim frosted search capsule matching AGY's `SearchField`. */
@Composable
fun GlassSearchBar(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalAppColors.current
    val rim = glassBorderColor()
    Row(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(c.onSurface.copy(alpha = if (c.isDark) 0.09f else 0.06f), RoundedCornerShape(14.dp))
            .border(0.75.dp, rim, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = c.onSurfaceVariant)
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(placeholder, style = AppType.sans(15.5f, color = c.onSurfaceVariant), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = AppType.sans(15.5f, color = c.onSurface),
                cursorBrush = SolidColor(c.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = stringResource(R.string.clear_search),
                modifier = Modifier.size(18.dp).plainClickable { onQueryChange("") },
                tint = c.onSurfaceMuted,
            )
        }
    }
}

/** Reserve room for the title even with large font scales or a long localized action. */
@Composable
internal fun GlassDoneButton(label: String, onDone: () -> Unit) {
    val c = LocalAppColors.current
    val style = AppType.sans(16f, FontWeight.Medium, c.onSurface)
    val measured = rememberTextMeasurer().measure(label, style, maxLines = 1).size
    val compact = with(LocalDensity.current) { measured.width > 96.dp.roundToPx() || measured.height > 32.dp.roundToPx() }
    if (compact) {
        GlassCircleButton(44.dp, onDone, contentDescription = label) {
            Icon(Icons.Outlined.Check, null, Modifier.size(24.dp), tint = c.connectedGreen)
        }
    } else {
        LiquidButton(
            onClick = onDone,
            backdrop = rememberGlassBackdrop(),
            height = 40.dp,
            surfaceColor = if (c.isDark) Color(0xFF1B2023).copy(alpha = 0.34f) else Color.White.copy(alpha = 0.38f),
        ) {
            Text(label, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Unified AGY modal sheet header bar with glass leading action, centered title, and Done pill. */
@Composable
fun GlassModalHeader(
    title: String,
    subtitle: String? = null,
    onDone: () -> Unit,
    doneLabel: String = stringResource(R.string.done),
    pageBack: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val c = LocalAppColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (pageBack != null) {
            GlassCircleButton(40.dp, pageBack, contentDescription = stringResource(R.string.navigate_back)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, Modifier.size(21.dp), tint = c.onSurface)
            }
        } else leading?.invoke()
        Column(
            Modifier.weight(1f),
            horizontalAlignment = if (leading != null) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            Text(
                text = title,
                textAlign = if (leading != null) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
                style = AppType.sans(17f, FontWeight.SemiBold, c.onSurface),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    textAlign = if (leading != null) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
                    style = AppType.sans(12f, color = c.onSurfaceVariant),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (pageBack == null) GlassDoneButton(doneLabel, onDone) else leading?.invoke()
    }
}

/** Drop-in modal bottom sheet matching AGY's `AppSheet` shape, grabber, and frosted backdrop. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassToolModalSheet(
    onDismiss: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    securePolicy: SecureFlagPolicy = SecureFlagPolicy.Inherit,
    gesturesEnabled: Boolean = true,
    shouldDismissOnBackPress: Boolean = true,
    fillHeight: Boolean = false,
    embedded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (embedded) {
        Column(Modifier.fillMaxWidth(), content = content)
        return
    }
    val bg = glassSheetBackground()
    val c = LocalAppColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = gesturesEnabled,
        properties = ModalBottomSheetProperties(
            securePolicy = securePolicy,
            shouldDismissOnBackPress = shouldDismissOnBackPress,
        ),
        containerColor = bg,
        modifier = Modifier.statusBarsPadding().padding(top = 10.dp),
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 8.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 5.dp)
                    .background(c.onSurfaceMuted.copy(alpha = 0.5f), RoundedCornerShape(50)),
            )
        },
    ) {
        ProvideGlass(null) {
            Box(Modifier.fillMaxWidth().then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)) {
                Box(Modifier.matchParentSize().glassSource().background(bg))
                AppMenuHost(Modifier.fillMaxWidth().then(if (fillHeight) Modifier.fillMaxHeight() else Modifier), base = bg) {
                    Column(
                        Modifier.fillMaxWidth().then(if (fillHeight) Modifier.fillMaxHeight() else Modifier),
                        content = content,
                    )
                }
            }
        }
    }
}
