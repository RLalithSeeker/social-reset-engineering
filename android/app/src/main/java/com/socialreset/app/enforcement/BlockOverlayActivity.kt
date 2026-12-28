package com.socialreset.app.enforcement

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.socialreset.app.MainActivity
import com.socialreset.app.SocialResetApp
import com.socialreset.app.notifications.AppNotifier
import com.socialreset.app.passes.Pass
import com.socialreset.app.platform.EmergencyNumber
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.block.BlockActions
import com.socialreset.app.ui.block.BlockRoute
import com.socialreset.app.ui.block.BlockViewModel
import com.socialreset.app.ui.shell.UiPrefs
import com.socialreset.app.ui.theme.SocialResetTheme

/**
 * Stands in front of a blocked app. Leaving it without a live pass always goes Home: finishing
 * alone would reveal the app underneath.
 */
class BlockOverlayActivity : ComponentActivity() {
    private lateinit var app: AppRef
    private val viewModel by viewModels<BlockViewModel> {
        viewModelFactory {
            initializer { BlockViewModel((application as SocialResetApp).container, UiPrefs.of(application), createSavedStateHandle()) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(MainActivity.LightBars, MainActivity.LightBars)
        super.onCreate(savedInstanceState)
        // After an update Android starts this screen without an app. A real block can still be on its way, see onResume.
        appFrom(intent)?.let {
            app = it
            viewModel.show(it)
        }
        val actions = BlockActions(
            onHome = ::goHome,
            onOpenApp = ::openApp,
            onOpenFocus = { openMain(AppNotifier.DESTINATION_FOCUS) },
            onOpenPeople = { openMain(AppNotifier.DESTINATION_PEOPLE) },
            onChangedMind = ::giveBack,
            onCallEmergency = { dial(EmergencyNumber.here(this)) },
            onCallSomeone = { dial(null) },
            onCheckIn = viewModel::openChat,
            onSend = viewModel::send,
            onMinutes = viewModel::chooseMinutes,
            onTakeOffer = viewModel::takeOffer,
            onMemory = viewModel::answerMemory,
            onAsk = viewModel::ask,
            onCancelRequest = viewModel::cancelRequest,
            onEmergency = viewModel::openEmergency,
            onStartEmergency = viewModel::startEmergency,
            onCloseEmergency = viewModel::closeEmergency,
            onEndFocus = viewModel::endFocus,
        )
        setContent { SocialResetTheme { BlockRoute(viewModel, actions, onReveal = ::reveal) } }
    }

    override fun onResume() {
        super.onResume()
        if (::app.isInitialized) showing = app.packageName else goHome()
    }

    override fun onPause() {
        showing = null
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        appFrom(intent)?.let {
            app = it
            if (showing != null) showing = it.packageName
            viewModel.show(it)
        }
    }

    /** Nothing blocks the app any more: step aside. */
    private fun reveal() {
        viewModel.leave()
        finish()
    }

    /** With a live pass. Started by name, because the dialer may have come in between. */
    private fun openApp() {
        viewModel.leave()
        packageManager.getLaunchIntentForPackage(app.packageName)?.let { startActivity(it) }
        finish()
    }

    private fun giveBack(pass: Pass) {
        viewModel.endPass(pass.id)
        goHome()
    }

    /** Home goes underneath, so Back in our own app does not lead to the blocked one. */
    private fun openMain(destination: String) {
        viewModel.leave()
        startActivities(arrayOf(homeIntent(), MainActivity.intent(this, destination)))
        finish()
    }

    private fun goHome() {
        if (::app.isInitialized) viewModel.leave()
        startActivity(homeIntent())
        finish()
    }

    private fun homeIntent() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Opens the dialer, never calls by itself. */
    private fun dial(number: String?) {
        val intent = Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (number != null) intent.data = Uri.fromParts("tel", number, null)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // A device without a phone app has nothing to open.
        }
    }

    companion object {
        /** The app whose block screen the user is looking at. */
        @Volatile
        var showing: String? = null
            private set

        private const val EXTRA_PACKAGE = "packageName"
        private const val EXTRA_LABEL = "label"

        fun intent(context: Context, app: AppRef): Intent =
            Intent(context, BlockOverlayActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(EXTRA_PACKAGE, app.packageName)
                .putExtra(EXTRA_LABEL, app.label)

        /** Why it is blocked is not in the intent: ask EnforcementController.observe, which stays true. */
        fun appFrom(intent: Intent): AppRef? {
            val packageName = intent.getStringExtra(EXTRA_PACKAGE) ?: return null
            return AppRef(packageName, intent.getStringExtra(EXTRA_LABEL) ?: packageName)
        }
    }
}
