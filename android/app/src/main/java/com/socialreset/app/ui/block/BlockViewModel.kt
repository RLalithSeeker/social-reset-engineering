package com.socialreset.app.ui.block

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.AppContainer
import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.result.RejectionReason
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.data.repository.PeerRepository
import com.socialreset.app.data.repository.SessionRepository
import com.socialreset.app.enforcement.EnforcementController
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.focus.FocusTick
import com.socialreset.app.keeper.CheckInController
import com.socialreset.app.keeper.CheckInState
import com.socialreset.app.keeper.KeeperPolicy
import com.socialreset.app.keeper.KeeperProfile
import com.socialreset.app.keeper.KeeperRepository
import com.socialreset.app.keeper.LocalKeeper
import com.socialreset.app.passes.Pass
import com.socialreset.app.passes.PassManager
import com.socialreset.app.passes.PassSource
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.BlockCause
import com.socialreset.app.rules.Decision
import com.socialreset.app.social.NoAsking
import com.socialreset.app.social.ResetCoordinator
import com.socialreset.app.social.ResetSession
import com.socialreset.app.social.ResetState
import com.socialreset.app.ui.keeper.setCloud
import com.socialreset.app.ui.shell.UiPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

data class Person(val id: String, val name: String)

/** What stands between the user and the app right now. */
sealed interface Door {
    data object Loading : Door
    data class Closed(val cause: BlockCause, val holdUntil: Long?) : Door

    /** The Keeper gave a Pass. The app is open; the last step is the user's. */
    data class Slipped(val pass: Pass) : Door

    /** A person vouched. */
    data class Vouched(val pass: Pass, val name: String?) : Door

    /** Nothing is in the way any more: the block screen has to leave. */
    data object Open : Door
}

sealed interface Request {
    data class Waiting(val sessionId: String, val person: Person, val askedAt: Long, val expiresAt: Long) : Request
    data class Declined(val person: Person) : Request
    data class Expired(val person: Person) : Request
}

/** The step before a request exists. */
sealed interface Asking {
    data object Idle : Asking
    data class Sending(val person: Person) : Asking
    data class Failed(val person: Person) : Asking
}

enum class BlockPage { Door, Chat, Emergency }

data class BlockUi(
    val app: AppRef,
    val now: Long,
    val door: Door = Door.Loading,
    val page: BlockPage = BlockPage.Door,
    val focusTick: FocusTick? = null,
    val people: List<Person> = emptyList(),
    val request: Request? = null,
    val asking: Asking = Asking.Idle,
    /** Set while no friend may be asked. Runs out by itself. */
    val noAsking: NoAsking? = null,
    val chat: CheckInState? = null,
    val keeper: KeeperProfile = KeeperProfile(),
    val passesLeft: Int = 0,
    /** A message suggested danger: the block is not the topic any more. */
    val crisis: Boolean = false,
    val busy: Boolean = false,
) {
    val holdLeft: Long
        get() = ((chat?.holdUntil ?: (door as? Door.Closed)?.holdUntil ?: 0) - now).coerceAtLeast(0)
}

class BlockViewModel(
    private val enforcement: EnforcementController,
    private val passes: PassManager,
    private val focus: FocusManager,
    private val checkIn: CheckInController,
    private val keeper: KeeperRepository,
    private val resets: ResetCoordinator,
    private val sessions: SessionRepository,
    private val peers: PeerRepository,
    private val time: TimeSource,
    private val prefs: UiPrefs,
    /** For what must finish even when the screen is already gone. */
    private val appScope: CoroutineScope,
    private val saved: SavedStateHandle,
) : ViewModel() {
    constructor(container: AppContainer, prefs: UiPrefs, saved: SavedStateHandle) : this(
        container.enforcementController, container.passManager, container.focusManager, container.checkInController,
        container.keeperRepository, container.resetCoordinator, container.sessionRepository, container.peerRepository,
        container.timeSource, prefs, container.appScope, saved,
    )

    private val app = MutableStateFlow<AppRef?>(null)
    private val page = saved.getStateFlow(PAGE, BlockPage.Door)
    private val asked = saved.getStateFlow<String?>(ASKED, null)
    private val asking = MutableStateFlow<Asking>(Asking.Idle)
    private val busy = MutableStateFlow(false)
    private val localKeeper = LocalKeeper()

    private val people: Flow<List<Person>> =
        peers.observeAll().map { all -> all.filter { it.isActive }.map { Person(it.deviceId, it.displayName) } }

    /** Evaluated again on every page change, so a Hold that began in the chat is known at the door. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun door(app: AppRef): Flow<Door> = page.flatMapLatest {
        enforcement.observe(app.packageName).map { decision ->
            when (decision) {
                is Decision.Block -> Door.Closed(decision.cause, checkIn.holdUntil(app.packageName))
                is Decision.Allow -> passes.activeFor(app.packageName).let { pass ->
                    when (pass?.source) {
                        PassSource.KEEPER -> Door.Slipped(pass)
                        PassSource.PEER -> Door.Vouched(pass, granter())
                        else -> Door.Open
                    }
                }
            }
        }
    }.onEach(::settle)

    private fun request(app: AppRef): Flow<Request?> = combine(resets.outgoing, asked, people) { open, last, people ->
        val waiting = open.filter { it.blockedPackage == app.packageName }.maxByOrNull { it.createdAt }
        if (waiting != null) return@combine Request.Waiting(waiting.sessionId, waiting.peer(people), waiting.createdAt, waiting.expiresAt)
        val closed = last?.let { sessions.byId(it) } ?: return@combine null
        when {
            closed.failureReason == "declined" -> Request.Declined(closed.peer(people))
            closed.failureReason == "expired" -> Request.Expired(closed.peer(people))
            else -> null
        }
    }

    private fun noAsking(app: AppRef): Flow<NoAsking?> =
        combine(resets.outgoing, passes.observeActive(), keeper.profile) { _, _, _ -> resets.whyNotAsk(app.packageName) }

    private val passesLeft: Flow<Int> = combine(keeper.profile, passes.observeActive()) { profile, _ ->
        val start = Instant.ofEpochSecond(time.wallClockSeconds()).atZone(ZoneId.systemDefault()).toLocalDate()
            .atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
        val used = passes.issuedBetween(start, time.wallClockSeconds() + 1).count { it.source == PassSource.KEEPER }
        (KeeperPolicy.passesPerDay(profile.strictness) - used).coerceAtLeast(0)
    }

    private val seconds: Flow<Long> = flow {
        while (true) {
            emit(time.wallClockSeconds())
            delay(1000)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<BlockUi?> = app.filterNotNull().flatMapLatest { app ->
        val place = combine(door(app), page, busy, asking, ::Place)
        val help = combine(combine(request(app), noAsking(app), ::Pair), people, passesLeft, keeper.profile, checkIn.state) { (request, no), people, left, profile, chat ->
            BlockUi(app, 0, people = people, request = request, noAsking = no, passesLeft = left, keeper = profile, chat = chat?.takeIf { it.app.packageName == app.packageName })
        }
        combine(place, help, seconds) { place, help, now ->
            val focused = (place.door as? Door.Closed)?.cause as? BlockCause.InFocus
            help.copy(
                now = now,
                door = place.door,
                page = if (place.page == BlockPage.Chat && focused != null) BlockPage.Door else place.page,
                focusTick = focused?.let { focus.tick(it.session) },
                asking = place.asking,
                noAsking = help.noAsking?.takeIf { it.until > now },
                crisis = help.chat?.messages.orEmpty().any { it.fromUser && localKeeper.isCrisis(it.text) },
                busy = place.busy,
            )
        }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), null)

    private data class Place(val door: Door, val page: BlockPage, val busy: Boolean, val asking: Asking)

    /** Called for the first app and again when another blocked app is opened behind this screen. */
    fun show(next: AppRef) {
        val before = app.value
        if (before != null && before.packageName != next.packageName) {
            checkIn.close()
            saved[PAGE] = BlockPage.Door
            saved[ASKED] = null
            asking.value = Asking.Idle
        }
        app.value = next
    }

    fun openChat() {
        saved[PAGE] = BlockPage.Chat
    }

    fun openEmergency() {
        saved[BACK] = page.value
        saved[PAGE] = BlockPage.Emergency
    }

    fun closeEmergency() {
        saved[PAGE] = saved.get<BlockPage>(BACK) ?: BlockPage.Door
    }

    fun send(text: String) {
        viewModelScope.launch { checkIn.send(text) }
    }

    fun chooseMinutes(minutes: Int) = once { checkIn.chooseMinutes(minutes) }

    fun takeOffer() = once { checkIn.acceptOffer() }

    fun answerMemory(accept: Boolean) = once { checkIn.acceptMemory(accept) }

    /** Outlives the screen: an answer about privacy must not get lost. */
    fun setCloud(allowed: Boolean) {
        appScope.launch { keeper.setCloud(allowed) }
    }

    fun startEmergency(minutes: Int) = once { passes.startEmergency(minutes) }

    fun endFocus() = once { focus.endEarly() }

    /** Shows the request at the door, also when it was made from the chat. */
    fun ask(person: Person) {
        val app = app.value ?: return
        val cause = (state.value?.door as? Door.Closed)?.cause ?: return
        if (asking.value is Asking.Sending) return
        asking.value = Asking.Sending(person)
        saved[PAGE] = BlockPage.Door
        appScope.launch {
            val result = resets.requestReset(person.id, app, cause, ASK_MINUTES)
            if (result is Outcome.Ok) {
                saved[ASKED] = result.value.sessionId
                asking.value = Asking.Idle
            } else {
                // The door says by itself why nobody can be asked.
                val refused = (result as Outcome.Rejected).reason == RejectionReason.NOT_NOW
                asking.value = if (refused) Asking.Idle else Asking.Failed(person)
            }
        }
    }

    fun cancelRequest(sessionId: String) = once {
        saved[ASKED] = null
        resets.cancelRequest(sessionId)
    }

    /** Gives back a Pass that was taken a moment ago. */
    fun endPass(id: String) {
        appScope.launch { passes.end(id) }
    }

    /** The user goes home; nothing half open stays behind. */
    fun leave() {
        keepSuggestion()
        checkIn.close()
        saved[PAGE] = BlockPage.Door
    }

    /** Moves the chat along when the door changed. */
    private suspend fun settle(door: Door) {
        when (door) {
            is Door.Closed -> if (page.value == BlockPage.Chat && door.cause !is BlockCause.InFocus) {
                val app = app.value ?: return
                val chat = checkIn.state.value
                if (chat == null || chat.app.packageName != app.packageName || chat.passStarted != null) checkIn.open(app, door.cause)
            }
            is Door.Slipped, is Door.Vouched -> {
                keepSuggestion()
                if (page.value == BlockPage.Chat) saved[PAGE] = BlockPage.Door
            }
            else -> Unit
        }
    }

    private fun keepSuggestion() {
        checkIn.state.value?.rememberSuggestion?.let(prefs::setPendingNote)
    }

    private suspend fun granter(): String? =
        asked.value?.let { sessions.byId(it) }?.takeIf { it.state == ResetState.UNLOCK_ACTIVE }?.let { peers.byId(it.peerDeviceId)?.displayName }

    private suspend fun ResetSession.peer(people: List<Person>): Person =
        people.firstOrNull { it.id == peerDeviceId } ?: Person(peerDeviceId, peers.byId(peerDeviceId)?.displayName.orEmpty())

    /** One action at a time: a second tap while the first is running does nothing. */
    private fun once(action: suspend () -> Unit) {
        if (!busy.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                action()
            } finally {
                busy.value = false
            }
        }
    }

    private companion object {
        const val PAGE = "page"
        const val BACK = "back"
        const val ASKED = "asked"

        /** What is asked for. The person who vouches decides. */
        const val ASK_MINUTES = 10
    }
}
