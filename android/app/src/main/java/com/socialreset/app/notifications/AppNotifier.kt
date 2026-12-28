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
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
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
import com.socialreset.app.ui.people.nearestVouchMinutes
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class AppNotifier(private val context: Context) : SessionAlerts.Sink, ResetCoordinator.Listener {
    fun ensureChannels() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_STATUS, "Protection status", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CHANNEL_SESSIONS, "Focus and passes", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CHANNEL_PEOPLE, "Requests from people", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CHANNEL_LIVE, "Time left", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            )
        )
    }

    fun showProtectionDisabled() = show(
        ID_PROTECTION, CHANNEL_STATUS, Look.PROBLEM, DESTINATION_TODAY,
        "Your limits are not running", "Open Social Reset to switch protection back on.",
    )

    fun clearProtectionDisabled() = NotificationManagerCompat.from(context).cancel(ID_PROTECTION)

    override fun focusPhaseChanged(session: FocusSession, tick: FocusTick) {
        val minutes = (tick.secondsLeftInPhase + 59) / 60
        if (tick.phase == FocusPhase.BREAK) {
            show(
                ID_FOCUS, CHANNEL_SESSIONS, Look.BREAK, DESTINATION_FOCUS, "Break time",
                "Round ${tick.round} is done. $minutes min to rest.", goneAfter = tick.secondsLeftInPhase,
            )
        } else {
            show(
                ID_FOCUS, CHANNEL_SESSIONS, Look.FOCUS, DESTINATION_FOCUS,
                "Back to focus", "Round ${tick.round} of ${tick.rounds}, $minutes min.", goneAfter = tick.secondsLeftInPhase,
            )
        }
    }

    override fun focusFinished(session: FocusSession) = show(
        ID_FOCUS, CHANNEL_SESSIONS, Look.FOCUS, DESTINATION_FOCUS,
        "${session.name} is complete", "Well done. Your focus time is counted.",
    )

    override fun focusNow(session: FocusSession?, tick: FocusTick?) {
        if (session == null || tick == null || tick.phase == FocusPhase.DONE) return NotificationManagerCompat.from(context).cancel(ID_FOCUS_LIVE)
        val left = if (tick.phase == FocusPhase.PAUSED) tick.pauseSecondsLeft else tick.secondsLeftInPhase
        show(
            ID_FOCUS_LIVE, CHANNEL_LIVE, if (tick.phase == FocusPhase.FOCUS) Look.FOCUS else Look.BREAK, DESTINATION_FOCUS,
            when (tick.phase) {
                FocusPhase.FOCUS, FocusPhase.DONE -> session.name
                FocusPhase.BREAK -> "Break"
                FocusPhase.PAUSED -> "Paused"
            },
            if (tick.rounds == 1) "Until ${clock(left)}" else "Round ${tick.round} of ${tick.rounds}, until ${clock(left)}", countdown = left,
        )
    }

    override fun passEnding(pass: Pass, secondsLeft: Long) = show(
        ID_PASS, CHANNEL_SESSIONS, Look.LIMIT, DESTINATION_TODAY,
        pass.packageName?.let { "${label(it)} closes in a minute" } ?: "Your emergency pass ends in a minute",
        "Finish up what you are doing.", goneAfter = secondsLeft,
    )

    private var open = emptySet<String>()

    /** What is open right now, counting down. Silent: whoever took the minutes knows about them. */
    fun showOpen(passes: List<Pass>) {
        val now = passes.map { it.id }.toSet()
        (open - now).forEach { NotificationManagerCompat.from(context).cancel(it.hashCode()) }
        open = now
        passes.forEach { pass ->
            val left = pass.expiresAt - System.currentTimeMillis() / 1000
            if (left <= 0) return@forEach
            show(
                pass.id.hashCode(), CHANNEL_LIVE, Look.PASS, DESTINATION_TODAY,
                pass.packageName?.let { "${label(it)} is open" } ?: "Everything is open", "Until ${clock(left)}", countdown = left,
                actions = listOf(action(NotificationReceiver.DONE, pass.id, if (pass.packageName == null) "Close them again" else "I'm done")),
            )
        }
    }

    fun limitEnding(ending: LimitEnding) {
        val minutes = ((ending.secondsLeft + 59) / 60).toInt()
        show(
            ID_LIMIT, CHANNEL_SESSIONS, Look.LIMIT, DESTINATION_TODAY,
            "${ending.app.label} closes in ${if (minutes == 1) "a minute" else "$minutes minutes"}",
            "Then your ${ending.rule.minutesPerDay} minutes for today are used.",
        )
    }

    override fun onIncomingRequest(session: ResetSession, from: TrustedPeer) {
        val minutes = nearestVouchMinutes(session.requestedSeconds)
        show(
            session.sessionId.hashCode(), CHANNEL_PEOPLE, Look.PEOPLE, DESTINATION_PEOPLE,
            "${from.displayName} asks you to vouch for them",
            "They want ${session.appLabel ?: "an app"} for $minutes min.",
            goneAfter = session.expiresAt - System.currentTimeMillis() / 1000,
            actions = listOfNotNull(
                // Whoever finds the phone must not answer for its owner. Before Android 12 a button cannot ask for the unlock.
                action(NotificationReceiver.YES, session.sessionId, "Yes, $minutes min", minutes, locked = true)
                    .takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
                action(NotificationReceiver.NO, session.sessionId, "Not now", locked = true),
            ),
        )
    }

    /** The answer from the notification did not get through. The page can try again. */
    fun answerFailed(sessionId: String) = show(
        sessionId.hashCode(), CHANNEL_PEOPLE, Look.PEOPLE, DESTINATION_PEOPLE,
        "Your answer did not get through", "Tap to try again.",
    )

    override fun onAnswered(session: ResetSession, from: TrustedPeer, granted: Boolean) {
        // The block screen shows the answer itself, and a banner would cover it.
        if (BlockOverlayActivity.showing == session.blockedPackage) return
        val app = session.appLabel ?: label(session.blockedPackage)
        show(
            session.sessionId.hashCode(), CHANNEL_PEOPLE, Look.PEOPLE, DESTINATION_PEOPLE,
            if (granted) "${from.displayName} said yes" else "${from.displayName} said not now",
            if (granted) "$app is open." else "$app stays closed.",
        )
    }

    /** Removes the notification of a request that was answered or ran out. */
    fun clearRequest(sessionId: String) = NotificationManagerCompat.from(context).cancel(sessionId.hashCode())

    /** The colours of the app, one for each kind of news. */
    private enum class Look(@DrawableRes val card: Int, @DrawableRes val picture: Int, val ink: Int = 0xFF3A0B18.toInt()) {
        LIMIT(R.drawable.notif_limit, R.drawable.keeper_closed),
        PASS(R.drawable.notif_pass, R.drawable.keeper_open, 0xFFFFFCF8.toInt()),
        FOCUS(R.drawable.notif_focus, R.drawable.keeper_closed),
        BREAK(R.drawable.notif_focus, R.drawable.keeper_sleep),
        PEOPLE(R.drawable.notif_people, R.drawable.keeper_wave),
        PROBLEM(R.drawable.notif_problem, R.drawable.keeper_open),
    }

    @SuppressLint("MissingPermission")
    private fun show(
        id: Int, channel: String, look: Look, destination: String, title: String, text: String,
        /** Seconds, shown as a clock that runs by itself; the notification leaves with it. */
        countdown: Long? = null,
        goneAfter: Long? = countdown,
        actions: List<NotificationCompat.Action> = emptyList(),
    ) {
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
        fun card(layout: Int) = RemoteViews(context.packageName, layout).apply {
            setInt(R.id.card, "setBackgroundResource", look.card)
            setImageViewResource(R.id.picture, look.picture)
            setTextViewText(R.id.title, title)
            setTextViewText(R.id.text, text)
            for (view in listOf(R.id.title, R.id.text, R.id.clock)) setTextColor(view, look.ink)
            if (countdown != null) {
                setViewVisibility(R.id.clock, View.VISIBLE)
                setChronometerCountDown(R.id.clock, true)
                setChronometer(R.id.clock, SystemClock.elapsedRealtime() + countdown * 1000, null, true)
            }
        }
        val live = channel == CHANNEL_LIVE
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFC92A1E.toInt())
            // Also for a watch and for a screen reader, which do not see the card.
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(card(R.layout.notification_small))
            .setCustomBigContentView(card(R.layout.notification_big))
            .setContentIntent(open)
            .setAutoCancel(!live)
            .setOngoing(live)
            .setOnlyAlertOnce(live)
            .setPriority(
                when (channel) {
                    CHANNEL_LIVE -> NotificationCompat.PRIORITY_LOW
                    CHANNEL_STATUS -> NotificationCompat.PRIORITY_DEFAULT
                    else -> NotificationCompat.PRIORITY_HIGH
                }
            )
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .apply {
                actions.forEach(::addAction)
                if (goneAfter != null) setTimeoutAfter(goneAfter.coerceAtLeast(1) * 1000)
            }
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    private fun action(what: String, id: String, words: String, minutes: Int = 0, locked: Boolean = false): NotificationCompat.Action {
        val intent = Intent(context, NotificationReceiver::class.java).setAction(what)
            .putExtra(NotificationReceiver.ID, id).putExtra(NotificationReceiver.MINUTES, minutes)
        val tap = PendingIntent.getBroadcast(
            context, "$what/$id".hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(0, words, tap).setAuthenticationRequired(locked).build()
    }

    private fun clock(secondsFromNow: Long): String =
        DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).format(LocalTime.now().plusSeconds(secondsFromNow))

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
        private const val CHANNEL_LIVE = "time_left"
        private const val ID_PROTECTION = 1001
        private const val ID_FOCUS = 1002
        private const val ID_PASS = 1003
        private const val ID_LIMIT = 1004
        private const val ID_FOCUS_LIVE = 1005
    }
}
