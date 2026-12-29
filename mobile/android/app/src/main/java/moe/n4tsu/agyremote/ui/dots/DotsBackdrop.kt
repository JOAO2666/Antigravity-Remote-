package moe.n4tsu.agyremote.ui.dots

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import moe.n4tsu.agyremote.ui.effects.HeaderGlow
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val hasDotsAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/**
 * Same AGSL curtains + waves + `>_` glints shader as the main AGY chat (`AmbientBackdrop`),
 * paired with the signature luminous green `AuroraRibbons` light curves and top `HeaderGlow`.
 *
 * Motion behavior:
 * - Plays the entrance swell on open and lifts smoothly above the keyboard.
 * - Flows and undulates actively while [isThinking] is true (like Google/AGY live thinking).
 * - Smoothly settles and STOPS advancing frames completely once the response is delivered,
 *   leaving the resting green aurora curves visible with zero idle CPU/GPU cost.
 */
private const val DOTS_MAIN_AURORA_SRC = """
uniform float2 res;
uniform float time;
uniform float tide;
uniform float presence;
uniform float stir;
uniform float lift;
uniform float swell;
uniform float dark;

float rand(float2 cell) {
    float3 q = fract(float3(cell.x, cell.y, cell.x) * 0.1031);
    q += dot(q, q.yzx + 19.19);
    return fract((q.x + q.y) * q.z);
}
float noise(float2 p) {
    float2 i = floor(p);
    float2 f = p - i;
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = rand(i); float b = rand(i + float2(1, 0));
    float c = rand(i + float2(0, 1)); float d = rand(i + float2(1, 1));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}
float layered(float2 p) {
    float total = 0.0; float weight = 0.5;
    for (int o = 0; o < 4; o++) {
        total += weight * noise(p);
        p = float2(0.87758 * p.x - 0.47943 * p.y, 0.47943 * p.x + 0.87758 * p.y) * 2.03 + 3.1;
        weight *= 0.5;
    }
    return clamp((total - 0.47) * 1.25 + 0.5, 0.0, 1.0);
}
float3 stop(float k) {
    if (k < 0.5) return float3(0.102, 0.820, 0.722);
    if (k < 1.5) return float3(0.220, 0.659, 0.980);
    if (k < 2.5) return float3(0.561, 0.420, 1.000);
    return float3(1.000, 0.439, 0.620);
}
float3 ramp(float x, bool washed) {
    float u = fract(x) * 4.0;
    float k = floor(u);
    float w = 0.5 - 0.5 * cos(fract(u) * 3.14159265);
    float3 c = mix(stop(k), stop(mod(k + 1.0, 4.0)), w);
    return washed ? c + (1.0 - c) * 0.3 : c;
}
float seg(float2 q, float2 s, float2 e) {
    float2 d = e - s;
    float h = clamp(dot(q - s, d) / dot(d, d), 0.0, 1.0);
    return distance(q, s + d * h);
}
float glyph(float2 p) {
    return min(min(seg(p, float2(-0.30, -0.22), float2(-0.05, 0.0)),
                   seg(p, float2(-0.05, 0.0), float2(-0.30, 0.22))),
               seg(p, float2(0.08, 0.22), float2(0.34, 0.22)));
}
float band(float lo, float hi, float v) { return smoothstep(lo, hi, v); }

half4 main(float2 pos) {
    float2 uv = pos / max(res, float2(1.0));
    bool night = dark > 0.5;
    float up = 1.0 - uv.y;
    float x = uv.x * res.x / max(res.y, 1.0);
    float shifted = max(0.0, up - 0.8 * clamp(lift, 0.0, 0.5));
    float headerGap = band(0.09, 0.33, uv.y);
    float level = clamp(tide, 0.0, 1.0);
    float vis = clamp(presence, 0.0, 1.0);
    float energy = clamp(stir, 0.0, 1.0);
    float amount = clamp(swell, 0.0, 1.0);
    if ((vis <= 0.002 || level <= 0.002) && amount <= 0.002) {
        return night ? half4(0, 0, 0, 1) : half4(1, 1, 1, 1);
    }
    float warp = layered(float2(1.5 * x + 0.05 * time, 2.1 * shifted - 0.08 * time));
    float2 w = float2(warp, 1.0 - warp);

    float3 curtain = float3(0.0);
    float cover = 0.0;
    if (vis > 0.002 && level > 0.002) {
        float folds = layered(float2(2.2 * x + 1.4 * w.x, 0.8 * shifted - 0.11 * time + w.y));
        float shiver = 0.05 * energy * sin(8.5 * uv.x + 2.1 * time + 2.8 * w.y);
        float crest = level * (0.56 + 0.46 * folds) + shiver * level;
        float soft = 0.1 + 0.3 * level;
        float body = 1.0 - band(0.25 * crest, crest + soft, shifted);
        body = body * body * headerGap;
        cover = body * pow(vis, 0.8);
        float tone = 0.4 * uv.x + 0.42 * w.x + 0.22 * shifted + 0.03 * time - 0.25;
        float3 hue = ramp(tone, !night);
        float bright = clamp(0.62 + 0.38 * band(0.0, max(crest, 0.05), shifted) + 0.15 * energy, 0.0, 1.0);
        curtain = night ? mix(float3(0.04, 0.14, 0.17), 0.96 * hue, bright) : hue;
    }

    float3 waves = float3(0.0);
    float waveCover = 0.0;
    float highest = 0.0;
    float fadeIn = band(0.0, 0.22, amount);
    if (amount > 0.002) {
        float lively = 0.35 + 0.65 * amount;
        for (int i = 0; i < 3; i++) {
            float d = 2.0 - float(i);
            float speed = 0.56 + 0.21 * d;
            float wobble = 0.046 * sin((3.0 + 1.4 * d) * uv.x + 2.0 * speed * time + 2.0 * d)
                         + 0.021 * cos((6.8 + 2.0 * d) * uv.x - 1.3 * speed * time + 0.6 * d)
                         + 0.09 * (layered(float2(2.1 * uv.x + 4.7 * d, 0.24 * time + d)) - 0.5);
            float top = amount * (0.5 + 0.11 * d) + wobble * lively;
            highest = max(highest, top);
            float under = top - up;
            float feather = 0.15 + 0.06 * d;
            float rise = band(-1.6 * feather, 0.9 * feather, under);
            float fill = rise * rise * (1.0 - 0.62 * band(0.0, 0.6, under));
            float rim = exp(-1.8 * under * under / (feather * feather));
            float a = clamp(fill * (0.46 - 0.11 * d) + rim * (0.12 - 0.03 * d), 0.0, 1.0) * fadeIn;
            float3 c = ramp(0.4 * uv.x + 0.17 * d - 0.22 + 0.3 * w.x + 0.03 * time, !night);
            waves = waves * (1.0 - 0.35 * a) + c * a;
            waveCover += a * (1.0 - waveCover);
        }
        waves *= headerGap;
        waveCover *= headerGap;
    }

    float glint = 0.0;
    float3 glintColor = float3(0.0);
    if (amount > 0.002) {
        float2 g = float2(x, up) * 30.0 + float2(0.0, -0.3 * time);
        float row = floor(g.y);
        g.x += 0.5 * mod(abs(row), 2.0);
        float2 cell = floor(g);
        float pick = rand(cell + 11.0);
        if (pick > 0.86) {
            float2 nudge = float2(rand(cell + 3.7), rand(cell + 8.1)) - 0.5;
            float scale = 0.5 + 0.45 * rand(cell + 1.3);
            float2 local = (fract(g) - 0.5 - 0.3 * nudge) / scale;
            local.y = -local.y;
            float ink = 1.0 - band(0.03, 0.055, glyph(local));
            float flicker = 0.35 + 0.65 * (0.5 + 0.5 * cos(1.9 * time + 6.2831853 * pick));
            float near = (up - highest + 0.1) / 0.15;
            glint = ink * flicker * exp(-near * near) * fadeIn * 0.5 * headerGap;
            float3 c = ramp(0.4 * uv.x - 0.22 + 0.2 * pick, false);
            glintColor = night ? c + (1.0 - c) * 0.55 : 0.72 * c;
        }
    }

    float3 rgb;
    if (night) {
        rgb = curtain * cover * (1.0 - 0.35 * waveCover) + 0.8 * waves + glintColor * glint;
    } else {
        float lower = band(0.3, 0.62, uv.y);
        rgb = mix(float3(1.0), curtain, min(0.6, 0.7 * cover * lower));
        if (waveCover > 0.001) {
            float3 tint = waves / max(0.05, waveCover);
            rgb = mix(rgb, tint, min(0.62, 0.62 * waveCover) * (0.35 + 0.65 * lower));
        }
        rgb = mix(rgb, glintColor, min(0.45, 1.1 * glint * (0.25 + 0.75 * lower)));
    }
    return half4(half3(clamp(rgb, 0.0, 1.0)), 1.0);
}
"""

private class DotsSpring(var value: Float = 0f) {
    private var speed = 0f
    fun step(target: Float, dt: Float, response: Float) {
        val w = 2f * PI.toFloat() / max(0.05f, response)
        val offset = value - target
        val damp = exp(-w * dt)
        val push = (speed + w * offset) * dt
        value = target + (offset + push) * damp
        speed = (speed - w * push) * damp
        if (abs(value - target) < 1.2e-3f && abs(speed) < 1.2e-3f) snap(target)
    }
    fun snap(v: Float) { value = v; speed = 0f }
    val v01 get() = value.coerceIn(0f, 1f)
}

private class DotsBackdropState {
    val tide = DotsSpring(0.28f)
    val presence = DotsSpring(0.78f)
    val lift = DotsSpring(0f)
    val swell = DotsSpring(0f)
    var stir = 0f
    var clock = 1.4f
    var swellLeft = 1.15f
    var heightPx = 1f
}

private class DotsAuroraRibbons(dark: Boolean) {
    private val path = Path()
    private val ink = Brush.horizontalGradient(
        listOf(
            Color.Transparent,
            if (dark) Color(0xFF6EE7A0) else Color(0xFF15803D),
            if (dark) Color(0xFF92FFE2) else Color(0xFF0F766E),
            Color.Transparent,
        ),
    )
    private val strength = if (dark) 0.88f else 0.44f
    private val widths = floatArrayOf(0.125f, 0.076f, 0.043f, 0.021f, 0.008f, 0.003f)
    private val light = floatArrayOf(0.018f, 0.027f, 0.04f, 0.076f, 0.15f, 0.44f)

    fun DrawScope.drawLight(f: DotsBackdropState) {
        val w = size.width
        val h = size.height
        val span = min(w, h * 0.65f)
        val base = h * (0.79f - f.lift.v01 * 0.73f - f.swell.v01 * 0.04f)
        val intensity = strength * (0.54f + 0.46f * f.presence.v01)
        repeat(2) { index ->
            val shift = sin(f.clock * 0.58f + index * 2.3f)
            val rise = span * (0.20f + 0.10f * shift + f.stir * 0.07f)
            val y = base + index * span * 0.048f
            path.rewind()
            path.moveTo(0f, y + 0.05f * span)
            path.cubicTo(
                w * (0.24f + 0.1f * shift),
                y - rise,
                w * 0.74f,
                y + rise,
                w,
                y - 0.06f * span,
            )
            for (i in widths.indices) {
                drawPath(
                    path,
                    ink,
                    alpha = light[i] * intensity * (if (index == 0) 1f else 0.46f),
                    style = Stroke(width = span * widths[i]),
                )
            }
        }
    }
}

@Composable
private fun DotsHalfResCanvas(modifier: Modifier, draw: DrawScope.() -> Unit) {
    Box(modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .layout { measurable, constraints ->
                    val w = (constraints.maxWidth + 1) / 2
                    val h = (constraints.maxHeight + 1) / 2
                    val p = measurable.measure(Constraints.fixed(w, h))
                    layout(constraints.maxWidth, constraints.maxHeight) { p.place(0, 0) }
                }
                .graphicsLayer {
                    scaleX = 2f
                    scaleY = 2f
                    transformOrigin = TransformOrigin(0f, 0f)
                    compositingStrategy = CompositingStrategy.Offscreen
                },
            onDraw = draw,
        )
    }
}

@Composable
fun DotsBackdrop(
    isThinking: Boolean,
    modifier: Modifier = Modifier,
    keyboardUp: Boolean = false,
    keyboardHeight: Dp = 0.dp,
    typingTick: Int = 0,
    hasMessages: Boolean = false,
    swellKey: Any = Unit,
) {
    val colors = LocalAppColors.current
    val density = LocalDensity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val flow = remember { DotsBackdropState() }
    var frame by remember { mutableIntStateOf(0) }
    var wake by remember { mutableIntStateOf(0) }

    val kbPx = with(density) { keyboardHeight.toPx() }
    val kb by rememberUpdatedState(keyboardUp)
    val kbOverlap by rememberUpdatedState(kbPx)
    val thinking by rememberUpdatedState(isThinking)
    val inConversation by rememberUpdatedState(hasMessages)

    LaunchedEffect(swellKey) {
        flow.swellLeft = 1.15f
        flow.stir = max(flow.stir, 0.38f)
        wake++
    }
    LaunchedEffect(typingTick) {
        if (typingTick != 0) {
            flow.stir = min(1f, flow.stir + 0.28f)
            wake++
        }
    }
    LaunchedEffect(keyboardUp, isThinking, hasMessages) {
        wake++
    }

    LaunchedEffect(lifecycle, wake) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) {
                val now = withFrameNanos { it }
                val dt = if (last == 0L) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now

                if (flow.swellLeft > 0f) flow.swellLeft = max(0f, flow.swellLeft - dt)
                val swelling = flow.swellLeft > 0f

                val tLift = if (kb) {
                    val share = kbOverlap / max(1f, flow.heightPx)
                    if (kbOverlap > 40f * density.density) share.coerceIn(0.24f, 0.44f) else 0.35f
                } else 0f

                val tSwell = when {
                    thinking -> 0.84f
                    swelling -> 1f
                    !inConversation -> 0.62f
                    else -> 0.28f
                }
                val tTide = when {
                    thinking -> 0.56f
                    swelling -> 0.52f
                    kb -> 0.40f
                    inConversation -> 0.28f
                    else -> 0.44f
                }
                val tPres = when {
                    thinking -> 1f
                    swelling -> 1f
                    kb -> 0.90f
                    inConversation -> 0.74f
                    else -> 0.96f
                }

                flow.swell.step(tSwell, dt, if (thinking || swelling) 0.95f else 1.25f)
                flow.tide.step(tTide, dt, if (thinking) 0.7f else 1.1f)
                flow.presence.step(tPres, dt, if (thinking) 0.7f else 1.1f)
                flow.lift.step(tLift, dt, 0.38f)

                if (thinking) {
                    flow.stir = min(0.85f, flow.stir + 1.4f * dt)
                } else {
                    flow.stir = max(0f, flow.stir - 1.1f * dt)
                }

                val settling = swelling ||
                    abs(flow.swell.value - tSwell) > 0.004f ||
                    flow.stir > 0.004f ||
                    abs(flow.tide.value - tTide) > 0.003f ||
                    abs(flow.presence.value - tPres) > 0.003f ||
                    abs(flow.lift.value - tLift) > 0.003f

                if (thinking || settling) {
                    val speed = if (thinking) 1.45f else (0.55f + 0.75f * flow.stir)
                    flow.clock = (flow.clock + speed * dt) % 4096f
                    frame++
                } else {
                    frame++
                    // Answer delivered & curves settled: stop frame loop completely!
                    return@repeatOnLifecycle
                }
            }
        }
    }

    val dark = colors.isDark
    val ribbons = remember(dark) { DotsAuroraRibbons(dark) }
    val shader = if (hasDotsAgsl) remember { runCatching { RuntimeShader(DOTS_MAIN_AURORA_SRC) }.getOrNull() } else null

    Box(modifier.fillMaxSize()) {
        if (hasDotsAgsl && shader != null) {
            val brush = remember(shader) { ShaderBrush(shader) }
            DotsHalfResCanvas(Modifier.fillMaxSize()) {
                frame
                flow.heightPx = size.height
                shader.setDotsAuroraUniforms(size, flow, dark)
                drawRect(brush)
                with(ribbons) { drawLight(flow) }
            }
        } else {
            Canvas(Modifier.fillMaxSize()) {
                frame
                flow.heightPx = size.height
                drawFallbackDotsCurtains(flow, colors.ramp, dark, colors.surface)
                with(ribbons) { drawLight(flow) }
            }
        }

        // Top crown glow just like normal chat: active while thinking, blooms and stops when done.
        HeaderGlow(
            strength = if (isThinking) 0.92f else 0f,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.75f),
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RuntimeShader.setDotsAuroraUniforms(size: Size, f: DotsBackdropState, dark: Boolean) {
    setFloatUniform("res", size.width, size.height)
    setFloatUniform("time", f.clock)
    setFloatUniform("tide", f.tide.v01)
    setFloatUniform("presence", f.presence.v01)
    setFloatUniform("stir", f.stir)
    setFloatUniform("lift", f.lift.v01)
    setFloatUniform("swell", f.swell.v01)
    setFloatUniform("dark", if (dark) 1f else 0f)
}

private fun DrawScope.drawFallbackDotsCurtains(
    f: DotsBackdropState,
    ramp: List<Color>,
    dark: Boolean,
    surface: Color,
) {
    drawRect(surface)
    val level = max(f.tide.v01, 0.5f * f.swell.v01)
    val vis = max(f.presence.v01, f.swell.v01)
    if (level < 0.002f || vis < 0.002f) return
    val shift = ((f.clock * 0.03f) % 1f * 4).toInt()
    val cols = (0..4).map { ramp[(it + shift) % 4].copy(alpha = vis * if (dark) 0.85f else 0.45f) }
    val bottom = size.height * (1f - 0.8f * f.lift.v01.coerceAtMost(0.5f))
    val h = size.height * level * 1.4f
    val top = (bottom - h).coerceAtLeast(size.height * 0.2f)
    drawRect(Brush.horizontalGradient(cols), topLeft = Offset(0f, top), size = Size(size.width, size.height - top))
    drawRect(
        Brush.verticalGradient(listOf(surface, surface.copy(alpha = 0f)), startY = top, endY = bottom),
        topLeft = Offset(0f, top),
        size = Size(size.width, bottom - top),
    )
}
