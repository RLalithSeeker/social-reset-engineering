package com.socialreset.app.ui.limits

import androidx.lifecycle.SavedStateHandle
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppPickerViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val zebra = AppRef("z", "Zebra")
    private val apple = AppRef("a", "apple")
    private val chat = AppRef("c", "Chat")
    private val video = AppRef("v", "Video")

    @Test
    fun `chosen apps come first, then the most used, then unused ones by name`() = runTest {
        val viewModel = AppPickerViewModel(
            initial = listOf(zebra),
            saved = SavedStateHandle(),
            installedApps = { listOf(video, chat, apple, zebra) },
            averages = { mapOf("v" to 600L) },
        )
        runCurrent()
        assertFalse(viewModel.state.value.failed)
        assertEquals(listOf(zebra, video, apple, chat), viewModel.state.value.apps.map { it.app })
    }

    @Test
    fun `a failed listing can be tried again`() = runTest {
        var broken = true
        val viewModel = AppPickerViewModel(
            initial = emptyList(),
            saved = SavedStateHandle(),
            installedApps = { if (broken) error("not now") else listOf(chat) },
            averages = { emptyMap() },
        )
        runCurrent()
        assertTrue(viewModel.state.value.failed)
        broken = false
        viewModel.load()
        runCurrent()
        assertFalse(viewModel.state.value.failed)
        assertEquals(listOf(chat), viewModel.state.value.apps.map { it.app })
    }
}
