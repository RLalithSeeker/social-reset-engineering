package com.socialreset.app.ui.permissions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.socialreset.app.platform.PermissionChecker.Permission
import com.socialreset.app.platform.PermissionChecker.Status
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PermissionRow(val permission: Permission, val granted: Boolean)

data class PermissionsUiState(
    val rows: List<PermissionRow> = emptyList(),
    /** The user went to Android's settings for this one and came back without it. */
    val heldBack: Permission? = null,
) {
    /** The switches limits cannot work without. */
    val missingRequired: List<Permission> get() = rows.filter { !it.granted && it.permission in REQUIRED }.map { it.permission }
    val allGranted: Boolean get() = rows.isNotEmpty() && rows.all { it.granted }

    internal companion object {
        val REQUIRED = setOf(Permission.USAGE_ACCESS, Permission.ACCESSIBILITY)
    }
}

class PermissionsViewModel(private val status: () -> Status, private val saved: SavedStateHandle) : ViewModel() {
    private val _state = MutableStateFlow(PermissionsUiState())
    val state: StateFlow<PermissionsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    /** Nothing announces a change, so this runs on every return to the screen. */
    fun refresh() {
        val now = status()
        val rows = listOf(
            PermissionRow(Permission.USAGE_ACCESS, now.usageAccess),
            // The switch, not the running service: Android connects it a moment later.
            PermissionRow(Permission.ACCESSIBILITY, now.accessibilityEnabled),
            PermissionRow(Permission.NOTIFICATIONS, now.notificationsAllowed),
            PermissionRow(Permission.BATTERY, now.batteryUnrestricted),
        )
        val tried = saved.get<String>(TRIED)?.let(Permission::valueOf)
        val stillOff = rows.any { it.permission == tried && !it.granted }
        // Only these two are ever restricted this way.
        _state.update { it.copy(rows = rows, heldBack = tried.takeIf { stillOff && tried in PermissionsUiState.REQUIRED }) }
    }

    fun openedSettings(permission: Permission) {
        saved[TRIED] = permission.name
    }

    /** Android shows its own question at most twice; afterwards only its settings page helps. */
    var askedForNotifications: Boolean
        get() = saved.get<Boolean>(ASKED) ?: false
        set(value) {
            saved[ASKED] = value
        }

    private companion object {
        const val TRIED = "tried"
        const val ASKED = "asked"
    }
}
