package com.socialreset.app.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.keeper.ChatMessage
import com.socialreset.app.keeper.Personality
import com.socialreset.app.ui.crew.KeeperThumb
import com.socialreset.app.ui.crew.TailSpinner
import com.socialreset.app.ui.crew.look
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.reducedMotion
import kotlinx.coroutines.launch

/** The Keeper in passing, next to words. */
@Composable
fun KeeperPortrait(personality: Personality, modifier: Modifier = Modifier) {
    val look = personality.look
    KeeperThumb(
        look,
        modifier.size(56.dp).clip(RoundedCornerShape(20.dp)).background(Brush.verticalGradient(listOf(look.fieldLit, look.field))).padding(top = 3.dp),
    )
}

@Composable
fun KeeperBubble(text: String, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().padding(end = 48.dp).arrive()) {
    Text(
        text,
        Modifier.background(Dye.turmericTint, RoundedCornerShape(24.dp, 24.dp, 24.dp, 7.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
        color = Dye.ink, style = SrType.body,
    )
}

@Composable
fun UserBubble(text: String, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().padding(start = 48.dp).arrive(), contentAlignment = Alignment.CenterEnd) {
        Text(
            text,
            Modifier.background(Dye.madder, RoundedCornerShape(24.dp, 24.dp, 7.dp, 24.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
            color = Dye.onStrong, style = SrType.body,
        )
    }

@Composable
fun ThinkingBubble(personality: Personality, keeperName: String, modifier: Modifier = Modifier) {
    val words = stringResource(R.string.a_thinking, keeperName)
    if (reducedMotion()) return KeeperBubble(words, modifier)
    Row(
        modifier.arrive().background(Dye.turmericTint, RoundedCornerShape(24.dp, 24.dp, 24.dp, 7.dp)).padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)
            .semantics { contentDescription = words },
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        KeeperThumb(personality.look, Modifier.size(38.dp, 46.dp))
        TailSpinner(Modifier.size(30.dp))
    }
}

/**
 * The Keeper says something. The bubble grows out of its mouth, at [tailAt] of the width, and the words arrive one by one.
 * Put it above the Keeper, or with [beside] on its right.
 */
@Composable
fun SpeechBubble(text: String, modifier: Modifier = Modifier, tailAt: Float = .5f, beside: Boolean = false) {
    val calm = reducedMotion()
    val grown = remember(text) { Animatable(if (calm) 1f else 0f) }
    val shown = remember(text) { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(text) {
        if (calm) return@LaunchedEffect
        launch { grown.animateTo(1f, Springs.bouncy()) }
        shown.animateTo(1f, tween((text.count { it == ' ' } + 3) * 55, delayMillis = 60, easing = LinearEasing))
    }
    val words = remember(text) { Regex("\\S+\\s*").findAll(text).map { it.range }.toList() }
    val ink = Dye.ink
    val styled by remember(text) {
        derivedStateOf {
            val at = shown.value * (words.size + 2)
            buildAnnotatedString {
                append(text)
                words.forEachIndexed { i, range ->
                    val alpha = ((at - i) / 2f).coerceIn(0f, 1f)
                    if (alpha < 1f) addStyle(SpanStyle(color = ink.copy(alpha = alpha)), range.first, range.last + 1)
                }
            }
        }
    }
    Text(
        styled,
        modifier.graphicsLayer {
            val v = grown.value
            transformOrigin = if (beside) TransformOrigin(0f, .5f) else TransformOrigin(tailAt, 1f)
            scaleX = .6f + .4f * v
            scaleY = .4f + .6f * v
            alpha = (v * 3).coerceIn(0f, 1f)
        }.drawBehind {
            val r = 26.dp.toPx()
            val tip = 13.dp.toPx()
            if (beside) {
                val left = tip * .8f
                drawRoundRect(Dye.raised, Offset(left, 0f), Size(size.width - left, size.height), CornerRadius(r))
                val y = size.height / 2
                val beak = Path().apply {
                    moveTo(left + 1, y - tip)
                    quadraticTo(left - tip * .3f, y - tip * .2f, 0f, y)
                    quadraticTo(left - tip * .3f, y + tip * .2f, left + 1, y + tip)
                    close()
                }
                drawPath(beak, Dye.raised)
                return@drawBehind
            }
            val body = size.height - tip
            val x = (size.width * tailAt).coerceIn(r + tip, (size.width - r - tip).coerceAtLeast(r + tip))
            drawRoundRect(Dye.raised, size = Size(size.width, body), cornerRadius = CornerRadius(r))
            val beak = Path().apply {
                moveTo(x - tip, body - 1)
                quadraticTo(x - tip * .2f, body + tip * .3f, x, size.height)
                quadraticTo(x + tip * .2f, body + tip * .3f, x + tip, body - 1)
                close()
            }
            drawPath(beak, Dye.raised)
        }.padding(start = if (beside) 28.dp else 20.dp, end = 20.dp, top = 14.dp, bottom = if (beside) 14.dp else 27.dp),
        color = ink, style = SrType.headlineSmall.copy(lineBreak = LineBreak.Paragraph),
    )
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
                    val shape = RoundedCornerShape(24.dp)
                    Box(
                        Modifier.fillMaxWidth().background(Dye.raised, shape)
                            .border(if (focused) 2.dp else 1.5.dp, if (focused) Dye.indigo else Dye.outline, shape)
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
