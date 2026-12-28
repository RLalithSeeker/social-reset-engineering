package com.socialreset.app.ui.block

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.BuildConfig
import com.socialreset.app.R
import com.socialreset.app.focus.FocusPlan
import com.socialreset.app.keeper.KeeperPolicy
import com.socialreset.app.passes.Pass
import com.socialreset.app.rules.BlockCause
import com.socialreset.app.social.NoAsking
import com.socialreset.app.ui.checkin.CareHands
import com.socialreset.app.ui.checkin.OfferHands
import com.socialreset.app.ui.checkin.TalkHands
import com.socialreset.app.ui.checkin.TalkWords
import com.socialreset.app.ui.crew.HAND_FLOOR
import com.socialreset.app.ui.crew.HandOver
import com.socialreset.app.ui.crew.KEY_THERE
import com.socialreset.app.ui.crew.KEY_USED
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperState
import com.socialreset.app.ui.crew.KeeperThumb
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.Numerals
import com.socialreset.app.ui.crew.Pose
import com.socialreset.app.ui.crew.SceneKind
import com.socialreset.app.ui.crew.TailMode
import com.socialreset.app.ui.crew.TailSpinner
import com.socialreset.app.ui.crew.TailWindow
import com.socialreset.app.ui.crew.handUnit
import com.socialreset.app.ui.crew.look
import com.socialreset.app.ui.crew.peerLook
import com.socialreset.app.ui.crew.rememberAppItem
import com.socialreset.app.ui.crew.rememberKeeperState
import com.socialreset.app.ui.emergency.EmergencyScreen
import com.socialreset.app.ui.focus.EndFocusSheet
import com.socialreset.app.ui.focus.coilFraction
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.ButtonPair
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.PersonButton
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.SoftButton
import com.socialreset.app.ui.kit.SrSheet
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.arrive
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.countdownText
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Ease
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.Hue
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.reducedMotion
import com.socialreset.app.ui.theme.tnum
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

/** Everything the block screen can ask for. The first group leaves it. */
class BlockActions(
    /** Leaves without a pass: always the home screen, never the app underneath. */
    val onHome: () -> Unit = {},
    val onOpenApp: () -> Unit = {},
    val onOpenFocus: () -> Unit = {},
    val onOpenPeople: () -> Unit = {},
    val onChangedMind: (Pass) -> Unit = {},
    val onCallEmergency: () -> Unit = {},
    val onCallSomeone: () -> Unit = {},

    val onCheckIn: () -> Unit = {},
    val onSend: (String) -> Unit = {},
    val onMinutes: (Int) -> Unit = {},
    val onTakeOffer: () -> Unit = {},
    val onMemory: (Boolean) -> Unit = {},
    val onAsk: (Person) -> Unit = {},
    val onCancelRequest: (String) -> Unit = {},
    val onEmergency: () -> Unit = {},
    val onStartEmergency: (Int) -> Unit = {},
    val onCloseEmergency: () -> Unit = {},
    val onEndFocus: () -> Unit = {},
)

@Composable
fun BlockRoute(viewModel: BlockViewModel, actions: BlockActions, onReveal: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ui = state
    LaunchedEffect(ui?.door) { if (ui?.door == Door.Open) onReveal() }
    if (ui == null) Box(Modifier.fillMaxSize().background(Field.Block.brush)) else BlockScreen(ui, actions, viewModel::setCloud)
}

/** One scene, one Keeper. What happens at the door only changes the weather, the words and what it does with the app. */
internal enum class Moment(val scene: SceneKind) {
    Blank(SceneKind.Block),
    Shut(SceneKind.Block),
    InFocus(SceneKind.Block),
    Talk(SceneKind.Block),
    Care(SceneKind.Block),
    Spent(SceneKind.Block),
    Held(SceneKind.Hold),
    Waiting(SceneKind.Block),
    Declined(SceneKind.Block),
    Offer(SceneKind.Pass),
    Slipped(SceneKind.Pass),
    Vouched(SceneKind.Pass),
}

/** The Emergency page lies in front of the scene and is not a moment of it. */
internal fun BlockUi.moment(): Moment = when (door) {
    Door.Loading, Door.Open -> Moment.Blank
    is Door.Slipped -> Moment.Slipped
    is Door.Vouched -> Moment.Vouched
    is Door.Closed -> when {
        page == BlockPage.Chat -> when {
            crisis -> Moment.Care
            holdLeft > 0 -> Moment.Held
            chat == null || chat.thinking -> Moment.Talk
            chat.offer != null -> Moment.Offer
            passesLeft == 0 -> Moment.Spent
            else -> Moment.Talk
        }
        request is Request.Waiting -> Moment.Waiting
        request is Request.Declined && asking !is Asking.Sending -> Moment.Declined
        door.cause is BlockCause.InFocus -> Moment.InFocus
        holdLeft > 0 -> Moment.Held
        else -> Moment.Shut
    }
}

@Composable
fun BlockScreen(ui: BlockUi, actions: BlockActions, onCloud: (Boolean) -> Unit = {}) {
    val emergency = ui.page == BlockPage.Emergency && ui.door is Door.Closed
    BackHandler { if (emergency) actions.onCloseEmergency() else actions.onHome() }
    AnimatedContent(
        emergency,
        transitionSpec = { fadeIn(tween(210)) togetherWith fadeOut(tween(120)) },
        label = "emergency",
    ) { open ->
        if (open) EmergencyScreen(ui.now, ui.busy, actions.onStartEmergency, actions.onCloseEmergency, ui.keeper.personality.look)
        else DoorScene(ui, actions, onCloud)
    }
}

@Composable
private fun DoorScene(ui: BlockUi, actions: BlockActions, onCloud: (Boolean) -> Unit) {
    val moment = ui.moment()
    val calm = reducedMotion()
    val keeper = rememberKeeperState()
    val haptics = rememberHaptics()
    LaunchedEffect(moment) {
        when (moment) {
            Moment.Offer -> haptics.play(Feel.Clack)
            Moment.Held -> {
                keeper.land()
                haptics.play(Feel.Thud)
            }
            Moment.Slipped -> haptics.play(Feel.Success)
            Moment.Vouched -> {
                keeper.unlock()
                if (!calm) {
                    delay((KEY_THERE * 1000).toLong())
                    haptics.play(Feel.Clack)
                    delay(((KEY_USED - KEY_THERE) * 1000).toLong())
                }
                haptics.play(Feel.Success)
            }
            else -> Unit
        }
    }

    var choosing by rememberSaveable { mutableStateOf(false) }
    val others = ui.people.filter { it.id != (ui.request as? Request.Waiting)?.person?.id }
    val ask: () -> Unit = {
        val single = others.singleOrNull()
        if (single != null) actions.onAsk(single) else choosing = true
    }

    FloodScene(moment.scene) {
        Stage(
            least = if (moment == Moment.Slipped || moment == Moment.Vouched) 380.dp else 180.dp,
            words = { Turning(moment, ui) { shown, last -> Words(shown, last) } },
            creatures = { Creatures(moment, ui, keeper, actions) },
            hands = { Turning(moment, ui) { shown, last -> Hands(shown, last, others, actions, ask, onCloud) } },
        )
    }

    if (choosing) {
        SrSheet({ choosing = false }, stringResource(R.string.a_ask_who)) {
            Body(stringResource(R.string.a_ask_who_text, ui.app.label), Modifier.padding(top = 8.dp, bottom = 8.dp))
            others.forEach { person ->
                ListRow(
                    person.name, chevron = true,
                    leading = { KeeperThumb(peerLook(person.id), Modifier.size(44.dp, 55.dp)) },
                    onClick = {
                        choosing = false
                        actions.onAsk(person)
                    },
                )
            }
        }
    }
}

/** Words and hands change with the moment. The ones that leave keep what they showed last. */
@Composable
private fun Turning(moment: Moment, ui: BlockUi, content: @Composable ColumnScope.(Moment, BlockUi) -> Unit) = AnimatedContent(
    moment,
    transitionSpec = {
        (fadeIn(tween(260, delayMillis = 90)) + slideInVertically(tween(320, delayMillis = 60, easing = Ease.decelerate)) { it / 8 }) togetherWith
            fadeOut(tween(110)) using SizeTransform(clip = false)
    },
    label = "moment",
) { shown ->
    val last = remember { arrayOf(ui) }
    if (shown == moment) last[0] = ui
    Column(Modifier.fillMaxWidth()) { content(shown, last[0]) }
}

private fun Request.person(): Person? = when (this) {
    is Request.Waiting -> person
    is Request.Declined -> person
    is Request.Expired -> null
}

// ---- The creatures

private fun Pass.minutes(): Int = ((expiresAt - issuedAt + 30) / 60).toInt()

@Composable
private fun Creatures(moment: Moment, ui: BlockUi, keeper: KeeperState, actions: BlockActions) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val giving = moment == Moment.Slipped || moment == Moment.Vouched
    val minutes = ui.chat?.offer
    if (moment == Moment.Offer && minutes != null) {
        // The minutes on the table stand next to the Keeper. The words below say them too.
        Numerals(
            "$minutes", Modifier.align(BiasAlignment(1f, .55f)).padding(end = 24.dp).width(maxWidth * .38f).arrive(2).clearAndSetSemantics { },
            height = (maxHeight * .5f).coerceIn(72.dp, 150.dp), color = Hue.red,
        )
    }
    // The Keeper first goes to the place where HandOver draws it. Then the two change over, and nothing jumps.
    var handing by remember { mutableStateOf(giving) }
    LaunchedEffect(giving) {
        if (giving && !handing) delay(420)
        handing = giving
    }
    if (handing && giving) {
        HandOver(
            ui.keeper.personality.look, rememberAppItem(ui.app.packageName, ui.app.label), actions.onOpenApp,
            stringResource(R.string.a_open_app, ui.app.label), Modifier.fillMaxSize(),
            caption = stringResource(R.string.a_pull_it_down), state = keeper,
        )
    } else {
        Guard(moment, ui, keeper, if (giving) handUnit(maxWidth, maxHeight) else null, maxHeight)
    }
    when (moment) {
        Moment.Waiting -> TailSpinner(
            Modifier.align(Alignment.BottomEnd).padding(end = 60.dp, bottom = 52.dp),
            description = stringResource(R.string.a_waiting_picture),
        )
        Moment.Declined -> (ui.request as? Request.Declined)?.let {
            Visitor(
                peerLook(it.person.id), Modifier.align(Alignment.BottomEnd).padding(end = 12.dp).standing(COMPANY),
                Pose.Sit, description = stringResource(R.string.a_answered_picture, it.person.name),
            )
        }
        Moment.Vouched -> (ui.door as? Door.Vouched)?.let { door ->
            val seed = ui.people.firstOrNull { it.name == door.name }?.id ?: door.name ?: door.pass.id
            Visitor(
                peerLook(seed), Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 24.dp).standing(118.dp),
                mood = Mood.Joy, description = stringResource(R.string.a_answered_picture, door.name ?: stringResource(R.string.a_someone)),
            )
        }
        else -> Unit
    }
}

/** A creature with its tail is 238 units tall, on the stage of HandOver too. */
private const val CREATURE = 238f

/** What hangs from the paws ends above the first button. */
private val UnderFoot: Dp = 22.dp

/** The open tail stands higher than the closed one; the tip of the speech bubble ends above it. */
private val UnderBubble: Dp = 30.dp

/** Two creatures share the width. */
private val COMPANY: Dp = 190.dp

/**
 * The Keeper with the app: it falls in, hugs it, listens, offers it, or lies down around it.
 * [handUnit] is the size of one HandOver unit while it walks to that place, in a room [high].
 */
@Composable
private fun Guard(moment: Moment, ui: BlockUi, keeper: KeeperState, handUnit: Dp?, high: Dp) {
    val item = rememberAppItem(ui.app.packageName, ui.app.label)
    val haptics = rememberHaptics()
    val here = moment != Moment.Blank
    var landed by rememberSaveable { mutableStateOf(false) }
    var shut by rememberSaveable { mutableStateOf(false) }
    val above = remember { Animatable(if (landed) 0f else 1f) }
    LaunchedEffect(here) {
        if (!here) return@LaunchedEffect
        if (!landed) {
            above.animateTo(0f, Springs.settle())
            landed = true
            keeper.land()
            haptics.play(Feel.Thud)
            delay(140)
        }
        if (!shut) {
            shut = true
            haptics.play(Feel.Clack)
        }
    }

    val heard = ui.chat?.messages.orEmpty().count { it.fromUser }
    val spoken = ui.chat?.messages.orEmpty().count { !it.fromUser }
    var seen by rememberSaveable { mutableIntStateOf(heard) }
    val flight = remember { Animatable(1f) }
    LaunchedEffect(heard) {
        val news = heard > seen
        seen = heard
        if (!news) return@LaunchedEffect
        flight.snapTo(0f)
        flight.animateTo(1f, tween(520, easing = Ease.standard))
        keeper.nod()
        haptics.play(Feel.Soft)
    }
    LaunchedEffect(spoken) {
        val words = ui.chat?.messages?.lastOrNull { !it.fromUser }?.text ?: return@LaunchedEffect
        keeper.say((words.length * 45).coerceIn(600, 2600))
    }
    LaunchedEffect(moment) {
        when (moment) {
            Moment.Waiting, Moment.Declined -> keeper.lookAt(1f, 0f)
            Moment.Talk, Moment.Care -> keeper.lookAt(0f, .5f)
            else -> keeper.lookAhead()
        }
    }

    val company = moment == Moment.Waiting || moment == Moment.Declined
    val aside by animateFloatAsState(if (company) -.5f else if (moment == Moment.Offer) -.40f else 0f, Springs.settle(), label = "aside")
    val tallest by animateDpAsState(
        if (handUnit != null) handUnit * CREATURE else if (company) COMPANY else 330.dp, Springs.settle(), label = "size",
    )
    val lift by animateDpAsState(if (handUnit != null) high - handUnit * (HAND_FLOOR + 8f) else if (moment == Moment.Held) 2.dp else UnderFoot, Springs.settle(), label = "lift")
    val holdSeconds = KeeperPolicy.holdSeconds(ui.keeper.strictness).coerceAtLeast(ui.holdLeft)
    val focus = (ui.door as? Door.Closed)?.cause as? BlockCause.InFocus
    Box(Modifier.fillMaxSize()) {
        Keeper(
            ui.keeper.personality.look,
            Modifier.align(Alignment.BottomCenter).padding(top = if (handUnit != null) 0.dp else UnderFoot + if (moment == Moment.Offer || ui.focusTick != null) UnderBubble else 8.dp).standing(tallest).graphicsLayer {
                alpha = if (here) 1f else 0f
                translationX = aside * size.width
                translationY = -above.value * size.height * 2.2f - lift.toPx()
            },
            pose = when (moment) {
                Moment.Held -> Pose.KeepWatch
                Moment.Offer, Moment.Slipped, Moment.Vouched -> Pose.HandOver
                else -> Pose.Hold
            },
            mood = when {
                moment == Moment.Offer -> Mood.Joy
                moment == Moment.Waiting || moment == Moment.Care || ui.chat?.thinking == true -> Mood.Listen
                moment == Moment.Spent -> Mood.Wary
                else -> Mood.Calm
            },
            tail = when {
                moment == Moment.Held -> TailMode.Progress(ui.holdLeft.toFloat() / holdSeconds, (holdSeconds / 60).toInt().coerceIn(3, 12))
                focus != null && ui.focusTick != null -> TailMode.Progress(1f - coilFraction(focus.session.plan, ui.focusTick))
                handUnit != null -> TailMode.Own
                else -> TailMode.Lock(open = !shut || moment == Moment.Offer)
            },
            item = item,
            state = keeper,
            description = stringResource(
                when (moment) {
                    Moment.Held -> R.string.a_keeper_sits
                    Moment.Offer, Moment.Slipped, Moment.Vouched -> R.string.a_keeper_offers
                    else -> R.string.a_keeper_holds
                },
                ui.keeper.name, ui.app.label,
            ),
        )
        val flying by remember { derivedStateOf { flight.value < 1f } }
        val words = ui.chat?.messages?.lastOrNull { it.fromUser }?.text
        if (flying && words != null) {
            Text(
                words,
                Modifier.align(Alignment.BottomCenter).widthIn(max = 300.dp).graphicsLayer {
                    val way = flight.value
                    translationY = -way * 90.dp.toPx()
                    scaleX = 1f - .75f * way * way
                    scaleY = scaleX
                    alpha = ((1f - way) * 5f).coerceAtMost(1f)
                }.background(Hue.cream, RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 12.dp).clearAndSetSemantics { },
                color = Dye.ink, style = SrType.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---- The words

@Composable
private fun ColumnScope.Words(moment: Moment, ui: BlockUi) {
    val cause = (ui.door as? Door.Closed)?.cause
    when (moment) {
        Moment.Blank -> Unit
        Moment.Talk, Moment.Care, Moment.Spent, Moment.Offer -> TalkWords(ui, moment)
        Moment.Shut, Moment.InFocus -> if (cause != null) {
            Headline(doorTitle(ui, cause))
            Body(causeText(ui, cause), Modifier.padding(top = 8.dp))
            if (cause is BlockCause.ScheduleActive) {
                TailWindow(
                    cause.rule.startMinuteOfDay, cause.rule.endMinuteOfDay, Modifier.fillMaxWidth().padding(top = 12.dp),
                    nowMinute = minuteOfDay(ui.now),
                )
            }
            val expired = ui.request as? Request.Expired
            if (expired != null) {
                Body(stringResource(R.string.a_request_expired, expired.person.name), Modifier.padding(top = 8.dp))
            }
        }
        Moment.Held -> {
            Headline(stringResource(R.string.a_on_hold, ui.app.label), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            val words = ui.chat?.messages?.lastOrNull { !it.fromUser }?.text
            if (words != null) Body(words, Modifier.padding(top = 8.dp))
        }
        Moment.Waiting -> (ui.request as? Request.Waiting)?.let { request ->
            Headline(stringResource(R.string.a_asked_at, request.person.name, clockTime(request.askedAt)))
            Text(
                stringResource(R.string.a_request_ends_in, countdownText(request.expiresAt - ui.now)),
                Modifier.padding(top = 8.dp), style = SrType.body.tnum(), color = LocalField.current.ink,
            )
        }
        Moment.Declined -> (ui.request as? Request.Declined)?.let { request ->
            Headline(stringResource(R.string.a_said_not_now, request.person.name), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Body(stringResource(R.string.a_declined_text), Modifier.padding(top = 8.dp))
        }
        Moment.Slipped -> (ui.door as? Door.Slipped)?.let { door ->
            Headline(stringResource(R.string.a_open_until, ui.app.label, clockTime(door.pass.expiresAt)))
            Body(
                stringResource(R.string.a_closes_by_itself) + " " + pluralStringResource(R.plurals.a_passes_left, ui.passesLeft, ui.passesLeft),
                Modifier.padding(top = 8.dp),
            )
        }
        Moment.Vouched -> (ui.door as? Door.Vouched)?.let { door ->
            val minutes = door.pass.minutes()
            Headline(
                pluralStringResource(R.plurals.a_vouched, minutes, door.name ?: stringResource(R.string.a_someone), minutes),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Body(
                stringResource(R.string.a_open_until, ui.app.label, clockTime(door.pass.expiresAt)) + " " +
                    stringResource(R.string.a_closes_by_itself),
                Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun doorTitle(ui: BlockUi, cause: BlockCause): String = when (cause) {
    is BlockCause.LimitReached ->
        stringResource(if (cause.rule.minutesPerDay == 0) R.string.a_closed_today else R.string.a_used_up_today, ui.app.label)
    is BlockCause.ScheduleActive -> stringResource(R.string.a_schedule_on, ui.app.label, clockTime(cause.endsAtEpochSeconds))
    is BlockCause.InFocus -> stringResource(R.string.a_in_focus)
}

@Composable
private fun causeText(ui: BlockUi, cause: BlockCause): String = when (cause) {
    is BlockCause.LimitReached -> {
        val limit = cause.rule.minutesPerDay * 60L
        val others = cause.rule.apps.size - 1
        when {
            limit == 0L -> stringResource(R.string.a_closed_today_text)
            cause.rule.shared && others > 0 ->
                pluralStringResource(R.plurals.a_used_of_shared, others, usedOf(cause.usedSeconds, limit), others)
            else -> stringResource(R.string.a_used_of_midnight, usedOf(cause.usedSeconds, limit))
        }
    }
    is BlockCause.ScheduleActive ->
        stringResource(R.string.a_schedule_closes, cause.rule.name)
    is BlockCause.InFocus -> {
        val end = clockTime(ui.focusTick?.endsAt ?: ui.now)
        stringResource(
            if (cause.session.plan is FocusPlan.Pomodoro) R.string.a_focus_opens_round else R.string.a_focus_opens,
            ui.app.label, cause.session.name, end,
        )
    }
}

/** "48 of 60 min", and never more used than there is. */
@Composable
internal fun usedOf(usedSeconds: Long, limitSeconds: Long): String {
    val used = usedSeconds.coerceAtMost(limitSeconds)
    return if (limitSeconds < 3600 || limitSeconds == 3600L) stringResource(R.string.a_used_of_min, used / 60, limitSeconds / 60)
    else stringResource(R.string.a_used_of, durationText(used), durationText(limitSeconds))
}

internal fun minuteOfDay(epochSeconds: Long): Int =
    Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()).let { it.hour * 60 + it.minute }

// ---- The hands

@Composable
private fun ColumnScope.Hands(
    moment: Moment, ui: BlockUi, others: List<Person>, actions: BlockActions, onAsk: () -> Unit, onCloud: (Boolean) -> Unit,
) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AskProblem(ui, actions)
        when (moment) {
            Moment.Blank -> Unit
            Moment.Shut -> {
                PrimaryButton(stringResource(R.string.a_leave_it), actions.onHome)
                SoftButton(stringResource(R.string.a_check_in_with, ui.keeper.name), actions.onCheckIn)
                AskOrEmergency(ui, actions, onAsk)
            }
            Moment.InFocus -> FocusHands(ui, actions, onAsk)
            Moment.Talk -> TalkHands(ui, actions, onAsk, onCloud)
            Moment.Care -> CareHands(ui, actions)
            Moment.Offer -> OfferHands(ui, actions, onAsk)
            Moment.Spent -> {
                PrimaryButton(stringResource(R.string.a_leave_it), actions.onHome)
                AskOrEmergency(ui, actions, onAsk)
            }
            Moment.Held -> {
                Countdown(ui.holdLeft, stringResource(R.string.a_hold_again_in, countdownText(ui.holdLeft)))
                Body(
                    stringResource(R.string.a_hold_text, clockTime(ui.now + ui.holdLeft + 59)), Modifier.align(Alignment.CenterHorizontally),
                )
                PrimaryButton(stringResource(R.string.a_leave_it), actions.onHome, Modifier.padding(top = 8.dp))
                AskOrEmergency(ui, actions, onAsk)
            }
            Moment.Waiting -> (ui.request as? Request.Waiting)?.let { request ->
                PrimaryButton(stringResource(R.string.a_leave_it), actions.onHome)
                OtherButton(ui, others, onAsk)
                ButtonPair(
                    first = {
                        QuietButton(
                            stringResource(R.string.a_cancel_request), { actions.onCancelRequest(request.sessionId) }, it, enabled = !ui.busy,
                        )
                    },
                    second = { EmergencyQuiet(it, actions.onEmergency) },
                )
            }
            Moment.Declined -> {
                PrimaryButton(stringResource(R.string.a_leave_it), actions.onHome)
                AskOrEmergency(ui, actions, onAsk)
            }
            Moment.Slipped -> (ui.door as? Door.Slipped)?.let { door ->
                PrimaryButton(stringResource(R.string.a_open_app, ui.app.label), actions.onOpenApp)
                QuietButton(stringResource(R.string.a_changed_mind), { actions.onChangedMind(door.pass) }, Modifier.fillMaxWidth())
            }
            Moment.Vouched -> {
                PrimaryButton(stringResource(R.string.a_open_app, ui.app.label), actions.onOpenApp)
                QuietButton(stringResource(R.string.a_leave_it), actions.onHome, Modifier.fillMaxWidth())
            }
        }
    }

@Composable
private fun ColumnScope.Countdown(seconds: Long, description: String) = Numerals(
    countdownText(seconds), Modifier.align(Alignment.CenterHorizontally), height = 72.dp, description = description, fill = false,
)

@Composable
private fun ColumnScope.FocusHands(ui: BlockUi, actions: BlockActions, onAsk: () -> Unit) {
    val session = ((ui.door as? Door.Closed)?.cause as? BlockCause.InFocus)?.session ?: return
    val tick = ui.focusTick ?: return
    var ending by rememberSaveable { mutableStateOf(false) }
    val left = countdownText(tick.secondsLeftInPhase)
    Countdown(tick.secondsLeftInPhase, "$left " + stringResource(R.string.a_left))
    PrimaryButton(stringResource(R.string.a_leave_it), actions.onHome, Modifier.padding(top = 8.dp))
    ButtonPair(
        first = { SoftButton(stringResource(R.string.a_back_to_focus), actions.onOpenFocus, it) },
        second = { SoftButton(stringResource(R.string.a_end_session_early), { ending = true }, it, enabled = !ui.busy) },
    )
    AskOrEmergency(ui, actions, onAsk)
    if (ending) {
        EndFocusSheet(session.plan, tick, onDismiss = { ending = false }, onEnd = {
            ending = false
            actions.onEndFocus()
        })
    }
}

/** The two other ways, side by side and never hidden. */
@Composable
internal fun AskOrEmergency(ui: BlockUi, actions: BlockActions, onAsk: () -> Unit, brief: Boolean = false) =
    if (!BuildConfig.FRIENDS) {
        EmergencyQuiet(Modifier.fillMaxWidth(), actions.onEmergency)
    } else if (ui.noAsking != null && ui.people.isNotEmpty()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Body(noAskingText(ui.noAsking), Modifier.padding(vertical = 4.dp))
            EmergencyQuiet(Modifier.fillMaxWidth(), actions.onEmergency)
        }
    } else {
        ButtonPair(
            first = { AskButton(ui, onAsk, actions.onOpenPeople, it, brief) },
            second = { EmergencyQuiet(it, actions.onEmergency) },
        )
    }

@Composable
private fun noAskingText(no: NoAsking): String = when (no.reason) {
    NoAsking.Reason.SPENT -> stringResource(R.string.a_asks_spent)
    NoAsking.Reason.TOO_MANY -> stringResource(R.string.a_asks_many)
    NoAsking.Reason.REFUSED -> stringResource(R.string.a_asks_refused, clockTime(no.until + 59))
}

/** Ask, or say that nobody is paired. */
@Composable
private fun AskButton(ui: BlockUi, onAsk: () -> Unit, onPair: () -> Unit, modifier: Modifier, brief: Boolean) {
    val sending = ui.asking as? Asking.Sending
    when {
        ui.people.isEmpty() -> QuietButton(stringResource(if (brief) R.string.a_pair_short else R.string.a_pair_for_next_time), onPair, modifier)
        sending != null -> PersonButton(stringResource(R.string.a_asking, sending.person.name), {}, modifier, loading = true)
        else -> PersonButton(
            ui.people.singleOrNull()?.let { stringResource(R.string.a_ask_name, it.name) } ?: stringResource(R.string.a_ask_person),
            onAsk, modifier,
        )
    }
}

@Composable
private fun OtherButton(ui: BlockUi, others: List<Person>, onAsk: () -> Unit) {
    val sending = ui.asking as? Asking.Sending
    when {
        sending != null -> PersonButton(stringResource(R.string.a_asking, sending.person.name), {}, loading = true)
        others.isNotEmpty() && ui.noAsking == null -> PersonButton(
            others.singleOrNull()?.let { stringResource(R.string.a_ask_name_instead, it.name) } ?: stringResource(R.string.a_ask_someone_else), onAsk,
        )
    }
}

@Composable
private fun AskProblem(ui: BlockUi, actions: BlockActions) {
    val failed = ui.asking as? Asking.Failed ?: return
    Strip(
        StripKind.Problem, stringResource(R.string.a_ask_failed, failed.person.name),
        action = stringResource(R.string.a_try_again), onAction = { actions.onAsk(failed.person) },
    )
}

@Composable
private fun EmergencyQuiet(modifier: Modifier, onClick: () -> Unit) =
    QuietButton(stringResource(R.string.a_emergency), onClick, modifier, icon = R.drawable.ic_state_cut)
