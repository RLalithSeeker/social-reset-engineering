package com.socialreset.app.platform

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/** What is installed, and what must never be blocked. */
class PackageCatalog(private val context: Context) {
    data class LaunchableApp(
        val packageName: String,
        val label: String,
        val isSystemApp: Boolean,
    )

    private class Special(val launchers: Set<String>, val overlays: Set<String>, val neverBlockable: Set<String>, val readAt: Long)

    @Volatile
    private var special: Special? = null

    /** Apps the user can pick for a rule, by name. Slow on a full phone: call off the main thread. */
    fun launchableApps(): List<LaunchableApp> {
        val excluded = neverBlockable()
        return query(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
            .mapNotNull { it.activityInfo?.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName !in excluded }
            .map {
                LaunchableApp(
                    packageName = it.packageName,
                    label = context.packageManager.getApplicationLabel(it).toString(),
                    isSystemApp = (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    fun icon(packageName: String): Drawable? = runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()

    /** The installed name, or null when the app is gone. */
    fun label(packageName: String): String? = runCatching {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(packageName, 0)).toString()
    }.getOrNull()

    /**
     * Ourselves, home, phone, settings and the installer: the user must always be able to
     * call, to leave, and to take back the permissions this app has.
     */
    fun neverBlockable(): Set<String> = special().neverBlockable

    /** Windows that sit on top of an app without replacing it: system UI and keyboards. */
    fun overlays(): Set<String> = special().overlays

    /** Not screen time in any useful sense. */
    fun notScreenTime(): Set<String> = special().let { it.launchers + it.overlays + context.packageName }

    /** Read again now and then, because the default launcher or keyboard can change. */
    private fun special(): Special {
        special?.takeIf { SystemClock.elapsedRealtime() - it.readAt < MAX_AGE_MILLIS }?.let { return it }
        val launchers = packages(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        val keyboards = runCatching {
            context.getSystemService(InputMethodManager::class.java).inputMethodList.map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
        val telecom = context.getSystemService(TelecomManager::class.java)
        val dialers = setOfNotNull(
            runCatching { telecom?.defaultDialerPackage }.getOrNull(),
            if (android.os.Build.VERSION.SDK_INT >= 29) runCatching { telecom?.systemDialerPackage }.getOrNull() else null,
        )
        val settings = packages(Intent(Settings.ACTION_SETTINGS)) + packages(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        val overlays = keyboards + SYSTEM_UI
        return Special(
            launchers = launchers,
            overlays = overlays,
            neverBlockable = launchers + dialers + settings + overlays + ALWAYS_FREE + context.packageName,
            readAt = SystemClock.elapsedRealtime(),
        ).also { special = it }
    }

    private fun packages(intent: Intent): Set<String> = query(intent).mapNotNull { it.activityInfo?.packageName }.toSet()

    private fun query(intent: Intent) = if (android.os.Build.VERSION.SDK_INT >= 33) {
        context.packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.queryIntentActivities(intent, 0)
    }

    private companion object {
        const val MAX_AGE_MILLIS = 60_000L
        val SYSTEM_UI = setOf("com.android.systemui", "android")
        val ALWAYS_FREE = setOf(
            "com.android.settings",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.incallui",
            "com.android.emergency",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
        )
    }
}
