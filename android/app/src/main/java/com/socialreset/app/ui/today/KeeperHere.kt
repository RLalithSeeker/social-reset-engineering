package com.socialreset.app.ui.today

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.AppContainer
import com.socialreset.app.SocialResetApp
import com.socialreset.app.keeper.KeeperProfile
import com.socialreset.app.keeper.Personality
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperItem
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.Pose
import com.socialreset.app.ui.crew.TailMode
import com.socialreset.app.ui.crew.look
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.theme.LocalField
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Null in previews and in tests without the real application. */
@Composable
internal fun rememberContainer(): AppContainer? = (LocalContext.current.applicationContext as? SocialResetApp)?.container

/** So a new screen does not start with another creature for one frame. Main thread only. */
private var lastSeen = Personality.GENTLE

/** The creature the user chose. */
@Composable
internal fun rememberOwnLook(): KeeperLook {
    val container = rememberContainer()
    val personality by remember(container) {
        (container?.keeperRepository?.profile ?: flowOf(KeeperProfile())).map { it.personality }
    }.collectAsStateWithLifecycle(lastSeen)
    SideEffect { lastSeen = personality }
    return personality.look
}

/** A screen without numbers: the Keeper is busy with something, and the words say what to do. */
@Composable
internal fun KeeperMoment(
    look: KeeperLook,
    modifier: Modifier = Modifier,
    title: String? = null,
    text: String? = null,
    pose: Pose = Pose.Sit,
    mood: Mood = Mood.Calm,
    tail: TailMode = TailMode.Own,
    item: KeeperItem? = null,
    description: String? = null,
) = Column(modifier.fillMaxWidth().padding(bottom = 24.dp)) {
    Keeper(
        look, Modifier.align(Alignment.End).padding(end = 12.dp).size(168.dp, 210.dp),
        pose, mood, tail, item, description = description,
    )
    if (title != null) Headline(title, Modifier.padding(top = 20.dp))
    if (text != null) Body(text, Modifier.padding(top = 8.dp), color = LocalField.current.ink)
}
