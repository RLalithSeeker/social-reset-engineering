package com.socialreset.app.ui.crew

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.socialreset.app.ui.theme.reducedMotion

/**
 * Runs [onStep] 120 times a second of shown time while the screen is resumed and [running]. Read the result in the draw phase:
 * it changes once per frame and only redraws. With reduced motion it runs [CALM_SECONDS] after each change of a key, then rests;
 * [restless] keeps it awake, for as long as a finger is down. Slow things redraw only every [everyMillis].
 */
@Composable
internal fun rememberTicker(vararg keys: Any?, running: Boolean = true, restless: Boolean = false, everyMillis: Int = 0, onStep: () -> Unit): LongState {
    val frame = remember { mutableLongStateOf(0L) }
    val owner = LocalLifecycleOwner.current
    val calm = reducedMotion()
    val step by rememberUpdatedState(onStep)
    LaunchedEffect(running, restless, calm, owner, *(if (calm) keys else emptyArray())) {
        if (!running) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = -1L
            var rest = 0f
            var shown = 0f
            var drawn = 0L
            while (!calm || restless || shown < CALM_SECONDS) {
                withInfiniteAnimationFrameNanos { now ->
                    // A long pause is not caught up: at most five steps for one frame.
                    val passed = if (last < 0) STEP else ((now - last) / 1e9f).coerceAtMost(5 * STEP)
                    last = now
                    rest += passed
                    shown += passed
                    while (rest >= STEP) {
                        step()
                        rest -= STEP
                    }
                    // Half a frame of slack, so 33 ms means every second frame and not every third.
                    if (now - drawn >= everyMillis * 1_000_000L - 8_000_000L) {
                        drawn = now
                        frame.longValue = now
                    }
                }
            }
        }
    }
    return frame
}

private const val CALM_SECONDS = 1.2f
