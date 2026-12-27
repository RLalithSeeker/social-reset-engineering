package com.socialreset.app.ui.crew

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.socialreset.app.keeper.Personality

internal enum class Manner { Gentle, Blunt, Playful, Witty, Encouraging, Reflective, Skeptical, Concise }

internal enum class Hands { Rest, Hug, Offer, Up, Wave }

internal val Red = Color(0xFFE0202A)

/** One species: every Keeper has the same body, with its own colour and manners. */
@Immutable
class KeeperLook internal constructor(
    internal val manner: Manner,
    internal val base: Color,
    internal val shade: Color,
    /** The colour this body stands on in the picker. */
    val field: Color,
    val fieldLit: Color,
    val fieldDark: Boolean = false,
    /** How far the lids hang, 0..1. */
    internal val lid: Float,
    internal val breathRate: Float,
    internal val breath: Float,
    internal val stiff: Float,
    /** Seconds between two blinks. */
    internal val blink: Float,
) {
    internal fun with(base: Color, shade: Color, field: Color) = KeeperLook(manner, base, shade, field, fieldLit, false, 0f, breathRate, breath, stiff, blink)
}

private fun c(v: Long) = Color(0xFF000000 or v)

private val Gentle = KeeperLook(
    Manner.Gentle, Red, c(0xAE1429), c(0x8FD3D6), c(0xD9F1EE), false, 0f, 1.35f, .022f, 1f, 3.6f,
)
private val Blunt = KeeperLook(
    Manner.Blunt, c(0x5B2230), c(0x2F0C18), c(0xFFC53D), c(0xFFE79F), false, .46f, .8f, .008f, 1.9f, 6.5f,
)
private val Playful = KeeperLook(
    Manner.Playful, c(0xFFB01F), c(0xDE6B0C), c(0xF58FA0), c(0xFFD9DA), false, .02f, 2.6f, .035f, .62f, 2.4f,
)
private val Witty = KeeperLook(
    Manner.Witty, c(0x12858A), c(0x07484F), c(0xFF9D6E), c(0xFFDCC2), false, .30f, 1.2f, .016f, 1.1f, 4.2f,
)
private val Encouraging = KeeperLook(
    Manner.Encouraging, c(0xF0517F), c(0xB01950), c(0xA9DB8C), c(0xE6F6D2), false, .06f, 2f, .03f, .8f, 3f,
)
private val Reflective = KeeperLook(
    Manner.Reflective, c(0x6FB1E2), c(0x2F6CAA), c(0x17505C), c(0x0A3440), true, .62f, .7f, .04f, .7f, 5.5f,
)
private val Skeptical = KeeperLook(
    Manner.Skeptical, c(0x7E8F2A), c(0x46540F), c(0xFBC7B6), c(0xFFECE1), false, .50f, 1.1f, .014f, 1.3f, 4.8f,
)
private val Concise = KeeperLook(
    Manner.Concise, c(0xFFF3E4), c(0xD9A98E), c(0xF2452E), c(0xFF8A62), false, 0f, 1f, .012f, 1.5f, 4f,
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
    Encouraging.with(c(0xFFB01F), c(0xDE6B0C), c(0x8FD3D6)),
    Witty.with(c(0x6FB1E2), c(0x2F6CAA), c(0xFFD98C)),
    Gentle.with(c(0x5BA85A), c(0x23633F), c(0xFFD8CC)),
    Skeptical.with(c(0x9B6BC9), c(0x5A3488), c(0xFFE6B0)),
)

/** The creature of another person. The same [seed] always gives the same one. */
fun peerLook(seed: String): KeeperLook = Peers[Math.floorMod(seed.hashCode(), Peers.size)]
