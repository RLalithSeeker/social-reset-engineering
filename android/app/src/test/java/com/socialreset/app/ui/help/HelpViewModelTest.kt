package com.socialreset.app.ui.help

import com.socialreset.app.backup.Backup
import com.socialreset.app.keeper.KeeperProfile
import com.socialreset.app.keeper.KeeperRepository
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.FakeRules
import com.socialreset.app.ui.MainDispatcherRule
import io.mockk.every
import io.mockk.mockk
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HelpViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val limit = DailyLimit("Chat", listOf(CHAT), 30)
    private val rules = FakeRules(limit)
    private val keeper = mockk<KeeperRepository>(relaxed = true) { every { profile } returns MutableStateFlow(KeeperProfile()) }
    private var offline = false
    private val done = mutableListOf<String>()

    private fun TestScope.viewModel(rules: FakeRules = this@HelpViewModelTest.rules) = HelpViewModel(
        rules, keeper,
        forgetOnRelay = { if (offline) throw IOException("offline"); done += "relay" },
        wipe = { done += "phone" },
        io = StandardTestDispatcher(testScheduler),
    )

    @Test
    fun `a saved backup can be used on another phone`() = runTest {
        val file = ByteArrayOutputStream()
        val here = viewModel()
        here.save { file }
        runCurrent()
        assertEquals(HelpNews.Saved, here.state.value.news)

        val otherRules = FakeRules()
        val there = viewModel(otherRules)
        there.restore { file.toByteArray().inputStream() }
        runCurrent()
        assertEquals(HelpNews.Restored(1), there.state.value.news)
        assertEquals(listOf("Chat"), otherRules.snapshot().map { it.name })
    }

    @Test
    fun `a wrong, huge or unreadable file changes nothing`() = runTest {
        val viewModel = viewModel()
        for (open in listOf({ "photo".byteInputStream() }, { ByteArray(Backup.MAX_BYTES + 1).inputStream() }, { null })) {
            viewModel.restore(open)
            runCurrent()
            assertEquals(HelpUiState(news = HelpNews.NotABackup), viewModel.state.value)
        }
        assertEquals(listOf(limit), rules.snapshot())
        viewModel.save { throw IOException("full") }
        runCurrent()
        assertEquals(HelpNews.SaveFailed, viewModel.state.value.news)
    }

    @Test
    fun `without the relay nothing is deleted, with it the relay comes first`() = runTest {
        offline = true
        val viewModel = viewModel()
        viewModel.deleteEverything()
        runCurrent()
        assertEquals(HelpNews.DeleteFailed, viewModel.state.value.news)
        assertEquals(emptyList<String>(), done)
        offline = false
        viewModel.deleteEverything()
        runCurrent()
        assertEquals(listOf("relay", "phone"), done)
        assertFalse(viewModel.state.value.busy)
    }
}
