package com.socialreset.app.ui.permissions

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.SocialResetApp
import com.socialreset.app.enforcement.AccessibilityEnforcementService
import com.socialreset.app.platform.PermissionChecker.Permission
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.OnResume
import com.socialreset.app.ui.kit.OutlineButton
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.SrType

@Composable
fun PermissionsRoute(onClose: () -> Unit) {
    val permissions = rememberPermissions()
    PageScreen(title = stringResource(R.string.b_permissions), onBack = onClose) {
        Body(stringResource(R.string.b_permissions_text))
        Spacer(Modifier.height(12.dp))
        PermissionRows(permissions.state, permissions.allow, permissions.openAppInfo)
        Spacer(Modifier.height(24.dp))
        Spacer(Modifier.weight(1f))
        PermissionsFooter(permissions.state, permissions.allow, onClose)
        Spacer(Modifier.height(16.dp))
    }
}

internal class PermissionsHandle(val state: PermissionsUiState, val allow: (Permission) -> Unit, val openAppInfo: () -> Unit)

/** State and system calls behind the three rows; onboarding shows the same ones. */
@Composable
internal fun rememberPermissions(): PermissionsHandle {
    val context = LocalContext.current
    val checker = (context.applicationContext as SocialResetApp).container.permissionChecker
    val viewModel = containerViewModel(key = "permissions") { container, saved ->
        PermissionsViewModel({ container.permissionChecker.status() }, saved)
    }
    OnResume { viewModel.refresh() }
    val running by AccessibilityEnforcementService.running.collectAsStateWithLifecycle()
    LaunchedEffect(running) { viewModel.refresh() }
    val state by viewModel.state.collectAsStateWithLifecycle()

    fun openSettings(permission: Permission) {
        viewModel.openedSettings(permission)
        context.open(checker.settingsIntent(permission))
    }

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refresh() }
    return PermissionsHandle(
        state = state,
        allow = { permission ->
            val activity = context.activity()
            val canAsk = Build.VERSION.SDK_INT >= 33 && activity != null && (
                !viewModel.askedForNotifications ||
                    ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
                )
            if (permission == Permission.NOTIFICATIONS && canAsk) {
                viewModel.askedForNotifications = true
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                openSettings(permission)
            }
        },
        openAppInfo = {
            context.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        },
    )
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** Not every phone has every settings page. */
private fun Context.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

@Composable
internal fun PermissionRows(state: PermissionsUiState, onAllow: (Permission) -> Unit, onAppInfo: () -> Unit) {
    state.rows.forEachIndexed { index, row ->
        if (index > 0) Hairline()
        PermissionRowView(row) { onAllow(row.permission) }
    }
    if (state.heldBack != null) {
        Spacer(Modifier.height(12.dp))
        Strip(
            StripKind.Problem,
            stringResource(R.string.b_permission_held_back, stringResource(state.heldBack.title())),
            text = stringResource(R.string.b_permission_held_back_text),
            action = stringResource(R.string.b_permission_app_info),
            onAction = onAppInfo,
        )
    }
}

private fun Permission.title(): Int = when (this) {
    Permission.USAGE_ACCESS -> R.string.b_permission_usage
    Permission.ACCESSIBILITY -> R.string.b_permission_accessibility
    Permission.NOTIFICATIONS -> R.string.b_permission_notifications
    Permission.BATTERY -> error("not on this screen")
}

@Composable
private fun PermissionRowView(row: PermissionRow, onAllow: () -> Unit) {
    val (icon, text) = when (row.permission) {
        Permission.USAGE_ACCESS -> R.drawable.ic_usage to R.string.b_permission_usage_text
        Permission.ACCESSIBILITY -> R.drawable.ic_accessibility to R.string.b_permission_accessibility_text
        else -> R.drawable.ic_notifications to R.string.b_permission_notifications_text
    }
    val title = stringResource(row.permission.title())
    Row(
        Modifier.fillMaxWidth().padding(vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(painterResource(icon), null, Modifier.size(24.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(title, style = SrType.title)
            Small(stringResource(text))
        }
        if (row.granted) {
            Row(
                Modifier.heightIn(min = 48.dp).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), tint = Dye.leaf)
                Text(stringResource(R.string.b_permission_on), style = SrType.title, color = Dye.leaf)
            }
        } else {
            OutlineButton(stringResource(R.string.b_permission_allow), onAllow)
        }
    }
}

/** The next missing switch as the main button, and an honest way out. */
@Composable
internal fun PermissionsFooter(state: PermissionsUiState, onAllow: (Permission) -> Unit, onFinish: () -> Unit) {
    val next = state.missingRequired.firstOrNull()
    if (next == null) {
        PrimaryButton(stringResource(R.string.b_done), onFinish, Modifier.fillMaxWidth())
        return
    }
    Body(stringResource(R.string.b_permissions_missing))
    Spacer(Modifier.height(12.dp))
    PrimaryButton(stringResource(R.string.b_permission_allow_named, stringResource(next.title())), { onAllow(next) }, Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    QuietButton(stringResource(R.string.b_permissions_finish_without), onFinish, Modifier.fillMaxWidth())
}
