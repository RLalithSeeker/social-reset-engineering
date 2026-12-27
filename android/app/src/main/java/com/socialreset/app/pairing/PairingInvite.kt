package com.socialreset.app.pairing

import java.security.SecureRandom
import java.util.Base64

/**
 * `socialreset://pair?sid=...&code=...`. Anyone can send such a link, so it only starts a
 * pairing; the fingerprint comparison is what makes the peer trusted.
 *
 * [code] is `<relay code>.<secret>`. The relay made the first half and checks it. The secret is
 * made on this phone and goes only to the other phone: without it a relay that swaps the keys
 * could search for one that gives both phones the same fingerprint.
 */
data class PairingInvite(val sessionId: String, val code: String) {
    /** The only part the relay may see. */
    val relayCode: String get() = code.substringBefore('.')

    fun toUri(): String = "socialreset://pair?sid=$sessionId&code=$code"

    companion object {
        private val FORMAT = Regex("socialreset://pair\\?sid=([A-Za-z0-9_-]{1,64})&code=([A-Za-z0-9_-]{1,64}\\.[A-Za-z0-9_-]{22})")

        fun create(sessionId: String, relayCode: String): PairingInvite {
            val secret = ByteArray(16).also(SecureRandom()::nextBytes)
            return PairingInvite(sessionId, "$relayCode.${Base64.getUrlEncoder().withoutPadding().encodeToString(secret)}")
        }

        /** Null for anything that is not exactly an invite. */
        fun parse(text: String?): PairingInvite? {
            if (text == null || text.length > 512) return null
            val (sessionId, code) = FORMAT.matchEntire(text.trim())?.destructured ?: return null
            return PairingInvite(sessionId, code)
        }
    }
}
