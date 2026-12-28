package com.socialreset.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.socialreset.app.SocialResetApp
import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.result.RejectionReason
import kotlinx.coroutines.launch

/** The buttons on our notifications. */
class NotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as? SocialResetApp)?.container ?: return
        val id = intent.getStringExtra(ID) ?: return
        val pending = goAsync()
        container.appScope.launch {
            try {
                val answer = when (intent.action) {
                    DONE -> return@launch container.passManager.end(id)
                    YES -> container.resetCoordinator.acceptRequest(id, intent.getIntExtra(MINUTES, 0) * 60L)
                    NO -> container.resetCoordinator.declineRequest(id)
                    else -> return@launch
                }
                val lost = (answer as? Outcome.Rejected)?.reason == RejectionReason.NETWORK
                if (lost) container.notifier.answerFailed(id) else container.notifier.clearRequest(id)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val DONE = "done"
        const val YES = "yes"
        const val NO = "no"
        const val ID = "id"
        const val MINUTES = "minutes"
    }
}
