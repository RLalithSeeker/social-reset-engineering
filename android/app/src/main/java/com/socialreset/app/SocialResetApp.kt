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
import com.socialreset.app.platform.WakeJob
import com.socialreset.app.rules.RuleRepository
import com.socialreset.app.social.ResetCoordinator
import com.socialreset.app.usage.AndroidUsageEventSource
import com.socialreset.app.usage.UsageRepository
import com.socialreset.app.usage.UsageRepositoryImpl
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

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
    private val httpClient = OkHttpClient()

    val packageCatalog = PackageCatalog(app)
    val permissionChecker = PermissionChecker(app)
    val notifier = AppNotifier(app)

    val ruleRepository: RuleRepository = RuleRepositoryImpl(database.ruleDao(), appScope)
    private val usage = UsageRepositoryImpl(AndroidUsageEventSource(app), database.journalDao(), timeSource)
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

    private val apiClient = ApiClient(BuildConfig.RELAY_BASE_URL, httpClient)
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

    /** Runs by itself while there is an active peer; [RelayConnection.start] retries at once. */
    val relayConnection = RelayConnection(
        client = WebSocketClient(BuildConfig.RELAY_WS_URL, httpClient),
        auth = relayAuth,
        deviceId = { identity.deviceId },
        scope = appScope,
        onEvent = { event ->
            val result = resetCoordinator.handleInbound(event)
            if (result is Outcome.Rejected) Log.w("Dropped ${event.type}: ${result.reason}")
        },
        onConnected = { appScope.launch { progressSharing.sync() } },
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

    /** Restores what was running before the process went away. */
    fun start() {
        appScope.launch {
            focusManager.load()
            passManager.prune()
            behaviorRepository.pruneOlderThan(timeSource.wallClockSeconds() - 2 * 24 * 3600L)
            sessionAlerts.run()
        }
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
            peerRepository.observeAll().map { peers -> peers.any { it.isActive } }.distinctUntilChanged()
                .collectLatest {
                    if (it && BuildConfig.FRIENDS) {
                        relayConnection.start()
                        Push.address(::pushAddressChanged)
                    } else {
                        relayConnection.stop()
                    }
                }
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
        appScope.launch {
            try {
                relayAuth.call { apiClient.putPushToken(it, address) }
            } catch (e: IOException) {
                Log.w("Push address not sent; the next start tries again", e)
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
}
