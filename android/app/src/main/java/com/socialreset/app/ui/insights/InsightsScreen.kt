package com.socialreset.app.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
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
import com.socialreset.app.ui.kit.AppIcon
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.OnResume
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.SectionTitle
import com.socialreset.app.ui.kit.Segment
import com.socialreset.app.ui.kit.Skeleton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.rememberDelayed
import com.socialreset.app.ui.kit.totalText
import com.socialreset.app.ui.limits.joinNames
import com.socialreset.app.ui.people.shareText
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.thread.HourRows
import com.socialreset.app.ui.thread.KeptBand
import com.socialreset.app.ui.thread.UprightBar
import com.socialreset.app.ui.thread.UprightStrands
import com.socialreset.app.ui.thread.UsageStrand
import java.time.LocalDate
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
        state, onBack, viewModel::setKind, viewModel::previous, viewModel::next, viewModel::load, onOpenDay,
        { onOpenRecap(state.period.start) }, onFixPermissions,
    )
}

@Composable
fun InsightsScreen(
    state: InsightsUiState,
    onBack: () -> Unit,
    onKind: (PeriodKind) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenRecap: () -> Unit,
    onFixPermissions: () -> Unit,
) {
    PageScreen(title = stringResource(R.string.b_insights), onBack = onBack) {
        Segment(
            options = listOf(stringResource(R.string.b_week), stringResource(R.string.b_month)),
            selected = state.period.kind.ordinal,
            onSelect = { onKind(PeriodKind.entries[it]) },
        )
        when (val content = state.content) {
            InsightsContent.Loading -> {
                Pager(state, onPrevious, onNext)
                InsightsSkeleton()
            }
            InsightsContent.NoAccess -> {
                Spacer(Modifier.height(24.dp))
                BigNumber(stringResource(R.string.b_no_reading))
                Spacer(Modifier.height(8.dp))
                Body(stringResource(R.string.b_insights_no_access))
                Spacer(Modifier.height(24.dp))
                PrimaryButton(stringResource(R.string.b_fix_it), onFixPermissions, Modifier.fillMaxWidth())
            }
            InsightsContent.Failed -> {
                Spacer(Modifier.height(16.dp))
                ReadFailed(onRetry)
            }
            is InsightsContent.TooEarly -> TooEarly(content.firstWeekOn, state.today)
            is InsightsContent.Ready -> {
                Pager(state, onPrevious, onNext)
                ReportView(state, content.report, onOpenDay, onOpenRecap)
            }
        }
    }
}

@Composable
private fun BigNumber(text: String, color: Color = Dye.ink) = Text(text, color = color, style = SrType.display.capScale(1.2f))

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
private fun ReportView(state: InsightsUiState, report: Report, onOpenDay: (LocalDate) -> Unit, onOpenRecap: () -> Unit) {
    val resources = LocalContext.current.resources
    val week = state.period.kind == PeriodKind.WEEK
    if (report.totalSeconds == 0L) {
        Spacer(Modifier.height(8.dp))
        BigNumber(stringResource(R.string.b_no_reading))
        Body(stringResource(R.string.b_insights_nothing))
        return
    }
    BigNumber(totalText(report.totalSeconds))
    report.changeSeconds?.let { change ->
        val than = if (week) stringResource(R.string.b_than_last_week) else stringResource(R.string.b_than_month, monthName(state.period.previous.start))
        Body(
            if (abs(change) < 60) stringResource(R.string.b_change_none, than)
            else stringResource(if (change < 0) R.string.b_change_less else R.string.b_change_more, durationText(abs(change)), than)
        )
    }
    Spacer(Modifier.height(24.dp))
    val bars = report.days.map { day ->
        val spoken = if (week) dayName(day.date) else dayMonth(day.date, state.today)
        UprightBar(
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
    if (week) {
        UprightStrands(bars, report.averageSeconds, onClick = { onOpenDay(report.days[it].date) })
        Spacer(Modifier.height(12.dp))
        report.averageSeconds?.let { Small(stringResource(R.string.b_week_legend, durationText(it))) }
    } else {
        // 31 strands are too narrow to tap; a day opens from its week.
        UprightStrands(bars, null)
        if (report.longest != null && report.shortest != null) {
            Spacer(Modifier.height(16.dp))
            Body(
                stringResource(
                    R.string.b_month_extremes,
                    weekdayAndNumber(report.longest.date), durationText(report.longest.seconds ?: 0),
                    weekdayAndNumber(report.shortest.date), durationText(report.shortest.seconds ?: 0),
                )
            )
        }
    }
    Spacer(Modifier.height(24.dp))
    if (week) {
        Body(resources.checkInsText(report.counts))
        Spacer(Modifier.height(16.dp))
        PrimaryButton(stringResource(R.string.b_read_week), onOpenRecap, Modifier.fillMaxWidth())
    } else {
        Body(countsText(report.counts))
    }
    AppTimes(report.apps)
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

@Composable
private fun AppTimes(apps: List<AppTime>) {
    if (apps.isEmpty()) return
    SectionTitle(stringResource(R.string.b_where_it_went))
    val most = apps.first().seconds
    apps.forEachIndexed { index, app ->
        if (index > 0) Hairline()
        val name = app.label ?: stringResource(R.string.b_removed_app)
        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(app.packageName, name)
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, Modifier.weight(1f), style = SrType.title)
                    Text(durationText(app.seconds), style = SrType.title)
                }
                // Three wraps mean "used up", which is not what a full line says here.
                UsageStrand(app.seconds.toFloat() / most, wraps = false)
            }
        }
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun ColumnScope.TooEarly(firstWeekOn: LocalDate, today: LocalDate) {
    Spacer(Modifier.weight(1f))
    // One day of seven, and six to come.
    UprightStrands(List(7) { UprightBar("", if (it == 0) 1L else null, if (it == 0) 1L else 0L, "") }, null, Modifier.clearAndSetSemantics { })
    Spacer(Modifier.height(24.dp))
    Headline(stringResource(R.string.b_too_early_title))
    Spacer(Modifier.height(8.dp))
    Body(stringResource(R.string.b_too_early_text, dayMonth(firstWeekOn, today)))
    Spacer(Modifier.weight(1f))
}

@Composable
private fun InsightsSkeleton() {
    if (!rememberDelayed(true)) return
    val loading = stringResource(R.string.b_loading)
    Column(Modifier.semantics { contentDescription = loading }) {
        Spacer(Modifier.height(24.dp))
        Skeleton(Modifier.fillMaxWidth(.55f).height(46.dp))
        Spacer(Modifier.height(12.dp))
        Skeleton(Modifier.fillMaxWidth(.7f).height(16.dp))
        Spacer(Modifier.height(32.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            listOf(90, 60, 110, 70, 95, 80, 100).forEach { Skeleton(Modifier.width(18.dp).height(it.dp)) }
        }
    }
}

@Composable
fun InsightsDayRoute(date: LocalDate, onBack: () -> Unit) {
    val viewModel = containerViewModel(key = "day $date") { container, _ -> InsightsDayViewModel(container.insightsSource(), date) }
    OnResume { viewModel.load() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    InsightsDayScreen(date, state, viewModel::load, onBack)
}

@Composable
fun InsightsDayScreen(date: LocalDate, state: DayContent, onRetry: () -> Unit, onBack: () -> Unit) {
    PageScreen(title = fullDay(date), onBack = onBack) {
        when (state) {
            DayContent.Loading -> InsightsSkeleton()
            DayContent.Failed -> ReadFailed(onRetry)
            DayContent.NoReading -> {
                BigNumber(stringResource(R.string.b_no_reading))
                Spacer(Modifier.height(8.dp))
                Body(stringResource(R.string.b_insights_nothing))
            }
            is DayContent.Ready -> DayView(state.detail)
        }
    }
}

@Composable
private fun DayView(detail: DayDetail) {
    BigNumber(totalText(detail.totalSeconds))
    Small(stringResource(R.string.b_day_limited, durationText(detail.limitedSeconds)))
    Spacer(Modifier.height(16.dp))
    HourRows(detail.totalSeconds, detail.limitedSeconds)
    Spacer(Modifier.height(24.dp))
    Body(countsText(detail.counts.copy(emergencies = 0)))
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
    AppTimes(detail.apps)
}

@Composable
fun RecapRoute(weekStart: LocalDate, onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel = containerViewModel(key = "recap $weekStart") { container, _ -> RecapViewModel(container.insightsSource(), weekStart) }
    OnResume { viewModel.load() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    RecapScreen(state, { context.shareText(it) }, viewModel::load, onBack)
}

@Composable
fun RecapScreen(state: RecapUiState, onShare: (String) -> Unit, onRetry: () -> Unit, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    PageScreen(title = stringResource(R.string.b_recap_title), onBack = onBack) {
        when (state) {
            RecapUiState.Loading -> InsightsSkeleton()
            RecapUiState.Failed -> ReadFailed(onRetry)
            RecapUiState.NoReading -> {
                BigNumber(stringResource(R.string.b_no_reading))
                Spacer(Modifier.height(8.dp))
                Body(stringResource(R.string.b_insights_nothing))
            }
            is RecapUiState.Ready -> {
                val recap = state.recap
                Small(resources.recapDates(recap))
                Spacer(Modifier.height(8.dp))
                recap.headline.number()?.let { BigNumber(it, Dye.madder) }
                Text(resources.headlineText(recap.headline, recap.running), style = SrType.headlineSmall)
                Spacer(Modifier.height(32.dp))
                KeptBand(
                    recap.band,
                    recap.band.indices.map { index ->
                        val date = recap.from.plusDays(index.toLong())
                        if (date == recap.today) stringResource(R.string.b_today) else dayShort(date)
                    },
                )
                recap.paragraphs.forEach {
                    Spacer(Modifier.height(16.dp))
                    Body(resources.paragraphText(it))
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
