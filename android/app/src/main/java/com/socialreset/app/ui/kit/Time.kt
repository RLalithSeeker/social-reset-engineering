package com.socialreset.app.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.socialreset.app.core.time.TimeSource
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Twelve hours: "1:05 PM". The space does not break, so the two stay on one line. */
fun minuteOfDayText(minute: Int): String {
    val hour = minute / 60 % 24
    return String.format(Locale.ROOT, "%d:%02d\u00A0%s", (hour + 11) % 12 + 1, minute % 60, if (hour < 12) "AM" else "PM")
}

fun clockTime(epochSeconds: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochSecond(epochSeconds).atZone(zone).let { minuteOfDayText(it.hour * 60 + it.minute) }

fun countdownText(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
    else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

fun durationText(seconds: Long): String {
    val minutes = seconds.coerceAtLeast(0) / 60
    return if (minutes < 60) "$minutes min" else totalText(seconds)
}

fun totalText(seconds: Long): String {
    val minutes = seconds.coerceAtLeast(0) / 60
    return String.format(Locale.ROOT, "%dh %02dm", minutes / 60, minutes % 60)
}

/** For the big digits: "13m", and "2h 05m" from an hour on. */
fun numeralText(seconds: Long): String = if (seconds < 3600) "${seconds.coerceAtLeast(0) / 60}m" else totalText(seconds)

/** Wall seconds, once a second, only while the screen is visible. */
@Composable
fun rememberNow(timeSource: TimeSource): State<Long> {
    val owner = LocalLifecycleOwner.current
    return produceState(timeSource.wallClockSeconds(), timeSource, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = timeSource.wallClockSeconds()
                delay(1000)
            }
        }
    }
}

@Composable
fun OnResume(block: () -> Unit) {
    val current by rememberUpdatedState(block)
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) current() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}
