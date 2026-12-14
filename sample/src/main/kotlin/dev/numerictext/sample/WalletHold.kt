package dev.numerictext.sample

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class WalletHoldSpec(
    val holdDurationMs: Long = 1_600,
    val chromaticIntensity: Float = .50f,
    val releaseDurationMs: Long = 690,
    val settledDurationMs: Long = 160,
) {
    fun progress(elapsedMs: Long): Float = (elapsedMs.toFloat() / holdDurationMs).coerceIn(0f, 1f)
}

internal class WalletHoldAttempt(val surface: Offset, val buttonBounds: Rect?, val startedAt: Long) {
    var confirmed by mutableStateOf(false)
        private set

    fun confirm(commit: () -> Boolean) {
        if (!confirmed) confirmed = commit()
    }
}

internal data class WalletHoldRelease(val origin: WalletHoldAttempt, val pressure: Float, val completed: Boolean)

@Stable
internal class WalletHoldState(val spec: WalletHoldSpec, val shaderAvailable: Boolean) {
    var surfaceCoordinates: LayoutCoordinates? = null
    var buttonCoordinates: LayoutCoordinates? = null
    var attempt by mutableStateOf<WalletHoldAttempt?>(null)
    var release by mutableStateOf<WalletHoldRelease?>(null)
    var holdProgress by mutableFloatStateOf(0f)
    var releaseProgress by mutableFloatStateOf(0f)
    var motionScale by mutableFloatStateOf(1f)
    /** How far the confirmation light has travelled, as drawn; 0 when the screen shows plain UI. */
    var waveLevel by mutableFloatStateOf(0f)
    /** Whether the light is drawn at all; without it the receipt brings its own dark ground. */
    val darkens get() = shaderAvailable && motionScale > 0f

    fun finish(active: WalletHoldAttempt, endedAt: Long) {
        if (attempt !== active) return
        val pressure = spec.progress(endedAt - active.startedAt)
        releaseProgress = 0f
        release = if (motionScale > 0f) WalletHoldRelease(active, pressure, active.confirmed) else null
        attempt = null
    }
}

@Composable
internal fun rememberWalletHold(spec: WalletHoldSpec): WalletHoldState {
    val shaderAvailable = Build.VERSION.SDK_INT >= 33 && LocalView.current.isHardwareAccelerated
    val state = remember(spec, shaderAvailable) { WalletHoldState(spec, shaderAvailable) }
    LaunchedEffect(state) {
        val durationScale = coroutineContext[MotionDurationScale]
        snapshotFlow { durationScale?.scaleFactor ?: 1f }.collect { state.motionScale = it }
    }
    LaunchedEffect(state.release) {
        val release = state.release ?: return@LaunchedEffect
        val duration = spec.releaseDurationMs * state.motionScale
        if (duration > 0f) {
            val start = withFrameNanos { it }
            do {
                val elapsed = withFrameNanos { (it - start) / 1_000_000f }
                state.releaseProgress = (elapsed / duration).coerceIn(0f, 1f)
            } while (state.releaseProgress < 1f)
            if (release.completed) delay((spec.settledDurationMs * state.motionScale).toLong())
        }
        if (state.release === release) state.release = null
    }
    return state
}

@Composable
internal fun Modifier.walletHoldGesture(
    state: WalletHoldState,
    enabled: Boolean,
    onCommit: () -> Boolean,
): Modifier {
    val view = LocalView.current
    val commit by rememberUpdatedState(onCommit)
    val isEnabled by rememberUpdatedState(enabled)
    val button = remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun confirm(attempt: WalletHoldAttempt) {
        if (!isEnabled || attempt.confirmed || state.attempt !== attempt) return
        attempt.confirm(commit)
        if (attempt.confirmed) {
            view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
            state.finish(attempt, SystemClock.uptimeMillis())
        }
    }

    LaunchedEffect(state.attempt) {
        val attempt = state.attempt ?: return@LaunchedEffect
        launch {
            delay((state.spec.holdDurationMs - (SystemClock.uptimeMillis() - attempt.startedAt)).coerceAtLeast(0L))
            confirm(attempt)
        }
        do {
            withFrameNanos {
                state.holdProgress = state.spec.progress(SystemClock.uptimeMillis() - attempt.startedAt)
            }
        } while (state.attempt === attempt && state.holdProgress < 1f)
    }

    return onGloballyPositioned { button.value = it; state.buttonCoordinates = it }.pointerInput(state, enabled, view) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            if (state.release?.completed == true) return@awaitEachGesture
            val coords = button.value
            val host = state.surfaceCoordinates
            val bounds = if (coords?.isAttached == true && host?.isAttached == true) {
                Rect(host.localPositionOf(coords, Offset.Zero), coords.size.toSize())
            } else null
            val surfaceOrigin = bounds?.topLeft?.plus(down.position) ?: Offset.Unspecified
            val attempt = WalletHoldAttempt(surfaceOrigin, bounds, down.uptimeMillis)
            down.consume()
            state.holdProgress = 0f
            state.attempt = attempt
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            var endedAt = down.uptimeMillis
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    endedAt = change.uptimeMillis
                    if (change.isConsumed || change.isOutOfBounds(size, extendedTouchPadding) ||
                        event.changes.any { it.id != down.id && it.pressed }
                    ) break
                    change.consume()
                    if (!change.pressed) {
                        if (state.spec.progress(endedAt - attempt.startedAt) == 1f) confirm(attempt)
                        break
                    }
                }
            } finally {
                state.finish(attempt, maxOf(endedAt, SystemClock.uptimeMillis()))
            }
        }
    }
}

internal fun Modifier.walletHoldGradient(
    state: WalletHoldState,
    gradient: Brush,
    settledGradient: Brush,
    confirmed: Boolean,
): Modifier = drawWithCache {
    val lipLight = Brush.verticalGradient(
        0f to WalletSurface,
        .18f to Color(0xFF81AB68),
        1f to Color(0x0081AB68),
        endY = size.height * .6f,
    )
    onDrawBehind {
        val release = state.release
        val settling = when {
            !confirmed -> 0f
            release?.completed == true -> (state.releaseProgress / .38f).coerceIn(0f, 1f)
            else -> 1f
        }
        if (settling >= 1f) {
            drawRect(settledGradient)
        } else {
            drawRect(gradient)
            if (settling > 0f) drawRect(settledGradient, alpha = settling * settling * (3f - 2f * settling))
        }
        if (state.shaderAvailable && state.motionScale > 0f) return@onDrawBehind
        val fade = 1f - state.releaseProgress
        val progress = if (state.attempt != null) state.holdProgress else (release?.pressure ?: 0f) * fade * fade
        if (progress > 0f) {
            drawRect(lipLight, alpha = (state.spec.chromaticIntensity * progress * .65f).coerceIn(0f, 1f))
        }
    }
}
