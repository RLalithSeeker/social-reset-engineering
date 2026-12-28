package com.socialreset.app.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class OnboardingViewModelTest {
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
}
