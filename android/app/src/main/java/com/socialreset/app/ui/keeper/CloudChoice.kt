package com.socialreset.app.ui.keeper

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.keeper.KeeperRepository
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.ButtonPair
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SoftButton
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.SrType
import kotlinx.coroutines.flow.first

/** Whether the AI service may read what is typed to the Keeper. */
internal suspend fun KeeperRepository.setCloud(allowed: Boolean) = save(profile.first().copy(cloud = allowed))

/** What is sent, to whom, and what never is. Has to stay true to KeeperPrompt. */
@Composable
internal fun CloudFacts(name: String) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Body(stringResource(R.string.b_cloud_sent, name))
    Body(stringResource(R.string.b_cloud_never))
    Body(stringResource(R.string.b_cloud_without, name))
}

/** Two buttons that look the same: neither answer is the expected one. */
@Composable
internal fun CloudAnswers(onAnswer: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) = ButtonPair(
    modifier,
    first = { SoftButton(stringResource(R.string.b_cloud_yes), { onAnswer(true) }, it, enabled) },
    second = { SoftButton(stringResource(R.string.b_cloud_no), { onAnswer(false) }, it, enabled) },
)

/** The whole text behind one tap, always in reach before the choice. */
@Composable
internal fun CloudDetails(name: String, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth()) {
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 270f else 90f, Springs.settle(), label = "chevron")
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).toggleable(open, role = Role.Button) { open = it }.heightIn(min = 48.dp).padding(end = 12.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.b_cloud_what), style = SrType.label, color = LocalField.current.ink)
        Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(18.dp).rotate(turn), tint = LocalField.current.ink)
    }
    AnimatedVisibility(open) {
        Column(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(10.dp)) {
            CloudFacts(name)
            Small(stringResource(R.string.b_cloud_later))
        }
    }
}

/** Inside a conversation, until it is answered. It never stands in the way of a message. */
@Composable
internal fun CloudCard(name: String, onAnswer: (Boolean) -> Unit, modifier: Modifier = Modifier) = PlainCard(modifier) {
    Text(stringResource(R.string.b_cloud_short, name), Modifier.semantics { heading() }, style = SrType.title, color = LocalField.current.ink)
    CloudAnswers(onAnswer, Modifier.padding(top = 12.dp))
    CloudDetails(name, Modifier.padding(top = 4.dp))
}
