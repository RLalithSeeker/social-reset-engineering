package com.socialreset.app.ui.limits

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.enforcement.AccessibilityEnforcementService
import com.socialreset.app.platform.PermissionChecker.Protection
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperItem
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.Pose
import com.socialreset.app.ui.crew.TailBar
import com.socialreset.app.ui.crew.TailMode
import com.socialreset.app.ui.crew.TailWindow
import com.socialreset.app.ui.crew.rememberAppItem
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.IconLook
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.OnResume
import com.socialreset.app.ui.kit.OutlineButton
import com.socialreset.app.ui.kit.PlainCard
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
import com.socialreset.app.ui.kit.arrive
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.rememberDelayed
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.today.KeeperMoment
import com.socialreset.app.ui.today.rememberOwnLook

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
    LimitsScreen(state, rememberOwnLook(), onNewLimit, onNewSchedule, onEditLimit, onEditSchedule, onFixPermissions, viewModel::setEnabled)
}

@Composable
fun LimitsScreen(
    state: LimitsUiState,
    look: KeeperLook,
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
        field = Field.Limits,
        hero = {
            when {
                state.loading -> KeeperMoment(look, mood = Mood.Listen)
                state.isEmpty -> KeeperMoment(
                    look, title = stringResource(R.string.b_limits_empty_title), text = stringResource(R.string.b_limits_empty_text),
                    pose = Pose.Hold, item = remember { KeeperItem(null, "?") }, description = stringResource(R.string.b_limits_empty_picture),
                )
                else -> ClosedNow(state, look)
            }
        },
    ) {
        if (state.protection != Protection.ON) {
            ProtectionStrip(state.protection, onFixPermissions)
            Spacer(Modifier.height(16.dp))
        }
        when {
            state.loading -> LimitsSkeleton(rememberDelayed(true))
            state.isEmpty -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryButton(stringResource(R.string.b_limits_new_limit), onNewLimit, Modifier.fillMaxWidth())
                OutlineButton(stringResource(R.string.b_limits_new_schedule), onNewSchedule, Modifier.fillMaxWidth())
            }
            else -> {
                if (state.limits.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.b_limits_daily), first = state.protection == Protection.ON)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.limits.forEachIndexed { index, row ->
                            LimitCard(row, Modifier.arrive(index), { onEditLimit(row.id) }, { onSetEnabled(row.id, it) })
                        }
                    }
                }
                if (state.schedules.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.b_limits_schedules), first = state.protection == Protection.ON && state.limits.isEmpty())
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.schedules.forEachIndexed { index, row ->
                            ScheduleCard(
                                row, state.nowMinute, Modifier.arrive(state.limits.size + index),
                                { onEditSchedule(row.id) }, { onSetEnabled(row.id, it) },
                            )
                        }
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
                below = { TailBar(1f, Modifier.padding(vertical = 8.dp), knotted = true) },
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.b_schedule),
                detail = stringResource(R.string.b_limits_add_schedule_detail),
                onClick = { adding = false; onNewSchedule() },
                below = { TailWindow(9 * 60, 13 * 60, Modifier.padding(vertical = 8.dp)) },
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

/** Its tail is the shackle: shut while a rule closes something. It sits on the app that is used up. */
@Composable
private fun ClosedNow(state: LimitsUiState, look: KeeperLook) {
    val usedUp = state.limits.filter {
        it.status == LimitStatus.UsedUp || it.status == LimitStatus.AlwaysClosed || it.status is LimitStatus.SomeUsedUp
    }
    val closing = usedUp.size + state.schedules.count { it.status is ScheduleStatus.On }
    // Only a rule with one app says for certain which app is closed.
    val app = usedUp.firstOrNull { it.apps.size == 1 }?.apps?.single()
    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(
            if (closing == 0) stringResource(R.string.b_limits_closing_none) else pluralStringResource(R.plurals.b_limits_closing, closing, closing),
            Modifier.weight(1f), color = LocalField.current.ink, style = SrType.headlineSmall.capScale(1.2f),
        )
        Keeper(
            look, Modifier.size(150.dp, 188.dp), if (app == null) Pose.Sit else Pose.SitOnItem,
            tail = TailMode.Lock(open = closing == 0), item = app?.let { rememberAppItem(it.packageName, it.label) },
        )
    }
}

@Composable
private fun LimitCard(row: LimitRow, modifier: Modifier, onClick: () -> Unit, onSetEnabled: (Boolean) -> Unit) = PlainCard(modifier, onClick = onClick) {
    val resources = LocalContext.current.resources
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        RuleIcons(row.id, row.apps)
        Column(Modifier.weight(1f)) {
            Text(row.name, style = SrType.title)
            Small(resources.limitStatusText(row.status))
        }
        SrSwitch(row.enabled, onSetEnabled, row.name)
    }
    if (row.enabled) {
        val closed = row.status == LimitStatus.UsedUp || row.status == LimitStatus.AlwaysClosed
        TailBar(row.fraction, Modifier.padding(top = 12.dp), knotted = closed)
    }
}

@Composable
private fun ScheduleCard(
    row: ScheduleRow, nowMinute: Int, modifier: Modifier, onClick: () -> Unit, onSetEnabled: (Boolean) -> Unit,
) = PlainCard(modifier, onClick = onClick) {
    val resources = LocalContext.current.resources
    val window = stringResource(
        R.string.b_comma, resources.windowText(row.startMinute, row.endMinute), resources.daysText(row.days),
    )
    val status = stringResource(
        R.string.b_comma,
        resources.scheduleStatusText(row.status),
        pluralStringResource(R.plurals.b_apps, row.appCount, row.appCount),
    )
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(row.name, style = SrType.title)
            Small(status)
        }
        SrSwitch(row.enabled, onSetEnabled, row.name)
    }
    if (row.enabled) TailWindow(row.startMinute, row.endMinute, Modifier.padding(vertical = 12.dp), nowMinute = nowMinute)
    Small(window)
}

@Composable
private fun LimitsSkeleton(visible: Boolean) {
    if (!visible) return
    val loading = stringResource(R.string.b_loading)
    Column(Modifier.semantics { contentDescription = loading }, Arrangement.spacedBy(10.dp)) {
        repeat(3) { Skeleton(Modifier.fillMaxWidth().height(104.dp)) }
    }
}
