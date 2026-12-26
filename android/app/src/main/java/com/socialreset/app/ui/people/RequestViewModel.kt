package com.socialreset.app.ui.people

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.result.RejectionReason
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.social.ResetSession
import com.socialreset.app.social.TrustedPeer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/** What a person can vouch for. 30 minutes is the most a grant may carry. */
val VOUCH_MINUTES = listOf(5, 10, 15, 30)

internal fun nearestVouchMinutes(requestedSeconds: Long): Int = VOUCH_MINUTES.minBy { abs(it * 60 - requestedSeconds) }

enum class Answer { VOUCH, DECLINE }

sealed interface RequestUiState {
    data object Loading : RequestUiState
    data class Open(
        val name: String,
        /** Null when the other phone did not say. */
        val appLabel: String?,
        val askedAt: Long,
        val expiresAt: Long,
        val minutes: Int,
        /** The answer on its way. */
        val sending: Answer? = null,
        val unreachable: Boolean = false,
    ) : RequestUiState

    data class Vouched(val name: String, val appLabel: String?, val minutes: Int) : RequestUiState

    /** [at] is null when it ended for another reason than time. */
    data class Ended(val at: Long?) : RequestUiState
    data object Declined : RequestUiState
}

class RequestViewModel(
    private val sessionId: String,
    incoming: Flow<List<ResetSession>>,
    peers: Flow<List<TrustedPeer>>,
    private val lookUp: suspend (sessionId: String) -> ResetSession?,
    private val acceptRequest: suspend (sessionId: String, grantSeconds: Long) -> Outcome<ResetSession>,
    private val declineRequest: suspend (sessionId: String) -> Outcome<ResetSession>,
    private val timeSource: TimeSource,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val _state = MutableStateFlow<RequestUiState>(RequestUiState.Loading)
    val state: StateFlow<RequestUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(incoming, peers) { sessions, all ->
                val session = sessions.firstOrNull { it.sessionId == sessionId }
                session to all.firstOrNull { it.deviceId == session?.requesterDeviceId && it.isActive }
            }.collect { (session, peer) -> follow(session, peer) }
        }
    }

    private suspend fun follow(session: ResetSession?, peer: TrustedPeer?) {
        val now = _state.value
        val waiting = now is RequestUiState.Loading || (now is RequestUiState.Open && now.sending == null)
        if (!waiting) return
        if (session == null || peer == null) {
            _state.value = ended()
        } else if (now is RequestUiState.Loading) {
            _state.value = RequestUiState.Open(
                name = peer.displayName,
                appLabel = session.appLabel,
                askedAt = session.createdAt,
                expiresAt = session.expiresAt,
                minutes = saved.get<Int>(MINUTES) ?: nearestVouchMinutes(session.requestedSeconds),
            )
        }
    }

    fun setMinutes(minutes: Int) {
        val open = _state.value as? RequestUiState.Open ?: return
        if (open.sending != null) return
        saved[MINUTES] = minutes
        _state.value = open.copy(minutes = minutes)
    }

    fun vouch() = send(Answer.VOUCH, { acceptRequest(sessionId, it.minutes * 60L) }) {
        RequestUiState.Vouched(it.name, it.appLabel, it.minutes)
    }

    fun decline() = send(Answer.DECLINE, { declineRequest(sessionId) }) { RequestUiState.Declined }

    private fun send(
        answer: Answer,
        call: suspend (RequestUiState.Open) -> Outcome<ResetSession>,
        done: (RequestUiState.Open) -> RequestUiState,
    ) {
        val open = _state.value as? RequestUiState.Open ?: return
        if (open.sending != null) return
        _state.value = open.copy(sending = answer, unreachable = false)
        viewModelScope.launch {
            val result = call(open)
            _state.value = when {
                result is Outcome.Ok -> done(open)
                (result as Outcome.Rejected).reason == RejectionReason.NETWORK -> open.copy(unreachable = true)
                else -> ended()
            }
        }
    }

    private suspend fun ended(): RequestUiState.Ended {
        val expiresAt = lookUp(sessionId)?.expiresAt
        return RequestUiState.Ended(expiresAt?.takeIf { it <= timeSource.wallClockSeconds() })
    }

    private companion object {
        const val MINUTES = "minutes"
    }
}
