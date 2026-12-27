package com.socialreset.app.ui.keeper

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.keeper.KeeperProfile
import com.socialreset.app.keeper.MemoryNote
import com.socialreset.app.keeper.Personality
import com.socialreset.app.ui.block.rememberTyping
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.look
import com.socialreset.app.ui.crew.rememberKeeperState
import com.socialreset.app.ui.insights.dayMonth
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.ChatInput
import com.socialreset.app.ui.kit.ChatList
import com.socialreset.app.ui.kit.Chip
import com.socialreset.app.ui.kit.EmergencyButton
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.KeeperBubble
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PersonButton
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.SrTextField
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.ThinkingBubble
import com.socialreset.app.ui.kit.UserBubble
import com.socialreset.app.ui.kit.arrive
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.travels
import com.socialreset.app.ui.limits.ConfirmDialog
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.today.KeeperMoment
import com.socialreset.app.ui.today.rememberOwnLook
import java.time.Instant
import java.time.ZoneId

@Composable
fun KeeperInstructionsRoute(onBack: () -> Unit) {
    val viewModel = containerViewModel { container, saved -> InstructionsViewModel(container.keeperRepository, saved) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.finished) { if (state.finished) onBack() }
    KeeperInstructionsScreen(state, viewModel::setInstructions, viewModel::setGoals, viewModel::save, onBack, rememberOwnLook())
}

@Composable
fun KeeperInstructionsScreen(
    state: InstructionsUiState,
    onInstructions: (String) -> Unit,
    onGoals: (String) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    look: KeeperLook = Personality.GENTLE.look,
) {
    val keeper = rememberKeeperState()
    // It reads along: its eyes follow the end of what is being written.
    LaunchedEffect(state.instructions, state.goals) {
        if (!state.loading) keeper.lookAt((state.instructions.length + state.goals.length) % LINE / (LINE / 2f) - 1f, 1f)
    }
    PageScreen(
        title = stringResource(R.string.b_instructions_title),
        onBack = onBack,
        field = Field.Limits,
        hero = {
            Keeper(look, Modifier.align(Alignment.CenterHorizontally).size(120.dp, 150.dp), mood = Mood.Listen, state = keeper)
        },
        dock = {
            if (state.failed) {
                Strip(StripKind.Problem, stringResource(R.string.b_save_failed), text = stringResource(R.string.b_save_failed_text))
                Spacer(Modifier.height(12.dp))
            }
            PrimaryButton(stringResource(R.string.b_save), onSave, Modifier.fillMaxWidth(), enabled = !state.loading, loading = state.saving)
        },
    ) {
        if (state.loading) return@PageScreen
        val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
        SrTextField(
            value = state.instructions,
            onValueChange = onInstructions,
            label = stringResource(R.string.b_instructions_label),
            maxLength = KeeperProfile.MAX_TEXT,
            counterFrom = 0,
            singleLine = false,
            minLines = 4,
            keyboardOptions = sentences,
        )
        Spacer(Modifier.height(24.dp))
        SrTextField(
            value = state.goals,
            onValueChange = onGoals,
            label = stringResource(R.string.b_goals_label),
            maxLength = KeeperProfile.MAX_TEXT,
            counterFrom = 0,
            singleLine = false,
            minLines = 3,
            keyboardOptions = sentences,
        )
        Spacer(Modifier.height(8.dp))
        Small(stringResource(R.string.b_instructions_privacy))
        Spacer(Modifier.height(24.dp))
    }
}

/** Letters on one line of the text field, more or less. */
private const val LINE = 36

@Composable
fun KeeperMemoryRoute(onBack: () -> Unit) {
    val viewModel = containerViewModel { container, _ -> KeeperViewModel(container.keeperRepository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    KeeperMemoryScreen(state, viewModel::deleteNote, viewModel::forgetEverything, onBack)
}

@Composable
fun KeeperMemoryScreen(state: KeeperUiState, onDelete: (Long) -> Unit, onForgetAll: () -> Unit, onBack: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    val look = state.profile.personality.look
    PageScreen(
        title = stringResource(R.string.b_memory),
        onBack = onBack,
        field = Field.Limits,
        hero = if (state.loading || state.notes.isEmpty()) null else ({
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Keeper(look, Modifier.size(108.dp, 135.dp), mood = Mood.Joy)
                Body(stringResource(R.string.b_memory_text, state.profile.name), Modifier.weight(1f))
            }
        }),
    ) {
        if (state.loading) return@PageScreen
        if (state.notes.isEmpty()) {
            KeeperMoment(
                look, Modifier.padding(top = 24.dp), stringResource(R.string.b_memory_empty_title),
                stringResource(R.string.b_memory_empty_text, state.profile.name), mood = Mood.Listen,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.notes.forEachIndexed { index, note ->
                    key(note.id) { PlainCard(Modifier.arrive(index.coerceAtMost(8))) { NoteRow(note) { onDelete(note.id) } } }
                }
            }
            Spacer(Modifier.height(16.dp))
            QuietButton(stringResource(R.string.b_memory_forget), { confirming = true })
        }
        Spacer(Modifier.height(24.dp))
    }
    if (confirming) {
        ConfirmDialog(
            title = stringResource(R.string.b_memory_forget_title),
            text = stringResource(R.string.b_memory_forget_text),
            confirm = stringResource(R.string.b_memory_forget),
            keep = stringResource(R.string.b_memory_keep),
            onConfirm = { confirming = false; onForgetAll() },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
private fun NoteRow(note: MemoryNote, onDelete: () -> Unit) {
    val date = Instant.ofEpochSecond(note.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
    ListRow(
        title = note.text,
        detail = stringResource(R.string.b_memory_approved, dayMonth(date)),
        trailing = { SrIconButton(R.drawable.ic_delete, stringResource(R.string.b_memory_delete, note.text), onDelete) },
    )
}

@Composable
fun TalkRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val viewModel = containerViewModel { container, _ ->
        TalkViewModel(container.talkController, container.keeperRepository, online(appContext))
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    TalkScreen(
        state = state,
        onSend = viewModel::send,
        onClear = viewModel::clear,
        onCall = { number -> context.dial(number) },
        onBack = onBack,
        onCloud = viewModel::setCloud,
    )
}

/** Opens the phone app; it never calls by itself. */
private fun Context.dial(number: String?) {
    try {
        startActivity(Intent(Intent.ACTION_DIAL, number?.let { Uri.parse("tel:$it") }))
    } catch (e: ActivityNotFoundException) {
        // A tablet without a phone app.
    }
}

/** Works on every GSM phone, also without a SIM card, and leads to the local emergency service. */
private const val EMERGENCY_NUMBER = "112"

@Composable
fun TalkScreen(
    state: TalkUiState,
    onSend: (String) -> Unit,
    onClear: () -> Unit,
    onCall: (String?) -> Unit,
    onBack: () -> Unit,
    onCloud: (Boolean) -> Unit = {},
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    PageScreen(
        title = stringResource(R.string.b_talk),
        onBack = onBack,
        field = Field.Day,
        actions = { if (state.messages.isNotEmpty()) QuietButton(stringResource(R.string.b_talk_clear), { confirming = true }) },
        scroll = false,
        dock = { ChatInput(stringResource(R.string.b_talk_placeholder), onSend, enabled = !state.thinking) },
    ) {
        if (state.offline) {
            Strip(StripKind.Offline, stringResource(R.string.b_talk_offline), text = stringResource(R.string.b_talk_offline_text, state.profile.name))
            Spacer(Modifier.height(8.dp))
        }
        val fresh = state.messages.isEmpty() && !state.thinking
        TalkKeeper(state, fresh)
        if (fresh) TalkEmpty(state, onSend, onCloud) else TalkMessages(state, onCall, onCloud)
    }
    if (confirming) {
        ConfirmDialog(
            title = stringResource(R.string.b_talk_clear_title),
            text = stringResource(R.string.b_talk_clear_text),
            confirm = stringResource(R.string.b_talk_clear),
            keep = stringResource(R.string.b_keep_it),
            onConfirm = { confirming = false; onClear() },
            onDismiss = { confirming = false },
        )
    }
}

/** The same Keeper through the whole talk. It leans in to listen, speaks when a reply comes, and makes room for the words. */
@Composable
private fun ColumnScope.TalkKeeper(state: TalkUiState, fresh: Boolean) {
    val keeper = rememberKeeperState()
    val typing = rememberTyping()
    val tall by animateDpAsState(if (typing) 84.dp else if (fresh) 190.dp else 116.dp, Springs.settle(), label = "keeper")
    val replies = state.messages.count { !it.fromUser }
    var heard by rememberSaveable { mutableIntStateOf(replies) }
    LaunchedEffect(replies) {
        val words = state.messages.lastOrNull { !it.fromUser }?.text
        if (replies > heard && words != null) keeper.say((words.length * 45).coerceIn(600, 2600))
        heard = replies
    }
    LaunchedEffect(typing, fresh) { if (typing || !fresh) keeper.lookAt(0f, 1f) else keeper.lookAhead() }
    Keeper(
        state.profile.personality, Modifier.align(Alignment.CenterHorizontally).height(tall).aspectRatio(.8f).travels("keeper"),
        mood = if (state.thinking || typing) Mood.Listen else Mood.Calm, state = keeper,
    )
}

@Composable
private fun ColumnScope.TalkEmpty(state: TalkUiState, onSend: (String) -> Unit, onCloud: (Boolean) -> Unit) {
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Headline(stringResource(R.string.b_talk_empty_title))
        Body(stringResource(R.string.b_talk_note))
        listOf(R.string.b_talk_starter_1, R.string.b_talk_starter_2, R.string.b_talk_starter_3).forEachIndexed { index, starter ->
            val text = stringResource(starter)
            Chip(text, false, { onSend(text) }, Modifier.arrive(index + 1))
        }
        if (state.askCloud) CloudCard(state.profile.name, onCloud)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ColumnScope.TalkMessages(state: TalkUiState, onCall: (String?) -> Unit, onCloud: (Boolean) -> Unit) {
    ChatList(Modifier.weight(1f), itemCount = state.messages.size + if (state.thinking) 1 else 0) {
        Small(stringResource(R.string.b_talk_note))
        state.messages.forEach { if (it.fromUser) UserBubble(it.text) else KeeperBubble(it.text) }
        if (state.thinking) ThinkingBubble(state.profile.personality, state.profile.name)
        if (state.offerHelp) {
            EmergencyButton(stringResource(R.string.b_talk_call_emergency), { onCall(EMERGENCY_NUMBER) }, Modifier.fillMaxWidth(), icon = R.drawable.ic_phone)
            PersonButton(stringResource(R.string.b_talk_call_someone), { onCall(null) }, Modifier.fillMaxWidth())
        } else if (state.askCloud && !state.thinking) {
            CloudCard(state.profile.name, onCloud)
        }
    }
}
