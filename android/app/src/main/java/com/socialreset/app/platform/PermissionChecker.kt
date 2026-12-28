package com.socialreset.app.platform

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.socialreset.app.enforcement.AccessibilityEnforcementService
import com.socialreset.app.usage.AndroidUsageEventSource

/** What Android currently lets us do. Read it again on every resume; nothing announces a change. */
class PermissionChecker(private val context: Context) {
    enum class Permission { ACCESSIBILITY, USAGE_ACCESS, NOTIFICATIONS, BATTERY }

    enum class Protection {
        /** Everything the rules need is there and enforcement is running. */
        ON,

        /** Schedules, focus and 0 minute limits work; minutes are not counted without usage access. */
        PARTIAL,

        /** Nothing is blocked. */
        OFF,
    }

    data class Status(
        val accessibilityEnabled: Boolean,
        /** Android has our service connected right now. Can be false while enabled, after a crash. */
        val enforcementRunning: Boolean,
        val usageAccess: Boolean,
        val notificationsAllowed: Boolean,
        /** Without it some phones stop the app in the background. */
        val batteryUnrestricted: Boolean,
    ) {
        val protection: Protection
            get() = when {
                !accessibilityEnabled || !enforcementRunning -> Protection.OFF
                !usageAccess -> Protection.PARTIAL
                else -> Protection.ON
            }

        val missing: Set<Permission>
            get() = buildSet {
                if (!accessibilityEnabled || !enforcementRunning) add(Permission.ACCESSIBILITY)
                if (!usageAccess) add(Permission.USAGE_ACCESS)
                if (!notificationsAllowed) add(Permission.NOTIFICATIONS)
                if (!batteryUnrestricted) add(Permission.BATTERY)
            }
    }

    fun status(): Status = Status(
        accessibilityEnabled = isAccessibilityServiceEnabled(),
        enforcementRunning = AccessibilityEnforcementService.running.value,
        usageAccess = AndroidUsageEventSource(context).hasAccess(),
        notificationsAllowed = areNotificationsAllowed(),
        batteryUnrestricted = context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) ?: true,
    )

    /** The settings page for [permission]. On API 33+ ask for POST_NOTIFICATIONS at runtime first. */
    fun settingsIntent(permission: Permission): Intent = when (permission) {
        Permission.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        Permission.USAGE_ACCESS -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).let { list ->
            // The direct page exists on most phones, but not on all.
            val direct = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
            if (direct.resolveActivity(context.packageManager) != null) direct else list
        }
        Permission.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        Permission.BATTERY -> 
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
    }

    private fun areNotificationsAllowed(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = "${context.packageName}/${AccessibilityEnforcementService::class.java.name}"
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}
