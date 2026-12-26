package com.socialreset.app.ui.limits

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.kit.AppIcon
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Chip
import com.socialreset.app.ui.kit.ChipRow
import com.socialreset.app.ui.kit.DayToggles
import com.socialreset.app.ui.kit.ErrorLine
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.SectionTitle
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.SrTextField
import com.socialreset.app.ui.kit.Stepper
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.SwitchRow
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.minuteOfDayText
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.tnum
import com.socialreset.app.ui.thread.WindowStrand

@Composable
fun LimitEditorRoute(ruleId: String?, picked: List<AppRef>?, onPickApps: (current: List<AppRef>) -> Unit, onClose: () -> Unit) =
    RuleEditorRoute(RuleKind.LIMIT, ruleId, picked, onPickApps, onClose)

@Composable
fun ScheduleEditorRoute(ruleId: String?, picked: List<AppRef>?, onPickApps: (current: List<AppRef>) -> Unit, onClose: () -> Unit) =
    RuleEditorRoute(RuleKind.SCHEDULE, ruleId, picked, onPickApps, onClose)

@Composable
private fun RuleEditorRoute(
    kind: RuleKind,
    ruleId: String?,
    picked: List<AppRef>?,
    onPickApps: (List<AppRef>) -> Unit,
    onClose: () -> Unit,
) {
    val viewModel = containerViewModel { container, saved -> RuleEditorViewModel(kind, ruleId, container.ruleRepository, saved) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    LaunchedEffect(picked) { picked?.let(viewModel::applyPicked) }
    LaunchedEffect(state.finished) { if (state.finished) onClose() }
    RuleEditorScreen(
        kind = kind,
        state = state,
        onEdit = viewModel::edit,
        onPickApps = {
            viewModel.expectApps()
            onPickApps(state.draft?.apps.orEmpty())
        },
        onSave = { viewModel.save(resources.appNames(state.draft?.apps.orEmpty().map { it.label })) },
        onDelete = viewModel::delete,
        onBack = onClose,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RuleEditorScreen(
    kind: RuleKind,
    state: RuleEditorUiState,
    onEdit: (RuleDraft.() -> RuleDraft) -> Unit,
    onPickApps: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    val isLimit = kind == RuleKind.LIMIT
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val anchors = remember { DraftProblem.entries.associateWith { BringIntoViewRequester() } }
    LaunchedEffect(state.refusals) {
        if (state.refusals > 0) state.problems.minOrNull()?.let { anchors.getValue(it).bringIntoView() }
    }
    PageScreen(
        title = stringResource(if (isLimit) R.string.b_limit else R.string.b_schedule),
        onBack = onBack,
        actions = {
            if (!state.isNew && state.draft != null) {
                SrIconButton(
                    R.drawable.ic_delete,
                    stringResource(if (isLimit) R.string.b_limit_delete else R.string.b_schedule_delete),
                    { confirmDelete = true },
                    enabled = !state.busy,
                )
            }
        },
        dock = {
            if (state.saveFailed) {
                Strip(StripKind.Problem, stringResource(R.string.b_save_failed), text = stringResource(R.string.b_save_failed_text))
                Spacer(Modifier.height(12.dp))
            }
            PrimaryButton(
                stringResource(if (isLimit) R.string.b_limit_save else R.string.b_schedule_save),
                onSave,
                Modifier.fillMaxWidth(),
                enabled = state.draft != null,
                loading = state.busy,
            )
        },
    ) {
        val draft = state.draft ?: return@PageScreen
        SrTextField(
            value = draft.name,
            onValueChange = { onEdit { copy(name = it) } },
            label = stringResource(R.string.b_name),
            placeholder = stringResource(R.string.b_name_placeholder),
            maxLength = RuleDraft.MAX_NAME,
        )
        if (isLimit) {
            MinutesSection(draft, onEdit)
        } else {
            Column(Modifier.bringIntoViewRequester(anchors.getValue(DraftProblem.EMPTY_WINDOW))) {
                WindowSection(draft, onEdit)
            }
        }
        Column(Modifier.bringIntoViewRequester(anchors.getValue(DraftProblem.NO_APPS))) {
            AppsSection(draft, onEdit, onPickApps)
            if (DraftProblem.NO_APPS in state.problems) ErrorLine(stringResource(R.string.b_pick_app))
        }
        if (isLimit && draft.apps.size > 1) {
            Hairline()
            SwitchRow(
                title = stringResource(R.string.b_limit_share),
                detail = if (draft.shared) stringResource(R.string.b_limit_share_on, draft.minutes, draft.apps.size)
                else stringResource(R.string.b_limit_share_off, draft.minutes),
                checked = draft.shared,
                onChange = { onEdit { copy(shared = it) } },
            )
        }
        Column(Modifier.bringIntoViewRequester(anchors.getValue(DraftProblem.NO_DAYS))) {
            SectionTitle(stringResource(if (isLimit) R.string.b_days else R.string.b_days_start))
            DayToggles(draft.days, { onEdit { copy(days = it) } })
            if (DraftProblem.NO_DAYS in state.problems) ErrorLine(stringResource(R.string.b_pick_day))
        }
        Spacer(Modifier.height(24.dp))
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(if (isLimit) R.string.b_limit_delete_title else R.string.b_schedule_delete_title),
            text = stringResource(if (isLimit) R.string.b_limit_delete_text else R.string.b_schedule_delete_text),
            confirm = stringResource(if (isLimit) R.string.b_limit_delete else R.string.b_schedule_delete),
            keep = stringResource(R.string.b_keep_it),
            onConfirm = { confirmDelete = false; onDelete() },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun ColumnScope.MinutesSection(draft: RuleDraft, onEdit: (RuleDraft.() -> RuleDraft) -> Unit) {
    val title = stringResource(R.string.b_minutes_a_day)
    SectionTitle(title)
    Stepper(
        value = draft.minutes,
        onChange = { onEdit { copy(minutes = it) } },
        range = 0..RuleDraft.MAX_MINUTES,
        text = stringResource(R.string.b_min, draft.minutes),
        label = title,
    )
    Spacer(Modifier.height(12.dp))
    ChipRow {
        listOf(0, 15, 30, 60).forEach { minutes ->
            Chip(
                text = if (minutes == 0) stringResource(R.string.b_limit_chip_closed) else minutes.toString(),
                selected = draft.minutes == minutes,
                onClick = { onEdit { copy(minutes = minutes) } },
            )
        }
    }
}

@Composable
private fun AppsSection(draft: RuleDraft, onEdit: (RuleDraft.() -> RuleDraft) -> Unit, onPickApps: () -> Unit) {
    SectionTitle(stringResource(R.string.b_apps_title))
    draft.apps.forEach { app ->
        ListRow(
            title = app.label,
            leading = { AppIcon(app.packageName, app.label) },
            trailing = {
                SrIconButton(
                    R.drawable.ic_close,
                    stringResource(R.string.b_app_remove, app.label),
                    { onEdit { copy(apps = apps.filterNot { it.packageName == app.packageName }) } },
                )
            },
        )
        Hairline()
    }
    QuietButton(stringResource(R.string.b_apps_add), onPickApps, icon = R.drawable.ic_plus)
}

private enum class WindowEnd { START, END }

@Composable
private fun WindowSection(draft: RuleDraft, onEdit: (RuleDraft.() -> RuleDraft) -> Unit) {
    var picking by rememberSaveable { mutableStateOf<WindowEnd?>(null) }
    val valid = draft.startMinute != draft.endMinute
    SectionTitle(stringResource(R.string.b_schedule_between))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TimeField(stringResource(R.string.b_schedule_starts), draft.startMinute, !valid, Modifier.weight(1f)) { picking = WindowEnd.START }
        TimeField(stringResource(R.string.b_schedule_ends), draft.endMinute, !valid, Modifier.weight(1f)) { picking = WindowEnd.END }
    }
    if (valid) {
        Spacer(Modifier.height(16.dp))
        WindowStrand(draft.startMinute, draft.endMinute)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Small("00:00")
            Small("12:00")
            Small("24:00")
        }
        Spacer(Modifier.height(12.dp))
        Body(LocalContext.current.resources.windowSummary(draft.startMinute, draft.endMinute))
    } else {
        ErrorLine(stringResource(R.string.b_schedule_same))
    }
    picking?.let { end ->
        TimeDialog(
            title = stringResource(if (end == WindowEnd.START) R.string.b_schedule_starts else R.string.b_schedule_ends),
            minute = if (end == WindowEnd.START) draft.startMinute else draft.endMinute,
            onPick = { minute ->
                picking = null
                onEdit { if (end == WindowEnd.START) copy(startMinute = minute) else copy(endMinute = minute) }
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun TimeField(label: String, minute: Int, wrong: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(Dye.raised)
            .border(if (wrong) 2.dp else 1.5.dp, if (wrong) Dye.rust else Dye.outline, shape)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.b_schedule_change_time), onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Small(label)
        Text(minuteOfDayText(minute), style = SrType.headline.tnum().capScale(1.2f), maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(title: String, minute: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberTimePickerState(initialHour = minute / 60, initialMinute = minute % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = SrType.headlineSmall) },
        // The dial does not fit on a phone lying on its side.
        text = { if (LocalConfiguration.current.screenHeightDp < 560) TimeInput(picker) else TimePicker(picker) },
        confirmButton = { QuietButton(stringResource(R.string.b_schedule_set_time), { onPick(picker.hour * 60 + picker.minute) }) },
        dismissButton = { QuietButton(stringResource(R.string.b_cancel), onDismiss) },
        containerColor = Dye.raised,
        titleContentColor = Dye.ink,
    )
}
