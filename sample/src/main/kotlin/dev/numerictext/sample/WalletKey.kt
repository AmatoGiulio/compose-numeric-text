@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.ui.text.ExperimentalTextApi::class,
)

package dev.numerictext.sample

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.pill
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Three keys and two gaps span the 380-unit content width, so the keypad lines up with the pay button.
internal const val WalletKeyGap = 12f
private const val KeyWidth = (380f - 2 * WalletKeyGap) / 3
internal const val WalletKeyColumnPitch = KeyWidth + WalletKeyGap
private const val PillHeight = 85.79f
private const val CookieSize = 101.05f
internal const val WalletKeyRowPitch = 96f
private val keyMorph by lazy {
    // The catalog Pill is diagonal. The SVG uses a horizontal capsule.
    val pill = RoundedPolygon.pill(width = KeyWidth, height = PillHeight, centerX = 0f, centerY = 0f)
    Morph(pill, MaterialShapes.Sunny.fit(CookieSize, CookieSize))
}

private fun RoundedPolygon.fit(width: Float, height: Float): RoundedPolygon {
    val (left, top, right, bottom) = calculateBounds(approximate = false)
    return transformed { x, y ->
        androidx.graphics.shapes.TransformResult(
            ((x - left) / (right - left) - .5f) * width,
            ((y - top) / (bottom - top) - .5f) * height,
        )
    }
}

private val pressSpring = spring<Float>(dampingRatio = .85f, stiffness = 700f, visibilityThreshold = .001f)
private val releaseSpring = spring<Float>(dampingRatio = .68f, stiffness = 380f, visibilityThreshold = .001f)
private val colorSpring = spring<Float>(dampingRatio = 1f, stiffness = 1900f, visibilityThreshold = .003f)

private const val KeyWeightSteps = 7
private val keyFonts = List(KeyWeightSteps) { index ->
    val weight = 400 + index * 30
    FontFamily(walletBricolage(FontWeight(weight), 36f))
}

internal class WalletPress {
    val source = MutableInteractionSource()
    val shape = Animatable(0f)
    val color = Animatable(0f)
    val interacted = mutableStateOf(false)
    val focused = mutableStateOf(false)
}

@Composable
internal fun rememberWalletPress(): WalletPress {
    val press = remember { WalletPress() }
    val view = LocalView.current
    LaunchedEffect(press, view) {
        val presses = mutableSetOf<PressInteraction.Press>()
        fun retarget(target: Float, quickTap: Boolean = false) {
            launch(start = CoroutineStart.UNDISPATCHED) {
                // A tap that lands within one frame still transfers its impulse
                // into the return spring, even before the press has moved.
                val velocity = if (quickTap && press.shape.value < .15f) maxOf(press.shape.velocity, 12f) else press.shape.velocity
                press.shape.animateTo(target, if (target == 1f) pressSpring else releaseSpring, initialVelocity = velocity)
            }
            launch(start = CoroutineStart.UNDISPATCHED) {
                val velocity = if (quickTap && press.color.value < .2f) maxOf(press.color.velocity, 30f) else press.color.velocity
                press.color.animateTo(target, colorSpring, initialVelocity = velocity)
            }
        }

        press.source.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> {
                    if (presses.add(event) && presses.size == 1) {
                        press.interacted.value = true
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        retarget(1f)
                    }
                }
                is PressInteraction.Release -> if (presses.remove(event.press) && presses.isEmpty()) retarget(0f, quickTap = true)
                is PressInteraction.Cancel -> if (presses.remove(event.press) && presses.isEmpty()) retarget(0f)
                is FocusInteraction.Focus -> press.focused.value = true
                is FocusInteraction.Unfocus -> press.focused.value = false
            }
        }
    }

    return press
}

@Composable
internal fun WalletKey(symbol: Char, scale: Float, index: Int, onClick: () -> Unit) {
    val press = rememberWalletPress()
    val entrance = remember { Animatable(0f) }
    val entranceSpring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val measuring = rememberTextMeasurer(cacheSize = 0)
    val label = when (symbol) {
        '⌫' -> "Backspace"
        '.' -> "Decimal separator"
        else -> null
    }

    LaunchedEffect(entrance) {
        val durationScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (durationScale > 0f) {
            // Count the stagger from the first drawn frame, so a slow first composition cannot swallow it.
            withFrameNanos { }
            delay((index * 36L * durationScale).toLong())
            entrance.animateTo(1f, entranceSpring)
        } else entrance.snapTo(1f)
    }

    Box(
        Modifier.size((KeyWidth * scale).dp, (WalletKeyRowPitch * scale).dp)
            .clickable(interactionSource = press.source, indication = null, role = Role.Button, onClick = onClick)
            .semantics {
                if (label != null) contentDescription = label
                else text = AnnotatedString(symbol.toString())
            }
            .graphicsLayer {
                val reveal = if (press.interacted.value) 1f else entrance.value.coerceIn(0f, 1f)
                alpha = reveal
                scaleX = .4f + .6f * reveal
                scaleY = scaleX
            }
            .drawWithCache {
                val path = Path()
                val units = size.width / KeyWidth
                val fontSize = (36f * scale).sp
                val labels = arrayOfNulls<TextLayoutResult>(keyFonts.size)
                var previousProgress = Float.NaN
                onDrawBehind {
                    val progress = press.shape.value.coerceIn(0f, 1f)
                    val tone = press.color.value.coerceIn(0f, 1f)
                    val entranceTone = if (press.interacted.value) 0f else 1f - entrance.value.coerceIn(0f, 1f)
                    if (previousProgress != progress) {
                        keyMorph.toPath(progress, path)
                        previousProgress = progress
                    }
                    withTransform({
                        translate(center.x, center.y)
                        scale(units, units, Offset.Zero)
                    }) {
                        val restingColor = if (symbol == '⌫') WalletSoftAccent else WalletSurface
                        drawPath(path, lerp(restingColor, WalletAccent, maxOf(tone, entranceTone)))
                        if (press.focused.value) drawPath(path, WalletGreen, style = Stroke(width = 2f))
                    }
                    if (symbol != '⌫') {
                        val weight = (progress * (KeyWeightSteps - 1)).roundToInt()
                        val layout = labels[weight] ?: measuring.measure(
                            symbol.toString(),
                            TextStyle(
                                fontFamily = keyFonts[weight], fontSize = fontSize, fontWeight = FontWeight(400 + weight * 30),
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 1,
                            softWrap = false,
                        ).also { labels[weight] = it }
                        val baseline = center.y + fontSize.toPx() * .365f
                        drawText(layout, color = lerp(WalletInk, WalletGreen, tone),
                            topLeft = Offset(center.x - layout.size.width / 2f, baseline - layout.firstBaseline))
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (symbol == '⌫') {
            Icon(painterResource(R.drawable.ic_wallet_delete), null, Modifier.size((40 * scale).dp), tint = WalletInk)
        }
    }
}
