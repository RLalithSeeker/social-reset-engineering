package com.socialreset.app.core.time

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import java.io.File

/**
 * Split clock. Wall clock is used for anything that is signed, shown, or compared against a
 * peer's timestamps; monotonic time is used for local countdowns so that a user editing
 * the system clock cannot extend a pass or shorten a hold.
 */
interface TimeSource {
    /** Unix seconds. Comparable across devices, user-editable. */
    fun wallClockSeconds(): Long

    /** Milliseconds since boot, including deep sleep. Not user-editable, resets on reboot. */
    fun elapsedRealtimeMillis(): Long

    /** Changes on every reboot; tells whether two [elapsedRealtimeMillis] values are comparable. */
    fun bootId(): String
}

/** A moment recorded on both clocks. */
data class Anchor(val wallSeconds: Long, val elapsedMillis: Long, val bootId: String)

fun TimeSource.anchor() = Anchor(wallClockSeconds(), elapsedRealtimeMillis(), bootId())

fun TimeSource.sameBoot(anchor: Anchor): Boolean =
    anchor.bootId == bootId() && elapsedRealtimeMillis() >= anchor.elapsedMillis

/** Seconds since [anchor]: monotonic within one boot, wall clock (never negative) across a reboot. */
fun TimeSource.secondsSince(anchor: Anchor): Long =
    if (sameBoot(anchor)) (elapsedRealtimeMillis() - anchor.elapsedMillis) / 1000
    else (wallClockSeconds() - anchor.wallSeconds).coerceAtLeast(0)

class SystemTimeSource(context: Context) : TimeSource {
    private val boot: String by lazy {
        runCatching { File("/proc/sys/kernel/random/boot_id").readText().trim() }.getOrNull()
            ?: "count-${Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)}"
    }

    override fun wallClockSeconds(): Long = System.currentTimeMillis() / 1000
    override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()
    override fun bootId(): String = boot
}

/** Test double. */
class FakeTimeSource(
    var wallSeconds: Long = 1_770_000_000L,
    var elapsedMillis: Long = 0L,
    var boot: String = "boot-1",
) : TimeSource {
    override fun wallClockSeconds(): Long = wallSeconds
    override fun elapsedRealtimeMillis(): Long = elapsedMillis
    override fun bootId(): String = boot

    fun advance(seconds: Long) {
        wallSeconds += seconds
        elapsedMillis += seconds * 1000
    }

    fun reboot(downtimeSeconds: Long = 30) {
        wallSeconds += downtimeSeconds
        elapsedMillis = 0
        boot += "+"
    }
}
