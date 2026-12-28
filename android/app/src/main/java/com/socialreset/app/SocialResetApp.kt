package com.socialreset.app

import android.app.Application
import android.os.Build
import com.socialreset.app.core.logging.CrashLog
import com.socialreset.app.core.logging.Log
import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.time.SystemTimeSource
import com.socialreset.app.crypto.DeviceIdentityManager
import com.socialreset.app.crypto.KeyAgreementService
import com.socialreset.app.data.db.AppDatabase
import com.socialreset.app.data.repository.BehaviorRepositoryImpl
import com.socialreset.app.data.repository.PeerRepository
import com.socialreset.app.data.repository.RuleRepositoryImpl
import com.socialreset.app.data.repository.SessionRepository
import com.socialreset.app.enforcement.AccessibilityEnforcementService
import com.socialreset.app.enforcement.EnforcementController
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.insights.InsightsRepository
import com.socialreset.app.keeper.CheckInController
import com.socialreset.app.keeper.KeeperRepository
import com.socialreset.app.keeper.KeeperRepositoryImpl
import com.socialreset.app.keeper.LocalKeeper
import com.socialreset.app.keeper.RemoteKeeper
import com.socialreset.app.keeper.TalkController
import com.socialreset.app.network.ApiClient
import com.socialreset.app.network.Push
import com.socialreset.app.network.RelayAuth
import com.socialreset.app.network.RelayConnection
import com.socialreset.app.network.WebSocketClient
import com.socialreset.app.notifications.AlertAlarm
import com.socialreset.app.notifications.AppNotifier
import com.socialreset.app.notifications.LimitWarnings
import com.socialreset.app.notifications.SessionAlerts
import com.socialreset.app.pairing.PairingCoordinator
import com.socialreset.app.passes.PassManager
import com.socialreset.app.people.ProgressSharing
import com.socialreset.app.platform.PackageCatalog
import com.socialreset.app.platform.PermissionChecker
import com.socialreset.app.platform.ScreensShown
import com.socialreset.app.platform.WakeJob
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.RuleRepository
import com.socialreset.app.rules.upsertPerApp
import com.socialreset.app.social.AskPolicy
import com.socialreset.app.social.ResetCoordinator
import com.socialreset.app.usage.AndroidUsageEventSource
import com.socialreset.app.usage.UsageEventCache
import com.socialreset.app.usage.UsageRepository
import com.socialreset.app.usage.UsageRepositoryImpl
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SocialResetApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        Push.prepare(this)
        container = AppContainer(this)
        AccessibilityEnforcementService.container.value = container
        container.start()
        WakeJob.schedule(this)
    }
}

class AppContainer(app: Application) {
    /** Lives as long as the process. A failure in one job is logged and stops only that job. */
    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, error ->
                Log.e("Background work failed", error)
                CrashLog.keep("Background failure", error)
            }
    )
    val timeSource = SystemTimeSource(app)
    val database = AppDatabase.build(app)
    val identity = DeviceIdentityManager(app)

    val packageCatalog = PackageCatalog(app)
    val permissionChecker = PermissionChecker(app)
    val notifier = AppNotifier(app)

    val ruleRepository: RuleRepository = RuleRepositoryImpl(database.ruleDao(), appScope)
    private val usage = UsageRepositoryImpl(UsageEventCache(AndroidUsageEventSource(app), timeSource), database.journalDao(), timeSource)
    val usageRepository: UsageRepository = usage
    val passManager = PassManager(database.passDao(), timeSource)
    val focusManager = FocusManager(database.focusDao(), timeSource)
    private val behaviorRepository = BehaviorRepositoryImpl(database.behaviorEventDao())

    val enforcementController = EnforcementController(
        rules = ruleRepository,
        passes = passManager,
        focus = focusManager,
        usage = usageRepository,
        behavior = behaviorRepository,
        timeSource = timeSource,
        neverBlockable = packageCatalog::neverBlockable,
    )
    val insightsRepository = InsightsRepository(
        usage = usageRepository,
        journal = database.journalDao(),
        focus = database.focusDao(),
        passes = passManager,
        timeSource = timeSource,
        ignoredPackages = packageCatalog::notScreenTime,
    )

    private val apiClient = ApiClient(BuildConfig.RELAY_BASE_URL)
    private val relayAuth = RelayAuth(timeSource) {
        identity.knownToRelay = true
        apiClient.registerDevice(
            deviceId = identity.deviceId,
            // The Keeper may need the relay before the user has picked a name.
            displayName = identity.displayName.ifBlank { Build.MODEL }.take(64),
            signer = identity,
            timestampSeconds = timeSource.wallClockSeconds(),
        )
    }
    val peerRepository = PeerRepository(database.trustedPeerDao())
    val sessionRepository = SessionRepository(database.resetSessionDao())
    val pairingCoordinator = PairingCoordinator(
        identity = identity,
        keyAgreement = KeyAgreementService(),
        apiClient = apiClient,
        auth = relayAuth,
        peerRepository = peerRepository,
    )
    val resetCoordinator = ResetCoordinator(
        localDeviceId = { identity.deviceId },
        signer = identity,
        auth = relayAuth,
        relayApi = apiClient,
        peerRepository = peerRepository,
        sessionRepository = sessionRepository,
        passManager = passManager,
        timeSource = timeSource,
        listener = notifier,
        yesPerDay = { AskPolicy.yesPerDay(keeperRepository.profile.first().strictness) },
    )
    val progressSharing = ProgressSharing(
        localDeviceId = { identity.deviceId },
        signer = identity,
        api = apiClient,
        auth = relayAuth,
        peerRepository = peerRepository,
        dao = database.peerProgressDao(),
        settings = database.keeperDao(),
        insights = insightsRepository,
        timeSource = timeSource,
        scope = appScope,
    )

    private var syncedAtMillis: Long? = null

    /** Runs by itself while [relayNeeded]; [RelayConnection.start] retries at once. */
    val relayConnection = RelayConnection(
        client = WebSocketClient(BuildConfig.RELAY_WS_URL),
        auth = relayAuth,
        deviceId = { identity.deviceId },
        scope = appScope,
        onEvent = { event ->
            val result = resetCoordinator.handleInbound(event)
            if (result is Outcome.Rejected) Log.w("Dropped ${event.type}: ${result.reason}")
        },
        onConnected = {
            val now = timeSource.elapsedRealtimeMillis()
            // Connecting is frequent now, and weekly totals do not change that fast.
            if (syncedAtMillis.let { it == null || now - it > SYNC_EVERY_MILLIS }) {
                syncedAtMillis = now
                appScope.launch { progressSharing.sync() }
            }
            if (pushKnownAtMillis.value.let { it == null || now - it > PUSH_AGAIN_MILLIS }) Push.address(::pushAddressChanged)
        },
    )

    val keeperRepository: KeeperRepository = KeeperRepositoryImpl(database.keeperDao(), timeSource)
    private val localKeeper = LocalKeeper()
    private val remoteKeeper = RemoteKeeper(apiClient, relayAuth)
    val checkInController = CheckInController(
        keeper = keeperRepository,
        local = localKeeper,
        remote = remoteKeeper,
        passes = passManager,
        journal = database.journalDao(),
        store = database.keeperDao(),
        behavior = behaviorRepository,
        timeSource = timeSource,
        scope = appScope,
    )
    val talkController = TalkController(
        keeper = keeperRepository,
        local = localKeeper,
        remote = remoteKeeper,
        store = database.keeperDao(),
        timeSource = timeSource,
        scope = appScope,
    )

    private val alarm = AlertAlarm(app)
    private val sessionAlerts =
        SessionAlerts(focusManager, passManager, database.keeperDao(), timeSource, notifier, alarm::wakeIn)

    val limitWarnings = LimitWarnings(database.keeperDao(), timeSource, warn = notifier::limitEnding)

    private var aliveOn: LocalDate? = null

    private val screens = ScreensShown().also(app::registerActivityLifecycleCallbacks)
    private val fetching = MutableStateFlow(0)

    /** When the relay last took this phone's push address. Null: Google cannot wake this phone, or not yet. */
    private val pushKnownAtMillis = MutableStateFlow<Long?>(null)

    /**
     * An open connection keeps the radio of a phone awake, so there is one only while somebody looks, or while something was
     * announced by Google. A phone that Google cannot wake has to stay connected.
     */
    private fun relayNeeded(): Flow<Boolean> = combine(
        peerRepository.observeAll().map { peers -> peers.any { it.isActive } },
        screens.main,
        combine(screens.block, resetCoordinator.outgoing) { shown, asked -> shown && asked.isNotEmpty() },
        fetching,
        pushKnownAtMillis,
    ) { paired, inApp, waiting, fetching, pushKnown ->
        paired && (inApp || waiting || fetching > 0 || pushKnown == null)
    }.distinctUntilChanged()

    /** Google says that something waits. Stays until it could arrive, because Android may stop the process afterwards. */
    internal suspend fun fetchFromRelay() {
        if (!BuildConfig.FRIENDS || peerRepository.observeAll().first().none { it.isActive }) return
        fetching.update { it + 1 }
        try {
            relayConnection.wake()
            delay(ARRIVE_MILLIS)
        } finally {
            fetching.update { it - 1 }
        }
    }

    /** Restores what was running before the process went away. */
    fun start() {
        appScope.launch {
            focusManager.load()
            passManager.prune()
            behaviorRepository.pruneOlderThan(timeSource.wallClockSeconds() - 2 * 24 * 3600L)
            sessionAlerts.run()
        }
        appScope.launch { passManager.observeActive().collect(notifier::showOpen) }
        appScope.launch { usage.save() }
        appScope.launch { expireSessions() }
        appScope.launch {
            var waiting = emptySet<String>()
            resetCoordinator.incoming.collect { requests ->
                val now = requests.map { it.sessionId }.toSet()
                (waiting - now).forEach(notifier::clearRequest)
                waiting = now
            }
        }
        appScope.launch {
            relayNeeded().collectLatest {
                if (it && BuildConfig.FRIENDS) {
                    relayConnection.start()
                } else {
                    // From one of our screens to the next there is a moment without any.
                    delay(LINGER_MILLIS)
                    relayConnection.stop()
                }
            }
        }
        appScope.launch {
            // Up to 2.3 "separate" was a switch inside one limit.
            ruleRepository.observe().first().filterIsInstance<DailyLimit>().filter { it.perApp().size > 1 }.forEach { ruleRepository.upsertPerApp(it) }
        }
    }

    /** Ends the trust everywhere: locally at once, on the relay and on the peer's phone when reachable. */
    suspend fun revokePeer(peerDeviceId: String) {
        resetCoordinator.revokePeer(peerDeviceId)
        progressSharing.forgetPeer(peerDeviceId)
    }

    /** Only for somebody who is known to the relay anyway: registering is part of asking for a token. */
    internal fun pushAddressChanged(address: String) {
        if (!identity.knownToRelay) return
        // Until the relay has the new one, only an open connection brings anything.
        pushKnownAtMillis.value = null
        appScope.launch {
            try {
                relayAuth.call { apiClient.putPushToken(it, address) }
                pushKnownAtMillis.value = timeSource.elapsedRealtimeMillis()
            } catch (e: IOException) {
                Log.w("Push address not sent; the next connection tries again", e)
            } catch (e: ApiClient.ApiException) {
                Log.w("Push address refused", e)
            }
        }
    }

    /** Throws when the relay cannot be reached. Does nothing for somebody it never heard of. */
    internal suspend fun forgetOnRelay() {
        if (!BuildConfig.FRIENDS || !identity.knownToRelay) return
        relayConnection.stop()
        try {
            relayAuth.call { apiClient.deleteDevice(it) }
        } catch (e: Exception) {
            // Unknown there: an earlier try worked, and only its answer got lost.
            if (e is ApiClient.ApiException && e.statusCode == 404) return
            relayConnection.start()
            throw e
        }
    }

    internal suspend fun checkAlerts() = alarm.wakeIn(sessionAlerts.check())

    /** Called on every foreground change; does something once per day. */
    internal fun onEnforcementAlive() {
        val today = LocalDate.now()
        if (aliveOn == today) return
        aliveOn = today
        appScope.launch {
            insightsRepository.recordProtectionOn()
            usage.save()
        }
    }

    /** Call when the time zone changed. */
    internal suspend fun recountUsage() = usage.recount()

    internal fun onEnforcementOff() {
        aliveOn = null
        notifier.showProtectionDisabled()
        appScope.launch { insightsRepository.recordProtectionOff() }
    }

    private suspend fun expireSessions() {
        sessionRepository.observeOpen().collectLatest { open ->
            val next = open.minOfOrNull { it.expiresAt } ?: return@collectLatest
            delay((next - timeSource.wallClockSeconds()).coerceAtLeast(0) * 1000 + 500)
            resetCoordinator.expireStale()
        }
    }

    private companion object {
        const val ARRIVE_MILLIS = 12_000L
        const val LINGER_MILLIS = 20_000L
        const val SYNC_EVERY_MILLIS = 15 * 60_000L
        const val PUSH_AGAIN_MILLIS = 24 * 3600_000L
    }
}
