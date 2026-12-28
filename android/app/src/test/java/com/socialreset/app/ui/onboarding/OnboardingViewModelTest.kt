package com.socialreset.app.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.FakeRules
import com.socialreset.app.testing.VIDEO
import com.socialreset.app.ui.MainDispatcherRule
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val kept = mutableListOf<String>()
    private val saved = SavedStateHandle()

    private fun start(name: String = "") = OnboardingViewModel(mockk(), name, { kept += it }, saved)

    @Test
    fun `asks for a name before anything else and goes on only with one`() {
        val setup = start()
        setup.next()
        assertEquals(OnboardingStep.NAME, setup.state.value.step)

        setup.setName("   ")
        setup.saveName()
        assertEquals(OnboardingStep.NAME, setup.state.value.step)
        assertEquals(emptyList<String>(), kept)

        setup.setName(" Sam ")
        setup.saveName()
        assertEquals(OnboardingStep.APPS, setup.state.value.step)
        assertEquals(listOf("Sam"), kept)
    }

    @Test
    fun `a half typed name outlives the process, a known one is filled in`() {
        start().setName("Sa")
        assertEquals("Sa", start().state.value.name)
        assertEquals("Maya", OnboardingViewModel(mockk(), "Maya", {}, SavedStateHandle()).state.value.name)
    }

    private val rules = FakeRules()

    private fun atMinutes(vararg apps: AppRef, together: Boolean? = null) =
        OnboardingViewModel(rules, "Sam", {}, saved).apply {
            repeat(2) { next() }
            setApps(apps.toList())
            together?.let(::setTogether)
        }

    private fun limits() = rules.snapshot().map { it.name to (it as DailyLimit).minutesPerDay }

    @Test
    fun `one app is not asked about sharing`() = runTest {
        val setup = atMinutes(CHAT)
        assertEquals(OnboardingStep.MINUTES, setup.state.value.step)
        setup.setLimit("Chat")
        runCurrent()
        assertEquals(listOf("Chat" to 60), limits())
        assertEquals(OnboardingStep.PERMISSIONS, setup.state.value.step)
    }

    @Test
    fun `separate sets one after another, and another choice later replaces it`() = runTest {
        val setup = atMinutes(CHAT, VIDEO, together = false)
        setup.setMinutes(15)
        setup.setLimit("Both")
        assertEquals(listOf(VIDEO), setup.state.value.current)
        assertEquals("each has its own number", 60, setup.state.value.minutes)
        setup.back()
        assertEquals(15, setup.state.value.minutes)
        setup.setLimit("Both")
        setup.setLimit("Both")
        runCurrent()
        assertEquals(listOf("Chat" to 15, "Video" to 60), limits())

        repeat(3) { setup.back() }
        assertEquals(OnboardingStep.SHARE, setup.state.value.step)
        setup.setTogether(true)
        setup.setLimit("Both")
        runCurrent()
        assertEquals(listOf("Both" to 15), limits())
        assertEquals(true, (rules.snapshot().single() as DailyLimit).shared)
    }

    @Test
    fun `the place among the apps outlives the process`() = runTest {
        val setup = atMinutes(CHAT, VIDEO, together = false)
        setup.setMinutes(15)
        setup.setLimit("Both")
        val again = OnboardingViewModel(rules, "Sam", {}, saved).state.value
        assertEquals(OnboardingStep.MINUTES to listOf(VIDEO), again.step to again.current)
        assertEquals(15, again.minutesOf[CHAT.packageName])
    }
}
