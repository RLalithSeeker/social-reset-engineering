package com.socialreset.app.enforcement

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.addCallback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.socialreset.app.SocialResetApp
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.Decision
import kotlinx.coroutines.launch

/**
 * Stands in front of a blocked app. Leaving it without a live pass always goes Home: finishing
 * alone would reveal the app underneath. Placeholder layout; the UI layer replaces the content.
 */
class BlockOverlayActivity : ComponentActivity() {
    private var app by mutableStateOf(AppRef("", ""))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as SocialResetApp).container
        app = appFrom(intent) ?: return goHome()
        onBackPressedDispatcher.addCallback(this) { goHome() }
        setContent {
            val decision by remember(app) { container.enforcementController.observe(app.packageName) }.collectAsState(null)
            val scope = rememberCoroutineScope()
            // Open again (pass, end of schedule, end of focus): only now is it right to reveal the app.
            LaunchedEffect(decision) { if (decision is Decision.Allow) finish() }
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp, androidx.compose.ui.Alignment.CenterVertically)) {
                        Text("${app.label} is closed", style = MaterialTheme.typography.headlineMedium)
                        Button(onClick = ::goHome) { Text("Go home") }
                        Button(onClick = { scope.launch { container.passManager.startEmergency(30) } }) { Text("Emergency pass, 30 min") }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        appFrom(intent)?.let { app = it }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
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
