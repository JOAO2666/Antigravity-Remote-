package moe.n4tsu.agyremote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import moe.n4tsu.agyremote.ui.effects.AmbientBackdrop
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

/**
 * Full-screen Liquid Glass wrapper for local WorkSpace tool screens (Terminal, Workspaces, To-Do,
 * Local Setup, Multi-Engine Hub, Diagnostics) so they share AGY Remote's ambient backdrop,
 * glass navigation buttons, and header typography.
 */
@Composable
fun GlassScreenShell(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    showHeader: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val c = LocalAppColors.current
    val haze = remember { HazeState() }
    val baseScheme = androidx.compose.material3.MaterialTheme.colorScheme
    val glassScheme = remember(baseScheme, c) {
        baseScheme.copy(
            background = Color.Transparent,
            surface = Color.Transparent,
            surfaceContainerLowest = glassColor(c, 0.50f, 0.62f),
            surfaceContainerLow = glassColor(c, 0.60f, 0.72f),
            surfaceContainer = glassColor(c, 0.70f, 0.80f),
            surfaceContainerHigh = glassColor(c, 0.78f, 0.88f),
            surfaceContainerHighest = glassColor(c, 0.86f, 0.94f),
            outlineVariant = if (c.isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f),
        )
    }
    ProvideGlass(haze) {
        Box(Modifier.fillMaxSize().background(c.surface)) {
            Box(Modifier.fillMaxSize().hazeSource(haze).glassSource()) {
                AmbientBackdrop()
            }
            AppMenuHost(Modifier.fillMaxSize(), base = c.surface) {
                androidx.compose.material3.MaterialTheme(colorScheme = glassScheme) {
                    Column(Modifier.fillMaxSize()) {
                        if (showHeader) {
                            GlassTopBar(
                                title = title,
                                subtitle = subtitle,
                                onBack = onBack,
                                actions = actions,
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

private fun glassColor(c: moe.n4tsu.agyremote.ui.theme.AppColors, darkAlpha: Float, lightAlpha: Float): Color =
    if (c.isDark) c.surfaceContainerHigh.copy(alpha = darkAlpha) else c.surface.copy(alpha = lightAlpha)
