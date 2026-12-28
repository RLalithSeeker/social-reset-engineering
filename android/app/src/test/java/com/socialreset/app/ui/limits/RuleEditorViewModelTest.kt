package com.socialreset.app.ui.limits

import androidx.lifecycle.SavedStateHandle
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Rule
import com.socialreset.app.rules.RuleRepository
import com.socialreset.app.rules.Schedule
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.FakeRules
import com.socialreset.app.testing.VIDEO
import com.socialreset.app.ui.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule as JUnitRule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RuleEditorViewModelTest {
    @get:JUnitRule
    val main = MainDispatcherRule()

    private val rules = FakeRules()

    private fun editor(kind: RuleKind, id: String? = null, repository: RuleRepository = rules, saved: SavedStateHandle = SavedStateHandle()) =
        RuleEditorViewModel(kind, id, repository, saved)

    @Test
    fun `an incomplete limit is refused, and the problems go away as they are fixed`() = runTest {
        val editor = editor(RuleKind.LIMIT)
        editor.edit { copy(days = emptySet()) }
        assertEquals(emptySet<DraftProblem>(), editor.state.value.problems)

        editor.save("Chat")
        runCurrent()
        assertEquals(setOf(DraftProblem.NO_APPS, DraftProblem.NO_DAYS), editor.state.value.problems)
        assertEquals(emptyList<Rule>(), rules.snapshot())

        editor.edit { copy(apps = listOf(CHAT)) }
        assertEquals(setOf(DraftProblem.NO_DAYS), editor.state.value.problems)
        editor.edit { copy(days = setOf(1)) }
        editor.save("Chat")
        runCurrent()
        assertTrue(editor.state.value.finished)
        val saved = rules.snapshot().single() as DailyLimit
        assertEquals("Chat", saved.name)
        assertFalse("one app has nothing to share with", saved.shared)
    }

    @Test
    fun `the usual time counts what the limit counts`() {
        val averages = mapOf(CHAT.packageName to 1200L, VIDEO.packageName to 2100L)
        val both = RuleDraft(apps = listOf(CHAT, VIDEO), shared = true)
        assertEquals(20, usualMinutes(RuleDraft(apps = listOf(CHAT)), averages))
        assertEquals(55, usualMinutes(both, averages))
        assertNull("each app has its own number", usualMinutes(both.copy(shared = false), averages))
        assertNull("no reading is not zero", usualMinutes(both, emptyMap()))
    }

    @Test
    fun `a schedule needs two different times`() = runTest {
        val editor = editor(RuleKind.SCHEDULE)
        editor.edit { copy(apps = listOf(CHAT), startMinute = 420, endMinute = 420) }
        editor.save("Chat")
        assertEquals(setOf(DraftProblem.EMPTY_WINDOW), editor.state.value.problems)

        editor.edit { copy(startMinute = 1350, name = "  Wind down ") }
        editor.save("Chat")
        runCurrent()
        val saved = rules.snapshot().single() as Schedule
        assertEquals("Wind down", saved.name)
        assertEquals(1350 to 420, saved.startMinuteOfDay to saved.endMinuteOfDay)
    }

    @Test
    fun `two taps save once`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var writes = 0
        val slow = object : RuleRepository by rules {
            override suspend fun upsert(rule: Rule) {
                writes++
                gate.await()
            }
        }
        val editor = editor(RuleKind.LIMIT, repository = slow)
        editor.edit { copy(apps = listOf(CHAT)) }
        editor.save("Chat")
        editor.save("Chat")
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        editor.save("Chat")
        runCurrent()
        assertEquals(1, writes)
    }

    @Test
    fun `a failed save keeps the draft and can be tried again`() = runTest {
        var broken = true
        val flaky = object : RuleRepository by rules {
            override suspend fun upsert(rule: Rule) = if (broken) error("disk full") else rules.upsert(rule)
        }
        val editor = editor(RuleKind.LIMIT, repository = flaky)
        editor.edit { copy(apps = listOf(CHAT), minutes = 25) }
        editor.save("Chat")
        runCurrent()
        assertTrue(editor.state.value.saveFailed)
        assertEquals(25, editor.state.value.draft?.minutes)

        broken = false
        editor.save("Chat")
        runCurrent()
        assertEquals(25, (rules.snapshot().single() as DailyLimit).minutesPerDay)
    }

    @Test
    fun `the draft survives a new process`() = runTest {
        val handle = SavedStateHandle()
        val first = editor(RuleKind.LIMIT, saved = handle)
        first.edit { copy(name = "Evening", apps = listOf(CHAT, VIDEO), minutes = 15) }
        assertEquals(first.state.value.draft, editor(RuleKind.LIMIT, saved = handle).state.value.draft)
    }

    @Test
    fun `picked apps are taken once, and only after the picker was opened`() = runTest {
        val editor = editor(RuleKind.LIMIT)
        editor.applyPicked(listOf(VIDEO))
        assertEquals(emptyList<Any>(), editor.state.value.draft?.apps)
        editor.expectApps()
        editor.applyPicked(listOf(CHAT))
        editor.applyPicked(listOf(VIDEO))
        assertEquals(listOf(CHAT), editor.state.value.draft?.apps)
    }

    @Test
    fun `editing keeps the identity of the rule, deleting removes it`() = runTest {
        val limit = DailyLimit("Chat", listOf(CHAT), 30, enabled = false)
        rules.upsert(limit)
        val editor = editor(RuleKind.LIMIT, limit.id)
        assertNull(editor.state.value.draft)
        runCurrent()
        editor.edit { copy(minutes = 45) }
        editor.save("x")
        runCurrent()
        assertEquals(limit.copy(minutesPerDay = 45), rules.snapshot().single())

        val again = editor(RuleKind.LIMIT, limit.id)
        runCurrent()
        again.delete()
        runCurrent()
        assertEquals(emptyList<Rule>(), rules.snapshot())
        val gone = editor(RuleKind.LIMIT, limit.id)
        runCurrent()
        assertTrue(gone.state.value.finished)
    }

    private fun separate(vararg apps: AppRef, saved: SavedStateHandle = SavedStateHandle()) =
        RuleEditorViewModel(RuleKind.LIMIT, null, rules, saved, apps.toList(), together = false)

    @Test
    fun `separate asks app by app in the picked order and saves at the end`() = runTest {
        val editor = separate(VIDEO, CHAT)
        assertEquals(listOf(VIDEO), editor.state.value.draft?.apps)
        assertEquals(CHAT, editor.state.value.next)
        editor.edit { copy(minutes = 20, days = setOf(1)) }
        editor.save("")
        runCurrent()
        assertEquals("nothing is saved half way", emptyList<Rule>(), rules.snapshot())
        assertEquals(listOf(CHAT), editor.state.value.draft?.apps)
        assertEquals("the days come along", setOf(1), editor.state.value.draft?.days)
        editor.edit { copy(minutes = 45) }
        editor.save("")
        runCurrent()
        assertTrue(editor.state.value.finished)
        assertEquals(listOf("Video" to 20, "Chat" to 45), rules.snapshot().map { it.name to (it as DailyLimit).minutesPerDay })
    }

    @Test
    fun `back goes to the app before and keeps the numbers, also in a new process`() = runTest {
        val handle = SavedStateHandle()
        val editor = separate(VIDEO, CHAT, saved = handle)
        editor.edit { copy(minutes = 20) }
        editor.save("")
        editor.edit { copy(minutes = 45) }
        val again = separate(VIDEO, CHAT, saved = handle)
        assertEquals(1 to 45, again.state.value.at to again.state.value.draft?.minutes)
        assertTrue(again.back())
        assertEquals(20, again.state.value.draft?.minutes)
        assertFalse("from the first app it leaves", again.back())
    }

    @Test
    fun `same for the others leaves the ones before alone`() = runTest {
        val third = AppRef("com.example.third", "Third")
        val editor = separate(VIDEO, CHAT, third)
        editor.edit { copy(minutes = 20) }
        editor.save("")
        editor.edit { copy(minutes = 45) }
        editor.saveForRest()
        runCurrent()
        assertEquals(listOf(20, 45, 45), rules.snapshot().map { (it as DailyLimit).minutesPerDay })
    }

    @Test
    fun `turning one total off makes a limit per app`() = runTest {
        val limit = DailyLimit("Fun", listOf(CHAT, VIDEO), 30, shared = true)
        rules.upsert(limit)
        val editor = editor(RuleKind.LIMIT, limit.id)
        runCurrent()
        editor.edit { copy(shared = false) }
        editor.save("Fun")
        runCurrent()
        assertEquals(limit.copy(shared = false).perApp().toSet(), rules.snapshot().toSet())
    }
}
