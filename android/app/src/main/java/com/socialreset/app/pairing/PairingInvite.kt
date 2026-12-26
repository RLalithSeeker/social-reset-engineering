package com.socialreset.app.pairing

/**
 * `socialreset://pair?sid=...&code=...`. Anyone can send such a link, so it only starts a
 * pairing; the fingerprint comparison is what makes the peer trusted.
 */
data class PairingInvite(val sessionId: String, val code: String) {
    fun toUri(): String = "socialreset://pair?sid=$sessionId&code=$code"

    companion object {
        private val FORMAT = Regex("socialreset://pair\\?sid=([A-Za-z0-9_-]{1,64})&code=([A-Za-z0-9_-]{1,64})")

        /** Null for anything that is not exactly an invite. */
        fun parse(text: String?): PairingInvite? {
            if (text == null || text.length > 512) return null
            val (sessionId, code) = FORMAT.matchEntire(text.trim())?.destructured ?: return null
            return PairingInvite(sessionId, code)
        }
    }
}
