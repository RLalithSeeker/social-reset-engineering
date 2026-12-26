package com.socialreset.app.ui.checkin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.keeper.KeeperPolicy
import com.socialreset.app.rules.BlockCause
import com.socialreset.app.ui.block.AskButton
import com.socialreset.app.ui.block.AskProblem
import com.socialreset.app.ui.block.BlockActions
import com.socialreset.app.ui.block.BlockUi
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.ButtonPair
import com.socialreset.app.ui.kit.CardState
import com.socialreset.app.ui.kit.ChatInput
import com.socialreset.app.ui.kit.ChatList
import com.socialreset.app.ui.kit.EmergencyButton
import com.socialreset.app.ui.kit.KeeperBubble
import com.socialreset.app.ui.kit.KeeperPortrait
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PersonButton
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SoftButton
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.StateCard
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.ThinkingBubble
import com.socialreset.app.ui.kit.UserBubble
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.countdownText
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.thread.ReefKnot
import com.socialreset.app.ui.thread.bleed

/** The talk at the door. The Keeper's words, then what they mean: a Pass, a Hold, or nothing yet. */
@Composable
fun CheckInScreen(ui: BlockUi, actions: BlockActions, onAsk: () -> Unit) {
    val chat = ui.chat
    val held = ui.holdLeft > 0
    val spent = !held && ui.passesLeft == 0 && chat != null && chat.offer == null && !chat.thinking && !ui.crisis

    val haptics = rememberHaptics()
    LaunchedEffect(chat?.holdUntil) { if (chat != null && held) haptics.reject() }

    PageScreen(
        title = null,
        onBack = null,
        header = { Header(ui, actions.onHome) },
        scroll = false,
        dock = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AskProblem(ui, actions)
                when {
                    chat == null -> Unit
                    held && !ui.crisis -> {
                        PrimaryButton(stringResource(R.string.a_back_home), actions.onHome)
                        AskButton(ui, onAsk, actions.onOpenPeople)
                    }
                    spent -> {
                        AskButton(ui, onAsk, actions.onOpenPeople, filled = true)
                        QuietButton(stringResource(R.string.a_leave_it), actions.onHome, Modifier.fillMaxWidth())
                    }
                    held -> QuietButton(stringResource(R.string.a_back_home), actions.onHome, Modifier.fillMaxWidth())
                    else -> {
                        if (chat.offer == null && !ui.crisis && ui.people.isNotEmpty()) {
                            QuietButton(
                                stringResource(R.string.a_ask_person_instead), onAsk, Modifier.fillMaxWidth(),
                                icon = R.drawable.ic_state_person,
                            )
                        }
                        ChatInput(
                            stringResource(if (ui.crisis) R.string.a_listening else R.string.a_reply_to, ui.keeper.name),
                            actions.onSend, enabled = !chat.thinking && !ui.busy,
                        )
                    }
                }
            }
        },
    ) {
        if (chat == null) return@PageScreen
        val extras = listOf(chat.thinking, chat.offer != null, held, spent, ui.crisis, chat.rememberSuggestion != null).count { it }
        ChatList(Modifier.weight(1f), chat.messages.size + extras) {
            if (chat.offline) {
                Strip(StripKind.Offline, stringResource(R.string.a_offline), text = stringResource(R.string.a_offline_keeper, ui.keeper.name))
            }
            chat.messages.forEach { if (it.fromUser) UserBubble(it.text) else KeeperBubble(it.text) }
            if (chat.thinking) ThinkingBubble(ui.keeper.personality, ui.keeper.name)
            if (ui.crisis && !chat.thinking) CareCard(actions)
            when {
                held -> HoldCard(ui)
                spent -> SpentCard(ui)
                chat.offer != null && !chat.thinking && !ui.crisis -> Offer(ui, chat.offer, actions)
            }
            val note = chat.rememberSuggestion
            if (note != null && chat.offer == null && !ui.crisis) RememberCard(note, ui.busy, actions.onMemory)
        }
    }
}

@Composable
private fun Header(ui: BlockUi, onClose: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    KeeperPortrait(ui.keeper.personality)
    Column(Modifier.weight(1f)) {
        Text(ui.keeper.name, Modifier.semantics { heading() }, style = SrType.title)
        val cause = ui.chat?.cause
        Small(
            when {
                cause is BlockCause.ScheduleActive -> stringResource(R.string.a_chat_schedule, ui.app.label, cause.rule.name)
                cause is BlockCause.LimitReached && cause.rule.minutesPerDay == 0 -> stringResource(R.string.a_chat_closed, ui.app.label)
                else -> stringResource(R.string.a_chat_limit, ui.app.label)
            }
        )
    }
    SrIconButton(R.drawable.ic_close, stringResource(R.string.a_close_go_home), onClose)
}

@Composable
private fun Offer(ui: BlockUi, minutes: Int, actions: BlockActions) {
    StateCard(CardState.Pass, Modifier.padding(horizontal = 4.dp)) {
        Row(Modifier.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_state_pass), null, Modifier.size(36.dp), tint = Dye.madder)
            Column {
                Text(stringResource(R.string.a_minute_pass, minutes), style = SrType.headlineSmall)
                Small(stringResource(R.string.a_app_until, ui.app.label, clockTime(ui.now + minutes * 60L)), color = Dye.ink)
            }
        }
        PrimaryButton(
            pluralStringResource(R.plurals.a_take_minutes, minutes, minutes), actions.onTakeOffer,
            Modifier.padding(top = 16.dp), loading = ui.busy,
        )
    }
    val cap = KeeperPolicy.capMinutes(ui.keeper.strictness)
    if (minutes < cap) {
        Small(stringResource(R.string.a_need_longer, cap), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}

/** Real time on the knot: it loosens as the Hold runs out. */
@Composable
private fun HoldCard(ui: BlockUi) = StateCard(CardState.Hold, Modifier.padding(horizontal = 4.dp)) {
    val total = KeeperPolicy.holdSeconds(ui.keeper.strictness).coerceAtLeast(ui.holdLeft)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.a_on_hold_card, ui.app.label), style = SrType.headlineSmall, textAlign = TextAlign.Center)
        Text(countdownText(ui.holdLeft), Modifier.padding(top = 8.dp), style = SrType.timer.capScale(1.2f), maxLines = 1)
    }
    ReefKnot(
        1f - ui.holdLeft.toFloat() / total, Modifier.bleed().heightIn(min = 130.dp, max = 130.dp), stroke = 16.dp,
        description = stringResource(R.string.a_knot_loosens),
    )
    Body(
        stringResource(R.string.a_hold_text, clockTime(ui.now + ui.holdLeft + 59)), Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
    )
}

@Composable
private fun SpentCard(ui: BlockUi) = StateCard(CardState.Hold, Modifier.padding(horizontal = 4.dp)) {
    val all = KeeperPolicy.passesPerDay(ui.keeper.strictness)
    Text(pluralStringResource(R.plurals.a_passes_spent, all, all), style = SrType.headlineSmall)
    Body(stringResource(R.string.a_passes_spent_text, ui.keeper.name), Modifier.padding(top = 8.dp))
}

@Composable
private fun RememberCard(note: String, busy: Boolean, onAnswer: (Boolean) -> Unit) = PlainCard(color = Dye.sunken) {
    RememberQuestion(note, busy, onAnswer)
}

/** Also shown on Today when the chat ended before the question could be answered. */
@Composable
fun RememberQuestion(note: String, busy: Boolean, onAnswer: (Boolean) -> Unit) {
    Small(stringResource(R.string.a_remember_this))
    Body(stringResource(R.string.a_quoted, note), Modifier.padding(top = 4.dp))
    ButtonPair(
        Modifier.padding(top = 12.dp),
        first = { SoftButton(stringResource(R.string.a_remember), { onAnswer(true) }, it, enabled = !busy) },
        second = { QuietButton(stringResource(R.string.a_no), { onAnswer(false) }, it, enabled = !busy) },
    )
}

@Composable
private fun CareCard(actions: BlockActions) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    EmergencyButton(stringResource(R.string.a_call_emergency), actions.onCallEmergency, icon = R.drawable.ic_phone)
    PersonButton(stringResource(R.string.a_call_someone), actions.onCallSomeone)
    QuietButton(stringResource(R.string.a_open_all), actions.onEmergency, Modifier.fillMaxWidth())
}
