package moe.n4tsu.agyremote.ui.dots

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import kotlin.math.cos
import kotlin.math.sin

private val hasDotsAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/**
 * Fluid emerald/teal liquid aurora inspired by Gemini/Google thinking backgrounds.
 * Animates ONLY while [isThinking] is true; smoothly settles and stops drawing frames
 * completely when the Dot delivers its response.
 */
private const val DOTS_AURORA_SRC = """
uniform float2 res;
uniform float time;
uniform float intensity;
uniform float dark;

float wave(float2 uv, float freq, float speed, float phase) {
    return 0.5 + 0.5 * sin(uv.x * freq + time * speed + phase + 0.65 * cos(uv.y * (freq * 0.7) - time * (speed * 0.8)));
}

half4 main(float2 pos) {
    float2 uv = pos / max(res, float2(1.0));
    bool night = dark > 0.5;
    float3 base = night ? float3(0.039, 0.047, 0.055) : float3(0.969, 0.980, 0.976);
    float vis = clamp(intensity, 0.0, 1.0);
    if (vis <= 0.002) {
        return half4(half3(base), 1.0);
    }

    float w1 = wave(uv, 4.2, 1.25, 0.0);
    float w2 = wave(uv.yx, 3.6, -0.95, 2.1);
    float w3 = wave(uv + float2(w1 * 0.14, w2 * 0.12), 5.0, 1.55, 4.4);

    // Moving luminous pools around top/middle/bottom so glass bubbles refract live color.
    float2 p1 = float2(0.25 + 0.30 * sin(time * 0.62), 0.24 + 0.16 * cos(time * 0.51));
    float2 p2 = float2(0.75 + 0.22 * cos(time * 0.48), 0.58 + 0.22 * sin(time * 0.67));
    float2 p3 = float2(0.45 + 0.32 * sin(time * 0.41 + 1.8), 0.84 + 0.10 * cos(time * 0.73));

    float g1 = exp(-dot(uv - p1, uv - p1) * 4.2);
    float g2 = exp(-dot(uv - p2, uv - p2) * 3.8);
    float g3 = exp(-dot(uv - p3, uv - p3) * 4.6);

    float3 emerald = float3(0.082, 0.722, 0.451);
    float3 mint = float3(0.247, 0.878, 0.737);
    float3 azure = float3(0.169, 0.569, 0.941);

    float3 glow = emerald * (g1 * 0.85 + 0.15 * w1)
                + mint * (g2 * 0.70 + 0.18 * w2)
                + azure * (g3 * 0.55 + 0.12 * w3);

    float strength = night ? 0.52 * vis : 0.26 * vis;
    float3 rgb = night ? (base + glow * strength) : mix(base, glow, clamp(strength, 0.0, 0.55));
    return half4(half3(clamp(rgb, 0.0, 1.0)), 1.0);
}
"""

@Composable
fun DotsBackdrop(
    isThinking: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = LocalAppColors.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    var clock by remember { mutableFloatStateOf(0f) }
    var intensity by remember { mutableFloatStateOf(if (isThinking) 1f else 0.12f) }
    var frame by remember { mutableIntStateOf(0) }

    // Drives animation ONLY while thinking or settling back to rest — stops completely when idle.
    LaunchedEffect(isThinking, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) {
                val now = withFrameNanos { it }
                val dt = if (last == 0L) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now
                val target = if (isThinking) 1f else 0.10f
                val rate = if (isThinking) 3.2f else 1.8f
                intensity += (target - intensity) * (rate * dt).coerceAtMost(1f)
                if (isThinking || intensity > 0.115f) {
                    clock = (clock + dt * (if (isThinking) 1.0f else 0.35f)) % 4096f
                    frame++
                } else {
                    intensity = 0.10f
                    frame++
                    // Stop ticking entirely once the response is delivered and aura settles.
                    return@repeatOnLifecycle
                }
            }
        }
    }

    val dark = c.isDark
    val shader = if (hasDotsAgsl) remember { runCatching { RuntimeShader(DOTS_AURORA_SRC) }.getOrNull() } else null
    if (hasDotsAgsl && shader != null) {
        val brush = remember(shader) { ShaderBrush(shader) }
        Box(modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize()) {
                frame
                shader.setFloatUniform("res", size.width, size.height)
                shader.setFloatUniform("time", clock)
                shader.setFloatUniform("intensity", intensity)
                shader.setFloatUniform("dark", if (dark) 1f else 0f)
                drawRect(brush)
            }
        }
    } else {
        Canvas(modifier.fillMaxSize()) {
            frame
            drawFallbackDotsAura(c.surface, c.connectedGreen, dark, clock, intensity)
        }
    }
}

private fun DrawScope.drawFallbackDotsAura(
    surface: Color,
    green: Color,
    dark: Boolean,
    clock: Float,
    intensity: Float,
) {
    drawRect(surface)
    if (intensity <= 0.02f) return
    val w = size.width
    val h = size.height
    val cx1 = w * (0.30f + 0.25f * sin(clock * 0.6f))
    val cy1 = h * (0.28f + 0.15f * cos(clock * 0.5f))
    val cx2 = w * (0.72f + 0.20f * cos(clock * 0.45f))
    val cy2 = h * (0.72f + 0.14f * sin(clock * 0.65f))
    val a1 = (if (dark) 0.36f else 0.18f) * intensity
    val a2 = (if (dark) 0.28f else 0.14f) * intensity
    drawCircle(
        brush = Brush.radialGradient(listOf(green.copy(alpha = a1), Color.Transparent), Offset(cx1, cy1), w * 0.85f),
        center = Offset(cx1, cy1),
        radius = w * 0.85f,
    )
    drawCircle(
        brush = Brush.radialGradient(listOf(Color(0xFF38BDF8).copy(alpha = a2), Color.Transparent), Offset(cx2, cy2), w * 0.80f),
        center = Offset(cx2, cy2),
        radius = w * 0.80f,
    )
}
