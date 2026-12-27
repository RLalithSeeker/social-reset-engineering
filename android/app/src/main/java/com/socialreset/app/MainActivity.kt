package com.socialreset.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.socialreset.app.notifications.AppNotifier
import com.socialreset.app.pairing.PairingInvite
import com.socialreset.app.ui.shell.AppShell
import com.socialreset.app.ui.shell.Arrival
import com.socialreset.app.ui.shell.UiPrefs
import com.socialreset.app.ui.theme.SocialResetTheme

class MainActivity : ComponentActivity() {
    private var arrival by mutableStateOf<Arrival?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(LightBars, LightBars)
        super.onCreate(savedInstanceState)
        // After a recreation the intent is an old one that was already followed.
        if (savedInstanceState == null) arrival = arrivalFrom(intent)
        // The splash picture has done its work.
        window.setBackgroundDrawableResource(R.color.ground)
        val container = (application as SocialResetApp).container
        setContent {
            SocialResetTheme { AppShell(container, UiPrefs.of(this), arrival, onArrived = { arrival = null }) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        arrivalFrom(intent)?.let { arrival = it }
    }

    companion object {
        /** Dark icons on every field; the app has no dark theme. */
        val LightBars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)

        /** [destination] is one of the AppNotifier.DESTINATION values. */
        fun intent(context: Context, destination: String): Intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(AppNotifier.EXTRA_DESTINATION, destination)

        private fun arrivalFrom(intent: Intent): Arrival? {
            // Reopened from Recents: the old link must not be followed again.
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
            intent.dataString?.let { link -> return PairingInvite.parse(link)?.let(Arrival::Invite) ?: Arrival.BadLink }
            return intent.getStringExtra(AppNotifier.EXTRA_DESTINATION)?.let { Arrival.Tab(it) }
        }
    }
}
