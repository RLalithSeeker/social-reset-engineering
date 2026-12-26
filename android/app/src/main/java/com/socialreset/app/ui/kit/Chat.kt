package com.socialreset.app.ui.kit

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.socialreset.app.R
import com.socialreset.app.keeper.ChatMessage
import com.socialreset.app.keeper.Personality
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Ease
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.reducedMotion
import kotlinx.coroutines.delay

@DrawableRes
private fun Personality.line(): Int = when (this) {
    Personality.GENTLE -> R.drawable.ic_keeper_gentle
    Personality.BLUNT -> R.drawable.ic_keeper_blunt
    Personality.PLAYFUL -> R.drawable.ic_keeper_playful
    Personality.WITTY -> R.drawable.ic_keeper_witty
    Personality.ENCOURAGING -> R.drawable.ic_keeper_encouraging
    Personality.REFLECTIVE -> R.drawable.ic_keeper_reflective
    Personality.SKEPTICAL -> R.drawable.ic_keeper_skeptical
    Personality.CONCISE -> R.drawable.ic_keeper_concise
}

/** The Keeper is one line, no face. While it thinks the line shifts between three heights. */
@Composable
fun KeeperLine(
    personality: Personality,
    modifier: Modifier = Modifier,
    color: Color = Dye.turmericDeep,
    thinking: Boolean = false,
) {
    var shift by remember { mutableFloatStateOf(0f) }
    val still = reducedMotion()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(thinking) {
        shift = 0f
        if (!thinking || still) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) for (step in listOf(0f, -3f, 3f)) {
                shift = step
                delay(300)
            }
        }
    }
    Icon(painterResource(personality.line()), null, modifier.aspectRatio(2f).offset(y = shift.dp), tint = color)
}

@Composable
fun KeeperPortrait(personality: Personality, modifier: Modifier = Modifier) = Box(
    modifier.size(72.dp, 44.dp).background(Dye.turmericTint, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center,
) { KeeperLine(personality, Modifier.width(56.dp)) }

/** Fades in and rises 8dp, once. */
@Composable
private fun Modifier.arriving(): Modifier {
    val still = reducedMotion()
    var done by rememberSaveable { mutableStateOf(still) }
    val progress = remember { Animatable(if (done) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!done) {
            done = true
            progress.animateTo(1f, tween(220, easing = Ease.decelerate))
        }
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1 - progress.value) * 8.dp.toPx()
    }
}

@Composable
fun KeeperBubble(text: String, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().padding(end = 48.dp).arriving()) {
    Text(
        text,
        Modifier.background(Dye.turmericTint, RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)).padding(horizontal = 16.dp, vertical = 11.dp),
        style = SrType.body,
    )
}

@Composable
fun UserBubble(text: String, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().padding(start = 48.dp).arriving(), contentAlignment = Alignment.CenterEnd) {
        Text(
            text,
            Modifier.background(Dye.madder, RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)).padding(horizontal = 16.dp, vertical = 11.dp),
            color = Dye.onStrong, style = SrType.body,
        )
    }

@Composable
fun ThinkingBubble(personality: Personality, keeperName: String, modifier: Modifier = Modifier) {
    val words = stringResource(R.string.a_thinking, keeperName)
    if (reducedMotion()) return KeeperBubble(words, modifier)
    Box(
        modifier.background(Dye.turmericTint, RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)).padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics { contentDescription = words },
    ) { KeeperLine(personality, Modifier.width(44.dp), thinking = true) }
}

/** The conversation. Goes to its end whenever [itemCount] changes or the keyboard takes room. */
@Composable
fun ChatList(modifier: Modifier = Modifier, itemCount: Int, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    LaunchedEffect(itemCount, scroll.maxValue, scroll.viewportSize) { scroll.scrollTo(scroll.maxValue) }
    Column(
        modifier.fillMaxWidth().verticalScroll(scroll).padding(top = 8.dp, bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** Keeps its draft across rotation and process death; clears it when it is handed over. */
@Composable
fun ChatInput(placeholder: String, onSend: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var draft by rememberSaveable { mutableStateOf("") }
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
            BasicTextField(
                value = draft,
                onValueChange = { draft = it.take(ChatMessage.MAX_TEXT) },
                modifier = Modifier.weight(1f),
                textStyle = SrType.body.copy(color = Dye.ink),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                maxLines = 5,
                interactionSource = source,
                cursorBrush = SolidColor(Dye.madder),
                decorationBox = { input ->
                    val shape = RoundedCornerShape(28.dp)
                    Box(
                        Modifier.fillMaxWidth().background(Dye.raised, shape)
                            .border(if (focused) 2.dp else 1.5.dp, if (focused) Dye.madder else Dye.outline, shape)
                            .heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (draft.isEmpty()) Text(placeholder, color = Dye.inkSoft)
                        input()
                    }
                },
            )
            SrIconButton(
                R.drawable.ic_send, stringResource(R.string.a_send),
                onClick = {
                    val text = draft.trim()
                    draft = ""
                    onSend(text)
                },
                modifier = Modifier.padding(bottom = 4.dp),
                enabled = enabled && draft.isNotBlank(),
                look = IconLook.Madder,
            )
        }
        if (draft.length >= 400) {
            Small(
                stringResource(R.string.a_counter, draft.length, ChatMessage.MAX_TEXT),
                Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = TextAlign.End,
            )
        }
    }
}
