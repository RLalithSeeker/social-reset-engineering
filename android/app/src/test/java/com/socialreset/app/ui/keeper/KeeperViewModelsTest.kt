package com.socialreset.app.ui.keeper

import androidx.lifecycle.SavedStateHandle
import com.socialreset.app.keeper.KeeperProfile
import com.socialreset.app.keeper.KeeperRepository
import com.socialreset.app.keeper.MemoryNote
import com.socialreset.app.keeper.Personality
import com.socialreset.app.ui.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeeperViewModelsTest {
    @get:Rule
    val main = MainDispatcherRule()

    private class FakeKeeper : KeeperRepository {
        override val profile = MutableStateFlow(KeeperProfile())
        override val notes = MutableStateFlow(emptyList<MemoryNote>())
        var broken = false
        override suspend fun save(profile: KeeperProfile) {
            if (broken) error("disk full")
            this.profile.value = profile
        }
        override suspend fun addNote(text: String) = Unit
        override suspend fun deleteNote(id: Long) = Unit
        override suspend fun clearNotes() = Unit
    }

    private val keeper = FakeKeeper()

    @Test
    fun `quick changes do not undo each other`() = runTest {
        val viewModel = KeeperViewModel(keeper)
        viewModel.setPersonality(Personality.BLUNT)
        viewModel.setStrictness(5)
        viewModel.rename("Ravi")
        viewModel.setCloud(false)
        runCurrent()
        assertEquals(KeeperProfile("Ravi", Personality.BLUNT, 5, cloud = false), keeper.profile.value)
    }

    @Test
    fun `instructions keep the draft over a failed save and a new process`() = runTest {
        val saved = SavedStateHandle()
        val viewModel = InstructionsViewModel(keeper, saved)
        runCurrent()
        viewModel.setGoals("Finish the thesis")
        keeper.broken = true
        viewModel.save()
        runCurrent()
        assertTrue(viewModel.state.value.failed)

        keeper.broken = false
        val again = InstructionsViewModel(keeper, saved)
        runCurrent()
        assertEquals("Finish the thesis", again.state.value.goals)
        again.save()
        runCurrent()
        assertTrue(again.state.value.finished)
        assertEquals("Finish the thesis", keeper.profile.value.goals)
    }
}
