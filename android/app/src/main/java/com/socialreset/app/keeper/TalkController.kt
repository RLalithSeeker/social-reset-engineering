package com.socialreset.app.keeper

import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.data.db.dao.KeeperDao
import com.socialreset.app.data.db.entities.SettingEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId

/** Talking without a decision. Has no reference to passes, so it cannot open anything. */
class TalkController(
    private val keeper: KeeperRepository,
    private val local: LocalKeeper,
    private val remote: RemoteKeeper,
    private val store: KeeperDao,
    private val timeSource: TimeSource,
    private val scope: CoroutineScope,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _thinking = MutableStateFlow(false)
    val thinking: StateFlow<Boolean> = _thinking.asStateFlow()

    private val mutex = Mutex()

    /** Bumped by [clear]; an answer to an older conversation is dropped. */
    @Volatile
    private var generation = 0

    init {
        scope.launch {
            mutex.withLock {
                val stored = store.get(KEY)?.let { runCatching { Json.decodeFromString<List<ChatMessage>>(it) }.getOrNull() }
                if (stored != null && generation == 0) _messages.value = stored
            }
        }
    }

    suspend fun send(text: String) {
        val message = text.trim().take(ChatMessage.MAX_TEXT)
        if (message.isEmpty() || !_thinking.compareAndSet(expect = false, update = true)) return
        scope.launch {
            try {
                mutex.withLock { answer(message) }
            } finally {
                _thinking.value = false
            }
        }.join()
    }

    fun clear() {
        generation++
        _messages.value = emptyList()
        scope.launch { mutex.withLock { if (_messages.value.isEmpty()) store.remove(KEY) } }
    }

    private suspend fun answer(message: String) {
        val mine = generation
        val profile = keeper.profile.first()
        val here = local.staysHere(message)
        val shareable = profile.cloud == true && !here
        append(ChatMessage(true, message, shareable))
        val reply = if (here) null else remote.reply(
            KeeperPrompt(
                talk = true,
                messages = _messages.value,
                appLabel = null,
                cause = null,
                profile = profile,
                notes = keeper.notes.first().map { it.text },
                capMinutes = KeeperPolicy.capMinutes(profile.strictness),
                localHour = Instant.ofEpochSecond(timeSource.wallClockSeconds()).atZone(zone()).hour,
            )
        )
        if (mine != generation) return
        append(ChatMessage(false, reply?.reply ?: local.talkReply(message, profile.personality), shareable))
    }

    private suspend fun append(message: ChatMessage) {
        _messages.value = (_messages.value + message).takeLast(MAX_STORED)
        store.put(SettingEntity(KEY, Json.encodeToString(_messages.value)))
    }

    private companion object {
        const val KEY = "keeper.talk"
        const val MAX_STORED = 60
    }
}
