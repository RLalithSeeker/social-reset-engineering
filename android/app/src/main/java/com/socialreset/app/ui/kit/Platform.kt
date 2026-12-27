package com.socialreset.app.ui.kit

import android.app.Activity
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.socialreset.app.AppContainer
import com.socialreset.app.SocialResetApp

val LocalSnack = staticCompositionLocalOf { SnackbarHostState() }

/** A ViewModel built from the app container. */
@Composable
inline fun <reified VM : ViewModel> containerViewModel(
    key: String? = null,
    crossinline create: (AppContainer, SavedStateHandle) -> VM,
): VM = viewModel(key = key) { create((this[APPLICATION_KEY] as SocialResetApp).container, createSavedStateHandle()) }

/** What a touch feels like. One vocabulary for the whole app. */
enum class Feel { Tick, Soft, Thud, Clack, Snap, Rise, Success }

class SrHaptics(private val view: View) {
    fun confirm() = play(Feel.Success)
    fun reject() = perform(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
    fun tick() = play(Feel.Tick)

    fun play(feel: Feel) = perform(
        when (feel) {
            Feel.Tick -> HapticFeedbackConstants.CLOCK_TICK
            Feel.Soft -> HapticFeedbackConstants.KEYBOARD_TAP
            Feel.Thud -> HapticFeedbackConstants.LONG_PRESS
            Feel.Clack -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.VIRTUAL_KEY
            Feel.Snap -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.CONTEXT_CLICK
            Feel.Rise -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_START else HapticFeedbackConstants.CONTEXT_CLICK
            Feel.Success -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
        }
    )

    private fun perform(constant: Int) {
        view.performHapticFeedback(constant)
    }
}

@Composable
fun rememberHaptics(): SrHaptics {
    val view = LocalView.current
    return remember(view) { SrHaptics(view) }
}

/** Light icons in the system bars on a dark field, dark ones on all others. */
@Composable
internal fun BarIcons(dark: Boolean) {
    val view = LocalView.current
    LaunchedEffect(view, dark) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}
