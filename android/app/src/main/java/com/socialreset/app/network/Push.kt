package com.socialreset.app.network

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.socialreset.app.BuildConfig
import com.socialreset.app.SocialResetApp
import com.socialreset.app.core.logging.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/**
 * Lets Google wake the phone when a friend asks or answers. The message says only "look"; the request itself comes signed
 * from the relay. Off unless the build has the Firebase values, and silent until somebody is paired.
 */
object Push {
    private val configured = BuildConfig.FRIENDS && BuildConfig.FCM_APP_ID.isNotEmpty()

    /** At every start of the process: a message can be the reason for it. */
    fun prepare(context: Context) {
        if (!configured || FirebaseApp.getApps(context).isNotEmpty()) return
        val options = FirebaseOptions.Builder()
            .setProjectId(BuildConfig.FCM_PROJECT_ID)
            .setApplicationId(BuildConfig.FCM_APP_ID)
            .setApiKey(BuildConfig.FCM_API_KEY)
            .setGcmSenderId(BuildConfig.FCM_SENDER_ID)
            .build()
        FirebaseApp.initializeApp(context, options)
    }

    /** Asks Google for this phone's address. A phone without Google services has none, and connects by itself as before. */
    fun address(onAddress: (String) -> Unit) {
        if (!configured) return
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { onAddress(it) }
            .addOnFailureListener { Log.w("No push address", it) }
    }
}

class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        (application as? SocialResetApp)?.container?.pushAddressChanged(token)
    }

    /** Has a thread of its own. Android may stop the process when this returns, so it stays until the request could arrive. */
    override fun onMessageReceived(message: RemoteMessage) {
        val connection = (application as? SocialResetApp)?.container?.relayConnection ?: return
        runBlocking {
            connection.wake()
            delay(ARRIVE_MILLIS)
        }
    }

    private companion object {
        const val ARRIVE_MILLIS = 12_000L
    }
}
