package com.socialreset.app.ui.people

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.core.logging.Log
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.network.ApiClient
import com.socialreset.app.pairing.PairingCoordinator
import com.socialreset.app.pairing.PairingInvite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

enum class PairingMode {
    Show, Enter,

    /** A pairing link was opened that is cut off or damaged: say so, and offer to paste the whole one. */
    BadLink
}

enum class PairingProblem {
    OFFLINE, ENDED, UNKNOWN_CODE, USED, NOT_JOINED, TOO_MANY, OWN_CODE, NOT_A_CODE, KEY_CHANGED, SERVER
}

enum class PairingAction { CREATE, JOIN, COMPLETE, CONFIRM }

/** What to tell the user about an exception from [PairingCoordinator]. */
internal fun pairingProblem(error: Exception, action: PairingAction): PairingProblem = when (error) {
    is IOException -> PairingProblem.OFFLINE
    is ApiClient.ApiException -> when (error.statusCode) {
        403, 404 -> PairingProblem.UNKNOWN_CODE
        409 -> when {
            action == PairingAction.COMPLETE -> PairingProblem.NOT_JOINED
            error.message.orEmpty().contains("with itself") -> PairingProblem.OWN_CODE
            action == PairingAction.JOIN -> PairingProblem.USED
            else -> PairingProblem.SERVER
        }
        410 -> PairingProblem.ENDED
        429 -> PairingProblem.TOO_MANY
        else -> PairingProblem.SERVER
    }
    is IllegalStateException -> when {
        action == PairingAction.CONFIRM -> PairingProblem.KEY_CHANGED
        error.message.orEmpty().contains("on this phone") -> PairingProblem.OWN_CODE
        else -> PairingProblem.SERVER
    }
    else -> PairingProblem.SERVER
}

sealed interface PairingStep {
    /** The other person has to see a name, so the first pairing asks for one. */
    data object Name : PairingStep
    data object Creating : PairingStep
    data class Show(val invite: String, val expiresAt: Long) : PairingStep
    data object Enter : PairingStep

    /** A link was opened. Anyone can send one, so nothing happens before the user agrees. */
    data object AskFirst : PairingStep
    data class Check(val name: String, val words: List<String>) : PairingStep
    data object Different : PairingStep
    data object NoCode : PairingStep
    data class Paired(val name: String, val deviceId: String) : PairingStep
}

data class PairingUiState(
    val step: PairingStep,
    val busy: Boolean = false,
    val problem: PairingProblem? = null,
    val name: String = "",
    val typed: String = "",
)

class PairingViewModel(
    private val mode: PairingMode,
    private val invite: PairingInvite?,
    private val pairing: PairingCoordinator,
    private val timeSource: TimeSource,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val _state = MutableStateFlow(
        PairingUiState(
            step = PairingStep.Name,
            name = saved.get<String>(NAME) ?: pairing.displayName,
            typed = saved.get<String>(TYPED).orEmpty(),
        )
    )
    val state: StateFlow<PairingUiState> = _state.asStateFlow()

    private var created: PairingCoordinator.CreatedPairing? = null
    private var expiry: Job? = null
    private var lastScanned: String? = null

    init {
        val name = saved.get<String>(PAIRED_NAME)
        val device = saved.get<String>(PAIRED_DEVICE)
        if (name != null && device != null) go(PairingStep.Paired(name, device))
        else if (pairing.isRegistered) begin()
    }

    fun setName(name: String) {
        saved[NAME] = name
        _state.update { it.copy(name = name, problem = null) }
    }

    fun setTyped(text: String) {
        saved[TYPED] = text
        _state.update { it.copy(typed = text, problem = null) }
    }

    fun saveName() {
        val name = _state.value.name.trim()
        if (name.isEmpty()) return
        attempt(PairingAction.CREATE) {
            pairing.register(name)
            begin()
        }
    }

    /** Makes a fresh code. Also the way out of an expired one. */
    fun showCode() {
        if (_state.value.busy) return
        expiry?.cancel()
        _state.update { it.copy(step = PairingStep.Creating) }
        attempt(PairingAction.CREATE, failedStep = PairingStep.NoCode) {
            val session = pairing.createPairing()
            created = session
            go(PairingStep.Show(session.invite, session.expiresAtEpochSeconds))
            expiry = viewModelScope.launch { endCodeAt(session.expiresAtEpochSeconds) }
        }
    }

    fun enterCode() {
        if (_state.value.busy) return
        expiry?.cancel()
        go(PairingStep.Enter)
    }

    /** The user says the other phone has opened the code. */
    fun theyJoined() {
        val session = created ?: return
        attempt(PairingAction.COMPLETE) { compare(pairing.completeCreatedPairing(session.sessionId, session.code)) }
    }

    fun useTyped() {
        val parsed = PairingInvite.parse(_state.value.typed)
        if (parsed == null) _state.update { it.copy(problem = PairingProblem.NOT_A_CODE) } else join(parsed)
    }

    /** The camera sees the same code many times a second; each one counts once. */
    fun scanned(text: String) {
        if (_state.value.step != PairingStep.Enter || _state.value.busy || text == lastScanned) return
        lastScanned = text
        val parsed = PairingInvite.parse(text)
        if (parsed == null) {
            _state.update { it.copy(problem = PairingProblem.NOT_A_CODE) }
        } else {
            // In the field too, so "Use this code" can try again after a failure.
            setTyped(text)
            join(parsed)
        }
    }

    fun acceptInvite() {
        if (invite != null) join(invite)
    }

    fun theyMatch() = attempt(PairingAction.CONFIRM) { 
        val peer = pairing.confirmPendingPeer()
        // The code is used up: a screen that comes back must not start over.
        saved[PAIRED_NAME] = peer.displayName
        saved[PAIRED_DEVICE] = peer.deviceId
        go(PairingStep.Paired(peer.displayName, peer.deviceId))
    }

    fun theyDiffer() {
        if (_state.value.busy) return
        pairing.rejectPendingPeer()
        go(PairingStep.Different)
    }

    override fun onCleared() {
        if (_state.value.step is PairingStep.Check) pairing.rejectPendingPeer()
    }

    private fun begin() {
        _state.update { it.copy(busy = false) }
        when {
            invite != null -> go(PairingStep.AskFirst)
            mode == PairingMode.Enter -> go(PairingStep.Enter)
            mode == PairingMode.BadLink -> {
                go(PairingStep.Enter)
                _state.update { it.copy(problem = PairingProblem.NOT_A_CODE) }
            }
            else -> showCode()
        }
    }

    private suspend fun endCodeAt(epochSeconds: Long) {
        delay((epochSeconds - timeSource.wallClockSeconds()).coerceAtLeast(0) * 1000)
        val now = _state.value
        // A running "They scanned it" gets the relay's own answer.
        if (now.step is PairingStep.Show && !now.busy) {
            _state.update { it.copy(step = PairingStep.NoCode, problem = PairingProblem.ENDED) }
        }
    }

    private fun join(invite: PairingInvite) {
        if (invite.sessionId == created?.sessionId) {
            _state.update { it.copy(problem = PairingProblem.OWN_CODE) }
        } else {
            attempt(PairingAction.JOIN) { compare(pairing.joinPairing(invite)) }
        }
    }

    private fun compare(peer: PairingCoordinator.PendingPeer) {
        expiry?.cancel()
        go(PairingStep.Check(peer.peerDisplayName, peer.fingerprint.split('-')))
    }

    private fun go(step: PairingStep) = _state.update { it.copy(step = step, busy = false, problem = null) }

    /** One call at a time: a second tap while one is running does nothing. */
    private fun attempt(action: PairingAction, failedStep: PairingStep? = null, call: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, problem = null) }
        viewModelScope.launch {
            try {
                call()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Pairing failed: $action", e)
                val problem = pairingProblem(e, action)
                // An ended code cannot be shown any longer.
                val step = failedStep ?: PairingStep.NoCode.takeIf { action == PairingAction.COMPLETE && problem == PairingProblem.ENDED }
                _state.update { it.copy(step = step ?: it.step, busy = false, problem = problem) }
            }
        }
    }

    private companion object {
        const val NAME = "name"
        const val TYPED = "typed"
        const val PAIRED_NAME = "pairedName"
        const val PAIRED_DEVICE = "pairedDevice"
    }
}
