package com.socialreset.app.ui.people

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.core.logging.Log
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.people.PeerProgress
import com.socialreset.app.social.ResetSession
import com.socialreset.app.social.TrustedPeer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class WeekTotals(val sessions: Int, val focusSeconds: Long, val holds: Int, val passes: Int, val keptDays: Int)

sealed interface Shared {
    data object Nothing : Shared

    /** Totals of a week that is over; this week's have not arrived. */
    data class Earlier(val updatedOn: LocalDate) : Shared

    /** [staleSince] is set when the last update did not come today. */
    data class ThisWeek(val totals: WeekTotals, val staleSince: LocalDate?) : Shared
}

data class Person(
    val deviceId: String,
    val name: String,
    /** The words both phones showed at pairing. */
    val phrase: String,
    val pairedOn: LocalDate,
    val shared: Shared,
)

data class PersonRequest(val sessionId: String, val name: String, val appLabel: String?)

data class PeopleUiState(
    val loading: Boolean = true,
    /** Null when it could not be read. */
    val me: WeekTotals? = null,
    val people: List<Person> = emptyList(),
    val requests: List<PersonRequest> = emptyList(),
    val sharing: Boolean = false,
    val offline: Boolean = false,
    /** When the newest shared totals were made. */
    val totalsFrom: Long? = null,
    val today: LocalDate = LocalDate.ofEpochDay(0),
) {
    /** The strands of a week are drawn against the longest one. */
    fun focusFraction(totals: WeekTotals): Float {
        val all = people.mapNotNull { (it.shared as? Shared.ThisWeek)?.totals } + listOfNotNull(me)
        val longest = all.maxOfOrNull { it.focusSeconds } ?: 0
        return if (longest == 0L) 0f else totals.focusSeconds.toFloat() / longest
    }
}

class PeopleViewModel(
    peers: Flow<List<TrustedPeer>>,
    progress: Flow<List<PeerProgress>>,
    sharing: Flow<Boolean>,
    connected: Flow<Boolean>,
    incoming: Flow<List<ResetSession>>,
    private val myWeek: suspend (monday: LocalDate, today: LocalDate) -> WeekTotals,
    val setSharing: (Boolean) -> Unit,
    val remove: (deviceId: String) -> Unit,
    val retryConnection: () -> Unit,
    private val timeSource: TimeSource,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {
    private val refreshes = MutableStateFlow(0)
    private val mine = refreshes.map { readMyWeek() }

    /** Connecting takes a moment, so a missing connection is only news after a while. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val offline = connected.transformLatest { isConnected ->
        if (!isConnected) delay(OFFLINE_AFTER_MILLIS)
        emit(!isConnected)
    }.onStart { emit(false) }.distinctUntilChanged()

    private val people = combine(peers, progress) { all, totals ->
        val byPeer = totals.associateBy { it.peerDeviceId }
        all.filter { it.isActive }.sortedBy { it.createdAt }.map { peer -> peer.toPerson(byPeer[peer.deviceId]) } to
            totals.maxOfOrNull { it.updatedAt }
    }

    private val requests = combine(incoming, peers) { sessions, all ->
        val names = all.associate { it.deviceId to it.displayName }
        sessions.mapNotNull { session ->
            names[session.requesterDeviceId]?.let { PersonRequest(session.sessionId, it, session.appLabel) }
        }
    }

    val state: StateFlow<PeopleUiState> =
        combine(people, requests, mine, sharing, offline) { (people, totalsFrom), requests, me, sharing, offline ->
            PeopleUiState(
                loading = false,
                me = me,
                people = people,
                requests = requests,
                sharing = sharing,
                offline = offline && people.isNotEmpty(),
                totalsFrom = totalsFrom,
                today = today(),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PeopleUiState())

    fun refresh() = refreshes.update { it + 1 }

    private suspend fun readMyWeek(): WeekTotals? = try {
        myWeek(monday(), today())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Could not read this week", e)
        null
    }

    private fun TrustedPeer.toPerson(progress: PeerProgress?): Person {
        val updated = progress?.updatedAt?.date()
        return Person(
            deviceId = deviceId,
            name = displayName,
            phrase = fingerprint.replace('-', ' '),
            pairedOn = createdAt.date(),
            shared = when {
                progress == null || updated == null -> Shared.Nothing
                progress.weekStart != monday() -> Shared.Earlier(updated)
                else -> Shared.ThisWeek(
                    WeekTotals(progress.sessions, progress.focusSeconds, progress.holds, progress.passes, progress.streak),
                    staleSince = updated.takeIf { it < today() },
                )
            },
        )
    }

    private fun today(): LocalDate = timeSource.wallClockSeconds().date()
    private fun monday(): LocalDate = today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    private fun Long.date(): LocalDate = Instant.ofEpochSecond(this).atZone(zone()).toLocalDate()

    private companion object {
        const val OFFLINE_AFTER_MILLIS = 10_000L
    }
}
