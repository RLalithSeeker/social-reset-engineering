package com.socialreset.app.keeper

import com.socialreset.app.behavior.BehaviorEvent
import com.socialreset.app.behavior.BehaviorRepository
import com.socialreset.app.behavior.habitScore
import com.socialreset.app.core.time.Anchor
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.core.time.secondsSince
import com.socialreset.app.data.db.dao.JournalDao
import com.socialreset.app.data.db.dao.KeeperDao
import com.socialreset.app.data.db.entities.HoldEntity
import com.socialreset.app.data.db.entities.JournalEntity
import com.socialreset.app.data.db.entities.SettingEntity
import com.socialreset.app.passes.Pass
import com.socialreset.app.passes.PassManager
import com.socialreset.app.passes.PassSource
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.BlockCause
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * One conversation at the door of a blocked app. The words may come from the AI; the outcome
 * comes from [KeeperPolicy]. The conversation is stored as it goes, so leaving and coming back,
 * or killing the app, does not buy fresh turns.
 */
class CheckInController(
    private val keeper: KeeperRepository,
    private val local: LocalKeeper,
    private val remote: RemoteKeeper,
    private val passes: PassManager,
    private val journal: JournalDao,
    private val store: KeeperDao,
    private val behavior: BehaviorRepository,
    private val timeSource: TimeSource,
    /** Outlives the screen: a verdict that was asked for is always recorded. */
    private val scope: CoroutineScope,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val _state = MutableStateFlow<CheckInState?>(null)
    val state: StateFlow<CheckInState?> = _state.asStateFlow()

    private val mutex = Mutex()
    private var talk = Conversation(0)

    @Serializable
    private data class Conversation(
        val startedAt: Long,
        val messages: List<ChatMessage> = emptyList(),
        val userTurns: Int = 0,
        val asked: Boolean = false,
        val offer: Int? = null,
        val ceiling: Int? = null,
    )

    /** Starts or resumes the check-in for [app]. During a focus session there is none and [state] stays null. */
    suspend fun open(app: AppRef, cause: BlockCause) = exclusive {
        if (cause is BlockCause.InFocus) {
            _state.value = null
            return@exclusive
        }
        val profile = keeper.profile.first()
        val holdUntil = holdUntil(app.packageName)
        val greeting = local.greeting(
            app.label, cause, profile.personality,
            KeeperPolicy.budgetSpent(profile.strictness, keeperPassesToday()),
        )
        talk = load(app.packageName)?.takeIf { holdUntil == null }
            ?: Conversation(now(), listOf(ChatMessage(false, greeting)))
        _state.value = CheckInState(
            app = app,
            cause = cause,
            messages = talk.messages,
            thinking = false,
            offer = talk.offer,
            most = talk.ceiling,
            holdUntil = holdUntil,
            passStarted = null,
            offline = false,
            rememberSuggestion = null,
        )
    }

    /** Ignored when empty, while the Keeper is thinking, on hold, or after a pass started. */
    suspend fun send(text: String) {
        val message = text.trim().take(ChatMessage.MAX_TEXT)
        if (message.isEmpty() || _state.value?.thinking == true) return
        exclusive { answer(message) }
    }

    /** Fewer or more minutes than offered, but never more than this reason was worth. */
    suspend fun chooseMinutes(minutes: Int) = exclusive {
        val current = _state.value ?: return@exclusive
        val most = talk.ceiling ?: return@exclusive
        if (talk.offer == null || current.passStarted != null) return@exclusive
        talk = talk.copy(offer = minutes.coerceIn(1, most))
        save(current.app.packageName)
        show(current) { it.copy(offer = talk.offer) }
    }

    /** Takes the minutes on the table. Null when there is no offer or it is no longer valid. */
    suspend fun acceptOffer(): Pass? = exclusive {
        val current = _state.value ?: return@exclusive null
        val minutes = talk.offer ?: return@exclusive null
        val pkg = current.app.packageName
        if (current.passStarted != null || holdUntil(pkg) != null) return@exclusive null
        val strictness = keeper.profile.first().strictness
        if (KeeperPolicy.budgetSpent(strictness, keeperPassesToday())) {
            hold(current, KeeperPolicy.holdSeconds(strictness), local.budgetSpentLine())
            return@exclusive null
        }
        val pass = passes.grantKeeper(pkg, minutes.coerceAtMost(KeeperPolicy.capMinutes(strictness)))
        behavior.record(
            BehaviorEvent(packageName = pkg, kind = BehaviorEvent.Kind.UNLOCK_GRANTED, timestampSeconds = now())
        )
        talk = talk.copy(offer = null)
        forget(pkg)
        show(current) { it.copy(offer = null, passStarted = pass) }
        pass
    }

    suspend fun acceptMemory(accept: Boolean) = exclusive {
        val note = _state.value?.rememberSuggestion ?: return@exclusive
        if (accept) keeper.addNote(note)
        _state.value = _state.value?.copy(rememberSuggestion = null)
    }

    fun close() {
        _state.value = null
    }

    /** Unix seconds at which check-ins for this app open again, or null. */
    suspend fun holdUntil(packageName: String): Long? {
        val hold = journal.hold(packageName) ?: return null
        val left = hold.durationSeconds - timeSource.secondsSince(Anchor(hold.startedAt, hold.startedElapsedMillis, hold.bootId))
        if (left <= 0) {
            journal.clearHold(packageName)
            return null
        }
        return now() + left
    }

    private suspend fun answer(message: String) {
        val before = _state.value ?: return
        val pkg = before.app.packageName
        if (before.passStarted != null) return
        holdUntil(pkg)?.let { until ->
            show(before) { it.copy(holdUntil = until, offer = null) }
            return
        }

        val profile = keeper.profile.first()
        val used = keeperPassesToday()
        if (talk.userTurns == 0) journal.add(JournalEntity(kind = JournalEntity.CHECK_IN, packageName = pkg, at = now()))
        talk = talk.copy(messages = talk.messages + ChatMessage(true, message, profile.cloud == true && !local.staysHere(message)), userTurns = talk.userTurns + 1)
        save(pkg)
        show(before) { it.copy(messages = talk.messages, thinking = true, holdUntil = null, rememberSuggestion = null) }

        try {
            decide(before, message, profile, used)
        } finally {
            show(before) { it.copy(thinking = false) }
        }
    }

    private suspend fun decide(before: CheckInState, message: String, profile: KeeperProfile, passesUsed: Int) {
        val pkg = before.app.packageName
        val crisis = local.isCrisis(message)
        val holdSeconds = KeeperPolicy.holdSeconds(profile.strictness)
        val budgetSpent = KeeperPolicy.budgetSpent(profile.strictness, passesUsed)
        if (budgetSpent || talk.userTurns > KeeperPolicy.MAX_USER_TURNS) {
            val words = when {
                crisis -> local.crisisLine()
                budgetSpent -> local.budgetSpentLine()
                else -> local.line(Verdict.Hold(holdSeconds), profile.personality)
            }
            return hold(before, holdSeconds, words)
        }

        val hour = localNow().hour
        val here = local.staysHere(message)
        val reply = if (here) null else remote.reply(
            KeeperPrompt(
                talk = false,
                messages = talk.messages,
                appLabel = before.app.label,
                cause = if (before.cause is BlockCause.ScheduleActive) "schedule" else "limit",
                profile = profile,
                notes = keeper.notes.first().map { it.text },
                capMinutes = KeeperPolicy.capMinutes(profile.strictness),
                localHour = hour,
            )
        )
        val request = KeeperPolicy.Request(
            intent = if (crisis) Intent.NEED else reply?.intent ?: localIntent(message),
            strictness = profile.strictness,
            localHour = hour,
            habitScore = behavior.habitScore(pkg, now()),
            minutesAsked = MinuteParser.parse(message),
            alreadyAsked = talk.asked,
            userTurns = talk.userTurns,
            keeperPassesToday = passesUsed,
            ceiling = talk.ceiling,
            currentOffer = talk.offer,
            wantsMore = MORE.containsMatchIn(message.lowercase()),
            guessed = reply?.intent == null,
        )
        val verdict = KeeperPolicy.decide(request)
        val words = when {
            crisis -> local.crisisLine()
            reply != null && agrees(reply, verdict) -> reply.reply
            else -> local.line(verdict, profile.personality)
        }
        when (verdict) {
            is Verdict.Hold -> hold(before, verdict.seconds, words)
            is Verdict.Pass -> {
                talk = talk.copy(
                    messages = talk.messages + ChatMessage(false, words, profile.cloud == true),
                    offer = verdict.minutes,
                    ceiling = talk.ceiling ?: KeeperPolicy.ceiling(request),
                )
                save(pkg)
            }
            Verdict.Ask -> {
                talk = talk.copy(messages = talk.messages + ChatMessage(false, words, profile.cloud == true), asked = true)
                save(pkg)
            }
        }
        show(before) {
            it.copy(
                messages = talk.messages,
                offer = talk.offer,
                most = talk.ceiling,
                offline = reply == null && !here && profile.cloud == true,
                rememberSuggestion = reply?.remember?.trim()?.take(MemoryNote.MAX_TEXT)?.ifEmpty { null },
            )
        }
    }

    /** A vague follow-up ("just for a bit") keeps the reason given earlier in the conversation. */
    private fun localIntent(message: String): Intent = local.classify(message).takeIf { it != Intent.VAGUE }
        ?: local.classify(talk.messages.filter { it.fromUser }.joinToString(". ") { it.text })

    /** The words must promise what the policy decided, no more and no less. */
    private fun agrees(reply: KeeperReply, verdict: Verdict): Boolean {
        val spoken = MinuteParser.parse(reply.reply)
        return when (verdict) {
            is Verdict.Pass -> reply.verdict == "pass" && (reply.minutes ?: spoken) == verdict.minutes &&
                (spoken == null || spoken == verdict.minutes)
            is Verdict.Hold -> reply.verdict == "hold" && (spoken == null || spoken * 60L == verdict.seconds)
            Verdict.Ask -> reply.verdict == "ask" && (spoken == null || '?' in reply.reply)
        }
    }

    private suspend fun hold(from: CheckInState, seconds: Long, words: String) {
        val pkg = from.app.packageName
        journal.setHold(HoldEntity(pkg, now(), timeSource.elapsedRealtimeMillis(), timeSource.bootId(), seconds))
        journal.add(JournalEntity(kind = JournalEntity.HOLD, packageName = pkg, at = now()))
        // The conversation is over; after the hold a new one starts from zero.
        talk = Conversation(now(), talk.messages + ChatMessage(false, words))
        forget(pkg)
        show(from) { it.copy(messages = talk.messages, offer = null, holdUntil = now() + seconds) }
    }

    /** Updates the screen only if it still shows the same app. */
    private fun show(from: CheckInState, change: (CheckInState) -> CheckInState) {
        val current = _state.value ?: return
        if (current.app.packageName == from.app.packageName) _state.value = change(current)
    }

    private suspend fun keeperPassesToday(): Int {
        val dayStart = localNow().toLocalDate().atStartOfDay(zone()).toEpochSecond()
        return passes.issuedBetween(dayStart, now() + 1).count { it.source == PassSource.KEEPER }
    }

    private suspend fun load(pkg: String): Conversation? = store.get(key(pkg))
        ?.let { raw -> runCatching { JSON.decodeFromString<Conversation>(raw) }.getOrNull() }
        ?.takeIf { now() - it.startedAt in 0 until CONVERSATION_TTL_SECONDS }

    private suspend fun save(pkg: String) = store.put(SettingEntity(key(pkg), JSON.encodeToString(talk)))

    private suspend fun forget(pkg: String) = store.remove(key(pkg))

    private fun key(pkg: String) = "checkin.$pkg"

    private fun now() = timeSource.wallClockSeconds()

    private fun localNow(): ZonedDateTime = Instant.ofEpochSecond(now()).atZone(zone())

    private suspend fun <T> exclusive(block: suspend () -> T): T = scope.async { mutex.withLock { block() } }.await()

    private companion object {
        const val CONVERSATION_TTL_SECONDS = 30 * 60L
        val MORE = Regex("\\b(?:more|longer|extra)\\b")
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
