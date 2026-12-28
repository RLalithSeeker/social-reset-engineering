package com.socialreset.app.ui.shell

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.socialreset.app.AppContainer
import com.socialreset.app.BuildConfig
import com.socialreset.app.R
import com.socialreset.app.notifications.AppNotifier
import com.socialreset.app.pairing.PairingInvite
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.emergency.EmergencyRoute
import com.socialreset.app.ui.focus.FocusRoute
import com.socialreset.app.ui.guide.GuideScreen
import com.socialreset.app.ui.help.HelpRoute
import com.socialreset.app.ui.help.PrivacyScreen
import com.socialreset.app.ui.insights.InsightsDayRoute
import com.socialreset.app.ui.insights.InsightsRoute
import com.socialreset.app.ui.insights.RecapRoute
import com.socialreset.app.ui.keeper.KeeperInstructionsRoute
import com.socialreset.app.ui.keeper.KeeperMemoryRoute
import com.socialreset.app.ui.keeper.KeeperRoute
import com.socialreset.app.ui.keeper.TalkRoute
import com.socialreset.app.ui.kit.CardShape
import com.socialreset.app.ui.kit.LocalBarRoom
import com.socialreset.app.ui.kit.LocalJourney
import com.socialreset.app.ui.kit.LocalPage
import com.socialreset.app.ui.kit.LocalSnack
import com.socialreset.app.ui.limits.AppPickerRoute
import com.socialreset.app.ui.limits.LimitsRoute
import com.socialreset.app.ui.limits.NewRuleRoute
import com.socialreset.app.ui.limits.RuleEditorRoute
import com.socialreset.app.ui.limits.RuleKind
import com.socialreset.app.ui.onboarding.OnboardingRoute
import com.socialreset.app.ui.people.PairingMode
import com.socialreset.app.ui.people.PairingRoute
import com.socialreset.app.ui.people.PeopleRoute
import com.socialreset.app.ui.people.RequestRoute
import com.socialreset.app.ui.permissions.PermissionsRoute
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.today.TodayRoute
import java.time.LocalDate
import kotlinx.coroutines.flow.first

/** Something outside the app asked for a place in it. */
sealed interface Arrival {
    data class Invite(val invite: PairingInvite) : Arrival
    data object BadLink : Arrival
    data class Tab(val destination: String) : Arrival
}

internal object Routes {
    const val TODAY = "today"
    const val LIMITS = "limits"
    const val FOCUS = "focus"
    const val PEOPLE = "people"
    const val KEEPER = "keeper"
    val TABS = listOfNotNull(TODAY, LIMITS, FOCUS, PEOPLE.takeIf { BuildConfig.FRIENDS }, KEEPER)

    const val ONBOARDING = "onboarding"
    const val PERMISSIONS = "permissions"
    const val EMERGENCY = "emergency"
    const val APPS = "apps"
    const val NEW = "new"
    const val GUIDE = "guide"
    const val INSIGHTS = "insights"
    const val HELP = "help"
    const val PRIVACY = "privacy"
    const val INSTRUCTIONS = "instructions"
    const val MEMORY = "memory"
    const val TALK = "talk"
    const val LIMIT = "limit?id={id}"
    const val SCHEDULE = "schedule?id={id}"
    const val DAY = "day/{date}"
    const val RECAP = "recap/{date}"
    const val REQUEST = "request/{id}"
    const val PAIR = "pair/{mode}?sid={sid}&code={code}"

    fun limit(id: String?) = if (id == null) "limit" else "limit?id=$id"
    fun schedule(id: String?) = if (id == null) "schedule" else "schedule?id=$id"
    fun day(date: LocalDate) = "day/$date"
    fun recap(date: LocalDate) = "recap/$date"
    fun request(id: String) = "request/$id"

    /** Both parts of an invite are [A-Za-z0-9_-], so they need no escaping. */
    fun pair(mode: PairingMode, invite: PairingInvite? = null) =
        "pair/$mode" + if (invite == null) "" else "?sid=${invite.sessionId}&code=${invite.code}"
}

private const val PICKED = "picked"
private const val CURRENT = "current"
private const val TOGETHER = "together"

/** Only the screen on top may navigate, so a double tap or a late callback does nothing. */
private fun NavBackStackEntry.isOnTop() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

private fun NavHostController.openTab(route: String) = navigate(route) {
    popUpTo(Routes.TODAY) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppShell(
    container: AppContainer,
    prefs: UiPrefs,
    arrival: Arrival?,
    onArrived: () -> Unit,
    nav: NavHostController = rememberNavController(),
) {
    val start = rememberSaveable { if (prefs.onboarded.value) Routes.TODAY else Routes.ONBOARDING }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    var immersive by remember { mutableStateOf(false) }
    // Not isImeVisible: that one says true until the first insets arrive.
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val typing by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    fun barFits(route: String?) = route in Routes.TABS && !(route == Routes.FOCUS && immersive) && !typing
    val barVisible = barFits(route)
    val snack = remember { SnackbarHostState() }
    val onboarded by prefs.onboarded.collectAsState()

    LaunchedEffect(arrival, entry == null) {
        if (arrival == null || entry == null) return@LaunchedEffect
        if (!BuildConfig.FRIENDS && arrival !is Arrival.Tab) return@LaunchedEffect onArrived()
        when (arrival) {
            is Arrival.Invite -> nav.navigate(Routes.pair(PairingMode.Enter, arrival.invite)) { launchSingleTop = true }
            Arrival.BadLink -> nav.navigate(Routes.pair(PairingMode.BadLink)) { launchSingleTop = true }
            is Arrival.Tab -> if (onboarded) {
                nav.openTab(
                    when (arrival.destination) {
                        AppNotifier.DESTINATION_FOCUS -> Routes.FOCUS
                        AppNotifier.DESTINATION_PEOPLE -> Routes.PEOPLE
                        else -> Routes.TODAY
                    }
                )
                if (arrival.destination == AppNotifier.DESTINATION_PEOPLE) {
                    container.resetCoordinator.incoming.first().singleOrNull()?.let { nav.navigate(Routes.request(it.sessionId)) }
                }
            }
        }
        onArrived()
    }

    CompositionLocalProvider(LocalSnack provides snack) {
        Box(Modifier.fillMaxSize().background(Dye.ground)) {
            SharedTransitionLayout(Modifier.fillMaxSize()) {
                NavHost(
                    nav, start,
                    Modifier.fillMaxSize(),
                    enterTransition = { fadeIn(tween(220)) + slideIn(spring(.84f, 340f)) { IntOffset(it.width / 7 * way(), 0) } },
                    exitTransition = { fadeOut(tween(110)) },
                    popEnterTransition = { fadeIn(tween(220)) + slideIn(spring(.84f, 340f)) { IntOffset(-it.width / 9, 0) } },
                    popExitTransition = { fadeOut(tween(140)) + slideOut(spring(.9f, 380f)) { IntOffset(it.width / 6, 0) } },
                ) {
                    /** A screen whose navigation works only while it is on top. */
                    fun screen(route: String, content: @Composable (NavBackStackEntry, go: (String) -> Unit, back: () -> Unit) -> Unit) =
                        composable(route) { entry ->
                            CompositionLocalProvider(
                                LocalJourney provides this@SharedTransitionLayout,
                                LocalPage provides this,
                                LocalBarRoom provides if (barFits(route)) BarRoom else 0.dp,
                            ) {
                                content(
                                    entry,
                                    { target -> if (entry.isOnTop()) if (target in Routes.TABS) nav.openTab(target) else nav.navigate(target) },
                                    { if (entry.isOnTop()) nav.popBackStack() },
                                )
                            }
                        }

                    fun pickApps(entry: NavBackStackEntry, go: (String) -> Unit): (List<AppRef>) -> Unit = { current ->
                        entry.savedStateHandle[CURRENT] = encodeApps(current)
                        // An answer from an earlier visit must not count for this one.
                        entry.savedStateHandle[PICKED] = null
                        go(Routes.APPS)
                    }

                    screen(Routes.TODAY) { _, go, _ ->
                        TodayRoute(
                            onInsights = { go(Routes.INSIGHTS) },
                            onFixPermissions = { go(Routes.PERMISSIONS) },
                            onNewLimit = { go(Routes.NEW) },
                            onGuide = { go(Routes.GUIDE) },
                            onEditLimit = { go(Routes.limit(it)) },
                            onEditSchedule = { go(Routes.schedule(it)) },
                        )
                    }
                    screen(Routes.LIMITS) { _, go, _ ->
                        LimitsRoute(
                            onNew = { go(Routes.NEW) },
                            onGuide = { go(Routes.GUIDE) },
                            onEditLimit = { go(Routes.limit(it)) },
                            onEditSchedule = { go(Routes.schedule(it)) },
                            onFixPermissions = { go(Routes.PERMISSIONS) },
                        )
                    }
                    screen(Routes.FOCUS) { entry, go, _ ->
                        val picked by entry.savedStateHandle.getStateFlow<Array<String>?>(PICKED, null).collectAsState()
                        FocusRoute(
                            picked = remember(picked) { decodeApps(picked) },
                            onPickedApplied = { entry.savedStateHandle[PICKED] = null },
                            onPickApps = pickApps(entry, go),
                            onFixPermissions = { go(Routes.PERMISSIONS) },
                            onEmergency = { go(Routes.EMERGENCY) },
                            onToday = { go(Routes.TODAY) },
                            onImmersive = { immersive = it },
                        )
                    }
                    screen(Routes.PEOPLE) { _, go, _ ->
                        PeopleRoute(onPair = { go(Routes.pair(it)) }, onOpenRequest = { go(Routes.request(it)) })
                    }
                    screen(Routes.KEEPER) { _, go, _ ->
                        KeeperRoute(
                            onTalk = { go(Routes.TALK) },
                            onInstructions = { go(Routes.INSTRUCTIONS) },
                            onMemory = { go(Routes.MEMORY) },
                            onHelp = { go(Routes.HELP) },
                        )
                    }

                    screen(Routes.NEW) { entry, go, back ->
                        val apps by entry.savedStateHandle.getStateFlow<Array<String>?>(CURRENT, null).collectAsState()
                        NewRuleRoute(
                            apps = remember(apps) { decodeApps(apps) },
                            onApps = { entry.savedStateHandle[CURRENT] = it?.let(::encodeApps) },
                            onKind = { kind, together ->
                                entry.savedStateHandle[TOGETHER] = together
                                go(if (kind == RuleKind.LIMIT) Routes.limit(null) else Routes.schedule(null))
                            },
                            onBack = back,
                        )
                    }
                    fun editor(route: String, kind: RuleKind) = screen(route) { entry, go, back ->
                        val picked by entry.savedStateHandle.getStateFlow<Array<String>?>(PICKED, null).collectAsState()
                        val questions = remember { nav.previousBackStackEntry?.takeIf { it.destination.route == Routes.NEW }?.savedStateHandle }
                        val chosen = remember { questions?.get<Array<String>>(CURRENT) }
                        RuleEditorRoute(
                            kind, entry.arguments?.getString("id"), remember { decodeApps(chosen).orEmpty() },
                            remember { questions?.get<Boolean>(TOGETHER) ?: true }, remember(picked) { decodeApps(picked) },
                            pickApps(entry, go),
                            // A finished rule closes the questions before it too; Back only goes one step.
                            onDone = { if (entry.isOnTop() && !nav.popBackStack(Routes.NEW, inclusive = true)) nav.popBackStack() },
                            onBack = back,
                        )
                    }
                    editor(Routes.LIMIT, RuleKind.LIMIT)
                    editor(Routes.SCHEDULE, RuleKind.SCHEDULE)
                    screen(Routes.GUIDE) { _, _, back ->
                        LaunchedEffect(Unit) { prefs.seeGuide() }
                        GuideScreen(back)
                    }
                    screen(Routes.HELP) { _, go, back -> HelpRoute({ go(Routes.GUIDE) }, { go(Routes.PRIVACY) }, back) }
                    screen(Routes.PRIVACY) { _, _, back -> PrivacyScreen(back) }
                    screen(Routes.APPS) { _, _, back ->
                        val caller = remember { nav.previousBackStackEntry }
                        AppPickerRoute(
                            initial = remember { decodeApps(caller?.savedStateHandle?.get<Array<String>>(CURRENT)).orEmpty() },
                            onDone = {
                                caller?.savedStateHandle?.set(PICKED, encodeApps(it))
                                back()
                            },
                            onBack = back,
                        )
                    }
                    screen(Routes.INSIGHTS) { _, go, back ->
                        InsightsRoute(back, { go(Routes.day(it)) }, { go(Routes.recap(it)) }, { go(Routes.PERMISSIONS) })
                    }
                    screen(Routes.DAY) { entry, _, back -> InsightsDayRoute(entry.date(), back) }
                    screen(Routes.RECAP) { entry, _, back -> RecapRoute(entry.date(), back) }
                    screen(Routes.INSTRUCTIONS) { _, _, back -> KeeperInstructionsRoute(back) }
                    screen(Routes.MEMORY) { _, _, back -> KeeperMemoryRoute(back) }
                    screen(Routes.TALK) { _, _, back -> TalkRoute(back) }
                    screen(Routes.PERMISSIONS) { _, _, back -> PermissionsRoute(back) }
                    screen(Routes.EMERGENCY) { _, go, back -> EmergencyRoute(onStarted = { go(Routes.TODAY) }, onBack = back) }
                    screen(Routes.REQUEST) { entry, _, back -> RequestRoute(entry.arguments?.getString("id").orEmpty(), back) }
                    screen(Routes.PAIR) { entry, _, back ->
                        val args = entry.arguments
                        val sid = args?.getString("sid")
                        val code = args?.getString("code")
                        PairingRoute(
                            mode = PairingMode.entries.firstOrNull { it.name == args?.getString("mode") } ?: PairingMode.Show,
                            invite = if (sid != null && code != null) PairingInvite(sid, code) else null,
                            onClose = back,
                            onPaired = {
                                if (entry.isOnTop()) {
                                    nav.popBackStack()
                                    if (onboarded) nav.openTab(Routes.PEOPLE)
                                }
                            },
                        )
                    }
                    screen(Routes.ONBOARDING) { entry, go, _ ->
                        OnboardingRoute(
                            onFinished = {
                                if (entry.isOnTop()) {
                                    prefs.finishOnboarding()
                                    nav.navigate(Routes.TODAY) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                                }
                            },
                            onHaveCode = { go(Routes.pair(PairingMode.Enter)) },
                        )
                    }
                }
            }
            SnackbarHost(
                snack,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(start = 12.dp, end = 12.dp, bottom = if (barVisible) BarRoom + 4.dp else 12.dp),
            ) { Snackbar(it, shape = CardShape, containerColor = Dye.ink, contentColor = Dye.onStrong, actionColor = Dye.turmeric) }
            AnimatedVisibility(
                barVisible, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(spring(.7f, 260f)) { it }, exit = slideOutVertically(tween(180)) { it },
            ) {
                // While it slides away the last tab stays selected.
                val shown = remember { mutableIntStateOf(0) }
                if (route in Routes.TABS) shown.intValue = Routes.TABS.indexOf(route)
                TabBar(
                    listOfNotNull(
                        BarItem(stringResource(R.string.a_today), R.drawable.ic_tab_today),
                        BarItem(stringResource(R.string.a_limits), R.drawable.ic_tab_limits),
                        BarItem(stringResource(R.string.a_focus), R.drawable.ic_tab_focus),
                        BarItem(stringResource(R.string.a_people), R.drawable.ic_tab_people).takeIf { BuildConfig.FRIENDS },
                        BarItem(stringResource(R.string.a_keeper), R.drawable.ic_tab_keeper),
                    ),
                    shown.intValue, { nav.openTab(Routes.TABS[it]) },
                )
            }
        }
    }
}

/** Tabs come from the side they lie on, pages from the right. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.way(): Int {
    val from = Routes.TABS.indexOf(initialState.destination.route)
    val to = Routes.TABS.indexOf(targetState.destination.route)
    return if (from >= 0 && to in 0 until from) -1 else 1
}

private fun NavBackStackEntry.date(): LocalDate =
    runCatching { LocalDate.parse(arguments?.getString("date")) }.getOrElse { LocalDate.now() }
