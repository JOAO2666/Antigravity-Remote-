package com.androidworkspace.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.androidworkspace.chat.StreamJsonManager
import com.androidworkspace.ui.i18n.t
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalReducedMotion
import moe.n4tsu.agyremote.R
import moe.n4tsu.agyremote.ui.components.glass
import moe.n4tsu.agyremote.ui.components.glassBorderColor
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

/**
 * Full-screen Liquid Glass transition overlay shown while switching
 * between AI engines (Agya, OpenCode, Codex), featuring the brand mark.
 */
@Composable
fun EngineSwitchingOverlay(
    switchState: StreamJsonManager.EngineSwitchState,
    modifier: Modifier = Modifier
) {
    val c = LocalAppColors.current
    val reducedMotion = LocalReducedMotion.current
    val fadeSpec = AgyMotion.effectsDefaultSpec<Float>(reducedMotion)

    AnimatedVisibility(
        visible = switchState.isSwitching,
        enter = fadeIn(animationSpec = fadeSpec),
        exit = fadeOut(animationSpec = fadeSpec),
        modifier = modifier.fillMaxSize()
    ) {
        val logoScale = if (reducedMotion) {
            1f
        } else {
            val infiniteTransition = rememberInfiniteTransition(label = "aw_engine_switch_pulse")
            infiniteTransition.animateFloat(
                initialValue = 0.96f,
                targetValue = 1.05f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "aw_logo_scale"
            ).value
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (c.isDark) 0.56f else 0.34f))
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent()
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val cardShape = RoundedCornerShape(32.dp)
            Column(
                modifier = Modifier
                    .padding(horizontal = 32.dp)
                    .clip(cardShape)
                    .glass(cardShape)
                    .background(if (c.isDark) c.surfaceContainerHigh.copy(alpha = 0.72f) else c.surface.copy(alpha = 0.86f), cardShape)
                    .border(0.75.dp, glassBorderColor(), cardShape)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = 32.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .graphicsLayer {
                            if (!reducedMotion) {
                                scaleX = logoScale
                                scaleY = logoScale
                            }
                        }
                        .clip(RoundedCornerShape(24.dp))
                        .background(c.primary.copy(alpha = if (c.isDark) 0.18f else 0.12f))
                        .border(0.75.dp, c.primary.copy(alpha = 0.28f), RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val target = switchState.targetEngine
                    if (target != null) {
                        EngineLogo(engine = target, size = 56.dp, contentDescription = null)
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.ic_agya_logo),
                            contentDescription = null,
                            modifier = Modifier.size(56.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = t("Switching Engine", "Alternando motor"),
                    style = AppType.sans(20f, FontWeight.SemiBold, c.onSurface)
                )

                switchState.targetEngine?.let { engine ->
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.onSurface.copy(alpha = if (c.isDark) 0.12f else 0.08f))
                            .border(0.75.dp, glassBorderColor(), CircleShape)
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = engine.displayName,
                            style = AppType.sans(13f, FontWeight.SemiBold, c.onSurface)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LoadingMorphIndicator(size = 20.dp, contentDescription = null)
                    Text(
                        text = switchState.statusLabel.ifBlank { t("Preparing runtime...", "Preparando ambiente...") },
                        style = AppType.sans(14f, color = c.onSurfaceVariant),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

