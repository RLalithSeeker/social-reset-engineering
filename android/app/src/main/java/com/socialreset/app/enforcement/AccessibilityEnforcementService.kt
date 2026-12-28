package com.socialreset.app.enforcement

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.socialreset.app.AppContainer
import com.socialreset.app.core.logging.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Android's end of enforcement: window events in, block screen out. Reads no screen content. */
class AccessibilityEnforcementService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitor: ForegroundMonitor? = null

    /** Seen before the container was ready. */
    private var early: String? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> monitor?.onScreen(false)
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> monitor?.onScreen(true)
                Intent.ACTION_TIMEZONE_CHANGED -> scope.launch {
                    container.value?.recountUsage()
                    monitor?.check()
                }
                else -> monitor?.check()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        _running.value = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        runCatching { unregisterReceiver(receiver) }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            val ready = container.filterNotNull().first()
            if (monitor != null) return@launch
            startMonitor(ready)
            // After a restart the app in front sends no event, so its Pass would never run out.
            val front = ready.usageRepository.onScreen().firstOrNull() ?: return@launch
            monitor?.takeIf { it.current == null }?.onForeground(front)
        }
    }

    private fun startMonitor(container: AppContainer) {
        val started = ForegroundMonitor(
            scope = scope,
            ownPackage = packageName,
            ignored = { it in container.packageCatalog.overlays() },
            evaluate = { app -> container.enforcementController.evaluate(app).also { container.limitWarnings.check(it) } },
            onScreen = { container.usageRepository.onScreen() },
            block = { decision ->
                container.appScope.launch { container.enforcementController.recordBlocked(decision.app.packageName) }
                startActivity(BlockOverlayActivity.intent(this, decision.app))
            },
            blockIsUp = { BlockOverlayActivity.showing != null },
            leave = {
                Log.w("Block screen did not appear; going home")
                performGlobalAction(GLOBAL_ACTION_HOME)
            },
        )
        monitor = started
        started.follow(container.enforcementController.changes)
        container.notifier.clearProtectionDisabled()
        container.onEnforcementAlive()
        early?.let(started::onForeground)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        val monitor = monitor
        if (monitor == null) {
            early = packageName
            return
        }
        monitor.onForeground(packageName)
        container.value?.onEnforcementAlive()
    }

    override fun onInterrupt() = Unit

    /** Only happens when the user (or an update) switches the service off, not when the process dies. */
    override fun onUnbind(intent: Intent?): Boolean {
        container.value?.onEnforcementOff()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        _running.value = false
        runCatching { unregisterReceiver(receiver) }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Set by the application. The service can be alive before it, so it waits for it. */
        val container = MutableStateFlow<AppContainer?>(null)

        private val _running = MutableStateFlow(false)

        /** True while Android has the service connected in this process. */
        val running: StateFlow<Boolean> = _running.asStateFlow()
    }
}
