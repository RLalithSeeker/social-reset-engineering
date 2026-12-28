package com.socialreset.app.ui.permissions

import androidx.lifecycle.SavedStateHandle
import com.socialreset.app.platform.PermissionChecker.Permission
import com.socialreset.app.platform.PermissionChecker.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionsViewModelTest {
    private var status = Status(
        accessibilityEnabled = false, enforcementRunning = false, usageAccess = false, notificationsAllowed = false, batteryUnrestricted = false,
    )
    private val viewModel = PermissionsViewModel({ status }, SavedStateHandle())

    @Test
    fun `the missing switches shrink as they are turned on, notifications are optional`() {
        assertEquals(listOf(Permission.USAGE_ACCESS, Permission.ACCESSIBILITY), viewModel.state.value.missingRequired)
        status = status.copy(usageAccess = true, accessibilityEnabled = true)
        viewModel.refresh()
        assertTrue(viewModel.state.value.missingRequired.isEmpty())
        assertEquals(false, viewModel.state.value.allGranted)
    }

    @Test
    fun `help with a restricted setting comes only after a try that did not work`() {
        assertNull(viewModel.state.value.heldBack)
        viewModel.openedSettings(Permission.ACCESSIBILITY)
        viewModel.refresh()
        assertEquals(Permission.ACCESSIBILITY, viewModel.state.value.heldBack)
        status = status.copy(accessibilityEnabled = true)
        viewModel.refresh()
        assertNull(viewModel.state.value.heldBack)
        for (optional in listOf(Permission.NOTIFICATIONS, Permission.BATTERY)) {
            viewModel.openedSettings(optional)
            viewModel.refresh()
            assertNull(viewModel.state.value.heldBack)
        }
    }
}
