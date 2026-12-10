package dev.numerictext.sample

import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas

internal enum class WalletLeatherMaterial { LitGrain, Shader, ShaderWithStitching }

internal fun Modifier.walletLeatherSurface(
    grain: ImageBitmap, pocket: ImageBitmap, press: WalletPress, scale: Float, material: WalletLeatherMaterial,
): Modifier = if (Build.VERSION.SDK_INT >= 33 && material != WalletLeatherMaterial.LitGrain) {
    walletLeatherShader(pocket, press, material == WalletLeatherMaterial.ShaderWithStitching)
} else {
    walletLitGrain(grain, press, scale)
}

@RequiresApi(33)
private fun Modifier.walletLeatherShader(
    pocket: ImageBitmap, press: WalletPress, stitched: Boolean,
): Modifier = drawWithCache {
    val material = BitmapShader(
        pocket.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP,
    ).apply { setFilterMode(BitmapShader.FILTER_MODE_LINEAR) }
    val shader = RuntimeShader(LeatherAgsl).apply {
        setInputShader("pocket", material)
        setFloatUniform("resolution", size.width, size.height)
        setFloatUniform("stitching", if (stitched) 1f else 0f)
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
    onDrawWithContent {
        val canvas = drawContext.canvas.nativeCanvas
        if (canvas.isHardwareAccelerated) {
            shader.setFloatUniform("pressure", press.color.value.coerceIn(0f, 1f))
            canvas.drawRect(0f, 0f, size.width, size.height, paint)
        } else {
            drawRoundRect(WalletGreen, cornerRadius = CornerRadius(size.height / 2f))
        }
        drawContent()
    }
}

private const val LeatherAgsl = """
    uniform shader pocket;
    uniform float2 resolution;
    uniform float pressure;
    uniform float stitching;

    float hash(float2 p) {
        float3 v = fract(float3(p.x, p.y, p.x) * float3(.1031, .1030, .0973));
        v += dot(v, v.yzx + 33.33);
        return fract((v.x + v.y) * v.z);
    }

    float ridge(float distance) {
        return exp(-distance * distance);
    }

    float seamLengthAt(float2 p, float2 radial, float radius, float seamRadius) {
        const float pi = 3.14159265;
        float straight = resolution.x - 2.0 * radius;
        if (p.x > resolution.x - radius) {
            return straight + (atan(radial.y, radial.x) + .5 * pi) * seamRadius;
        }
        if (p.x < radius) {
            float angle = atan(radial.y, radial.x);
            if (angle < 0.0) angle += 2.0 * pi;
            return 2.0 * straight + (angle + .5 * pi) * seamRadius;
        }
        if (radial.y < 0.0) return p.x - radius;
        return straight + pi * seamRadius + resolution.x - radius - p.x;
    }

    float3 stitchedLeather(float3 olive, float2 p, float2 radial, float dist, float radius) {
        float seamRadius = radius * .785;
        float straight = resolution.x - 2.0 * radius;
        float halfArc = 1.5707963 * seamRadius;
        float perimeter = 2.0 * straight + 4.0 * halfArc;
        // Fit whole stitches around the capsule so the pitch is the same at the join and the corners.
        float count = max(1.0, floor(perimeter / (radius * .329) + .5));
        float pitch = perimeter / count;
        float cycle = seamLengthAt(p, radial, radius, seamRadius) / pitch;
        float index = mod(floor(cycle), count);
        float seed = hash(float2(index, 9.4));
        float x = (fract(cycle) - .5) * pitch + (seed - .5) * pitch * .028;
        float y = (dist - .785) * radius + (seed - .5) * radius * .018;
        float tilt = (hash(float2(index, 4.1)) - .5) * .075;
        float2 stitch = float2(x + tilt * y, y - tilt * x);
        float2 patch = float2(stitch.x / pitch, stitch.y / radius);
        if (abs(patch.x) >= .5 || abs(patch.y) >= .124) return olive;

        // Transfer each photographed stitch with its own silhouette, highlights and cast shadow.
        // The two rows outside the stitch estimate the leather tone in the source patch.
        float threadCenter = 508.0 + 40.0 * floor(seed * 5.0);
        float threadPosition = (index + .5) * pitch;
        bool topThread = threadPosition < straight + halfArc || threadPosition > 2.0 * straight + 3.0 * halfArc;
        float side = topThread ? 1.0 : -1.0;
        float sampleX = threadCenter + side * patch.x * 33.8;
        float sampleY = clamp(617.8 - side * patch.y * 73.0, 609.5, 626.5);
        float3 sourceTop = float3(pocket.eval(float2(sampleX, 609.5)).rgb);
        float3 sourceBottom = float3(pocket.eval(float2(sampleX, 626.5)).rgb);
        float3 sourceLeather = mix(sourceTop, sourceBottom, (sampleY - 609.5) / 17.0);
        float3 relief = float3(pocket.eval(float2(sampleX, sampleY)).rgb) - sourceLeather;
        float raised = smoothstep(.028, .14, dot(relief, float3(.2126, .7152, .0722)));
        float3 transfer = relief - max(olive - sourceLeather, float3(0.0)) * raised * .87;
        float shadowY = max(609.5, sampleY - 2.4);
        float3 shadowLeather = mix(sourceTop, sourceBottom, (shadowY - 609.5) / 17.0);
        float3 threadAbove = float3(pocket.eval(float2(sampleX, shadowY)).rgb) - shadowLeather;
        float contact = smoothstep(.035, .17, dot(threadAbove, float3(.2126, .7152, .0722))) * (1.0 - raised);
        transfer -= olive * contact * .18;
        float coverage = (1.0 - smoothstep(.458, .50, abs(patch.x))) *
            (1.0 - smoothstep(.088, .124, abs(patch.y)));
        return olive + transfer * coverage * (1.0 - .085 * pressure);
    }

    float3 leatherFace(float2 uv) {
        // Stay inside the actual pocket; narrow the sampled panel before its bottom corners.
        float taper = smoothstep(.58, 1.0, uv.y);
        float x = mix(241.0 + 32.0 * taper, 987.0 - 30.0 * taper, uv.x);
        float y = mix(636.0, 924.0, uv.y);
        return float3(pocket.eval(float2(x, y)).rgb);
    }

    float3 leatherLip(float2 uv, float2 outward, float dist) {
        // Sample the rolled rim on each side so the highlight stays attached to the bevel.
        float edge = clamp((dist - .79) / .21, 0.0, 1.0);
        float3 top = float3(pocket.eval(float2(mix(290.0, 931.0, uv.x), mix(609.0, 589.0, edge))).rgb);
        float3 bottom = float3(pocket.eval(float2(mix(399.0, 846.0, uv.x), mix(1006.0, 1043.0, edge))).rgb);
        float sideY = mix(650.0, 817.0, uv.y);
        float sideX = outward.x < 0.0 ? mix(219.0, 207.0, edge) : mix(1020.0, 1030.0, edge);
        float3 sides = float3(pocket.eval(float2(sideX, sideY)).rgb);
        float3 horizontalEdge = mix(bottom, top, .5 - .5 * outward.y);
        return mix(horizontalEdge, sides, outward.x * outward.x);
    }

    half4 main(float2 p) {
        float2 uv = p / resolution;
        float radius = resolution.y * .5;
        float2 spine = float2(clamp(p.x, radius, resolution.x - radius), radius);
        float2 radial = (p - spine) / radius;
        float dist = length(radial);
        float mask = 1.0 - smoothstep(-.85, .25, (dist - 1.0) * radius);

        float3 olive = leatherFace(uv);
        if (dist > .79) {
            float3 lip = leatherLip(uv, radial / dist, dist);
            olive = mix(olive, lip, smoothstep(.79, .889, dist));
        }
        float groove = ridge((dist - .785) * 36.0) * stitching;
        float sheen = smoothstep(.17, .49, dot(olive, float3(.2126, .7152, .0722)));
        olive *= (1.0 - .20 * groove) * (1.0 - pressure * (.045 + .135 * sheen));
        if (stitching > .5 && abs(dist - .785) < .16) {
            olive = stitchedLeather(olive, p, radial, dist, radius);
        }
        return half4(clamp(olive, 0.0, 1.0) * mask, mask);
    }
"""
