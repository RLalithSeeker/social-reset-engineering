package com.socialreset.app.platform

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.socialreset.app.enforcement.BlockOverlayActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Which of our screens the user can see. */
class ScreensShown : Application.ActivityLifecycleCallbacks {
    private val started = mutableSetOf<Activity>()
    private val _main = MutableStateFlow(false)
    private val _block = MutableStateFlow(false)
    val main: StateFlow<Boolean> = _main
    val block: StateFlow<Boolean> = _block

    override fun onActivityStarted(activity: Activity) = changed { started += activity }
    override fun onActivityStopped(activity: Activity) = changed { started -= activity }
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    private fun changed(change: () -> Unit) {
        change()
        _block.value = started.any { it is BlockOverlayActivity }
        _main.value = started.any { it !is BlockOverlayActivity }
    }
}
