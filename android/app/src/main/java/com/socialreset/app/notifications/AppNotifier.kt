package com.socialreset.app.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.socialreset.app.MainActivity
import com.socialreset.app.R
import com.socialreset.app.enforcement.BlockOverlayActivity
import com.socialreset.app.focus.FocusPhase
import com.socialreset.app.focus.FocusSession
import com.socialreset.app.focus.FocusTick
import com.socialreset.app.passes.Pass
import com.socialreset.app.rules.LimitEnding
import com.socialreset.app.social.ResetCoordinator
import com.socialreset.app.social.ResetSession
import com.socialreset.app.social.TrustedPeer

class AppNotifier(private val context: Context) : SessionAlerts.Sink, ResetCoordinator.Listener {
    fun ensureChannels() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_STATUS, "Protection status", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CHANNEL_SESSIONS, "Focus and passes", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CHANNEL_PEOPLE, "Requests from people", NotificationManager.IMPORTANCE_HIGH),
            )
        )
    }

    fun showProtectionDisabled() = show(
        ID_PROTECTION, CHANNEL_STATUS, DESTINATION_TODAY,
        "Your limits are not running", "Open Social Reset to switch protection back on.",
    )

    fun clearProtectionDisabled() = NotificationManagerCompat.from(context).cancel(ID_PROTECTION)

    override fun focusPhaseChanged(session: FocusSession, tick: FocusTick) {
        val minutes = (tick.secondsLeftInPhase + 59) / 60
        if (tick.phase == FocusPhase.BREAK) {
            show(ID_FOCUS, CHANNEL_SESSIONS, DESTINATION_FOCUS, "Break time", "Round ${tick.round} is done. $minutes min to rest.")
        } else {
            show(
                ID_FOCUS, CHANNEL_SESSIONS, DESTINATION_FOCUS,
                "Back to focus", "Round ${tick.round} of ${tick.rounds}, $minutes min.",
            )
        }
    }

    override fun focusFinished(session: FocusSession) =
        show(ID_FOCUS, CHANNEL_SESSIONS, DESTINATION_FOCUS, "${session.name} is complete", "Well done. Your focus time is counted.")

    override fun passEnding(pass: Pass, secondsLeft: Long) = show(
        ID_PASS, CHANNEL_SESSIONS, DESTINATION_TODAY,
        pass.packageName?.let { "${label(it)} closes in a minute" } ?: "Your emergency pass ends in a minute",
        "Finish up what you are doing.",
    )

    fun limitEnding(ending: LimitEnding) {
        val minutes = ((ending.secondsLeft + 59) / 60).toInt()
        show(
            ID_LIMIT, CHANNEL_SESSIONS, DESTINATION_TODAY,
            "${ending.app.label} closes in ${if (minutes == 1) "a minute" else "$minutes minutes"}",
            "Then your ${ending.rule.minutesPerDay} minutes for today are used.",
        )
    }

    override fun onIncomingRequest(session: ResetSession, from: TrustedPeer) = show(
        session.sessionId.hashCode(), CHANNEL_PEOPLE, DESTINATION_PEOPLE,
        "${from.displayName} asks you to vouch for them",
        "They want ${session.appLabel ?: "an app"} for ${session.requestedSeconds / 60} min.",
    )

    override fun onAnswered(session: ResetSession, from: TrustedPeer, granted: Boolean) {
        // The block screen shows the answer itself, and a banner would cover it.
        if (BlockOverlayActivity.showing == session.blockedPackage) return
        val app = session.appLabel ?: label(session.blockedPackage)
        show(
            session.sessionId.hashCode(), CHANNEL_PEOPLE, DESTINATION_PEOPLE,
            if (granted) "${from.displayName} said yes" else "${from.displayName} said not now",
            if (granted) "$app is open." else "$app stays closed.",
        )
    }

    /** Removes the notification of a request that was answered or ran out. */
    fun clearRequest(sessionId: String) = NotificationManagerCompat.from(context).cancel(sessionId.hashCode())

    @SuppressLint("MissingPermission")
    private fun show(id: Int, channel: String, destination: String, title: String, text: String) {
        if (!canNotify()) return
        ensureChannels()
        val open = PendingIntent.getActivity(
            context,
            destination.hashCode(),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_DESTINATION, destination),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(if (channel == CHANNEL_STATUS) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    private fun label(packageName: String): String = runCatching {
        val packages = context.packageManager
        packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault("The app")

    private fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        /** On the MainActivity intent when a notification was tapped; one of the DESTINATION values. */
        const val EXTRA_DESTINATION = "destination"
        const val DESTINATION_TODAY = "today"
        const val DESTINATION_FOCUS = "focus"
        const val DESTINATION_PEOPLE = "people"

        private const val CHANNEL_STATUS = "protection_status"
        private const val CHANNEL_SESSIONS = "sessions"
        private const val CHANNEL_PEOPLE = "people"
        private const val ID_PROTECTION = 1001
        private const val ID_FOCUS = 1002
        private const val ID_PASS = 1003
        private const val ID_LIMIT = 1004
    }
}
