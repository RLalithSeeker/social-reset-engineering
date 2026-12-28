package com.socialreset.app.ui.limits

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.PerchedNumber
import com.socialreset.app.ui.crew.TailDial
import com.socialreset.app.ui.crew.TailWindow
import com.socialreset.app.ui.kit.AppIcon
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.CardShape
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
import com.socialreset.app.ui.kit.SoftButton
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.SrTextField
import com.socialreset.app.ui.kit.StepperRow
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.SwitchRow
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.minuteOfDayText
import com.socialreset.app.ui.kit.numeralText
import com.socialreset.app.ui.kit.travels
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.tnum
import com.socialreset.app.ui.today.rememberContainer
import com.socialreset.app.ui.today.rememberOwnLook

@Composable
fun RuleEditorRoute(
    kind: RuleKind,
    ruleId: String?,
    /** What a new rule starts with. */
    apps: List<AppRef>,
    together: Boolean,
    picked: List<AppRef>?,
    onPickApps: (List<AppRef>) -> Unit,
    /** Saved or deleted. */
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val viewModel = containerViewModel { container, saved -> RuleEditorViewModel(kind, ruleId, container.ruleRepository, saved, apps, together) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    LaunchedEffect(picked) { picked?.let(viewModel::applyPicked) }
    LaunchedEffect(state.finished) { if (state.finished) onDone() }
    val container = rememberContainer()
    val averages by produceState(emptyMap<String, Long>(), container) { container?.let { value = it.lastWeekAverages() } }
    val goBack = { if (!viewModel.back()) onBack() }
    BackHandler(state.at > 0) { goBack() }
    RuleEditorScreen(
        kind = kind,
        state = state,
        look = rememberOwnLook(),
        usualMinutes = usualMinutes(state.draft, averages),
        onEdit = viewModel::edit,
        onPickApps = {
            viewModel.expectApps()
            onPickApps(state.draft?.apps.orEmpty())
        },
        onSave = { viewModel.save(resources.appNames(state.draft?.apps.orEmpty().map { it.label })) },
        onSaveForRest = viewModel::saveForRest,
        onDelete = viewModel::delete,
        onBack = { goBack() },
    )
}

/** What the limit would have to cover: one app, or all of them when they share. Null without a reading or a single number. */
internal fun usualMinutes(draft: RuleDraft?, averageSeconds: Map<String, Long>): Int? {
    if (draft == null || draft.apps.isEmpty() || (draft.apps.size > 1 && !draft.shared)) return null
    return (draft.apps.sumOf { averageSeconds[it.packageName] ?: 0 } / 60).toInt().takeIf { it > 0 }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RuleEditorScreen(
    kind: RuleKind,
    state: RuleEditorUiState,
    look: KeeperLook,
    usualMinutes: Int?,
    onEdit: (RuleDraft.() -> RuleDraft) -> Unit,
    onPickApps: () -> Unit,
    onSave: () -> Unit,
    onSaveForRest: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    val isLimit = kind == RuleKind.LIMIT
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val anchors = remember { DraftProblem.entries.associateWith { BringIntoViewRequester() } }
    LaunchedEffect(state.refusals) {
        if (state.refusals > 0) state.problems.minOrNull()?.let { anchors.getValue(it).bringIntoView() }
    }
    val draft = state.draft
    // Longer than the tail: null until the draft is there to tell.
    var chosenLong by rememberSaveable(state.at) { mutableStateOf<Boolean?>(null) }
    val long = chosenLong ?: ((draft?.minutes ?: 0) > DIAL_MINUTES)
    PageScreen(
        title = when {
            state.count > 1 -> stringResource(R.string.b_share_step, state.at + 1, state.count)
            else -> stringResource(if (isLimit) R.string.b_limit else R.string.b_schedule)
        },
        onBack = onBack,
        field = if (!isLimit && draft != null && draft.isOvernight) Field.Night else Field.Limits,
        actions = {
            if (!state.isNew && draft != null) {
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
            val set = when {
                !isLimit -> stringResource(R.string.b_schedule_save)
                draft == null -> stringResource(R.string.b_limit_save)
                draft.minutes == 0 -> stringResource(R.string.b_limit_set_closed)
                else -> stringResource(R.string.b_limit_set, durationText(draft.minutes * 60L))
            }
            PrimaryButton(
                state.next?.let { stringResource(R.string.b_share_next, set, it.label) } ?: set,
                onSave,
                Modifier.fillMaxWidth(),
                enabled = draft != null,
                loading = state.busy,
            )
            if (state.count - state.at > 2) {
                QuietButton(stringResource(R.string.b_share_rest), onSaveForRest, Modifier.fillMaxWidth().padding(top = 4.dp), enabled = !state.busy)
            }
        },
        hero = {
            if (draft != null) {
                val header = @Composable {
                    Column(Modifier.bringIntoViewRequester(anchors.getValue(DraftProblem.NO_APPS))) {
                        RuleHeader(draft, DraftProblem.NO_APPS in state.problems, onPickApps)
                    }
                }
                if (isLimit) {
                    MinutesDial(draft, look, usualMinutes, long, onEdit, header)
                } else {
                    header()
                    val seconds = Math.floorMod(draft.endMinute - draft.startMinute, RuleDraft.MAX_MINUTES) * 60L
                    Spacer(Modifier.height(20.dp))
                    PerchedNumber(
                        numeralText(seconds), look, Modifier.fillMaxWidth(), description = durationText(seconds), asleep = draft.isOvernight,
                    )
                }
            }
        },
    ) {
        if (draft == null) return@PageScreen
        if (isLimit) MinuteChips(draft, long, { chosenLong = it }, onEdit)
        else {
            Column(Modifier.bringIntoViewRequester(anchors.getValue(DraftProblem.EMPTY_WINDOW))) {
                WindowSection(draft, onEdit)
            }
        }
        Column(Modifier.bringIntoViewRequester(anchors.getValue(DraftProblem.NO_DAYS))) {
            SectionTitle(stringResource(if (isLimit) R.string.b_days else R.string.b_days_start))
            DayToggles(draft.days, { onEdit { copy(days = it) } })
            if (DraftProblem.NO_DAYS in state.problems) ErrorLine(stringResource(R.string.b_pick_day), Modifier.padding(top = 8.dp))
        }
        if (draft.apps.isNotEmpty() && state.count == 1) AppsSection(draft, onEdit, onPickApps)
        if (isLimit && draft.apps.size > 1) {
            SwitchRow(
                title = stringResource(R.string.b_limit_share),
                detail = if (draft.shared) stringResource(R.string.b_limit_share_on, draft.minutes, draft.apps.size)
                else stringResource(R.string.b_limit_share_off, draft.minutes),
                checked = draft.shared,
                onChange = { onEdit { copy(shared = it) } },
            )
        }
        Spacer(Modifier.height(28.dp))
        SrTextField(
            value = draft.name,
            onValueChange = { onEdit { copy(name = it) } },
            label = stringResource(R.string.b_name),
            placeholder = stringResource(R.string.b_name_placeholder),
            maxLength = RuleDraft.MAX_NAME,
        )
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

/** True when the window holds the middle of the night. The Keeper sleeps through it. */
private val RuleDraft.isOvernight: Boolean
    get() = Math.floorMod(3 * 60 - startMinute, RuleDraft.MAX_MINUTES) < Math.floorMod(endMinute - startMinute, RuleDraft.MAX_MINUTES)

/** Which apps this is about. The icons are the ones from the tapped card. */
@Composable
private fun RuleHeader(draft: RuleDraft, missing: Boolean, onPickApps: () -> Unit) {
    if (draft.apps.isEmpty()) {
        SoftButton(stringResource(R.string.b_picker_title), onPickApps, Modifier.fillMaxWidth())
        if (missing) ErrorLine(stringResource(R.string.b_pick_app), Modifier.padding(top = 8.dp))
        return
    }
    val names = LocalContext.current.resources.appNames(draft.apps.map { it.label })
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        RuleIcons(draft.id, draft.apps)
        Text(
            draft.name.trim().ifEmpty { names }, Modifier.weight(1f), color = LocalField.current.ink,
            style = SrType.headlineSmall.capScale(1.2f), maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** As long as the tail gets, one band for five minutes. A longer limit is a number with a stepper. */
private const val DIAL_MINUTES = 180

@Composable
private fun MinutesDial(
    draft: RuleDraft, look: KeeperLook, usualMinutes: Int?, long: Boolean, onEdit: (RuleDraft.() -> RuleDraft) -> Unit, header: @Composable () -> Unit,
) {
    val label = stringResource(R.string.b_minutes_a_day)
    val words = if (draft.minutes == 0) stringResource(R.string.b_limit_chip_closed)
    else stringResource(R.string.b_limit_a_day, durationText(draft.minutes * 60L))
    val change: (Int) -> Unit = { onEdit { copy(minutes = it) } }
    if (long) {
        header()
        PerchedNumber(numeralText(draft.minutes * 60L), look, Modifier.fillMaxWidth(), description = words)
        StepperRow(
            label, draft.minutes, change, 0..RuleDraft.MAX_MINUTES, durationText(draft.minutes * 60L), Modifier.padding(top = 20.dp, bottom = 16.dp), step = 15,
        )
    } else {
        val usual = usualMinutes?.takeIf { it <= DIAL_MINUTES }
        val high = (LocalConfiguration.current.screenHeightDp - 372).coerceIn(400, 540)
        TailDial(
            draft.minutes, change, look, label, words, Modifier.fillMaxWidth().padding(bottom = 24.dp).height(high.dp), 0..DIAL_MINUTES,
            usualMinutes = usual, usualLabel = usual?.let { stringResource(R.string.b_limit_usual, durationText(it * 60L)) }, corner = header,
        )
    }
}

@Composable
private fun MinuteChips(draft: RuleDraft, long: Boolean, onLong: (Boolean) -> Unit, onEdit: (RuleDraft.() -> RuleDraft) -> Unit) = ChipRow(wrap = false) {
    listOf(0, 15, 30, 60).forEach { minutes ->
        Chip(
            text = if (minutes == 0) stringResource(R.string.b_limit_chip_closed) else stringResource(R.string.b_min, minutes),
            selected = draft.minutes == minutes,
            onClick = {
                onLong(false)
                onEdit { copy(minutes = minutes) }
            },
        )
    }
    Chip(
        text = stringResource(R.string.b_limit_chip_long),
        selected = long,
        onClick = {
            onLong(!long)
            if (long) onEdit { copy(minutes = minutes.coerceAtMost(DIAL_MINUTES)) }
        },
    )
}

@Composable
private fun AppsSection(draft: RuleDraft, onEdit: (RuleDraft.() -> RuleDraft) -> Unit, onPickApps: () -> Unit) {
    SectionTitle(stringResource(R.string.b_apps_title))
    draft.apps.forEach { app ->
        ListRow(
            title = app.label,
            leading = { AppIcon(app.packageName, app.label, Modifier.travels("app/${app.packageName}")) },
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
    SectionTitle(stringResource(R.string.b_schedule_between), first = true)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TimeField(stringResource(R.string.b_schedule_starts), draft.startMinute, !valid, Modifier.weight(1f)) { picking = WindowEnd.START }
        TimeField(stringResource(R.string.b_schedule_ends), draft.endMinute, !valid, Modifier.weight(1f)) { picking = WindowEnd.END }
    }
    if (valid) {
        Spacer(Modifier.height(16.dp))
        TailWindow(draft.startMinute, draft.endMinute)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Small("12 AM")
            Small("12 PM")
            Small("12 AM")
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
    Column(
        modifier
            .clip(CardShape)
            .background(Dye.raised)
            .border(if (wrong) 2.dp else 1.5.dp, if (wrong) Dye.rust else Dye.outline, CardShape)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.b_schedule_change_time), onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Small(label)
        Text(minuteOfDayText(minute), style = SrType.headlineSmall.tnum().capScale(1.2f), maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(title: String, minute: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberTimePickerState(initialHour = minute / 60, initialMinute = minute % 60, is24Hour = false)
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
