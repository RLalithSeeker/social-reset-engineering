package com.socialreset.app.ui.crew

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.socialreset.app.keeper.Personality

internal enum class Manner { Gentle, Blunt, Playful, Witty, Encouraging, Reflective, Skeptical, Concise }

/** A tail the body carries when nobody asks it for anything else. */
internal enum class Bearing { Arch, Wag, Hook, Flag, Halo, Tap, Stub }

internal enum class Hands { Rest, Hug, Hold, Up, Pump, Wave, Cover, Lap, Cross, Hang, Sit, Grab }

/** One species, many bodies: colours, proportions and manners. Lengths in stage units (about 1dp at full size). */
@Immutable
class KeeperLook internal constructor(
    internal val manner: Manner,
    internal val base: Color,
    internal val lit: Color,
    internal val shade: Color,
    /** The colour this body stands on in the picker. */
    val field: Color,
    val fieldLit: Color,
    val fieldDark: Boolean = false,
    internal val w: Float,
    internal val h: Float,
    /** Superellipse exponent: 2 is round, 6 is a box. */
    internal val round: Float,
    internal val taper: Float,
    internal val eye: Float,
    internal val gap: Float,
    internal val eyeAt: Float,
    internal val lid: Float,
    internal val lidTilt: Float,
    internal val breathRate: Float,
    internal val breath: Float,
    internal val stiff: Float,
    internal val blink: Float,
    internal val tailSpeed: Float,
    internal val hands: Hands,
    internal val bearing: Bearing,
    internal val bands: Int = 11,
    internal val lashes: Boolean = false,
) {
    internal fun with(base: Color, lit: Color, shade: Color, field: Color, w: Float, h: Float, round: Float, lashes: Boolean) = KeeperLook(
        manner, base, lit, shade, field, fieldLit, false, w, h, round, taper, eye, gap, eyeAt, lid, lidTilt, breathRate, breath, stiff,
        blink, tailSpeed, hands, bearing, bands, lashes,
    )
}

private fun c(v: Long) = Color(0xFF000000 or v)

private val Gentle = KeeperLook(
    Manner.Gentle, c(0xF2452E), c(0xFF8D63), c(0xAE1429), c(0x8FD3D6), c(0xD9F1EE), false, 156f, 146f, 2.9f, .10f, 17f, 35f, .66f, .13f, .03f,
    1.35f, .022f, 1f, 3.6f, 1f, Hands.Rest, Bearing.Arch,
)
private val Blunt = KeeperLook(
    Manner.Blunt, c(0x5B2230), c(0x94495A), c(0x2F0C18), c(0xFFC53D), c(0xFFE79F), false, 166f, 138f, 6.2f, 0f, 15f, 36f, .68f, .46f, -.02f,
    .8f, .008f, 1.9f, 6.5f, .35f, Hands.Cross, Bearing.Arch,
)
private val Playful = KeeperLook(
    Manner.Playful, c(0xFFB01F), c(0xFFE07A), c(0xDE6B0C), c(0xF58FA0), c(0xFFD9DA), false, 142f, 128f, 2.35f, .06f, 21f, 35f, .62f, .02f, 0f,
    2.6f, .035f, .62f, 2.4f, 2.1f, Hands.Rest, Bearing.Wag,
)
private val Witty = KeeperLook(
    Manner.Witty, c(0x12858A), c(0x5CCFC4), c(0x07484F), c(0xFF9D6E), c(0xFFDCC2), false, 124f, 172f, 3.2f, .02f, 15.5f, 29f, .71f, .30f, 0f,
    1.2f, .016f, 1.1f, 4.2f, 1.2f, Hands.Rest, Bearing.Hook,
)
private val Encouraging = KeeperLook(
    Manner.Encouraging, c(0xF0517F), c(0xFFA3B4), c(0xB01950), c(0xA9DB8C), c(0xE6F6D2), false, 172f, 140f, 2.6f, .16f, 18.5f, 39f, .64f, .06f, .14f,
    2f, .03f, .8f, 3f, 1.7f, Hands.Pump, Bearing.Flag,
)
private val Reflective = KeeperLook(
    Manner.Reflective, c(0x6FB1E2), c(0xC9EBFA), c(0x2F6CAA), c(0x17505C), c(0x0A3440), true, 138f, 154f, 2.25f, .26f, 16f, 32f, .62f, .62f, .16f,
    .7f, .04f, .7f, 5.5f, .55f, Hands.Rest, Bearing.Halo,
)
private val Skeptical = KeeperLook(
    Manner.Skeptical, c(0x7E8F2A), c(0xC3CF5E), c(0x46540F), c(0xFBC7B6), c(0xFFECE1), false, 150f, 150f, 3.6f, -.06f, 17f, 34f, .69f, .50f, -.16f,
    1.1f, .014f, 1.3f, 4.8f, .9f, Hands.Rest, Bearing.Tap,
)
private val Concise = KeeperLook(
    Manner.Concise, c(0xFFF3E4), c(0xFFFFFF), c(0xD9A98E), c(0xF2452E), c(0xFF8A62), false, 112f, 104f, 4.2f, .02f, 10.5f, 25f, .62f, 0f, 0f,
    1f, .012f, 1.5f, 4f, .7f, Hands.Rest, Bearing.Stub, bands = 3,
)

val Personality.look: KeeperLook
    get() = when (this) {
        Personality.GENTLE -> Gentle
        Personality.BLUNT -> Blunt
        Personality.PLAYFUL -> Playful
        Personality.WITTY -> Witty
        Personality.ENCOURAGING -> Encouraging
        Personality.REFLECTIVE -> Reflective
        Personality.SKEPTICAL -> Skeptical
        Personality.CONCISE -> Concise
    }

private val Peers = listOf(
    Encouraging.with(c(0xFFB01F), c(0xFFE07A), c(0xDE6B0C), c(0x8FD3D6), 134f, 142f, 2.7f, true),
    Witty.with(c(0x6FB1E2), c(0xC9EBFA), c(0x2F6CAA), c(0xFFD98C), 140f, 150f, 4.4f, false),
    Gentle.with(c(0x5BA85A), c(0xB5E08A), c(0x23633F), c(0xFFD8CC), 150f, 136f, 2.5f, false),
    Skeptical.with(c(0x9B6BC9), c(0xD8B8F2), c(0x5A3488), c(0xFFE6B0), 138f, 152f, 3.1f, true),
)

/** The creature of another person. The same [seed] always gives the same one. */
fun peerLook(seed: String): KeeperLook = Peers[Math.floorMod(seed.hashCode(), Peers.size)]
