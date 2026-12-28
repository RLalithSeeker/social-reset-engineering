package com.socialreset.app.backup

import com.socialreset.app.keeper.KeeperProfile
import com.socialreset.app.keeper.Personality
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Schedule
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.VIDEO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {
    private val limit = DailyLimit("Chat", listOf(CHAT, VIDEO), 30, shared = true, days = setOf(1, 2))
    private val night = Schedule("Night", listOf(CHAT), 22 * 60, 7 * 60, enabled = false)
    private val profile = KeeperProfile(name = "Ravi", personality = Personality.BLUNT, strictness = 5, goals = "secret goal")
    private val text = Backup.of(listOf(limit, night), profile).toText()

    @Test
    fun `comes back as it was, under new ids`() {
        val rules = Backup.fromText(text)!!.rulesToAdd(emptyList())
        assertEquals(listOf(limit.copy(id = rules[0].id, policyId = rules[0].policyId), night.copy(id = rules[1].id, policyId = rules[1].policyId)), rules)
        assertNotEquals(limit.id, rules[0].id)
        val here = KeeperProfile(goals = "stays")
        assertEquals(here.copy(name = "Ravi", personality = Personality.BLUNT, strictness = 5), Backup.fromText(text)!!.applyTo(here))
    }

    @Test
    fun `used twice, it adds nothing the second time`() {
        val backup = Backup.fromText(text)!!
        assertEquals(emptyList<Any>(), backup.rulesToAdd(backup.rulesToAdd(emptyList())))
    }

    @Test
    fun `holds no words the user wrote to the Keeper`() = assertFalse("secret goal" in text)

    @Test
    fun `other files are refused`() {
        for (other in listOf("", "{}", "hello", "[1]", text.replace("social-reset-backup", "x"), text.replace("\"version\": 1", "\"version\": 2"))) {
            assertNull(other, Backup.fromText(other))
        }
    }

    @Test
    fun `a rule that makes no sense is left out, the rest is kept`() {
        val bent = text.replace("\"minutesPerDay\": 30", "\"minutesPerDay\": -4")
        assertEquals(listOf("Night"), Backup.fromText(bent)!!.rulesToAdd(emptyList()).map { it.name })
    }

    @Test
    fun `an old limit for each app comes back as one limit per app, once`() {
        val old = Backup.of(listOf(limit.copy(shared = false)), profile)
        val rules = old.rulesToAdd(emptyList())
        assertEquals(listOf("Chat", "Video"), rules.map { it.name })
        assertEquals(emptyList<Any>(), old.rulesToAdd(rules))
    }
}
