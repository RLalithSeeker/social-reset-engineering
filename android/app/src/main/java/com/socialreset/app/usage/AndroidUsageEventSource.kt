package com.socialreset.app.usage

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

class AndroidUsageEventSource(private val context: Context) : UsageEventSource {
    private val manager get() = context.getSystemService(UsageStatsManager::class.java)

    override fun hasAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    override fun events(fromMillis: Long, toMillis: Long): List<UsageEvent> {
        // Null while the user is still locked after a reboot.
        val stream: UsageEvents = manager?.queryEvents(fromMillis, toMillis) ?: return emptyList()
        val raw = UsageEvents.Event()
        return buildList {
            while (stream.hasNextEvent()) {
                stream.getNextEvent(raw)
                val type = typeOf(raw.eventType) ?: continue
                add(UsageEvent(type, raw.packageName.orEmpty(), raw.className.orEmpty(), raw.timeStamp))
            }
        }
    }

    /** Values of UsageEvents.Event; the names for most of them only exist on newer API levels. */
    private fun typeOf(eventType: Int): UsageEvent.Type? = when (eventType) {
        1 -> UsageEvent.Type.RESUMED
        2 -> UsageEvent.Type.PAUSED
        23 -> UsageEvent.Type.STOPPED
        16 -> UsageEvent.Type.SCREEN_OFF
        26 -> UsageEvent.Type.SHUTDOWN
        27 -> UsageEvent.Type.STARTUP
        else -> null
    }
}
