package com.socialreset.app.ui.limits

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.enforcement.AccessibilityEnforcementService
import com.socialreset.app.platform.PermissionChecker.Protection
import com.socialreset.app.ui.kit.AppIconStack
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.IconLook
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.OnResume
import com.socialreset.app.ui.kit.OutlineButton
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.SectionTitle
import com.socialreset.app.ui.kit.Skeleton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.SrSheet
import com.socialreset.app.ui.kit.SrSwitch
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.TabScreen
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.rememberDelayed
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.thread.LooseThread
import com.socialreset.app.ui.thread.UsageStrand
import com.socialreset.app.ui.thread.WindowStrand
import com.socialreset.app.ui.thread.bleed

@Composable
fun LimitsRoute(
    onNewLimit: () -> Unit,
    onNewSchedule: () -> Unit,
    onEditLimit: (id: String) -> Unit,
    onEditSchedule: (id: String) -> Unit,
    onFixPermissions: () -> Unit,
) {
    val viewModel = containerViewModel { container, _ ->
        LimitsViewModel(
            rules = container.ruleRepository,
            usage = container.usageRepository,
            activePasses = container.passManager.observeActive(),
            enforcementRunning = AccessibilityEnforcementService.running,
            protection = { container.permissionChecker.status().protection },
            timeSource = container.timeSource,
        )
    }
    OnResume { viewModel.refresh() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LimitsScreen(state, onNewLimit, onNewSchedule, onEditLimit, onEditSchedule, onFixPermissions, viewModel::setEnabled)
}

@Composable
fun LimitsScreen(
    state: LimitsUiState,
    onNewLimit: () -> Unit,
    onNewSchedule: () -> Unit,
    onEditLimit: (String) -> Unit,
    onEditSchedule: (String) -> Unit,
    onFixPermissions: () -> Unit,
    onSetEnabled: (String, Boolean) -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.b_limits)
    TabScreen(
        title = title,
        actions = {
            if (!state.loading && !state.isEmpty) {
                SrIconButton(R.drawable.ic_plus, stringResource(R.string.b_limits_add), { adding = true }, look = IconLook.Madder)
            }
        },
    ) {
        if (state.protection != Protection.ON) {
            ProtectionStrip(state.protection, onFixPermissions)
            Spacer(Modifier.height(16.dp))
        }
        when {
            state.loading -> LimitsSkeleton(rememberDelayed(true))
            state.isEmpty -> LimitsEmpty(onNewLimit, onNewSchedule)
            else -> {
                if (state.limits.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.b_limits_daily))
                    state.limits.forEachIndexed { index, row ->
                        if (index > 0) Hairline()
                        LimitRowView(row, { onEditLimit(row.id) }, { onSetEnabled(row.id, it) })
                    }
                }
                if (state.schedules.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.b_limits_schedules))
                    state.schedules.forEachIndexed { index, row ->
                        if (index > 0) Hairline()
                        ScheduleRowView(row, state.nowMinute, { onEditSchedule(row.id) }, { onSetEnabled(row.id, it) })
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (adding) {
        SrSheet(onDismiss = { adding = false }, title = stringResource(R.string.b_limits_add_title)) {
            ListRow(
                title = stringResource(R.string.b_limit),
                detail = stringResource(R.string.b_limits_add_limit_detail),
                onClick = { adding = false; onNewLimit() },
                below = { UsageStrand(1f) },
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.b_schedule),
                detail = stringResource(R.string.b_limits_add_schedule_detail),
                onClick = { adding = false; onNewSchedule() },
                below = { WindowStrand(9 * 60, 13 * 60) },
            )
        }
    }
}

@Composable
private fun ProtectionStrip(protection: Protection, onFix: () -> Unit) {
    Strip(
        kind = StripKind.Problem,
        title = stringResource(R.string.b_limits_broken),
        text = stringResource(
            if (protection == Protection.OFF) R.string.b_limits_broken_accessibility else R.string.b_limits_broken_usage
        ),
        action = stringResource(R.string.b_fix_it),
        onAction = onFix,
    )
}

@Composable
private fun LimitRowView(row: LimitRow, onClick: () -> Unit, onSetEnabled: (Boolean) -> Unit) {
    val resources = LocalContext.current.resources
    ListRow(
        title = row.name,
        detail = resources.limitStatusText(row.status),
        onClick = onClick,
        leading = { AppIconStack(row.apps) },
        trailing = { SrSwitch(row.enabled, onSetEnabled, row.name) },
        below = if (row.enabled) ({ UsageStrand(row.fraction) }) else null,
    )
}

@Composable
private fun ScheduleRowView(row: ScheduleRow, nowMinute: Int, onClick: () -> Unit, onSetEnabled: (Boolean) -> Unit) {
    val resources = LocalContext.current.resources
    val window = stringResource(
        R.string.b_comma, resources.windowText(row.startMinute, row.endMinute), resources.daysText(row.days),
    )
    val status = stringResource(
        R.string.b_comma,
        resources.scheduleStatusText(row.status),
        pluralStringResource(R.plurals.b_apps, row.appCount, row.appCount),
    )
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(row.name, style = SrType.title)
            if (row.enabled) WindowStrand(row.startMinute, row.endMinute, nowMinute = nowMinute)
            Small(window)
            Small(status)
        }
        SrSwitch(row.enabled, onSetEnabled, row.name)
    }
}

@Composable
private fun ColumnScope.LimitsEmpty(onNewLimit: () -> Unit, onNewSchedule: () -> Unit) {
    Spacer(Modifier.weight(1f))
    LooseThread(Modifier.bleed(), description = stringResource(R.string.b_limits_empty_picture))
    Spacer(Modifier.height(32.dp))
    Headline(stringResource(R.string.b_limits_empty_title))
    Spacer(Modifier.height(8.dp))
    Body(stringResource(R.string.b_limits_empty_text))
    Spacer(Modifier.height(24.dp))
    PrimaryButton(stringResource(R.string.b_limits_new_limit), onNewLimit, Modifier.fillMaxWidth())
    Spacer(Modifier.height(12.dp))
    OutlineButton(stringResource(R.string.b_limits_new_schedule), onNewSchedule, Modifier.fillMaxWidth())
    Spacer(Modifier.weight(1f))
}

@Composable
private fun LimitsSkeleton(visible: Boolean) {
    if (!visible) return
    val loading = stringResource(R.string.b_loading)
    Column(Modifier.semantics { contentDescription = loading }) {
        repeat(4) {
            Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Skeleton(Modifier.size(40.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Skeleton(Modifier.fillMaxWidth(.5f).height(16.dp))
                    Skeleton(Modifier.fillMaxWidth().height(8.dp))
                }
            }
        }
    }
}
