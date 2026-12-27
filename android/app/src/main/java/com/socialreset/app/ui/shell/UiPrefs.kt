package com.socialreset.app.ui.shell

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The few things only the screens need to remember. One instance per process. */
class UiPrefs internal constructor(private val store: SharedPreferences) {
    private val _onboarded = MutableStateFlow(store.getBoolean(ONBOARDED, false))
    val onboarded: StateFlow<Boolean> = _onboarded.asStateFlow()

    private val _pendingNote = MutableStateFlow(store.getString(NOTE, null))

    /** What the Keeper would like to remember, kept until the user is back in the app and can decide in peace. */
    val pendingNote: StateFlow<String?> = _pendingNote.asStateFlow()

    private val _guideSeen = MutableStateFlow(store.getBoolean(GUIDE, false))
    val guideSeen: StateFlow<Boolean> = _guideSeen.asStateFlow()

    fun seeGuide() {
        store.edit().putBoolean(GUIDE, true).apply()
        _guideSeen.value = true
    }

    fun finishOnboarding() {
        store.edit().putBoolean(ONBOARDED, true).apply()
        _onboarded.value = true
    }

    fun setPendingNote(text: String?) {
        store.edit().putString(NOTE, text).apply()
        _pendingNote.value = text
    }

    companion object {
        private const val ONBOARDED = "onboarded"
        private const val GUIDE = "guide_seen"
        private const val NOTE = "pending_note"

        @Volatile
        private var instance: UiPrefs? = null

        fun of(context: Context): UiPrefs = instance ?: synchronized(this) {
            instance ?: UiPrefs(context.applicationContext.getSharedPreferences("ui", Context.MODE_PRIVATE)).also { instance = it }
        }
    }
}
