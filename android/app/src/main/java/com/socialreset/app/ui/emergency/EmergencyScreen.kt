package com.socialreset.app.ui.emergency

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.SocialResetApp
import com.socialreset.app.keeper.Personality
import com.socialreset.app.passes.PassManager
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.Pose
import com.socialreset.app.ui.crew.TailMode
import com.socialreset.app.ui.crew.look
import com.socialreset.app.ui.today.rememberOwnLook
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.EmergencyButton
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.RadioRow
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.rememberNow
import com.socialreset.app.ui.theme.Field
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

@Composable
fun EmergencyRoute(onStarted: () -> Unit, onBack: () -> Unit) {
    val container = (LocalContext.current.applicationContext as SocialResetApp).container
    val now by rememberNow(container.timeSource)
    val scope = rememberCoroutineScope()
    var starting by remember { mutableStateOf(false) }
    EmergencyScreen(now, starting, onBack = onBack, look = rememberOwnLook(), onStart = { minutes ->
        if (!starting) {
            starting = true
            scope.launch {
                container.passManager.startEmergency(minutes)
                onStarted()
            }
        }
    })
}

/** No questions, no persuasion. The lock is already open; the page says what it does and what it costs. */
@Composable
fun EmergencyScreen(
    now: Long,
    starting: Boolean,
    onStart: (Int) -> Unit,
    onBack: () -> Unit,
    look: KeeperLook = Personality.GENTLE.look,
) {
    var minutes by rememberSaveable { mutableIntStateOf(PassManager.EMERGENCY_MINUTES.first()) }
    PageScreen(
        title = stringResource(R.string.a_emergency_title),
        onBack = onBack,
        field = Field.People,
        hero = {
            Keeper(
                look, Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp, bottom = 14.dp).size(136.dp, 170.dp), Pose.Sit, Mood.Calm, TailMode.Lock(open = true),
                description = stringResource(R.string.a_keeper_open),
            )
        },
        dock = {
            EmergencyButton(stringResource(R.string.a_emergency_open_for, lengthText(minutes)), { onStart(minutes) }, loading = starting)
            QuietButton(stringResource(R.string.a_go_back), onBack, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = !starting)
        },
    ) {
        Headline(stringResource(R.string.a_emergency_headline))
        Column(Modifier.padding(top = 12.dp).selectableGroup()) {
            PassManager.EMERGENCY_MINUTES.forEachIndexed { i, length ->
                if (i > 0) Hairline()
                RadioRow(lengthText(length), untilText(now, now + length * 60L), length == minutes, { minutes = length })
            }
        }
        Body(stringResource(R.string.a_emergency_cost), Modifier.padding(top = 16.dp))
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun lengthText(minutes: Int): String =
    if (minutes < 60) stringResource(R.string.a_minutes_short, minutes)
    else pluralStringResource(R.plurals.a_hours, minutes / 60, minutes / 60)

@Composable
private fun untilText(now: Long, end: Long): String {
    fun day(at: Long) = Instant.ofEpochSecond(at).atZone(ZoneId.systemDefault()).toLocalDate()
    return stringResource(if (day(now) == day(end)) R.string.a_until else R.string.a_until_tomorrow, clockTime(end))
}
