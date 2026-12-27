package com.socialreset.app.ui.crew

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.graphics.toArgb
import com.socialreset.app.ui.theme.Hue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One picture of the Keeper. [box] is where it lies, left, top, right, bottom; [eyes] are two points; [r] is the size of an eye.
 * [app] is the middle of the app and the ways from there to its right and its upper edge. Picture [m] in [over] is what lies in front of the app.
 */
@Serializable
internal class Frame(
    val n: Int, val box: List<Float>, val eyes: List<Float> = emptyList(), val r: Float = 0f, val app: List<Float>? = null, val m: Int = -1, val over: List<Float>? = null,
)

@Serializable
internal class Head(val pictures: List<List<Int>>, val strips: Map<String, List<Frame>>, val key: List<Frame>)

/** The pictures of the Keeper, made in Blender by design/keeper. One line of JSON, then one WebP after another. */
internal object Plush {
    const val FILE = "keeper.bin"

    private class Sheet(val bytes: ByteArray, val start: Int, val pictures: List<List<Int>>, val strips: Map<Strip, List<Frame>>, val key: List<Frame>)

    @Volatile
    private var sheet: Sheet? = null
    private val ready = object : LruCache<Int, Bitmap>(64 shl 20) {
        override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
    }
    private val asked = ConcurrentHashMap.newKeySet<Int>()
    private val worker = Executors.newFixedThreadPool(2) { Thread(it, "keeper").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }

    val loaded: Boolean get() = sheet != null

    @Synchronized
    fun load(context: Context) {
        if (sheet != null) return
        val bytes = context.assets.open(FILE).use { it.readBytes() }
        val line = bytes.indexOf('\n'.code.toByte())
        val head = Json.decodeFromString<Head>(String(bytes, 0, line))
        sheet = Sheet(bytes, line + 1, head.pictures, Strip.entries.associateWith { head.strips.getValue(it.key) }, head.key)
    }

    fun frames(strip: Strip): List<Frame> = sheet!!.strips.getValue(strip)

    /** The key of a friend with its tip at (0, 0): the first [KEY_COMES] while it flies in, the others while it turns. */
    val key: List<Frame> get() = sheet!!.key
    const val KEY_COMES = 6

    /** The two pictures a Keeper that does not move can be in. */
    fun loadStill(context: Context) {
        load(context)
        decode(frames(Strip.Hug)[0].n)
        decode(frames(Strip.Lock)[0].n)
    }

    /** The picture if it is there. If not, it is on its way: who moves draws again anyway. */
    fun picture(n: Int): Bitmap? = ready.get(n) ?: null.also {
        if (asked.add(n)) worker.execute {
            decode(n)
            asked.remove(n)
        }
    }

    fun decode(n: Int): Bitmap = ready.get(n) ?: sheet!!.let {
        val (at, long) = it.pictures[n]
        BitmapFactory.decodeByteArray(it.bytes, it.start + at, long).apply { setHasMipMap(true) }
    }.also { ready.put(n, it) }
}

/** What one creature wears: its colour over the red fur, and the few things that are drawn on top. */
internal class Coat(look: KeeperLook, val dark: Boolean) {
    val shade = look.shade.toArgb()

    /** Turns the red of the pictures into this colour. Cream stays cream, and what is dark stays dark. */
    val dye: ColorMatrixColorFilter? = if (look.base == Red) null else ColorMatrixColorFilter(ColorMatrix(dyed(look.base.toArgb())))
    val ground: Shader

    init {
        val under = if (dark) 0xFF011217.toInt() else Hue.tealDk.toArgb()
        ground = RadialGradient(0f, 0f, 1f, intArrayOf(fade(under, .42f), fade(under, .26f), fade(under, 0f)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
    }
}

private val Fur = floatArrayOf(208f, 38f, 42f)
private val Pale = floatArrayOf(249f, 228f, 212f)

/** The matrix that sends [Fur] to [color] and leaves [Pale] and pure blue as they are. */
internal fun dyed(color: Int): FloatArray {
    val want = floatArrayOf((color ushr 16 and 255).toFloat(), (color ushr 8 and 255).toFloat(), (color and 255).toFloat())
    val det = Fur[0] * Pale[1] - Fur[1] * Pale[0]
    val out = FloatArray(20)
    for (row in 0..2) {
        val blue = if (row == 2) 1f else 0f
        val a = want[row] - blue * Fur[2]
        val b = Pale[row] - blue * Pale[2]
        out[row * 5] = (a * Pale[1] - Fur[1] * b) / det
        out[row * 5 + 1] = (Fur[0] * b - Pale[0] * a) / det
        out[row * 5 + 2] = blue
    }
    out[18] = 1f
    return out
}
