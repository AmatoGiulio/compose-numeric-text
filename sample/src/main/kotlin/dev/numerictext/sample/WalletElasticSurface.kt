package dev.numerictext.sample

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.delay

/** Paints the hold as a rising colour wave; [confirmed] keeps it covering the screen behind the receipt. */
@Composable
internal fun Modifier.walletElasticSurface(state: WalletHoldState, confirmed: Boolean): Modifier {
    val positioned = onGloballyPositioned { state.surfaceCoordinates = it }
    return if (Build.VERSION.SDK_INT >= 33 && state.shaderAvailable) positioned.walletWave(state, confirmed) else positioned
}

@RequiresApi(33)
@Composable
private fun Modifier.walletWave(state: WalletHoldState, confirmed: Boolean): Modifier {
    // Compiling AGSL takes a while; do it after the keypad intro instead of on the screen's first frame.
    val softeners = remember { lazy { List(2) { RuntimeShader(WalletSoftenAgsl) } } }
    val shaderHolder = remember { lazy {
        RuntimeShader(WalletWaveAgsl).apply {
            setColorUniform("paper", WalletBackground.toArgb())
            setColorUniform("deep", WalletInk.toArgb())
            setColorUniform("shade", WalletAccentInk.toArgb())
            setColorUniform("glow", WalletOlive.toArgb())
            setColorUniform("light", WalletSoftAccent.toArgb())
            setColorUniform("core", WalletSurface.toArgb())
            setColorUniform("spark", WalletAccent.toArgb())
        }
    } }
    LaunchedEffect(shaderHolder) {
        delay(1_500)
        withFrameMillis { shaderHolder.value }
        withFrameMillis { softeners.value }
    }
    val cover = remember { Animatable(0f) }
    LaunchedEffect(confirmed) {
        if (confirmed) {
            // The light flashes over the screen and leaves through the top, uncovering the receipt.
            cover.snapTo(maxOf(cover.value, 1f / WaveExit))
            cover.animateTo(1f, tween(1400, easing = FastOutSlowInEasing))
        } else {
            cover.animateTo(0f, tween(1300, easing = FastOutSlowInEasing))
        }
    }
    val time = remember { mutableFloatStateOf(0f) }
    val active by remember { derivedStateOf { state.attempt != null || state.release != null || cover.value > 0f } }
    LaunchedEffect(active) {
        while (active) withFrameMillis { time.floatValue = (it % 600_000L) / 1000f }
    }
    return graphicsLayer {
        val attempt = state.attempt
        val release = state.release
        val hold = when {
            attempt != null -> state.holdProgress
            release?.completed == true -> 1f
            release != null -> release.pressure * (1f - smoothFraction(state.releaseProgress))
            else -> 0f
        }
        val level = maxOf(smoothFraction(hold), WaveExit * cover.value)
        state.waveLevel = level
        renderEffect = if (state.motionScale == 0f || level <= 0f || size.width <= 0f) null else {
            fun effect(shader: RuntimeShader): RenderEffect {
                shader.setFloatUniform("resolution", size.width, size.height)
                shader.setFloatUniform("level", level)
                shader.setFloatUniform("time", time.floatValue)
                shader.setFloatUniform("dp", density)
                return RenderEffect.createRuntimeShaderEffect(shader, "content")
            }
            val light = effect(shaderHolder.value)
            // Past the flash the interface is fully dark, so there is nothing left to soften.
            (if (level >= WaveDark) light else {
                val (across, down) = softeners.value
                across.setFloatUniform("axis", 1f, 0f)
                down.setFloatUniform("axis", 0f, 1f)
                RenderEffect.createChainEffect(light, RenderEffect.createChainEffect(effect(down), effect(across)))
            }).asComposeRenderEffect()
        }
    }
}

private const val WaveExit = 1.6f

/** The wave level at which the edge of the light reaches [y], a fraction of the screen height. */
internal fun walletArrival(y: Float): Float = (.96f - y) / .97f

// The level where the flash peaks and the interface below it is fully dark.
private const val WaveDark = 1.18f

/**
 * Whether the dark around the light has deepened enough at [y], a fraction of the screen height, for pale ink.
 * Mirrors the shader's gap() and its darkening on the centre line. Both inks read alike at this depth.
 */
internal fun walletNightAt(y: Float, level: Float): Boolean {
    val gap = (1.04f - y) - (.08f + .97f * level.coerceIn(0f, 1f))
    return smoothFraction(level / .5f) * (1f - smoothFraction((gap + .05f) / .65f)) > .7f
}

private fun smoothFraction(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

// The light's dome, shared by every pass so that whatever it touches answers to the same shape.
private const val WalletAuraAgsl = """
    uniform shader content;
    uniform float2 resolution;
    uniform float level; // 0 to 1 while held, 1 to 1.6 as the light fills the screen and a wave runs back down
    uniform float time;
    uniform float dp;

    // One soft dome, always convex upwards; on exit it swells over the screen and lifts away.
    float2 auraCentre(float exit) {
        return float2(resolution.x * (.5 + .03 * sin(time * .7)), resolution.y * (1.04 - exit * exit * 2.3));
    }

    float2 auraRadii(float exit) {
        float rise = clamp(level, 0.0, 1.0);
        float2 radii = float2(mix(.7, 1.3, rise) + exit * .5, mix(.08, 1.05, rise) + exit * 1.1) * resolution;
        return radii * (1.0 + .015 * sin(time * 1.3));
    }

    // How far p is from the edge of the dome, in screen heights; negative inside. The interface reacts to this,
    // so it changes from the bottom up, as the light approaches.
    float gap(float2 p) {
        float2 radii = auraRadii(0.0);
        return (length((p - auraCentre(0.0)) / radii) - 1.0) * radii.y / resolution.y;
    }
"""

// One axis of a blur whose radius follows the light. It trails the darkening, so the keys dim before they soften.
private const val WalletSoftenAgsl = WalletAuraAgsl + """
    uniform float2 axis;

    half4 main(float2 p) {
        float sigma = 8.0 * dp * smoothstep(.1, .6, level) * (1.0 - smoothstep(-.15, .35, gap(p)));
        if (sigma < .5) return content.eval(p);
        half4 sum = half4(0.0);
        float total = 0.0;
        for (int i = -8; i <= 8; i++) {
            float k = float(i) * .3;
            float weight = exp(-.5 * k * k);
            sum += content.eval(clamp(p + axis * (k * sigma), float2(.5), resolution - .5)) * half(weight);
            total += weight;
        }
        return sum / half(total);
    }
"""

private const val WalletWaveAgsl = WalletAuraAgsl + """
    layout(color) uniform half4 paper;
    layout(color) uniform half4 deep;
    layout(color) uniform half4 shade;
    layout(color) uniform half4 glow;
    layout(color) uniform half4 light;
    layout(color) uniform half4 core;
    layout(color) uniform half4 spark;

    // The whole look for one moment of the exit: rising dome, flash, or the settled receipt glow.
    half3 look(float2 p, float exit) {
        float w = resolution.x;
        float h = resolution.y;
        float rise = clamp(level, 0.0, 1.0);
        float amp = smoothstep(0.0, .12, level);
        float settle = smoothstep(.55, 1.0, exit);

        float2 centre = auraCentre(exit);
        float2 q = (p - centre) / auraRadii(exit);
        float r = length(q);

        // A thin lens rides just above the curve and follows it, so the dome stays the only shape.
        float band = exp(-pow((r - 1.1) / .16, 2.0)) * smoothstep(0.0, .15, rise) * (1.0 - settle);
        // Its strength follows the screen: faint near the bottom, growing as it climbs, strongest at the crest.
        float height = 1.0 - clamp(p.y / h, 0.0, 1.0);
        float crest = exp(-q.x * q.x * 2.5);
        float2 sample = p - normalize(p - centre) * band * crest * mix(3.0, 30.0, height * height) * dp;
        half4 scene = content.eval(clamp(sample, float2(.5), resolution - .5));

        // What the light approaches gives way in turn: it darkens, softens (in the pass before this one),
        // then fades into the surface, and only then is it lit.
        float away = gap(p);
        float dark = .88 * smoothstep(0.0, .5, level) * (1.0 - smoothstep(-.05, .6, away));
        float gone = smoothstep(.2, .7, level) * (1.0 - smoothstep(-.3, .2, away));
        half3 rgb = mix(mix(scene.rgb, paper.rgb, half(gone)), deep.rgb, half(mix(dark, 1.0, smoothstep(0.0, .3, exit))));

        // Pale core, soft accent, olive, then the theme's darker greens towards the edge.
        float side = clamp(q.x * .8 + .15 * sin(time * .5), -1.0, 1.0);
        half3 tint = side < 0.0 ? shade.rgb : spark.rgb;
        half3 col = mix(core.rgb, light.rgb, half(smoothstep(0.0, .45, r)));
        col = mix(col, glow.rgb, half(smoothstep(.35, .8, r)));
        col = mix(col, tint, half(abs(side) * smoothstep(.3, .95, r) * (side < 0.0 ? .55 : .3)));
        float g = 1.0 - smoothstep(0.0, 1.05, r);
        g = g * g * (3.0 - 2.0 * g);
        // The flash keeps its bright core but peaks lower towards the top, so the amount stays readable on it.
        float peak = smoothstep(0.0, .3, exit) * (1.0 - settle) * .5 * smoothstep(.45, .75, height);
        rgb = mix(rgb, col, half(clamp(g * amp * 1.15, 0.0, 1.0) * (1.0 - peak)));
        return rgb;
    }

    half4 main(float2 p) {
        float h = resolution.y;
        float w = resolution.x;
        float exit = clamp((level - 1.0) / .6, 0.0, 1.0);
        half3 rgb;
        if (exit <= .3) {
            rgb = look(p, exit);
        } else {
            // Once the light fills the screen, a wave runs back down, the mirror of the rise,
            // and leaves the receipt's settled glow behind it.
            float x = (p.x - w * .5) / (w * .5);
            float front = mix(-.3 * h, 1.3 * h, smoothstep(.3, 1.0, exit)) + .07 * h * (1.0 - x * x);
            float d = p.y - front; // negative behind the wave
            float behind = 1.0 - smoothstep(-.32 * h, .04 * h, d);
            // A lens rides just behind the descending front, like the one on the rise: faint at the top,
            // stronger as the wave travels down, strongest at the centre of the curve.
            float travel = smoothstep(.3, 1.0, exit);
            float lens = exp(-pow((d + .05 * h) / (.07 * h), 2.0)) * exp(-x * x * 2.5) * mix(3.0, 30.0, travel * travel) * dp;
            float2 bent = p - float2(0.0, lens);
            rgb = mix(look(bent, .3), look(bent, 1.0), half(behind));
            float crest = exp(-pow(d / (.05 * h), 2.0)) * (1.0 - smoothstep(.85, 1.0, exit));
            rgb = mix(rgb, light.rgb, half(crest * mix(.15, .45, smoothstep(.25, .55, p.y / h))));
        }
        // Dither so the long, soft gradients never band into rings.
        float noise = fract(52.9829189 * fract(dot(p, float2(.06711056, .00583715))));
        rgb += half((noise - .5) * 2.0 / 255.0);
        return half4(rgb, 1.0);
    }
"""
