package com.socialreset.app.ui.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.ui.insights.dayMonth
import com.socialreset.app.ui.insights.dayName
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.CardState
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.IconLook
import com.socialreset.app.ui.kit.LocalSnack
import com.socialreset.app.ui.kit.OnResume
import com.socialreset.app.ui.kit.PersonButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.Skeleton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.SrSheet
import com.socialreset.app.ui.kit.StateCard
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.SwitchRow
import com.socialreset.app.ui.kit.TabScreen
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.rememberDelayed
import com.socialreset.app.ui.limits.ConfirmDialog
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.thread.OpenLoop
import com.socialreset.app.ui.thread.UsageStrand
import com.socialreset.app.ui.thread.bleed
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun PeopleRoute(onPair: (PairingMode) -> Unit, onOpenRequest: (sessionId: String) -> Unit) {
    val viewModel = containerViewModel { container, _ ->
        PeopleViewModel(
            peers = container.peerRepository.observeAll(),
            progress = container.progressSharing.peers,
            sharing = container.progressSharing.enabled,
            connected = container.relayConnection.connected,
            incoming = container.resetCoordinator.incoming,
            myWeek = { monday, today ->
                val days = container.insightsRepository.days(monday, today)
                WeekTotals(
                    sessions = days.sumOf { it.sessions },
                    focusSeconds = days.sumOf { it.focusSeconds },
                    holds = days.sumOf { it.holds },
                    passes = days.sumOf { it.passes },
                    keptDays = container.insightsRepository.streak(),
                )
            },
            // Both must finish even when the user leaves the screen at once.
            setSharing = { on -> container.appScope.launch { container.progressSharing.setEnabled(on) } },
            remove = { id -> container.appScope.launch { container.revokePeer(id) } },
            retryConnection = container.relayConnection::start,
            timeSource = container.timeSource,
        )
    }
    OnResume { viewModel.refresh() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    PeopleScreen(state, onPair, onOpenRequest, viewModel.setSharing, viewModel.remove, viewModel.retryConnection)
}

@Composable
fun PeopleScreen(
    state: PeopleUiState,
    onPair: (PairingMode) -> Unit,
    onOpenRequest: (String) -> Unit,
    onSetSharing: (Boolean) -> Unit,
    onRemove: (String) -> Unit,
    onRetryConnection: () -> Unit,
) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val snack = LocalSnack.current
    val resources = LocalContext.current.resources
    TabScreen(
        title = stringResource(R.string.b_people),
        actions = {
            if (state.people.isNotEmpty()) {
                SrIconButton(R.drawable.ic_plus, stringResource(R.string.b_pair_title), { onPair(PairingMode.Show) }, look = IconLook.Indigo)
            }
        },
    ) {
        when {
            state.loading -> PeopleSkeleton(rememberDelayed(true))
            state.people.isEmpty() -> PeopleEmpty(onPair)
            else -> PeopleList(state, onOpenRequest, onSetSharing, onRetryConnection) { openId = it }
        }
    }
    state.people.firstOrNull { it.deviceId == openId }?.let { person ->
        PersonSheet(
            person = person,
            today = state.today,
            onRemove = {
                openId = null
                onRemove(person.deviceId)
                scope.launch { snack.showSnackbar(resources.getString(R.string.b_person_removed, person.name)) }
            },
            onDismiss = { openId = null },
        )
    }
}

@Composable
private fun PeopleList(
    state: PeopleUiState,
    onOpenRequest: (String) -> Unit,
    onSetSharing: (Boolean) -> Unit,
    onRetryConnection: () -> Unit,
    onOpenPerson: (String) -> Unit,
) {
    if (state.offline) {
        Strip(
            StripKind.Offline,
            stringResource(R.string.b_people_offline),
            text = stringResource(R.string.b_people_offline_text) +
                (state.totalsFrom?.let { " " + stringResource(R.string.b_people_offline_totals, clockTimeOrDay(it, state.today)) } ?: ""),
            action = stringResource(R.string.b_try_again),
            onAction = onRetryConnection,
        )
        Spacer(Modifier.height(16.dp))
    }
    state.requests.forEach { request ->
        val app = request.appLabel ?: stringResource(R.string.b_an_app)
        StateCard(CardState.Person) {
            Body(stringResource(R.string.b_request_title, request.name, app))
            Spacer(Modifier.height(12.dp))
            PersonButton(stringResource(R.string.b_request_answer, request.name), { onOpenRequest(request.sessionId) }, Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(16.dp))
    }
    Body(stringResource(R.string.b_people_this_week))
    Spacer(Modifier.height(12.dp))
    Hairline()
    PersonBlock(
        name = stringResource(R.string.b_people_you),
        totals = state.me,
        fraction = state.me?.let(state::focusFraction),
        color = Dye.madder,
        text = state.me?.let { totalsText(it) } ?: stringResource(R.string.b_people_me_failed),
        note = null,
    )
    state.people.forEach { person ->
        Hairline()
        val shared = person.shared
        val totals = (shared as? Shared.ThisWeek)?.totals
        PersonBlock(
            name = person.name,
            totals = totals,
            fraction = totals?.let(state::focusFraction),
            color = Dye.indigo,
            text = when (shared) {
                Shared.Nothing -> stringResource(R.string.b_people_not_sharing, person.name)
                is Shared.Earlier -> stringResource(R.string.b_people_nothing_yet)
                is Shared.ThisWeek -> totalsText(shared.totals)
            },
            note = when (shared) {
                Shared.Nothing -> null
                is Shared.Earlier -> stringResource(R.string.b_people_last_update, dayMonth(shared.updatedOn))
                is Shared.ThisWeek -> shared.staleSince?.let { stringResource(R.string.b_people_last_update, dayName(it)) }
            },
            onClick = { onOpenPerson(person.deviceId) },
        )
    }
    Small(stringResource(R.string.b_people_strand_help))
    Spacer(Modifier.height(16.dp))
    Hairline()
    SwitchRow(
        title = stringResource(R.string.b_people_share),
        detail = stringResource(R.string.b_people_share_detail),
        checked = state.sharing,
        onChange = onSetSharing,
    )
    Spacer(Modifier.height(24.dp))
}

private fun clockTimeOrDay(epochSeconds: Long, today: LocalDate): String {
    val date = Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()).toLocalDate()
    return if (date == today) clockTime(epochSeconds) else dayMonth(date)
}

@Composable
private fun totalsText(totals: WeekTotals): String = stringResource(
    R.string.b_people_totals,
    pluralStringResource(R.plurals.b_focus_sessions, totals.sessions, totals.sessions),
    durationText(totals.focusSeconds),
    pluralStringResource(R.plurals.b_holds, totals.holds, totals.holds),
    pluralStringResource(R.plurals.b_passes, totals.passes, totals.passes),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonBlock(
    name: String,
    totals: WeekTotals?,
    fraction: Float?,
    color: Color,
    text: String,
    note: String?,
    onClick: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth()
            .then(
                if (onClick == null) Modifier.semantics(mergeDescendants = true) {}
                else Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.b_person_open), onClick = onClick)
            )
            .padding(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(name, Modifier.semantics { heading() }, style = SrType.headlineSmall)
            if (totals != null) Small(pluralStringResource(R.plurals.b_kept_days, totals.keptDays, totals.keptDays))
        }
        if (fraction != null) UsageStrand(fraction, color = color, wraps = false)
        Body(text)
        if (note != null) Small(note)
    }
}

@Composable
private fun PersonSheet(person: Person, today: LocalDate, onRemove: () -> Unit, onDismiss: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    SrSheet(onDismiss = onDismiss, title = person.name) {
        Body(stringResource(R.string.b_person_paired_on, dayMonth(person.pairedOn, today)))
        Spacer(Modifier.height(8.dp))
        Body(stringResource(R.string.b_person_phrase, person.phrase))
        Spacer(Modifier.height(16.dp))
        QuietButton(stringResource(R.string.b_person_remove, person.name), { confirming = true }, icon = R.drawable.ic_delete)
    }
    if (confirming) {
        ConfirmDialog(
            title = stringResource(R.string.b_person_remove_title, person.name),
            text = stringResource(R.string.b_person_remove_text),
            confirm = stringResource(R.string.b_person_remove, person.name),
            keep = stringResource(R.string.b_person_keep, person.name),
            onConfirm = {
                confirming = false
                onRemove()
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
private fun ColumnScope.PeopleEmpty(onPair: (PairingMode) -> Unit) {
    Spacer(Modifier.weight(1f))
    OpenLoop(Modifier.bleed(), dashedPartner = true, description = stringResource(R.string.b_people_empty_picture))
    Spacer(Modifier.height(16.dp))
    Headline(stringResource(R.string.b_people_empty_title))
    Spacer(Modifier.height(8.dp))
    Body(stringResource(R.string.b_people_empty_text))
    Spacer(Modifier.height(24.dp))
    PersonButton(stringResource(R.string.b_pair_show_mine), { onPair(PairingMode.Show) }, Modifier.fillMaxWidth(), icon = null, filled = true)
    Spacer(Modifier.height(12.dp))
    PersonButton(stringResource(R.string.b_pair_enter_theirs), { onPair(PairingMode.Enter) }, Modifier.fillMaxWidth(), icon = null)
    Spacer(Modifier.height(16.dp))
    Small(stringResource(R.string.b_people_empty_privacy))
    Spacer(Modifier.weight(1f))
}

@Composable
private fun PeopleSkeleton(visible: Boolean) {
    if (!visible) return
    val loading = stringResource(R.string.b_loading)
    Column(Modifier.semantics { contentDescription = loading }) {
        listOf(.4f, .3f, .65f).forEach { width ->
            Column(Modifier.padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Skeleton(Modifier.fillMaxWidth(width).height(22.dp))
                Skeleton(Modifier.fillMaxWidth().height(8.dp))
                Skeleton(Modifier.fillMaxWidth(.8f).height(16.dp))
            }
        }
    }
}
