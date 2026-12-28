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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.BuildConfig
import com.socialreset.app.R
import com.socialreset.app.SocialResetApp
import com.socialreset.app.enforcement.AccessibilityEnforcementService
import com.socialreset.app.platform.PermissionChecker.Permission
import com.socialreset.app.platform.PhoneMaker
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.TailMode
import com.socialreset.app.ui.crew.rememberKeeperState
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.OnResume
import com.socialreset.app.ui.kit.OutlineButton
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SrSheet
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.arrive
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Ease
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.Hue
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.today.rememberOwnLook

@Composable
fun PermissionsRoute(onClose: () -> Unit) {
    val permissions = rememberPermissions()
    val look = rememberOwnLook()
    PageScreen(
        title = stringResource(R.string.b_permissions), onBack = onClose, field = Field.Day,
        hero = { PermissionsKeeper(permissions.state, look) },
        dock = { PermissionsFooter(permissions.state, permissions.allow, onClose) },
    ) {
        Body(stringResource(R.string.b_permissions_text))
        Spacer(Modifier.height(12.dp))
        PermissionRows(permissions.state, permissions.allow, permissions.openAppInfo)
        PermissionsMissing(permissions.state)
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

    var explaining by rememberSaveable { mutableStateOf(false) }
    if (explaining) {
        AccessibilitySheet(
            onAgree = {
                explaining = false
                openSettings(Permission.ACCESSIBILITY)
            },
            onDismiss = { explaining = false },
        )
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
            } else if (permission == Permission.ACCESSIBILITY) {
                explaining = true
            } else {
                openSettings(permission)
            }
        },
        openAppInfo = {
            context.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        },
    )
}

/** Google Play asks for this: what the access is for, said on its own, and a yes before Android's settings open. */
@Composable
internal fun AccessibilitySheet(onAgree: () -> Unit, onDismiss: () -> Unit) = SrSheet(onDismiss, stringResource(R.string.b_accessibility_title)) {
    Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
        Body(stringResource(R.string.b_accessibility_uses))
        Body(stringResource(R.string.b_accessibility_never))
        Body(stringResource(if (BuildConfig.FRIENDS) R.string.b_accessibility_stays else R.string.b_accessibility_stays_alone))
        PrimaryButton(stringResource(R.string.b_accessibility_agree), onAgree, Modifier.padding(top = 8.dp).fillMaxWidth())
        QuietButton(stringResource(R.string.b_accessibility_not_now), onDismiss, Modifier.align(Alignment.CenterHorizontally))
    }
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

/** The big lock the small ones belong to. It closes when limits can really work, and says so with a hop. */
@Composable
internal fun ColumnScope.PermissionsKeeper(state: PermissionsUiState, look: KeeperLook) {
    val keeper = rememberKeeperState()
    val ready = state.rows.isNotEmpty() && state.missingRequired.isEmpty()
    var was by rememberSaveable { mutableStateOf(ready) }
    LaunchedEffect(ready) {
        if (ready && !was) keeper.hop()
        was = ready
    }
    Keeper(
        look, Modifier.align(Alignment.CenterHorizontally).size(128.dp, 160.dp), mood = if (ready) Mood.Joy else Mood.Listen,
        tail = TailMode.Lock(open = !ready), state = keeper,
        description = stringResource(if (ready) R.string.b_permissions_shut else R.string.b_permissions_open),
    )
}

@Composable
internal fun PermissionRows(state: PermissionsUiState, onAllow: (Permission) -> Unit, onAppInfo: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.rows.forEachIndexed { index, row ->
            PlainCard(Modifier.arrive(index), Dye.raised) { PermissionRowView(row) { onAllow(row.permission) } }
        }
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
    MakerStep(onAppInfo)
}

/** The switch only this maker's phones have. Nobody can tell whether it is on, so it is always offered. */
@Composable
private fun MakerStep(onAppInfo: () -> Unit) {
    val text = when (remember { PhoneMaker.of() } ?: return) {
        PhoneMaker.XIAOMI -> R.string.b_maker_xiaomi
        PhoneMaker.OPPO -> R.string.b_maker_oppo
        PhoneMaker.VIVO -> R.string.b_maker_vivo
        PhoneMaker.SAMSUNG -> R.string.b_maker_samsung
        PhoneMaker.HUAWEI -> R.string.b_maker_huawei
    }
    Spacer(Modifier.height(10.dp))
    PlainCard(Modifier, Dye.raised) {
        Text(stringResource(R.string.b_maker_title), style = SrType.title, color = Dye.ink)
        Small(stringResource(text))
        OutlineButton(stringResource(R.string.b_permission_app_info), onAppInfo, Modifier.padding(top = 12.dp))
    }
}

private fun Permission.title(): Int = when (this) {
    Permission.USAGE_ACCESS -> R.string.b_permission_usage
    Permission.ACCESSIBILITY -> R.string.b_permission_accessibility
    Permission.NOTIFICATIONS -> R.string.b_permission_notifications
    Permission.BATTERY -> R.string.b_permission_battery
}

@Composable
private fun PermissionRowView(row: PermissionRow, onAllow: () -> Unit) {
    val (icon, text) = when (row.permission) {
        Permission.USAGE_ACCESS -> R.drawable.ic_usage to R.string.b_permission_usage_text
        Permission.ACCESSIBILITY -> R.drawable.ic_accessibility to R.string.b_permission_accessibility_text
        Permission.NOTIFICATIONS -> R.drawable.ic_notifications to R.string.b_permission_notifications_text
        Permission.BATTERY -> R.drawable.ic_battery to R.string.b_permission_battery_text
    }
    val title = stringResource(row.permission.title())
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        SmallLock(icon, row.granted)
        Column(Modifier.weight(1f)) {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(title, style = SrType.title, color = Dye.ink)
                Small(stringResource(text))
                if (row.granted) {
                    Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), tint = Dye.leaf)
                        Text(stringResource(R.string.b_permission_on), style = SrType.title, color = Dye.leaf)
                    }
                }
            }
            if (!row.granted) OutlineButton(stringResource(R.string.b_permission_allow), onAllow, Modifier.padding(top = 12.dp))
        }
    }
}

/** A padlock with a banded shackle. Granted: the shackle turns in and drops into the body, with a click you can feel. */
@Composable
private fun SmallLock(icon: Int, shut: Boolean) {
    val haptics = rememberHaptics()
    var was by rememberSaveable { mutableStateOf(shut) }
    LaunchedEffect(shut) {
        if (shut && !was) haptics.play(Feel.Clack)
        was = shut
    }
    val open by animateFloatAsState(if (shut) 0f else 1f, Springs.bouncy(), label = "shackle")
    val body by animateColorAsState(if (shut) Dye.leaf else Dye.sunken, tween(220, easing = Ease.standard), label = "body")
    Box(Modifier.size(52.dp, 68.dp), contentAlignment = Alignment.BottomCenter) {
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                transformOrigin = TransformOrigin(.76f, .5f)
                translationY = -open * 5.dp.toPx()
                rotationZ = open * 24f
            },
        ) {
            val thick = 7.dp.toPx()
            val left = size.width * .24f
            val wide = size.width * .52f
            val top = 10.dp.toPx()
            fun shackle(color: Color, dash: PathEffect?) {
                val line = Stroke(thick, pathEffect = dash)
                drawArc(color, 180f, 180f, false, Offset(left, top), Size(wide, wide), style = line)
                drawLine(color, Offset(left, top + wide / 2), Offset(left, top + wide), thick, pathEffect = dash)
                drawLine(color, Offset(left + wide, top + wide / 2), Offset(left + wide, top + wide), thick, pathEffect = dash)
            }
            shackle(Hue.bandB, null)
            shackle(Hue.bandA, PathEffect.dashPathEffect(floatArrayOf(thick * .8f, thick * .8f)))
        }
        Box(
            Modifier.size(52.dp, 40.dp).background(body, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center,
        ) { Icon(painterResource(icon), null, Modifier.size(24.dp), tint = if (shut) Dye.onStrong else Dye.ink) }
    }
}

/** What does not work yet, said where the switches are. */
@Composable
internal fun PermissionsMissing(state: PermissionsUiState) {
    if (state.missingRequired.isNotEmpty()) Body(stringResource(R.string.b_permissions_missing), Modifier.padding(top = 16.dp))
}

/** The next missing switch as the main button, and an honest way out. */
@Composable
internal fun PermissionsFooter(state: PermissionsUiState, onAllow: (Permission) -> Unit, onFinish: () -> Unit) {
    val next = state.missingRequired.firstOrNull()
    if (next == null) {
        PrimaryButton(stringResource(R.string.b_done), onFinish, Modifier.fillMaxWidth())
        return
    }
    PrimaryButton(stringResource(R.string.b_permission_allow_named, stringResource(next.title())), { onAllow(next) }, Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    QuietButton(stringResource(R.string.b_permissions_finish_without), onFinish, Modifier.fillMaxWidth())
}
