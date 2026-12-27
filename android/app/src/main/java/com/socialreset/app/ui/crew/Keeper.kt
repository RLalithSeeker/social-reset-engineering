package com.socialreset.app.ui.crew

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.core.graphics.drawable.toBitmap
import com.socialreset.app.keeper.Personality
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.reducedMotion
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val STAGE_W = 190f
internal const val STAGE_H = 238f
private const val FLOOR = 8f

/** Moves the Keeper from outside: hop when something was saved, talk when an answer arrives. */
@Stable
class KeeperState internal constructor() {
    internal var rig: Rig? = null

    fun hop() {
        rig?.jump(480f)
    }

    fun land() {
        rig?.land()
    }

    /** A friend said yes. */
    fun unlock() {
        rig?.unlock()
    }

    fun nod() {
        rig?.let {
            it.squash.speed -= 4
            it.lookY.speed += 9
        }
    }

    fun say(millis: Int) {
        rig?.say(millis / 1000f)
    }

    /** -1..1 on both axes, right and down are positive. */
    fun lookAt(x: Float, y: Float) {
        rig?.let {
            it.gazeX = x
            it.gazeY = y
        }
    }

    fun lookAhead() = lookAt(Float.NaN, Float.NaN)
}

@Composable
fun rememberKeeperState(): KeeperState = remember { KeeperState() }

/** An app as a thing with weight that can be held, sat on and handed over. */
@Stable
class KeeperItem(val image: ImageBitmap?, val letter: String) {
    /** The icon as a soft slab with its shadow, [ROOM] times as wide as the slab. */
    internal val picture: Bitmap by lazy {
        val slab = 186f
        val full = slab * ROOM
        val bitmap = Bitmap.createBitmap(full.toInt(), full.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val edge = (full - slab) / 2
        val area = RectF(edge, edge, edge + slab, edge + slab)
        val r = slab * .27f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (i in 6 downTo 1) {
            paint.color = fade(Ink, .055f)
            canvas.drawRoundRect(area.left - i * 1.5f, area.top + i * 1.5f, area.right + i * 1.5f, area.bottom + i * 3.2f, r + i, r + i, paint)
        }
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(area, r, r, Path.Direction.CW) })
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawRect(area, paint)
        if (image != null) canvas.drawBitmap(image.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }, null, area, paint)
        else {
            paint.color = Ink
            paint.textSize = slab * .56f
            paint.typeface = Typeface.DEFAULT_BOLD
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(letter, area.centerX(), area.centerY() + slab * .2f, paint)
        }
        paint.shader = LinearGradient(0f, area.top, 0f, area.bottom, intArrayOf(fade(-1, .28f), fade(-1, 0f), fade(Ink, .16f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(area, paint)
        canvas.restore()
        bitmap
    }

    internal companion object {
        const val ROOM = 1.3f
    }
}

/** Launcher icons, read once. */
internal object AppIcons {
    /** Null inside means: looked, there is none. */
    class Entry(val image: ImageBitmap?) {
        var item: KeeperItem? = null
    }

    private val cache = LruCache<String, Entry>(160)

    fun cached(packageName: String): Entry? = cache.get(packageName)

    suspend fun load(context: Context, packageName: String): Entry = cached(packageName) ?: withContext(Dispatchers.IO) {
        Entry(runCatching { context.packageManager.getApplicationIcon(packageName).toBitmap(168, 168).asImageBitmap() }.getOrNull())
    }.also { cache.put(packageName, it) }
}

@Composable
fun rememberAppItem(packageName: String, label: String): KeeperItem {
    val context = LocalContext.current
    val entry by produceState(AppIcons.cached(packageName), packageName) {
        value = AppIcons.load(context, packageName)
    }
    return remember(entry, label) {
        entry?.item ?: KeeperItem(entry?.image, label.take(1).uppercase()).also { entry?.item = it }
    }
}

/** What this creature wears. Null for the moment it takes to open the pictures, off the main thread. */
@Composable
internal fun rememberCoat(look: KeeperLook, dark: Boolean): Coat? {
    val context = LocalContext.current
    val open by produceState(Plush.loaded) {
        if (!value) withContext(Dispatchers.IO) { Plush.loadStill(context) }
        value = true
    }
    return remember(look, dark, open) { if (open) Coat(look, dark) else null }
}

internal fun DrawScope.native(block: Canvas.() -> Unit) = drawIntoCanvas {
    val canvas = it.nativeCanvas
    val level = canvas.save()
    canvas.block()
    canvas.restoreToCount(level)
}

/** Stage units to pixels when the feet stand on the lower edge. */
private fun unitOf(size: Size) = min(size.width / STAGE_W, size.height / STAGE_H)

@Composable
fun Keeper(
    look: KeeperLook,
    modifier: Modifier = Modifier,
    pose: Pose = Pose.Sit,
    mood: Mood = Mood.Calm,
    tail: TailMode = TailMode.Own,
    item: KeeperItem? = null,
    state: KeeperState = rememberKeeperState(),
    alive: Boolean = true,
    onPoke: (() -> Unit)? = {},
    description: String? = null,
) {
    val calm = reducedMotion()
    val coat = rememberCoat(look, LocalField.current.dark)
    val painter = remember { Painter() }
    val rig = remember(state) {
        Rig(look, calm, start = look.manner.ordinal * .9f).apply {
            strike(pose, mood, tail)
            settle()
            state.rig?.let(::adopt)
            state.rig = this
        }
    }
    SideEffect {
        rig.become(look)
        rig.strike(pose, mood, tail)
    }
    val frame = rememberTicker(look, pose, mood, tail, item, running = alive) { rig.step() }
    val haptics = rememberHaptics()
    val poked by rememberUpdatedState(onPoke)
    val touch = if (onPoke == null) Modifier else Modifier.pointerInput(rig) {
        detectTapGestures(
            onPress = {
                val u = unitOf(Size(size.width.toFloat(), size.height.toFloat()))
                val x = (it.x - size.width / 2) / u
                val y = (it.y - size.height) / u + FLOOR
                if (rig.hits(x, y)) {
                    rig.poke(x, y)
                    haptics.play(Feel.Soft)
                    poked?.invoke()
                }
            },
        )
    }
    Canvas(modifier.then(touch).clearAndSetSemantics { if (description != null) contentDescription = description }.graphicsLayer { }) {
        frame.longValue
        val worn = coat ?: return@Canvas
        val u = unitOf(size)
        native {
            translate(size.width / 2, size.height - FLOOR * u)
            scale(u, u)
            painter.draw(this, rig, worn, item?.picture)
        }
    }
}

@Composable
fun Keeper(
    personality: Personality,
    modifier: Modifier = Modifier,
    pose: Pose = Pose.Sit,
    mood: Mood = Mood.Calm,
    tail: TailMode = TailMode.Own,
    item: KeeperItem? = null,
    state: KeeperState = rememberKeeperState(),
    alive: Boolean = true,
    onPoke: (() -> Unit)? = {},
    description: String? = null,
) = Keeper(personality.look, modifier, pose, mood, tail, item, state, alive, onPoke, description)

/** Air around a baked portrait, in units: raised paws and tail tips reach over the stage. */
private const val AIR = 64f

private object Portraits {
    private val cache = LruCache<Pair<KeeperLook, Boolean>, Bitmap>(16)

    fun ready(look: KeeperLook, dark: Boolean): Bitmap? = cache.get(look to dark)

    /** One still frame of the whole creature. */
    fun make(context: Context, look: KeeperLook, dark: Boolean): Bitmap = ready(look, dark) ?: run {
        Plush.loadStill(context)
        val k = 1.6f
        val bitmap = Bitmap.createBitmap(((STAGE_W + 2 * AIR) * k).toInt(), ((STAGE_H + AIR) * k).toInt(), Bitmap.Config.ARGB_8888)
        val rig = Rig(look, calm = true, start = look.manner.ordinal * .9f).apply {
            strike(Pose.Sit, Mood.Calm, TailMode.Own)
            settle()
        }
        val canvas = Canvas(bitmap)
        canvas.translate(bitmap.width / 2f, bitmap.height - FLOOR * k)
        canvas.scale(k, k)
        Painter().draw(canvas, rig, Coat(look, dark))
        bitmap.also { cache.put(look to dark, it) }
    }
}

/** A still picture of a creature for lists and tiles. [awake] makes this one live. */
@Composable
fun KeeperThumb(look: KeeperLook, modifier: Modifier = Modifier, awake: Boolean = false) {
    if (awake) return Keeper(look, modifier, onPoke = null)
    val dark = LocalField.current.dark
    val context = LocalContext.current
    val portrait by produceState(Portraits.ready(look, dark), look, dark) {
        value = withContext(Dispatchers.Default) { Portraits.make(context, look, dark) }
    }
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    val area = remember { RectF() }
    Canvas(modifier.clearAndSetSemantics { }) {
        val picture = portrait ?: return@Canvas
        val u = unitOf(size)
        val half = (STAGE_W / 2 + AIR) * u
        area.set(size.width / 2 - half, size.height - (STAGE_H + AIR) * u, size.width / 2 + half, size.height)
        native { drawBitmap(picture, null, area, paint) }
    }
}
