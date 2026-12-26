package moe.n4tsu.agyremote.ui.dots

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.n4tsu.agyremote.state.Haptics
import moe.n4tsu.agyremote.ui.components.AccountAvatar
import moe.n4tsu.agyremote.ui.theme.Brand
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

/**
 * Animated circular Dot avatar with a Muse-style entrance reveal (elastic spring scale +
 * luminous sweeping halo ring) and a live rotating ring while the Dot is thinking.
 *
 * Supports separate tap (`onClick`) and long-press (`onLongClick`) actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DotAvatar(
    avatarPath: String?,
    displayName: String,
    size: Dp,
    modifier: Modifier = Modifier,
    isThinking: Boolean = false,
    revealKey: Any = Unit,
    showEditBadge: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val c = LocalAppColors.current
    val context = LocalContext.current

    val revealScale = remember { Animatable(1f) }
    val revealSweep = remember { Animatable(0f) }
    val revealGlow = remember { Animatable(0f) }

    LaunchedEffect(revealKey) {
        revealScale.snapTo(0.68f)
        revealSweep.snapTo(0f)
        revealGlow.snapTo(1f)
        launch {
            revealScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMediumLow),
            )
        }
        launch {
            revealSweep.animateTo(
                targetValue = 360f,
                animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing),
            )
        }
        launch {
            revealGlow.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 950, easing = FastOutSlowInEasing),
            )
        }
    }

    val spinDeg: Float
    val breathe: Float
    if (isThinking) {
        val infinite = rememberInfiniteTransition(label = "dotThinkingHalo")
        val r by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
            label = "dotHaloSpin",
        )
        val b by infinite.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.05f,
            animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "dotHaloBreathe",
        )
        spinDeg = r
        breathe = b
    } else {
        spinDeg = 0f
        breathe = 1f
    }

    val interactiveMod = if (onClick != null || onLongClick != null) {
        Modifier.combinedClickable(
            onClick = { onClick?.invoke() },
            onLongClick = onLongClick?.let { cb ->
                {
                    Haptics.light(context)
                    cb()
                }
            },
        )
    } else Modifier

    val ringColors = remember(c.isDark, c.connectedGreen) {
        listOf(
            c.connectedGreen,
            Brand.mint,
            Color(0xFF38BDF8),
            c.connectedGreen.copy(alpha = 0.25f),
            c.connectedGreen,
        )
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = revealScale.value * breathe
                scaleX = s
                scaleY = s
            }
            .then(interactiveMod),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val strokePx = (size.toPx() * 0.045f).coerceIn(2f, 5.5f)
            val glowAlpha = maxOf(revealGlow.value * 0.45f, if (isThinking) 0.35f else 0f)
            if (glowAlpha > 0.01f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(
                            c.connectedGreen.copy(alpha = glowAlpha),
                            Color.Transparent,
                        ),
                    ),
                    radius = this.size.minDimension * 0.52f,
                )
            }
            if (isThinking) {
                rotate(spinDeg) {
                    drawCircle(
                        brush = Brush.sweepGradient(ringColors),
                        radius = (this.size.minDimension - strokePx) / 2f,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
            } else {
                val subtleAlpha = if (revealGlow.value > 0.05f) 0.85f else 0.38f
                val sweep = if (revealGlow.value > 0.05f) revealSweep.value.coerceAtLeast(36f) else 360f
                drawArc(
                    brush = Brush.sweepGradient(ringColors),
                    startAngle = -90f + revealSweep.value * 0.4f,
                    sweepAngle = sweep,
                    useCenter = false,
                    alpha = subtleAlpha,
                    style = Stroke(width = (strokePx * 0.85f).coerceAtLeast(1.8f), cap = StrokeCap.Round),
                )
            }
        }

        val innerSize = (size - (size * 0.12f).coerceIn(4.dp, 12.dp))
        AccountAvatar(
            avatarPath = avatarPath,
            displayName = displayName,
            size = innerSize,
        )

        if (showEditBadge) {
            val badgeSize = (size * 0.30f).coerceIn(24.dp, 34.dp)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .size(badgeSize)
                    .clip(CircleShape)
                    .background(if (c.isDark) Color(0xFF23282C) else Color.White)
                    .border(1.dp, if (c.isDark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.10f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = null,
                    tint = c.onSurface,
                    modifier = Modifier.size(badgeSize * 0.56f),
                )
            }
        }
    }
}
