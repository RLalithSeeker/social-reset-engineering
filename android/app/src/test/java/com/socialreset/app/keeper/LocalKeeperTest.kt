package com.socialreset.app.keeper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalKeeperTest {
    private val keeper = LocalKeeper()

    @Test
    fun `finds the minutes in a sentence`() {
        val cases = mapOf(
            "10 min" to 10, "10m" to 10, "10" to 10, "ten minutes" to 10, "just 5 more minutes" to 5,
            "half an hour" to 30, "half hour please" to 30, "an hour" to 60, "1h" to 60, "1h30" to 90,
            "1 hour 20 minutes" to 80, "1.5 hours" to 90, "an hour and a half" to 90, "two and a half hours" to 150,
            "quarter of an hour" to 15, "a quarter hour" to 15, "three quarters of an hour" to 45,
            "twenty-five minutes" to 25, "twenty five min" to 25, "a couple of minutes" to 2, "give me a minute" to 1,
            "10-15 min" to 15, "10 minutes is too short, 20 minutes" to 20, "30 seconds" to 1,
            "999999999 hours" to 1440,
            "0 minutes" to null, "I need to reply to Ana" to null, "" to null, "in 2026" to null, "3 people wrote me" to null,
            "99999999999999999999 min" to 1440,
        )
        assertEquals(cases, cases.mapValues { MinuteParser.parse(it.key) })
    }

    @Test
    fun `sorts reasons`() {
        assertEquals(Intent.NEED, LocalKeeper().classify("need to set an alarm for my train, 1 minute"))
        val cases = mapOf(
            "I need to reply to my boss about the meeting" to Intent.NEED,
            "my login code is in there" to Intent.NEED,
            "lunch break" to Intent.BREAK,
            "Had a long day, want to relax" to Intent.BREAK,
            "I'm bored" to Intent.URGE,
            "I can’t stop thinking about it" to Intent.URGE,
            "just want to scroll" to Intent.URGE,
            "bas aise hi, bore ho raha hu" to Intent.URGE,
            "bhai ka message aaya hai, reply karna hai" to Intent.NEED,
            "kaam khatam ho gaya, thoda aaram chahiye" to Intent.BREAK,
            "it's not for work" to Intent.VAGUE,
            "because" to Intent.VAGUE,
            "" to Intent.VAGUE,
        )
        assertEquals(cases, cases.mapValues { keeper.classify(it.key) })
    }

    @Test
    fun `danger is recognised and answered without jokes by every personality`() {
        assertTrue(keeper.isCrisis("sometimes I want to die"))
        assertFalse(keeper.isCrisis("my phone battery died"))
        listOf(
            "main marna chahta hu", "marna chahti hoon", "mar jaana chahta hu", "khudkushi kar lunga", "aatmahatya", "jeena nahi chahta",
            "nahi jeena mujhe", "jaan de dunga", "apni jaan dena hai", "khud ko khatam kar lu", "khud ko maarna hai", "wo mujhe maarta hai",
        ).forEach { assertTrue(it, keeper.isCrisis(it)) }
        listOf("jaane do yaar", "marketing ka kaam", "match khatam ho gaya", "jeans order karni hai", "maa ko call karna hai", "phone ki battery khatam")
            .forEach { assertFalse(it, keeper.isCrisis(it)) }
        Personality.entries.forEach { assertEquals(keeper.crisisLine(), keeper.talkReply("I want to hurt myself", it)) }
    }

    @Test
    fun `every line states exactly the decided minutes`() {
        Personality.entries.forEach { personality ->
            assertEquals(7, MinuteParser.parse(keeper.line(Verdict.Pass(7), personality)))
            assertEquals(5, MinuteParser.parse(keeper.line(Verdict.Hold(300), personality)))
            assertEquals(null, MinuteParser.parse(keeper.line(Verdict.Ask, personality)))
        }
    }
}
