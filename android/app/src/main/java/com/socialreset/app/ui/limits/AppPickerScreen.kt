package com.socialreset.app.ui.limits

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.Pose
import com.socialreset.app.ui.crew.rememberAppItem
import com.socialreset.app.ui.kit.AppIcon
import com.socialreset.app.ui.kit.AppPickRow
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.SectionTitle
import com.socialreset.app.ui.kit.Skeleton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SrTextField
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.arrive
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.rememberDelayed
import com.socialreset.app.ui.kit.travels
import com.socialreset.app.ui.today.rememberOwnLook

@Composable
fun AppPickerRoute(initial: List<AppRef>, onDone: (List<AppRef>) -> Unit, onBack: () -> Unit) {
    val viewModel = containerViewModel { container, saved -> AppPickerViewModel.create(container, saved, initial) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    AppPickerScreen(state, viewModel::search, viewModel::toggle, viewModel::load, { onDone(state.selected) }, onBack, rememberOwnLook())
}

@Composable
fun AppPickerScreen(
    state: AppPickerUiState,
    onSearch: (String) -> Unit,
    onToggle: (AppRef) -> Unit,
    onRetry: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
    look: KeeperLook,
) {
    PageScreen(
        title = stringResource(R.string.b_picker_title),
        onBack = onBack,
        scroll = false,
        dock = {
            val count = state.selected.size
            PickedTray(state.selected, look, onToggle)
            PrimaryButton(
                if (count == 0) stringResource(R.string.b_picker_none) else pluralStringResource(R.plurals.b_picker_use, count, count),
                onDone,
                Modifier.fillMaxWidth(),
                enabled = count > 0,
            )
        },
    ) {
        AppPickList(state, onSearch, onToggle, onRetry, Modifier.weight(1f), look = look)
    }
}

/** What was picked lands here, and the Keeper takes hold of the last one. Tap an icon to put it back. */
@Composable
private fun PickedTray(apps: List<AppRef>, look: KeeperLook, onRemove: (AppRef) -> Unit) = Row(
    Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.Bottom,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(apps.size, scroll.maxValue) { scroll.animateScrollTo(scroll.maxValue) }
    Row(Modifier.weight(1f).horizontalScroll(scroll), Arrangement.spacedBy(4.dp)) {
        apps.forEach { app ->
            key(app.packageName) {
                val remove = stringResource(R.string.b_app_remove, app.label)
                Box(
                    Modifier.arrive().size(48.dp).clickable(role = Role.Button) { onRemove(app) }.semantics { contentDescription = remove },
                    contentAlignment = Alignment.Center,
                ) { AppIcon(app.packageName, app.label, Modifier.travels("app/${app.packageName}")) }
            }
        }
    }
    val last = apps.lastOrNull()
    Keeper(
        look, Modifier.size(64.dp, 80.dp), if (last == null) Pose.Sit else Pose.Hold, if (last == null) Mood.Listen else Mood.Joy,
        item = last?.let { rememberAppItem(it.packageName, it.label) },
    )
}

/** Search field and list; onboarding uses it too. */
@Composable
internal fun AppPickList(
    state: AppPickerUiState,
    onSearch: (String) -> Unit,
    onToggle: (AppRef) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    look: KeeperLook = rememberOwnLook(),
) {
    val matches = state.matches
    val skeletons = rememberDelayed(state.loading)
    val searchLabel = stringResource(R.string.b_picker_search)
    val loadingLabel = stringResource(R.string.b_picker_loading)
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 32.dp)) {
        if (header != null) item(key = "header") { header() }
        item(key = "search") {
            SrTextField(
                value = state.query,
                onValueChange = onSearch,
                label = null,
                modifier = Modifier.semantics { contentDescription = searchLabel },
                placeholder = searchLabel,
                maxLength = 60,
                leadingIcon = R.drawable.ic_search,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            Spacer(Modifier.height(8.dp))
        }
        when {
            state.loading -> if (skeletons) item(key = "loading") {
                Column(Modifier.semantics { contentDescription = loadingLabel }) { repeat(8) { SkeletonRow() } }
            }
            state.failed -> item(key = "failed") {
                Strip(
                    StripKind.Problem,
                    stringResource(R.string.b_picker_failed),
                    action = stringResource(R.string.b_try_again),
                    onAction = onRetry,
                )
            }
            matches.isEmpty() -> item(key = "none") {
                Column(Modifier.padding(top = 16.dp)) {
                    Keeper(look, Modifier.size(112.dp, 140.dp), mood = Mood.Listen)
                    Spacer(Modifier.height(16.dp))
                    Body(
                        if (state.query.isBlank()) stringResource(R.string.b_picker_empty)
                        else stringResource(R.string.b_picker_no_match, state.query.trim())
                    )
                    if (state.query.isNotBlank()) QuietButton(stringResource(R.string.b_picker_clear), { onSearch("") })
                }
            }
            else -> {
                itemsIndexed(matches, key = { _, item -> item.app.packageName }) { index, item ->
                    if (index > 0) Hairline()
                    AppPickRow(
                        app = item.app,
                        detail = item.averageSeconds?.let { stringResource(R.string.b_picker_average, durationText(it)) },
                        selected = state.isSelected(item.app),
                        onClick = { onToggle(item.app) },
                    )
                }
                if (state.query.isBlank()) item(key = "always open") {
                    SectionTitle(stringResource(R.string.b_picker_always_open))
                    Small(stringResource(R.string.b_picker_always_open_text))
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun SkeletonRow() {
    Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Skeleton(Modifier.size(40.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Skeleton(Modifier.size(width = 170.dp, height = 16.dp))
            Skeleton(Modifier.size(width = 90.dp, height = 12.dp))
        }
    }
}
