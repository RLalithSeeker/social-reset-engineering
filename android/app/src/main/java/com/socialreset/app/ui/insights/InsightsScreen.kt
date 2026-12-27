package com.socialreset.app.ui.insights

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.AppContainer
import com.socialreset.app.R
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.KeeperThumb
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.PerchedNumber
import com.socialreset.app.ui.crew.Pose
import com.socialreset.app.ui.crew.TailBar
import com.socialreset.app.ui.crew.TailBarData
import com.socialreset.app.ui.crew.TailBars
import com.socialreset.app.ui.crew.TailCoil
import com.socialreset.app.ui.crew.TailDays
import com.socialreset.app.ui.crew.TailHours
import com.socialreset.app.ui.crew.TailMode
import com.socialreset.app.ui.crew.rememberAppItem
import com.socialreset.app.ui.crew.rememberKeeperState
import com.socialreset.app.ui.kit.AppIcon
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.OnResume
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.SectionTitle
import com.socialreset.app.ui.kit.Segment
import com.socialreset.app.ui.kit.Skeleton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SpeechBubble
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.arrive
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.numeralText
import com.socialreset.app.ui.kit.rememberDelayed
import com.socialreset.app.ui.limits.joinNames
import com.socialreset.app.ui.people.shareText
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.tnum
import com.socialreset.app.ui.today.KeeperMoment
import com.socialreset.app.ui.today.rememberOwnLook
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

private fun AppContainer.insightsSource() = InsightsSource(
    insights = insightsRepository,
    rules = ruleRepository.observe(),
    issuedPasses = { from, until -> passManager.issuedBetween(from, until) },
    hasAccess = { usageRepository.hasAccess() },
    label = { packageCatalog.label(it) },
)

@Composable
fun InsightsRoute(
    onBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenRecap: (weekStart: LocalDate) -> Unit,
    onFixPermissions: () -> Unit,
) {
    val viewModel = containerViewModel { container, saved -> InsightsViewModel(container.insightsSource(), saved) }
    OnResume { viewModel.load() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    InsightsScreen(
        state, rememberOwnLook(), onBack, viewModel::setKind, viewModel::previous, viewModel::next, viewModel::load, onOpenDay,
        { onOpenRecap(state.period.start) }, onFixPermissions,
    )
}

@Composable
fun InsightsScreen(
    state: InsightsUiState,
    look: KeeperLook,
    onBack: () -> Unit,
    onKind: (PeriodKind) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenRecap: () -> Unit,
    onFixPermissions: () -> Unit,
) {
    PageScreen(
        title = stringResource(R.string.b_insights),
        onBack = onBack,
        field = Field.Day,
        hero = {
            Segment(
                options = listOf(stringResource(R.string.b_week), stringResource(R.string.b_month)),
                selected = state.period.kind.ordinal,
                onSelect = { onKind(PeriodKind.entries[it]) },
            )
            when (val content = state.content) {
                InsightsContent.Loading -> {
                    Pager(state, onPrevious, onNext)
                    KeeperMoment(look, mood = Mood.Listen)
                }
                InsightsContent.NoAccess -> NoReading(look, stringResource(R.string.b_insights_no_access))
                InsightsContent.Failed -> KeeperMoment(look, mood = Mood.Wary, tail = TailMode.Lock(open = true))
                is InsightsContent.TooEarly -> KeeperMoment(
                    look, title = stringResource(R.string.b_too_early_title),
                    text = stringResource(R.string.b_too_early_text, dayMonth(content.firstWeekOn, state.today)), pose = Pose.Sleep,
                )
                is InsightsContent.Ready -> {
                    Pager(state, onPrevious, onNext)
                    if (content.report.totalSeconds == 0L) NoReading(look, stringResource(R.string.b_insights_nothing))
                    else PeriodTotal(state, content.report, look)
                }
            }
        },
    ) {
        when (val content = state.content) {
            InsightsContent.Loading -> InsightsSkeleton()
            InsightsContent.NoAccess -> PrimaryButton(stringResource(R.string.b_fix_it), onFixPermissions, Modifier.fillMaxWidth())
            InsightsContent.Failed -> ReadFailed(onRetry)
            // One day of seven, and six to come.
            is InsightsContent.TooEarly -> FirstWeek((8 - ChronoUnit.DAYS.between(state.today, content.firstWeekOn).toInt()).coerceIn(1, 7))
            is InsightsContent.Ready -> if (content.report.totalSeconds > 0) ReportView(state, content.report, look, onOpenDay, onOpenRecap)
        }
    }
}

@Composable
private fun FirstWeek(day: Int) = Row(
    Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
) {
    TailCoil(day, 7, Modifier.size(120.dp).clearAndSetSemantics { }) {
        Text("$day", color = LocalField.current.ink, style = SrType.headline.capScale(1f))
    }
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.b_first_week_day, day), color = LocalField.current.ink, style = SrType.headlineSmall.capScale(1.2f))
        Small(stringResource(R.string.b_first_week_text))
    }
}

@Composable
private fun NoReading(look: KeeperLook, text: String) = KeeperMoment(
    look, title = stringResource(R.string.b_no_reading), text = text, mood = Mood.Wary, tail = TailMode.Lock(open = true),
)

/** The big number, on which the Keeper hops when another week comes in. */
@Composable
private fun PeriodTotal(state: InsightsUiState, report: Report, look: KeeperLook) {
    val keeper = rememberKeeperState()
    LaunchedEffect(state.period) { keeper.hop() }
    report.changeSeconds?.let { change ->
        val than = if (state.period.kind == PeriodKind.WEEK) stringResource(R.string.b_than_last_week)
        else stringResource(R.string.b_than_month, monthName(state.period.previous.start))
        Text(
            if (abs(change) < 60) stringResource(R.string.b_change_none, than)
            else stringResource(if (change < 0) R.string.b_change_less else R.string.b_change_more, durationText(abs(change)), than),
            color = LocalField.current.ink, style = SrType.title,
        )
    }
    PerchedNumber(
        numeralText(report.totalSeconds), look, Modifier.fillMaxWidth(), description = durationText(report.totalSeconds), state = keeper,
    )
}

@Composable
private fun ReadFailed(onRetry: () -> Unit) = Strip(
    StripKind.Problem,
    stringResource(R.string.b_insights_failed),
    action = stringResource(R.string.b_try_again),
    onAction = onRetry,
)

@Composable
private fun Pager(state: InsightsUiState, onPrevious: () -> Unit, onNext: () -> Unit) {
    val resources = LocalContext.current.resources
    Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Body(
            periodText(state.period, state.today) { from, to -> resources.getString(R.string.b_dates, from, to) },
            Modifier.weight(1f),
        )
        val week = state.period.kind == PeriodKind.WEEK
        SrIconButton(
            R.drawable.ic_back, stringResource(if (week) R.string.b_week_before else R.string.b_month_before), onPrevious,
            enabled = state.canGoBack,
        )
        SrIconButton(
            R.drawable.ic_back, stringResource(if (week) R.string.b_week_after else R.string.b_month_after), onNext,
            Modifier.scale(scaleX = -1f, scaleY = 1f), enabled = state.canGoForward,
        )
    }
}

@Composable
private fun ReportView(state: InsightsUiState, report: Report, look: KeeperLook, onOpenDay: (LocalDate) -> Unit, onOpenRecap: () -> Unit) {
    val resources = LocalContext.current.resources
    val week = state.period.kind == PeriodKind.WEEK
    val bars = report.days.map { day ->
        val spoken = if (week) dayName(day.date) else dayMonth(day.date, state.today)
        TailBarData(
            label = when {
                !week -> if (day.date.dayOfMonth % 7 == 1) day.date.dayOfMonth.toString() else ""
                day.date == state.today -> stringResource(R.string.b_today)
                else -> dayShort(day.date)
            },
            totalSeconds = day.seconds,
            limitedSeconds = day.limitedSeconds,
            description = when {
                day.seconds != null -> stringResource(R.string.b_comma, spoken, durationText(day.seconds))
                day.date > state.today -> stringResource(R.string.b_comma, spoken, stringResource(R.string.b_not_yet))
                else -> stringResource(R.string.b_comma, spoken, stringResource(R.string.b_no_reading))
            },
            strong = day.date == state.today,
        )
    }
    PlainCard(Modifier.arrive()) {
        if (week) {
            TailBars(bars, averageSeconds = report.averageSeconds, onClick = { onOpenDay(report.days[it].date) })
            report.averageSeconds?.let { Small(stringResource(R.string.b_week_legend, durationText(it)), Modifier.padding(top = 12.dp)) }
        } else {
            // 31 tails are too narrow to tap; a day opens from its week.
            TailBars(bars)
            if (report.longest != null && report.shortest != null) {
                Body(
                    stringResource(
                        R.string.b_month_extremes,
                        weekdayAndNumber(report.longest.date), durationText(report.longest.seconds ?: 0),
                        weekdayAndNumber(report.shortest.date), durationText(report.shortest.seconds ?: 0),
                    ),
                    Modifier.padding(top = 16.dp),
                )
            }
        }
    }
    KeeperReports(if (week) resources.checkInsText(report.counts) else countsText(report.counts), look)
    if (week) PrimaryButton(stringResource(R.string.b_read_week), onOpenRecap, Modifier.padding(top = 20.dp).fillMaxWidth())
    AppTimes(report.apps, look)
}

/** What happened between the two of them, in the Keeper's own bubble. */
@Composable
private fun KeeperReports(text: String, look: KeeperLook) = Row(
    Modifier.fillMaxWidth().padding(top = 20.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    KeeperThumb(look, Modifier.size(56.dp, 70.dp))
    SpeechBubble(text, Modifier.weight(1f), beside = true)
}

/** How much of the time went into apps with a limit. [folded] shows it hour by hour instead of as a share. */
@Composable
internal fun LimitedShare(totalSeconds: Long, limitedSeconds: Long, modifier: Modifier = Modifier, folded: Boolean = false) {
    val limited = limitedSeconds.coerceAtMost(totalSeconds)
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) { }) {
        if (folded) TailHours(totalSeconds, limited) else TailBar(if (totalSeconds == 0L) 0f else limited.toFloat() / totalSeconds)
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(16.dp)) {
            SharePart(durationText(limited), stringResource(R.string.a_in_limited), Modifier.weight(1f))
            SharePart(durationText(totalSeconds - limited), stringResource(R.string.a_everything_else), Modifier.weight(1f))
        }
    }
}

@Composable
private fun SharePart(time: String, what: String, modifier: Modifier) = Column(modifier) {
    Text(time, style = SrType.headlineSmall.tnum().capScale(1.2f))
    Small(what)
}

@Composable
private fun countsText(counts: Counts): String {
    val parts = listOf(
        R.plurals.b_check_ins to counts.checkIns,
        R.plurals.b_passes to counts.passes,
        R.plurals.b_holds to counts.holds,
        R.plurals.b_focus_sessions to counts.sessions,
        R.plurals.b_emergency_passes to counts.emergencies,
    ).filter { it.second > 0 }.map { (plural, count) -> pluralStringResource(plural, count, count) }
    return if (parts.isEmpty()) stringResource(R.string.b_counts_none)
    else stringResource(R.string.b_sentence, LocalContext.current.resources.joinNames(parts))
}

/** The Keeper holds the app that took the most; the others line up below it. */
@Composable
private fun AppTimes(apps: List<AppTime>, look: KeeperLook) {
    if (apps.isEmpty()) return
    SectionTitle(stringResource(R.string.b_where_it_went))
    val top = apps.first()
    val topName = top.label ?: stringResource(R.string.b_removed_app)
    PlainCard {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
                Text(topName, style = SrType.title)
                Text(durationText(top.seconds), style = SrType.headline.tnum().capScale(1.2f))
                Small(stringResource(R.string.b_most_time))
            }
            Keeper(look, Modifier.size(112.dp, 140.dp), Pose.Hold, item = rememberAppItem(top.packageName, topName))
        }
    }
    apps.drop(1).forEachIndexed { index, app ->
        if (index > 0) Hairline()
        val name = app.label ?: stringResource(R.string.b_removed_app)
        Row(
            Modifier.fillMaxWidth().padding(vertical = 14.dp).semantics(mergeDescendants = true) { },
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(app.packageName, name)
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, Modifier.weight(1f), style = SrType.title)
                    Text(durationText(app.seconds), style = SrType.title.tnum())
                }
                TailBar(app.seconds.toFloat() / top.seconds, Modifier.padding(top = 6.dp))
            }
        }
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun InsightsSkeleton() {
    if (!rememberDelayed(true)) return
    val loading = stringResource(R.string.b_loading)
    Column(Modifier.semantics { contentDescription = loading }, Arrangement.spacedBy(16.dp)) {
        Skeleton(Modifier.fillMaxWidth().height(220.dp))
        Skeleton(Modifier.fillMaxWidth(.7f).height(20.dp))
        Skeleton(Modifier.fillMaxWidth().height(96.dp))
    }
}

@Composable
fun InsightsDayRoute(date: LocalDate, onBack: () -> Unit) {
    val viewModel = containerViewModel(key = "day $date") { container, _ -> InsightsDayViewModel(container.insightsSource(), date) }
    OnResume { viewModel.load() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    InsightsDayScreen(date, state, rememberOwnLook(), viewModel::load, onBack)
}

@Composable
fun InsightsDayScreen(date: LocalDate, state: DayContent, look: KeeperLook, onRetry: () -> Unit, onBack: () -> Unit) {
    PageScreen(
        title = fullDay(date),
        onBack = onBack,
        field = Field.Day,
        hero = {
            when (state) {
                DayContent.Loading -> KeeperMoment(look, mood = Mood.Listen)
                DayContent.Failed -> KeeperMoment(look, mood = Mood.Wary, tail = TailMode.Lock(open = true))
                DayContent.NoReading -> NoReading(look, stringResource(R.string.b_insights_nothing))
                is DayContent.Ready -> {
                    Small(stringResource(R.string.b_screen_time))
                    val total = state.detail.totalSeconds
                    PerchedNumber(numeralText(total), look, Modifier.fillMaxWidth(), description = durationText(total))
                }
            }
        },
    ) {
        when (state) {
            DayContent.Loading -> InsightsSkeleton()
            DayContent.Failed -> ReadFailed(onRetry)
            DayContent.NoReading -> Unit
            is DayContent.Ready -> DayView(state.detail, look)
        }
    }
}

@Composable
private fun DayView(detail: DayDetail, look: KeeperLook) {
    LimitedShare(detail.totalSeconds, detail.limitedSeconds, folded = true)
    KeeperReports(countsText(detail.counts.copy(emergencies = 0)), look)
    val first = detail.emergencies.firstOrNull()
    if (first != null) {
        Spacer(Modifier.height(16.dp))
        Strip(
            StripKind.Offline,
            if (detail.emergencies.size == 1) stringResource(R.string.b_day_emergency, durationText(first.minutes * 60L), clockTime(first.from))
            else pluralStringResource(R.plurals.b_day_emergencies, detail.emergencies.size, detail.emergencies.size),
            text = stringResource(R.string.b_day_not_kept),
            icon = R.drawable.ic_state_cut,
        )
    } else if (detail.kept == false) {
        Spacer(Modifier.height(16.dp))
        Strip(
            StripKind.Offline, stringResource(R.string.b_day_unprotected),
            text = stringResource(R.string.b_day_not_kept), icon = R.drawable.ic_accessibility,
        )
    }
    AppTimes(detail.apps, look)
}

@Composable
fun RecapRoute(weekStart: LocalDate, onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel = containerViewModel(key = "recap $weekStart") { container, _ -> RecapViewModel(container.insightsSource(), weekStart) }
    OnResume { viewModel.load() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    RecapScreen(state, rememberOwnLook(), { context.shareText(it) }, viewModel::load, onBack)
}

/** The page people take a picture of: one number, one sentence, seven days. */
@Composable
fun RecapScreen(state: RecapUiState, look: KeeperLook, onShare: (String) -> Unit, onRetry: () -> Unit, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    PageScreen(
        title = stringResource(R.string.b_recap_title),
        onBack = onBack,
        field = Field.Pass,
        hero = {
            when (state) {
                RecapUiState.Loading -> KeeperMoment(look, mood = Mood.Listen)
                RecapUiState.Failed -> KeeperMoment(look, mood = Mood.Wary, tail = TailMode.Lock(open = true))
                RecapUiState.NoReading -> NoReading(look, stringResource(R.string.b_insights_nothing))
                is RecapUiState.Ready -> {
                    val recap = state.recap
                    val sentence = resources.headlineText(recap.headline, recap.running)
                    val number = recap.headline.number()
                    Small(resources.recapDates(recap))
                    if (number == null) {
                        KeeperMoment(look, title = sentence)
                    } else {
                        PerchedNumber(number, look, Modifier.fillMaxWidth())
                        Text(
                            sentence, Modifier.padding(top = 12.dp, bottom = 24.dp),
                            color = LocalField.current.ink, style = SrType.headline.capScale(1.2f),
                        )
                    }
                }
            }
        },
    ) {
        when (state) {
            RecapUiState.Loading -> InsightsSkeleton()
            RecapUiState.Failed -> ReadFailed(onRetry)
            RecapUiState.NoReading -> Unit
            is RecapUiState.Ready -> {
                val recap = state.recap
                TailDays(
                    recap.band,
                    recap.band.indices.map { index ->
                        val date = recap.from.plusDays(index.toLong())
                        if (date == recap.today) stringResource(R.string.b_today) else dayShort(date)
                    },
                )
                Spacer(Modifier.height(20.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    recap.paragraphs.forEachIndexed { index, paragraph ->
                        PlainCard(Modifier.arrive(index)) { Body(resources.paragraphText(paragraph)) }
                    }
                }
                Spacer(Modifier.height(24.dp))
                Spacer(Modifier.weight(1f))
                PrimaryButton(stringResource(R.string.b_recap_share), { onShare(resources.recapShareText(recap)) }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Small(stringResource(R.string.b_recap_share_help))
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
