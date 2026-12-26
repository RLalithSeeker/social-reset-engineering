package com.socialreset.app.ui.keeper

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.keeper.KeeperPolicy
import com.socialreset.app.keeper.KeeperProfile
import com.socialreset.app.keeper.Personality
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.KeeperLine
import com.socialreset.app.ui.kit.KeeperPortrait
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.SectionTitle
import com.socialreset.app.ui.kit.Skeleton
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.SrSheet
import com.socialreset.app.ui.kit.SrTextField
import com.socialreset.app.ui.kit.StrictnessPicker
import com.socialreset.app.ui.kit.TabScreen
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.rememberDelayed
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.SrType

@Composable
fun KeeperRoute(onTalk: () -> Unit, onInstructions: () -> Unit, onMemory: () -> Unit) {
    val viewModel = containerViewModel { container, _ -> KeeperViewModel(container.keeperRepository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    KeeperScreen(
        state, onTalk, onInstructions, onMemory,
        viewModel::setPersonality, viewModel::setStrictness, viewModel::rename,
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
    onPersonality: (Personality) -> Unit,
    onStrictness: (Int) -> Unit,
    onRename: (String) -> Unit,
) {
    val profile = state.profile
    var renaming by rememberSaveable { mutableStateOf(false) }
    TabScreen(
        title = if (state.loading) stringResource(R.string.b_keeper) else profile.name,
        actions = { SrIconButton(R.drawable.ic_edit, stringResource(R.string.b_keeper_rename), { renaming = true }, enabled = !state.loading) },
    ) {
        if (state.loading) {
            if (rememberDelayed(true)) Skeleton(Modifier.fillMaxWidth().height(56.dp))
            return@TabScreen
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            KeeperPortrait(profile.personality)
            Body(stringResource(R.string.b_quote, stringResource(profile.personality.sampleRes())), Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(stringResource(R.string.b_keeper_talk, profile.name), onTalk, Modifier.fillMaxWidth(), icon = R.drawable.ic_tab_keeper)

        SectionTitle(stringResource(R.string.b_keeper_speaks))
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Personality.entries.chunked(2).forEach { pair ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { PersonalityCell(it, it == profile.personality, { onPersonality(it) }, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }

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
        Spacer(Modifier.height(24.dp))
        Hairline()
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
        ListRow(
            stringResource(R.string.b_memory),
            detail = if (state.notes.isEmpty()) stringResource(R.string.b_memory_none)
            else pluralStringResource(R.plurals.b_memory_count, state.notes.size, state.notes.size),
            onClick = onMemory,
            chevron = true,
        )
        Spacer(Modifier.height(24.dp))
    }
    if (renaming) RenameSheet(profile.name, { renaming = false; onRename(it) }) { renaming = false }
}

/** Rows show the start of a long text; the whole text is one tap away. */
private fun String.oneLine(): String = replace('\n', ' ').let { if (it.length > 70) it.take(68).trimEnd() + "…" else it }

@Composable
private fun PersonalityCell(personality: Personality, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (selected) Dye.turmericTint else Color.Transparent)
            .then(if (selected) Modifier.border(2.dp, Dye.turmericDeep, shape) else Modifier)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        KeeperLine(personality, Modifier.width(60.dp))
        Text(stringResource(personality.nameRes()), style = SrType.title)
    }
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
