package com.socialreset.app.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.socialreset.app.SocialResetApp
import kotlinx.coroutines.launch

/** One alarm for the next alert. Inexact: exact alarms need a permission this does not justify. */
class AlertAlarm(private val context: Context) {
    fun wakeIn(seconds: Long?) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(context, AlertReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (seconds == null) {
            alarms.cancel(intent)
        } else {
            alarms.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + seconds * 1000, intent,
            )
        }
    }
}

class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as? SocialResetApp)?.container ?: return
        val pending = goAsync()
        container.appScope.launch {
            try {
                container.checkAlerts()
            } finally {
                pending.finish()
            }
        }
    }
}
