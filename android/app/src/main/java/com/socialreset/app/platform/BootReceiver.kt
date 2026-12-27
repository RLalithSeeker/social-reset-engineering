package com.socialreset.app.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.socialreset.app.notifications.AppNotifier

/** Starting the process already restores sessions and alarms; this only checks the switch. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        // Android may connect the service a little later, so only the setting is meaningful here.
        if (!PermissionChecker(context).status().accessibilityEnabled) AppNotifier(context).showProtectionDisabled()
    }
}
