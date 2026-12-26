package com.socialreset.app.ui.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.passes.PassSource
import com.socialreset.app.ui.block.minuteOfDay
import com.socialreset.app.ui.block.usedOf
import com.socialreset.app.ui.checkin.RememberQuestion
import com.socialreset.app.ui.kit.AppIconStack
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.OnResume
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.SectionTitle
import com.socialreset.app.ui.kit.Skeleton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.TabScreen
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.countdownText
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.minuteOfDayText
import com.socialreset.app.ui.kit.rememberDelayed
import com.socialreset.app.ui.kit.totalText
import com.socialreset.app.ui.shell.UiPrefs
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.thread.BandDay
import com.socialreset.app.ui.thread.HourRows
import com.socialreset.app.ui.thread.KeptBand
import com.socialreset.app.ui.thread.UsageStrand
import com.socialreset.app.ui.thread.WindowStrand
import com.socialreset.app.ui.thread.thread
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

class TodayActions(
    val onInsights: () -> Unit = {},
    val onFixPermissions: () -> Unit = {},
    val onNewLimit: () -> Unit = {},
    val onEditLimit: (String) -> Unit = {},
    val onEditSchedule: (String) -> Unit = {},
    val onEndPass: (String) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onAnswerNote: (Boolean) -> Unit = {},
)

@Composable
fun TodayRoute(
    onInsights: () -> Unit,
    onFixPermissions: () -> Unit,
    onNewLimit: () -> Unit,
    onEditLimit: (String) -> Unit,
    onEditSchedule: (String) -> Unit,
) {
    val context = LocalContext.current
    val viewModel = containerViewModel { container, _ ->
        TodayViewModel(
            container.insightsRepository, container.usageRepository, container.ruleRepository, container.passManager,
            container.permissionChecker, container.keeperRepository, UiPrefs.of(context), container.packageCatalog::label, container.timeSource,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    OnResume(viewModel::refresh)
    TodayScreen(
        state,
        TodayActions(
            onInsights, onFixPermissions, onNewLimit, onEditLimit, onEditSchedule,
            onEndPass = viewModel::endPass, onRetry = viewModel::refresh, onAnswerNote = viewModel::answerNote,
        ),
    )
}

@Composable
fun TodayScreen(ui: TodayUi?, actions: TodayActions) = TabScreen(
    stringResource(R.string.a_today),
    actions = { SrIconButton(R.drawable.ic_insights, stringResource(R.string.a_insights), actions.onInsights) },
) {
    val skeleton = rememberDelayed(ui == null || ui.loading)
    if (ui == null || ui.loading) {
        if (skeleton) TodaySkeleton()
        return@TabScreen
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ProtectionLine(ui, actions)
        ui.passes.forEach { pass ->
            val until = clockTime(pass.expiresAt)
            val emergency = pass.source == PassSource.EMERGENCY
            Strip(
                if (emergency) StripKind.Emergency else StripKind.Pass,
                pass.packageName?.let { stringResource(R.string.a_open_until, ui.labels[it] ?: it, until) }
                    ?: stringResource(R.string.a_everything_open_until, until),
                text = stringResource(R.string.a_time_left, countdownText(pass.expiresAt - ui.now)),
                action = stringResource(R.string.a_end_now), onAction = { actions.onEndPass(pass.id) },
            )
        }
        if (ui.failed) {
            Strip(
                StripKind.Problem, stringResource(R.string.a_read_failed),
                text = ui.readingAt?.let { stringResource(R.string.a_read_failed_text, clockTime(it)) }.orEmpty(),
                action = stringResource(R.string.a_try_again), onAction = actions.onRetry,
            )
        }
        ui.note?.let { PlainCard { RememberQuestion(it, false, actions.onAnswerNote) } }
    }
    if (!ui.failed || ui.totalSeconds != null) Usage(ui)
    if (!ui.hasRules) {
        SectionTitle(stringResource(R.string.a_first_limit))
        Body(stringResource(R.string.a_first_limit_text))
        PrimaryButton(stringResource(R.string.a_set_limit), actions.onNewLimit, Modifier.padding(top = 16.dp))
    }
    if (ui.limits.isNotEmpty()) {
        SectionTitle(stringResource(if (ui.limits.any { it.fraction >= .75f }) R.string.a_close_to_limit else R.string.a_your_limits))
        ui.limits.forEachIndexed { i, line ->
            if (i > 0) Hairline()
            ListRow(
                line.name, detail = limitText(line), onClick = { actions.onEditLimit(line.id) },
                leading = { AppIconStack(line.apps) }, below = { UsageStrand(line.fraction) },
            )
        }
    }
    ui.schedule?.let { ScheduleSection(ui, it, actions) }
    ui.band?.takeIf { ui.hasRules || it.streak > 0 }?.let { Band(ui, it) }
    QuietButton(
        stringResource(R.string.a_read_week), actions.onInsights, Modifier.padding(top = 16.dp).offset(x = (-16).dp),
        trailingIcon = R.drawable.ic_chevron_right,
    )
}

@Composable
private fun ProtectionLine(ui: TodayUi, actions: TodayActions) {
    val status = ui.status ?: return
    val accessibility = status.accessibilityEnabled && status.enforcementRunning
    if (accessibility && status.usageAccess) {
        Row(Modifier.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp), tint = Dye.leaf)
            Small(stringResource(R.string.a_protection_on), color = Dye.leaf)
        }
    } else {
        Strip(
            StripKind.Problem, stringResource(R.string.a_limits_not_working),
            text = stringResource(
                when {
                    !accessibility && !status.usageAccess -> R.string.a_missing_both
                    !accessibility -> R.string.a_missing_accessibility
                    else -> R.string.a_missing_usage
                }
            ),
            action = stringResource(R.string.a_fix_it), onAction = actions.onFixPermissions,
        )
    }
}

@Composable
private fun Usage(ui: TodayUi) {
    val total = ui.totalSeconds
    if (total == null) {
        Text(stringResource(R.string.a_no_reading), Modifier.padding(top = 24.dp), style = SrType.display.capScale(1.2f))
        Small(stringResource(R.string.a_no_reading_text), Modifier.padding(top = 4.dp))
        return
    }
    val weekday = ui.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val difference = ui.usualSeconds?.let { total - it }
    Text(totalText(total), Modifier.padding(top = 16.dp), style = SrType.display.capScale(1.2f))
    Small(
        when {
            difference == null -> stringResource(R.string.a_so_far)
            difference <= -60 -> stringResource(R.string.a_less_than_usual, durationText(-difference), weekday)
            difference >= 60 -> stringResource(R.string.a_more_than_usual, durationText(difference), weekday)
            else -> stringResource(R.string.a_same_as_usual, weekday)
        },
        Modifier.padding(top = 4.dp),
    )
    HourRows(total, ui.limitedSeconds, Modifier.padding(top = 16.dp))
    Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(4.dp)) {
        Legend(true, durationText(ui.limitedSeconds), stringResource(R.string.a_in_limited))
        Legend(false, durationText(total - ui.limitedSeconds.coerceAtMost(total)), stringResource(R.string.a_everything_else))
    }
}

@Composable
private fun Legend(limited: Boolean, time: String, what: String) = Row(
    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Canvas(Modifier.size(28.dp, 14.dp)) {
        val inset = (if (limited) 7 else 4).dp.toPx()
        thread(
            Offset(inset, center.y), Offset(size.width - inset, center.y), if (limited) Dye.madder else Dye.outline,
            (if (limited) 12 else 5).dp.toPx(),
        )
    }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(Dye.ink, fontWeight = FontWeight.Bold)) { append(time) }
            append(" $what")
        },
        style = SrType.small, color = Dye.inkSoft,
    )
}

@Composable
private fun limitText(line: LimitLine): String {
    val used = line.usedSeconds
    return when {
        line.openUntil != null -> stringResource(R.string.a_line_open_until, clockTime(line.openUntil))
        used == null -> stringResource(R.string.a_no_reading)
        line.limitSeconds == 0L -> stringResource(R.string.a_line_closed_today)
        used >= line.limitSeconds && (line.shared || line.apps.size == 1) -> stringResource(R.string.a_line_used_up)
        line.shared -> stringResource(R.string.a_line_shared, usedOf(used, line.limitSeconds))
        line.apps.size > 1 -> stringResource(R.string.a_line_most_used, usedOf(used, line.limitSeconds))
        else -> usedOf(used, line.limitSeconds)
    }
}

@Composable
private fun ScheduleSection(ui: TodayUi, line: ScheduleLine, actions: TodayActions) {
    val rule = line.rule
    val evening = line.activeUntil == null && line.startsAt != null && rule.startMinuteOfDay >= 17 * 60 &&
        minuteOfDay(ui.now) < rule.startMinuteOfDay
    SectionTitle(
        stringResource(if (line.activeUntil != null) R.string.a_on_now else if (evening) R.string.a_tonight else R.string.a_next_schedule)
    )
    val state = if (line.activeUntil != null) stringResource(R.string.a_ends_at, clockTime(line.activeUntil))
    else stringResource(R.string.a_starts_in, durationText((line.startsAt ?: ui.now) - ui.now + 59))
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { actions.onEditSchedule(rule.id) }.heightIn(min = 64.dp).padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(rule.name, Modifier.weight(1f), style = SrType.title)
            Small(state)
        }
        WindowStrand(rule.startMinuteOfDay, rule.endMinuteOfDay, nowMinute = minuteOfDay(ui.now))
        Small(
            pluralStringResource(
                R.plurals.a_window_apps, rule.apps.size, minuteOfDayText(rule.startMinuteOfDay), minuteOfDayText(rule.endMinuteOfDay), rule.apps.size,
            )
        )
    }
}

@Composable
private fun Band(ui: TodayUi, band: BandUi) {
    SectionTitle(
        if (band.streak > 0) pluralStringResource(R.plurals.a_kept_in_a_row, band.streak, band.streak) else stringResource(R.string.a_kept_days)
    )
    KeptBand(
        band.days,
        band.dates.map { if (it == ui.date) stringResource(R.string.a_today) else weekday(it, TextStyle.SHORT) },
    )
    val cut = band.days.zip(band.dates).lastOrNull { it.first == BandDay.Cut }?.second
    if (cut != null) {
        val day = if (cut == ui.date) stringResource(R.string.a_today) else weekday(cut, TextStyle.FULL)
        Small(stringResource(if (cut == ui.date) R.string.a_cut_today else R.string.a_cut_day, day), Modifier.padding(top = 12.dp))
    }
}

private fun weekday(date: LocalDate, style: TextStyle) = date.dayOfWeek.getDisplayName(style, Locale.ENGLISH)

@Composable
private fun TodaySkeleton() {
    val words = stringResource(R.string.a_loading_today)
    Column(Modifier.semantics { contentDescription = words }) {
        Skeleton(Modifier.width(150.dp).height(16.dp))
        Skeleton(Modifier.padding(top = 16.dp).width(220.dp).height(46.dp))
        Skeleton(Modifier.padding(top = 12.dp).width(270.dp).height(16.dp))
        repeat(4) { Skeleton(Modifier.padding(top = 16.dp).fillMaxWidth(if (it == 3) .6f else 1f).height(18.dp)) }
        Skeleton(Modifier.padding(top = 32.dp).width(180.dp).height(22.dp))
        repeat(2) {
            Row(Modifier.padding(vertical = 14.dp), Arrangement.spacedBy(14.dp)) {
                Skeleton(Modifier.size(40.dp))
                Column(Modifier.weight(1f)) {
                    Skeleton(Modifier.width(130.dp).height(16.dp))
                    Skeleton(Modifier.padding(top = 8.dp).fillMaxWidth().height(8.dp))
                }
            }
        }
    }
}
