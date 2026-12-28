package com.socialreset.app.ui.limits

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.crew.TailBar
import com.socialreset.app.ui.crew.TailWindow
import com.socialreset.app.ui.kit.AppIcon
import com.socialreset.app.ui.kit.AppIconStack
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.SrType

/** A new rule starts with what everybody knows, the app, and only then asks how it should close. [apps] is null until chosen. */
@Composable
fun NewRuleRoute(apps: List<AppRef>?, onApps: (List<AppRef>?) -> Unit, onKind: (RuleKind, together: Boolean) -> Unit, onBack: () -> Unit) {
    var sharing by rememberSaveable { mutableStateOf(false) }
    if (apps == null) {
        AppPickerRoute(emptyList(), onApps, onBack)
    } else if (sharing) {
        BackHandler { sharing = false }
        PageScreen(title = stringResource(R.string.b_share_question), onBack = { sharing = false }, field = Field.Limits) {
            ShareCards(apps) { onKind(RuleKind.LIMIT, it) }
        }
    } else {
        BackHandler { onApps(null) }
        RuleKindScreen(apps, { if (it == RuleKind.LIMIT && apps.size > 1) sharing = true else onKind(it, true) }) { onApps(null) }
    }
}

@Composable
fun RuleKindScreen(apps: List<AppRef>, onKind: (RuleKind) -> Unit, onBack: () -> Unit) {
    val names = LocalContext.current.resources.appNames(apps.map { it.label })
    PageScreen(title = stringResource(R.string.b_kind_question, names), onBack = onBack, field = Field.Limits) {
        Column(Modifier.padding(top = 8.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
            KindCard(R.string.b_limit, R.string.b_kind_limit, R.string.b_kind_limit_text, { onKind(RuleKind.LIMIT) }) {
                TailBar(.6f, Modifier.padding(top = 14.dp))
            }
            KindCard(R.string.b_schedule, R.string.b_kind_schedule, R.string.b_kind_schedule_text, { onKind(RuleKind.SCHEDULE) }) {
                TailWindow(9 * 60, 13 * 60, Modifier.padding(top = 14.dp))
            }
        }
    }
}

/** Separate comes first: it is what most people mean by picking two apps. */
@Composable
fun ShareCards(apps: List<AppRef>, onChoose: (together: Boolean) -> Unit) =
    Column(Modifier.padding(top = 8.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
        PlainCard(onClick = { onChoose(false) }) {
            Text(stringResource(R.string.b_share_each), style = SrType.headlineSmall)
            Body(stringResource(R.string.b_share_each_text), Modifier.padding(top = 6.dp))
            apps.take(3).forEachIndexed { index, app ->
                Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    AppIcon(app.packageName, app.label)
                    TailBar(listOf(.7f, .35f, .5f)[index], Modifier.weight(1f))
                }
            }
        }
        PlainCard(onClick = { onChoose(true) }) {
            Text(stringResource(R.string.b_share_all), style = SrType.headlineSmall)
            Body(stringResource(R.string.b_share_all_text), Modifier.padding(top = 6.dp, bottom = 12.dp))
            AppIconStack(apps)
            TailBar(.6f, Modifier.padding(top = 12.dp))
        }
    }

@Composable
private fun KindCard(name: Int, title: Int, text: Int, onClick: () -> Unit, picture: @Composable () -> Unit) = PlainCard(onClick = onClick) {
    Small(stringResource(name))
    Text(stringResource(title), style = SrType.headlineSmall)
    Body(stringResource(text), Modifier.padding(top = 6.dp))
    picture()
}
