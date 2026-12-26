package com.socialreset.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.socialreset.app.pairing.PairingInvite
import com.socialreset.app.platform.PermissionChecker

/** Placeholder: shows the state of the engine. The UI layer replaces the content. */
class MainActivity : ComponentActivity() {
    private val container get() = (application as SocialResetApp).container
    private var status by mutableStateOf<PermissionChecker.Status?>(null)
    private var invite by mutableStateOf<PairingInvite?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        invite = PairingInvite.parse(intent.dataString)
        setContent {
            val rules by container.ruleRepository.observe().collectAsState(emptyList())
            val session by container.focusManager.current.collectAsState()
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Social Reset", style = MaterialTheme.typography.headlineMedium)
                        Text("Protection: ${status?.protection}")
                        Text("Rules: ${rules.size}")
                        Text("Focus: ${session?.name ?: "none"}")
                        invite?.let { Text("Pairing invite received. Confirm it on the People tab.") }
                        status?.missing?.forEach { permission ->
                            Button(onClick = { startActivity(container.permissionChecker.settingsIntent(permission)) }) {
                                Text("Allow $permission")
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        invite = PairingInvite.parse(intent.dataString)
    }

    override fun onResume() {
        super.onResume()
        status = container.permissionChecker.status()
    }
}
