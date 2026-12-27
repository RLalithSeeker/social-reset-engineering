package com.socialreset.app.ui.keeper

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.core.logging.Log
import com.socialreset.app.keeper.ChatMessage
import com.socialreset.app.keeper.KeeperProfile
import com.socialreset.app.keeper.KeeperRepository
import com.socialreset.app.keeper.LocalKeeper
import com.socialreset.app.keeper.MemoryNote
import com.socialreset.app.keeper.Personality
import com.socialreset.app.keeper.TalkController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class KeeperUiState(
    val loading: Boolean = true,
    val profile: KeeperProfile = KeeperProfile(),
    val notes: List<MemoryNote> = emptyList(),
)

/** Settings and memory. Every change is saved at once; there is no Save button to forget. */
class KeeperViewModel(private val keeper: KeeperRepository) : ViewModel() {
    val state: StateFlow<KeeperUiState> = combine(keeper.profile, keeper.notes) { profile, notes -> KeeperUiState(false, profile, notes) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KeeperUiState())

    private val mutex = Mutex()

    fun setPersonality(personality: Personality) = change { it.copy(personality = personality) }
    fun setStrictness(strictness: Int) = change { it.copy(strictness = strictness.coerceIn(1, 5)) }
    fun rename(name: String) = change { it.copy(name = name) }
    fun setCloud(allowed: Boolean) = change { it.copy(cloud = allowed) }

    fun deleteNote(id: Long) {
        viewModelScope.launch { keeper.deleteNote(id) }
    }

    fun forgetEverything() {
        viewModelScope.launch { keeper.clearNotes() }
    }

    /** Reads before it writes, one at a time, so two quick changes both survive. */
    private fun change(edit: (KeeperProfile) -> KeeperProfile) {
        viewModelScope.launch { mutex.withLock { keeper.save(edit(keeper.profile.first())) } }
    }
}

data class InstructionsUiState(
    val loading: Boolean = true,
    val instructions: String = "",
    val goals: String = "",
    val saving: Boolean = false,
    val failed: Boolean = false,
    val finished: Boolean = false,
)

class InstructionsViewModel(private val keeper: KeeperRepository, private val saved: SavedStateHandle) : ViewModel() {
    private val _state = MutableStateFlow(InstructionsUiState())
    val state: StateFlow<InstructionsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val profile = keeper.profile.first()
            _state.update {
                it.copy(
                    loading = false,
                    instructions = saved.get<String>(INSTRUCTIONS) ?: profile.instructions,
                    goals = saved.get<String>(GOALS) ?: profile.goals,
                )
            }
        }
    }

    fun setInstructions(text: String) {
        saved[INSTRUCTIONS] = text
        _state.update { it.copy(instructions = text) }
    }

    fun setGoals(text: String) {
        saved[GOALS] = text
        _state.update { it.copy(goals = text) }
    }

    fun save() {
        val now = _state.value
        if (now.loading || now.saving || now.finished) return
        _state.update { it.copy(saving = true, failed = false) }
        viewModelScope.launch {
            try {
                keeper.save(keeper.profile.first().copy(instructions = now.instructions, goals = now.goals))
                _state.update { it.copy(finished = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Could not save the instructions", e)
                _state.update { it.copy(saving = false, failed = true) }
            }
        }
    }

    private companion object {
        const val INSTRUCTIONS = "instructions"
        const val GOALS = "goals"
    }
}

data class TalkUiState(
    val profile: KeeperProfile = KeeperProfile(),
    val messages: List<ChatMessage> = emptyList(),
    val thinking: Boolean = false,
    /** The AI is allowed but out of reach. Without it, being offline changes nothing. */
    val offline: Boolean = false,
    /** Whether the AI may be used was never answered. */
    val askCloud: Boolean = false,
    /** The last thing the user said may mean danger: offer the phone. */
    val offerHelp: Boolean = false,
)

class TalkViewModel(
    private val talk: TalkController,
    private val keeper: KeeperRepository,
    online: Flow<Boolean>,
    private val isCrisis: (String) -> Boolean = LocalKeeper()::isCrisis,
) : ViewModel() {
    val state: StateFlow<TalkUiState> = combine(keeper.profile, talk.messages, talk.thinking, online) { profile, messages, thinking, isOnline ->
        TalkUiState(
            profile = profile,
            messages = messages,
            thinking = thinking,
            offline = !isOnline && profile.cloud == true,
            askCloud = profile.cloud == null,
            offerHelp = messages.lastOrNull { it.fromUser }?.let { isCrisis(it.text) } ?: false,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TalkUiState())

    fun send(text: String) {
        viewModelScope.launch { talk.send(text) }
    }

    fun clear() = talk.clear()

    fun setCloud(allowed: Boolean) {
        viewModelScope.launch { keeper.setCloud(allowed) }
    }
}
