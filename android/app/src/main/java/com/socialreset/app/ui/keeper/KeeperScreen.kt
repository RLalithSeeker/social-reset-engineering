package com.socialreset.app.ui.keeper

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.BuildConfig
import com.socialreset.app.R
import com.socialreset.app.keeper.KeeperPolicy
import com.socialreset.app.keeper.KeeperProfile
import com.socialreset.app.keeper.ONLINE_ANSWERS
import com.socialreset.app.keeper.Personality
import com.socialreset.app.social.AskPolicy
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperPicker
import com.socialreset.app.ui.crew.KeeperState
import com.socialreset.app.ui.crew.TailSpinner
import com.socialreset.app.ui.crew.rememberKeeperState
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.SectionTitle
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SpeechBubble
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.SrSheet
import com.socialreset.app.ui.kit.SrTextField
import com.socialreset.app.ui.kit.StrictnessPicker
import com.socialreset.app.ui.kit.TabScreen
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.rememberDelayed
import com.socialreset.app.ui.kit.travels
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import kotlinx.coroutines.delay

@Composable
fun KeeperRoute(onTalk: () -> Unit, onInstructions: () -> Unit, onMemory: () -> Unit, onHelp: () -> Unit) {
    val viewModel = containerViewModel { container, _ -> KeeperViewModel(container.keeperRepository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    KeeperScreen(
        state, onTalk, onInstructions, onMemory, onHelp,
        viewModel::setPersonality, viewModel::setStrictness, viewModel::rename, viewModel::setCloud,
    )
}

internal fun Personality.nameRes(): Int = when (this) {
    Personality.GENTLE -> R.string.b_gentle
    Personality.BLUNT -> R.string.b_blunt
    Personality.PLAYFUL -> R.string.b_playful
    Personality.WITTY -> R.string.b_witty
    Personality.ENCOURAGING -> R.string.b_encouraging
    Personality.REFLECTIVE -> R.string.b_reflective
    Personality.SKEPTICAL -> R.string.b_skeptical
    Personality.CONCISE -> R.string.b_concise
}

internal fun Personality.sampleRes(): Int = when (this) {
    Personality.GENTLE -> R.string.b_gentle_sample
    Personality.BLUNT -> R.string.b_blunt_sample
    Personality.PLAYFUL -> R.string.b_playful_sample
    Personality.WITTY -> R.string.b_witty_sample
    Personality.ENCOURAGING -> R.string.b_encouraging_sample
    Personality.REFLECTIVE -> R.string.b_reflective_sample
    Personality.SKEPTICAL -> R.string.b_skeptical_sample
    Personality.CONCISE -> R.string.b_concise_sample
}

@Composable
fun KeeperScreen(
    state: KeeperUiState,
    onTalk: () -> Unit,
    onInstructions: () -> Unit,
    onMemory: () -> Unit,
    onHelp: () -> Unit,
    onPersonality: (Personality) -> Unit,
    onStrictness: (Int) -> Unit,
    onRename: (String) -> Unit,
    onCloud: (Boolean) -> Unit = {},
) {
    val profile = state.profile
    var renaming by rememberSaveable { mutableStateOf(false) }
    val resources = LocalContext.current.resources
    val keeper = rememberKeeperState()
    TabScreen(
        title = if (state.loading) stringResource(R.string.b_keeper) else profile.name,
        field = if (state.loading) Field.Day else profile.personality.field(),
        actions = { SrIconButton(R.drawable.ic_edit, stringResource(R.string.b_keeper_rename), { renaming = true }, enabled = !state.loading) },
        hero = if (state.loading) null else ({ KeeperStage(profile, keeper, onTalk) }),
    ) {
        if (state.loading) {
            if (rememberDelayed(true)) {
                TailSpinner(Modifier.align(Alignment.CenterHorizontally).padding(top = 48.dp), description = stringResource(R.string.b_loading))
            }
            return@TabScreen
        }
        SectionTitle(stringResource(R.string.b_keeper_speaks), Modifier.padding(bottom = 4.dp), first = true)
        KeeperPicker(profile.personality, onPersonality, { resources.getString(it.nameRes()) })

        val names = stringArrayResource(R.array.b_strictness_names).toList()
        SectionTitle(stringResource(R.string.b_keeper_strict, names[profile.strictness - 1].lowercase()))
        StrictnessPicker(profile.strictness, onStrictness, names)
        val passes = KeeperPolicy.passesPerDay(profile.strictness)
        Body(
            stringResource(
                R.string.b_keeper_strict_text,
                KeeperPolicy.capMinutes(profile.strictness),
                pluralStringResource(R.plurals.b_passes, passes, passes),
                (KeeperPolicy.holdSeconds(profile.strictness) / 60).toInt(),
            )
        )
        if (BuildConfig.FRIENDS) {
            val yes = AskPolicy.yesPerDay(profile.strictness)
            Body(pluralStringResource(R.plurals.b_keeper_strict_friends, yes, yes), Modifier.padding(top = 6.dp))
        }
        SectionTitle(stringResource(R.string.b_answers))
        AnswerRow(R.string.b_answers_phone, R.string.b_answers_phone_text, profile.cloud != true) { onCloud(false) }
        Hairline()
        AnswerRow(R.string.b_answers_online, R.string.b_answers_online_text, profile.cloud == true, ready = ONLINE_ANSWERS) { onCloud(true) }
        if (ONLINE_ANSWERS) CloudDetails(profile.name)
        Spacer(Modifier.height(16.dp))
        Hairline()
        // The answers on this phone do not read these, so offering them would promise too much.
        if (ONLINE_ANSWERS) {
            ListRow(
                stringResource(R.string.b_instructions),
                detail = profile.instructions.ifBlank { stringResource(R.string.b_instructions_empty) }.oneLine(),
                onClick = onInstructions,
                chevron = true,
            )
            Hairline()
            ListRow(
                stringResource(R.string.b_goals),
                detail = profile.goals.ifBlank { stringResource(R.string.b_goals_empty) }.oneLine(),
                onClick = onInstructions,
                chevron = true,
            )
            Hairline()
        }
        if (ONLINE_ANSWERS || state.notes.isNotEmpty()) {
            ListRow(
                stringResource(R.string.b_memory),
                detail = if (state.notes.isEmpty()) stringResource(R.string.b_memory_none)
                else pluralStringResource(R.plurals.b_memory_count, state.notes.size, state.notes.size),
                onClick = onMemory,
                chevron = true,
            )
            Hairline()
        }
        ListRow(stringResource(R.string.b_help), detail = stringResource(R.string.b_help_text), onClick = onHelp, chevron = true)
        Spacer(Modifier.height(24.dp))
    }
    if (renaming) RenameSheet(profile.name, { renaming = false; onRename(it) }) { renaming = false }
}

@Composable
private fun AnswerRow(title: Int, text: Int, chosen: Boolean, ready: Boolean = true, onChoose: () -> Unit) = ListRow(
    stringResource(title), detail = stringResource(text), onClick = onChoose.takeIf { ready },
    trailing = {
        if (chosen) Icon(painterResource(R.drawable.ic_check), stringResource(R.string.b_answers_chosen, stringResource(title)), Modifier.size(24.dp), tint = Dye.leaf)
        else if (!ready) Small(stringResource(R.string.b_answers_soon))
    },
)

/** Rows show the start of a long text; the whole text is one tap away. */
private fun String.oneLine(): String = replace('\n', ' ').let { if (it.length > 70) it.take(68).trimEnd() + "…" else it }

/** Each personality lives in its own light. */
private fun Personality.field(): Field = when (this) {
    Personality.GENTLE, Personality.ENCOURAGING -> Field.Day
    Personality.BLUNT -> Field.Turmeric
    Personality.PLAYFUL, Personality.SKEPTICAL, Personality.CONCISE -> Field.People
    Personality.WITTY -> Field.Limits
    Personality.REFLECTIVE -> Field.Night
}

/** The chosen one at full size. It jumps in when it is picked, and says how it speaks; poke it to hear it again. */
@Composable
private fun ColumnScope.KeeperStage(profile: KeeperProfile, keeper: KeeperState, onTalk: () -> Unit) {
    val line = stringResource(profile.personality.sampleRes())
    var said by remember { mutableIntStateOf(0) }
    var first by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(profile.personality) {
        if (!first) keeper.hop()
        first = false
        delay(260)
        keeper.say(line.length * 45)
    }
    key(line, said) { SpeechBubble(line, Modifier.align(Alignment.CenterHorizontally)) }
    Keeper(
        profile.personality, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).size(184.dp, 230.dp).travels("keeper"),
        state = keeper,
        onPoke = {
            said++
            keeper.say(line.length * 45)
        },
        description = stringResource(profile.personality.nameRes()),
    )
    PrimaryButton(stringResource(R.string.b_keeper_talk, profile.name), onTalk, Modifier.padding(top = 16.dp, bottom = 24.dp))
}

@Composable
private fun RenameSheet(name: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf(name) }
    val save = { if (draft.isNotBlank()) onSave(draft.trim()) }
    SrSheet(onDismiss = onDismiss, title = stringResource(R.string.b_keeper_rename)) {
        Spacer(Modifier.height(16.dp))
        SrTextField(
            value = draft,
            onValueChange = { draft = it },
            label = stringResource(R.string.b_name),
            helper = stringResource(R.string.b_keeper_name_help, KeeperProfile.MAX_NAME),
            maxLength = KeeperProfile.MAX_NAME,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
        )
        Spacer(Modifier.height(16.dp))
        PrimaryButton(stringResource(R.string.b_keeper_name_save), { save() }, Modifier.fillMaxWidth(), enabled = draft.isNotBlank())
    }
}
