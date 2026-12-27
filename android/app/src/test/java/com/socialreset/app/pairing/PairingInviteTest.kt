package com.socialreset.app.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingInviteTest {
    private val invite = PairingInvite("0b9c2a52-7a5e-4d0e-9a57-2f3f8f6f1c11", "x-Y_3abcDEF.AAAAAAAAAAAAAAAAAAAAAA")

    @Test
    fun `an invite survives the round trip, also with spaces around it`() {
        assertEquals(invite, PairingInvite.parse(invite.toUri()))
        assertEquals(invite, PairingInvite.parse("  ${invite.toUri()}\n"))
    }

    @Test
    fun `anything else is refused`() {
        val good = invite.toUri()
        listOf(
            "socialreset://pair?sid=a&code=onlyTheRelayPart", "socialreset://pair?sid=a&code=b.short",
            null, "", "hello", "https://pair?sid=a&code=b", "socialreset://other?sid=a&code=b", "socialreset://pair",
            "socialreset://pair?sid=&code=b", "socialreset://pair?sid=a", "socialreset://pair?code=b&sid=a",
            "socialreset://pair?sid=../../v1/devices&code=b", "socialreset://pair?sid=a%2Fb&code=b", "socialreset://pair?sid=a&code=b c",
            "socialreset://pair@evil.example?sid=a&code=b", "$good&code=other", "$good#x", "$good\n$good", "javascript:$good",
            "socialreset://pair?sid=${"a".repeat(65)}&code=b", "socialreset://pair?sid=\u0430&code=b", // Cyrillic a
        ).forEach { assertNull("accepted: $it", PairingInvite.parse(it)) }
    }
}
