package com.socialreset.app.ui.keeper

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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

/** Inside a conversation, until it is answered. It never stands in the way of a message. */
@Composable
internal fun CloudCard(name: String, onAnswer: (Boolean) -> Unit, modifier: Modifier = Modifier) = PlainCard(modifier) {
    Text(
        stringResource(R.string.b_cloud_title, name), Modifier.padding(bottom = 10.dp).semantics { heading() },
        style = SrType.headlineSmall, color = LocalField.current.ink,
    )
    CloudFacts(name)
    CloudAnswers(onAnswer, Modifier.padding(top = 16.dp))
    Small(stringResource(R.string.b_cloud_later), Modifier.padding(top = 8.dp))
}
