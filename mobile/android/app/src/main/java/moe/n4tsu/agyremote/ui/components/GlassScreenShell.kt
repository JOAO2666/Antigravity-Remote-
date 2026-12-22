package moe.n4tsu.agyremote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import moe.n4tsu.agyremote.R
import moe.n4tsu.agyremote.ui.effects.AmbientBackdrop
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import moe.n4tsu.agyremote.ui.theme.Metrics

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
    ProvideGlass(haze) {
        Box(Modifier.fillMaxSize().background(c.surface)) {
            Box(Modifier.fillMaxSize().hazeSource(haze).glassSource()) {
                AmbientBackdrop()
            }
            Column(Modifier.fillMaxSize()) {
                if (showHeader) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassCircleButton(
                            size = Metrics.HEADER_BUTTON.dp,
                            onClick = onBack,
                            contentDescription = stringResource(R.string.cancel),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = c.onSurface,
                            )
                        }
                        Column(Modifier.weight(1f)) {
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            content = actions,
                        )
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    content()
                }
            }
        }
    }
}
