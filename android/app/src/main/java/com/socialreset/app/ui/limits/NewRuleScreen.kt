package com.socialreset.app.ui.limits

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.crew.TailBar
import com.socialreset.app.ui.crew.TailWindow
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.SrType

/** A new rule starts with what everybody knows, the app, and only then asks how it should close. [apps] is null until chosen. */
@Composable
fun NewRuleRoute(apps: List<AppRef>?, onApps: (List<AppRef>?) -> Unit, onKind: (RuleKind) -> Unit, onBack: () -> Unit) {
    if (apps == null) {
        AppPickerRoute(emptyList(), onApps, onBack)
    } else {
        BackHandler { onApps(null) }
        RuleKindScreen(apps, onKind) { onApps(null) }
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

@Composable
private fun KindCard(name: Int, title: Int, text: Int, onClick: () -> Unit, picture: @Composable () -> Unit) = PlainCard(onClick = onClick) {
    Small(stringResource(name))
    Text(stringResource(title), style = SrType.headlineSmall)
    Body(stringResource(text), Modifier.padding(top = 6.dp))
    picture()
}
