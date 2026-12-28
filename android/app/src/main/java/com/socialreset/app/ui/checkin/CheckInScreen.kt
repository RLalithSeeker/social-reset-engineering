package com.socialreset.app.ui.checkin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.socialreset.app.BuildConfig
import com.socialreset.app.R
import com.socialreset.app.keeper.KeeperPolicy
import com.socialreset.app.ui.block.AskOrEmergency
import com.socialreset.app.ui.block.BlockActions
import com.socialreset.app.ui.block.BlockUi
import com.socialreset.app.ui.block.Moment
import com.socialreset.app.ui.block.rememberTyping
import com.socialreset.app.ui.keeper.CloudCard
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.ButtonPair
import com.socialreset.app.ui.kit.ChatInput
import com.socialreset.app.ui.kit.Chip
import com.socialreset.app.ui.kit.ChipRow
import com.socialreset.app.ui.kit.EmergencyButton
import com.socialreset.app.ui.kit.PersonButton
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SoftButton
import com.socialreset.app.ui.kit.SpeechBubble
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.ThinkingBubble
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType

/**
 * The talk at the door, as parts of the one block scene. The Keeper itself says its last line; what you said
 * before stands small above it. The words may come from the AI, the outcome is already decided when they arrive.
 */
@Composable
internal fun ColumnScope.TalkWords(ui: BlockUi, moment: Moment) {
    val chat = ui.chat ?: return
    if (chat.offline) {
        Strip(
            StripKind.Offline, stringResource(R.string.a_offline), Modifier.padding(bottom = 12.dp),
            text = stringResource(R.string.a_offline_keeper, ui.keeper.name),
        )
    }
    if (moment == Moment.Spent) {
        val all = KeeperPolicy.passesPerDay(ui.keeper.strictness)
        Text(
            pluralStringResource(R.plurals.a_passes_spent, all, all), Modifier.padding(bottom = 4.dp),
            style = SrType.headlineSmall, color = LocalField.current.ink,
        )
        Body(stringResource(if (BuildConfig.FRIENDS && ui.noAsking == null) R.string.a_passes_spent_text else R.string.a_passes_spent_alone, ui.keeper.name), Modifier.padding(bottom = 12.dp))
    }
    chat.messages.lastOrNull { it.fromUser }?.let {
        Text(
            stringResource(R.string.a_you_said, it.text), Modifier.padding(bottom = 8.dp),
            style = SrType.small, color = LocalField.current.inkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
    }
    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        val line = chat.messages.lastOrNull { !it.fromUser }?.text
        if (chat.thinking) ThinkingBubble(ui.keeper.personality, ui.keeper.name)
        else if (line != null) key(line) {
            // The offered app comes with a raised tail, which needs room under the bubble.
            val offer = moment == Moment.Offer
            SpeechBubble(line, Modifier.padding(bottom = if (offer) 18.dp else 0.dp), tailAt = if (offer) .3f else .5f)
        }
    }
}

/** Say it with one tap or in your own words. While the keyboard is open only the words count. */
@Composable
internal fun ColumnScope.TalkHands(ui: BlockUi, actions: BlockActions, onAsk: () -> Unit, onCloud: (Boolean) -> Unit) {
    val chat = ui.chat ?: return
    val typing = rememberTyping()
    val ready = !chat.thinking && !ui.busy
    RememberCard(ui, actions)
    if (chat.messages.none { it.fromUser }) {
        ChipRow {
            listOf(R.string.a_say_reply, R.string.a_say_break, R.string.a_say_bored).forEach {
                val text = stringResource(it)
                Chip(text, false, { if (ready) actions.onSend(text) })
            }
        }
    }
    ChatInput(stringResource(R.string.a_reply_to, ui.keeper.name), actions.onSend, enabled = ready)
    if (!typing) {
        PrimaryButton(stringResource(R.string.a_leave_it), actions.onHome, Modifier.padding(top = 4.dp))
        AskOrEmergency(ui, actions, onAsk, brief = true)
        // Last, so it pushes no way out off the screen.
        if (ui.keeper.cloud == null) CloudCard(ui.keeper.name, onCloud)
    }
}

/** The minutes on the table. Taking them starts the Pass; opening the app is the next touch. */
@Composable
internal fun ColumnScope.OfferHands(ui: BlockUi, actions: BlockActions, onAsk: () -> Unit) {
    val minutes = ui.chat?.offer ?: return
    val longer = stringResource(R.string.a_say_longer)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.a_minute_pass, minutes), style = SrType.headlineSmall, color = LocalField.current.ink, textAlign = TextAlign.Center)
        Small(stringResource(R.string.a_app_until, ui.app.label, clockTime(ui.now + minutes * 60L)))
    }
    PrimaryButton(pluralStringResource(R.plurals.a_take_minutes, minutes, minutes), actions.onTakeOffer, loading = ui.busy)
    val cap = KeeperPolicy.capMinutes(ui.keeper.strictness)
    if (minutes < cap) {
        ButtonPair(
            first = { SoftButton(longer, { actions.onSend(longer) }, it, enabled = !ui.busy) },
            second = { SoftButton(stringResource(R.string.a_leave_it), actions.onHome, it) },
        )
        Small(stringResource(R.string.a_most_at_a_time, cap), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    } else {
        SoftButton(stringResource(R.string.a_leave_it), actions.onHome)
    }
    AskOrEmergency(ui, actions, onAsk, brief = true)
}

/** Somebody may be in danger. The app is not the topic any more, and nothing here is a joke. */
@Composable
internal fun ColumnScope.CareHands(ui: BlockUi, actions: BlockActions) {
    EmergencyButton(stringResource(R.string.a_call_emergency), actions.onCallEmergency, icon = R.drawable.ic_phone)
    PersonButton(stringResource(R.string.a_call_someone), actions.onCallSomeone)
    if (ui.holdLeft <= 0) {
        ChatInput(
            stringResource(R.string.a_listening, ui.keeper.name), actions.onSend, enabled = ui.chat?.thinking == false && !ui.busy,
        )
    }
    QuietButton(stringResource(R.string.a_open_all), actions.onEmergency, Modifier.fillMaxWidth())
    QuietButton(stringResource(R.string.a_leave_it), actions.onHome, Modifier.fillMaxWidth())
}

@Composable
private fun RememberCard(ui: BlockUi, actions: BlockActions) {
    val note = ui.chat?.rememberSuggestion ?: return
    PlainCard { RememberQuestion(note, ui.busy, actions.onMemory) }
}

/** Also shown on Today when the chat ended before the question could be answered. */
@Composable
fun RememberQuestion(note: String, busy: Boolean, onAnswer: (Boolean) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Small(stringResource(R.string.a_remember_this))
    Body(stringResource(R.string.a_quoted, note))
    ButtonPair(
        Modifier.padding(top = 8.dp),
        first = { SoftButton(stringResource(R.string.a_remember), { onAnswer(true) }, it, enabled = !busy) },
        second = { QuietButton(stringResource(R.string.a_no), { onAnswer(false) }, it, enabled = !busy) },
    )
}
