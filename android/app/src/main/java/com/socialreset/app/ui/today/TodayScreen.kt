package com.socialreset.app.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.passes.PassSource
import com.socialreset.app.ui.block.minuteOfDay
import com.socialreset.app.ui.block.usedOf
import com.socialreset.app.ui.checkin.RememberQuestion
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperItem
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.PerchedNumber
import com.socialreset.app.ui.crew.Pose
import com.socialreset.app.ui.crew.TailBar
import com.socialreset.app.ui.crew.TailCoil
import com.socialreset.app.ui.crew.TailDays
import com.socialreset.app.ui.crew.TailMode
import com.socialreset.app.ui.crew.TailWindow
import com.socialreset.app.ui.insights.LimitedShare
import com.socialreset.app.ui.kit.Body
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
import com.socialreset.app.ui.kit.arrive
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.countdownText
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.minuteOfDayText
import com.socialreset.app.ui.kit.numeralText
import com.socialreset.app.ui.kit.rememberDelayed
import com.socialreset.app.ui.kit.totalText
import com.socialreset.app.ui.limits.RuleIcons
import com.socialreset.app.ui.shell.UiPrefs
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.tnum
import java.time.LocalDate
import java.time.LocalTime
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
    /** Null once the guide was opened. */
    val onGuide: (() -> Unit)? = null,
)

@Composable
fun TodayRoute(
    onInsights: () -> Unit,
    onFixPermissions: () -> Unit,
    onNewLimit: () -> Unit,
    onGuide: () -> Unit,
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
    val guideSeen by UiPrefs.of(context).guideSeen.collectAsStateWithLifecycle()
    OnResume(viewModel::refresh)
    TodayScreen(
        state,
        rememberOwnLook(),
        TodayActions(
            onInsights, onFixPermissions, onNewLimit, onEditLimit, onEditSchedule,
            onEndPass = viewModel::endPass, onRetry = viewModel::refresh, onAnswerNote = viewModel::answerNote,
            onGuide = onGuide.takeUnless { guideSeen },
        ),
    )
}

/** The Keeper sleeps on the number, and the sky is dark. */
private fun isNight(minute: Int) = minute >= 22 * 60 || minute < 6 * 60

@Composable
fun TodayScreen(ui: TodayUi?, look: KeeperLook, actions: TodayActions) {
    val night = isNight(ui?.let { minuteOfDay(it.now) } ?: LocalTime.now().let { it.hour * 60 + it.minute })
    val waiting = ui == null || ui.loading
    val skeleton = rememberDelayed(waiting)
    TabScreen(
        stringResource(R.string.a_today),
        actions = { SrIconButton(R.drawable.ic_insights, stringResource(R.string.a_insights), actions.onInsights) },
        field = if (night) Field.Night else Field.Day,
        hero = {
            when {
                waiting -> KeeperMoment(look, mood = Mood.Listen)
                ui.totalSeconds != null -> Total(ui, ui.totalSeconds, look, night)
                // The strip below says what went wrong; "no reading" would be a second, different claim.
                ui.failed -> KeeperMoment(look, mood = Mood.Wary, tail = TailMode.Lock(open = true))
                else -> KeeperMoment(
                    look, title = stringResource(R.string.a_no_reading), text = stringResource(R.string.a_no_reading_text),
                    mood = Mood.Wary, tail = TailMode.Lock(open = true),
                )
            }
        },
    ) {
        if (ui == null || ui.loading) {
            if (skeleton) TodaySkeleton()
        } else {
            Loaded(ui, look, actions)
        }
    }
}

@Composable
private fun Total(ui: TodayUi, total: Long, look: KeeperLook, night: Boolean) {
    val weekday = weekday(ui.date, TextStyle.FULL)
    val difference = ui.usualSeconds?.let { total - it }
    // Without a usual day to compare with there is one fact, so there is one line.
    if (difference != null) Small(stringResource(R.string.a_screen_time_today))
    Text(
        when {
            difference == null -> stringResource(R.string.a_screen_time_today)
            difference <= -60 -> stringResource(R.string.a_less_than_usual, durationText(-difference), weekday)
            difference >= 60 -> stringResource(R.string.a_more_than_usual, durationText(difference), weekday)
            else -> stringResource(R.string.a_same_as_usual, weekday)
        },
        Modifier.padding(top = 2.dp), color = LocalField.current.ink, style = SrType.title,
    )
    PerchedNumber(numeralText(total), look, Modifier.fillMaxWidth(), description = durationText(total), asleep = night)
}

@Composable
private fun Loaded(ui: TodayUi, look: KeeperLook, actions: TodayActions) {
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
    actions.onGuide?.let {
        PlainCard(Modifier.padding(top = 16.dp)) {
            ListRow(stringResource(R.string.b_guide_new), detail = stringResource(R.string.b_guide_new_text), onClick = it, chevron = true)
        }
    }
    if (!ui.hasRules) FirstLimit(look, actions.onNewLimit)
    if (ui.limits.isNotEmpty()) {
        SectionTitle(stringResource(if (ui.limits.any { it.limitSeconds > 0 && it.fraction >= .75f }) R.string.a_close_to_limit else R.string.a_your_limits))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ui.limits.forEachIndexed { i, line -> LimitCard(line, look, Modifier.arrive(i)) { actions.onEditLimit(line.id) } }
        }
    }
    if (ui.hasRules && ui.totalSeconds != null && ui.totalSeconds > 0) {
        LimitedShare(ui.totalSeconds, ui.limitedSeconds, Modifier.padding(top = 28.dp))
    }
    ui.schedule?.let { ScheduleSection(ui, it, actions) }
    ui.band?.takeIf { ui.hasRules || it.streak > 0 }?.let { Band(ui, it) }
    QuietButton(
        stringResource(R.string.a_read_week), actions.onInsights, Modifier.padding(top = 16.dp).offset(x = (-16).dp),
        trailingIcon = R.drawable.ic_chevron_right,
    )
}

/** The Keeper holds an empty block: there is room for one app. */
@Composable
private fun FirstLimit(look: KeeperLook, onNewLimit: () -> Unit) = PlainCard(Modifier.padding(top = 20.dp).arrive()) {
    val blank = remember { KeeperItem(null, "?") }
    Keeper(look, Modifier.size(112.dp, 140.dp), Pose.Hold, item = blank)
    Text(stringResource(R.string.a_first_limit), Modifier.padding(top = 16.dp).semantics { heading() }, style = SrType.headlineSmall)
    Body(stringResource(R.string.a_first_limit_text), Modifier.padding(top = 8.dp))
    PrimaryButton(stringResource(R.string.a_set_limit), onNewLimit, Modifier.padding(top = 16.dp).fillMaxWidth())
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
private fun LimitCard(line: LimitLine, look: KeeperLook, modifier: Modifier, onClick: () -> Unit) = PlainCard(modifier, onClick = onClick) {
    val used = line.usedSeconds
    val closed = used != null && used >= line.limitSeconds && line.openUntil == null
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        RuleIcons(line.id, line.apps)
        Column(Modifier.weight(1f)) {
            Text(line.name, style = SrType.title)
            Small(limitText(line))
        }
        when {
            closed || line.openUntil != null -> Keeper(
                look, Modifier.size(48.dp, 60.dp), tail = TailMode.Lock(open = !closed), alive = false, onPoke = null,
            )
            used != null -> {
                // Rounded up: with seconds to go it is not "0 left" yet.
                val left = line.limitSeconds - used + 59
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (left < 3600) "${left / 60}" else totalText(left),
                        style = (if (left < 3600) SrType.headline else SrType.headlineSmall).tnum().capScale(1.2f), maxLines = 1,
                    )
                    Small(stringResource(if (left < 3600) R.string.a_min_left_label else R.string.a_left))
                }
            }
        }
    }
    TailBar(line.fraction.coerceIn(0f, 1f), Modifier.padding(top = 12.dp))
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
    PlainCard(onClick = { actions.onEditSchedule(rule.id) }) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            RuleIcons(rule.id, rule.apps)
            Column(Modifier.weight(1f)) {
                Text(rule.name, style = SrType.title)
                Small(state)
            }
        }
        TailWindow(rule.startMinuteOfDay, rule.endMinuteOfDay, Modifier.padding(vertical = 12.dp), nowMinute = minuteOfDay(ui.now))
        Small(
            pluralStringResource(
                R.plurals.a_window_apps, rule.apps.size, minuteOfDayText(rule.startMinuteOfDay), minuteOfDayText(rule.endMinuteOfDay), rule.apps.size,
            )
        )
    }
}

@Composable
private fun Band(ui: TodayUi, band: BandUi) {
    CompositionLocalProvider(LocalField provides Field.Turmeric) {
        PlainCard(Modifier.padding(top = 32.dp), color = Field.Turmeric.color) {
            if (band.streak > 0) Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                // The tail rolls up one band a day, first to a week, then to two, then to four.
                val roll = if (band.streak < 7) 7 else if (band.streak < 14) 14 else 28
                TailCoil(band.streak.coerceAtMost(roll), roll, Modifier.size(104.dp).clearAndSetSemantics { }) {
                    Text("${band.streak}", color = LocalField.current.ink, style = SrType.headlineSmall.tnum().capScale(1f))
                }
                Text(
                    pluralStringResource(R.plurals.a_kept_in_a_row, band.streak, band.streak),
                    Modifier.weight(1f).semantics { heading() }, color = LocalField.current.ink, style = SrType.headlineSmall.capScale(1.2f),
                )
            } else DayOne()
        }
    }
    TailDays(
        band.days,
        band.dates.map { if (it == ui.date) stringResource(R.string.a_today) else weekday(it, TextStyle.SHORT) },
        Modifier.padding(top = 16.dp),
    )
    val cut = band.days.zip(band.dates).lastOrNull { it.first == BandDay.Cut }?.second
    if (cut != null) {
        val day = if (cut == ui.date) stringResource(R.string.a_today) else weekday(cut, TextStyle.FULL)
        Small(stringResource(if (cut == ui.date) R.string.a_cut_today else R.string.a_cut_day, day), Modifier.padding(top = 12.dp))
    }
}

/** Nothing kept yet is a beginning and not a zero: seven free places, and what fills the first one. */
@Composable
private fun DayOne() = Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
    TailCoil(0, 7, Modifier.size(92.dp).clearAndSetSemantics { }) {
        Icon(painterResource(R.drawable.ic_tab_today), null, Modifier.size(34.dp), tint = LocalField.current.ink)
    }
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.a_day_one), Modifier.semantics { heading() }, color = LocalField.current.ink, style = SrType.headlineSmall.capScale(1.2f),
        )
        Small(stringResource(R.string.a_day_one_text))
    }
}

private fun weekday(date: LocalDate, style: TextStyle) = date.dayOfWeek.getDisplayName(style, Locale.ENGLISH)

@Composable
private fun TodaySkeleton() {
    val words = stringResource(R.string.a_loading_today)
    Column(Modifier.semantics { contentDescription = words }, Arrangement.spacedBy(12.dp)) {
        Skeleton(Modifier.width(150.dp).height(16.dp))
        repeat(3) { Skeleton(Modifier.fillMaxWidth().height(104.dp)) }
    }
}
