package com.socialreset.app.ui.insights

import androidx.lifecycle.SavedStateHandle
import com.socialreset.app.insights.DaySummary
import com.socialreset.app.insights.InsightsRepository
import com.socialreset.app.ui.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.coroutines.EmptyCoroutineContext

@OptIn(ExperimentalCoroutinesApi::class)
class InsightsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val today = LocalDate.parse("2026-12-26")
    private var access = true
    private var broken = false
    private val used = mutableMapOf<LocalDate, Long>()
    private val repository = mockk<InsightsRepository> {
        coEvery { days(any(), any()) } coAnswers {
            if (broken) error("no database")
            val from = firstArg<LocalDate>()
            generateSequence(from) { it.plusDays(1) }.takeWhile { it <= secondArg<LocalDate>() }
                .map { DaySummary(it, used[it] ?: 0, emptyMap(), 0, 0, 0, 0, 0, 0, null) }.toList()
        }
    }

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) = InsightsViewModel(
        InsightsSource(repository, flowOf(emptyList()), { _, _ -> emptyList() }, { access }, { null }, { today }, { ZoneOffset.UTC }, EmptyCoroutineContext),
        saved,
    )

    @Test
    fun `one measured day is not a pattern`() = runTest {
        used[today] = 600
        val viewModel = viewModel()
        viewModel.load()
        runCurrent()
        assertEquals(InsightsContent.TooEarly(today.plusDays(7)), viewModel.state.value.content)
    }

    @Test
    fun `without access or with an error nothing looks like zero`() = runTest {
        access = false
        val viewModel = viewModel()
        viewModel.load()
        runCurrent()
        assertEquals(InsightsContent.NoAccess, viewModel.state.value.content)
        access = true
        broken = true
        viewModel.load()
        runCurrent()
        assertEquals(InsightsContent.Failed, viewModel.state.value.content)
    }

    @Test
    fun `paging stops where the numbers stop and survives a new process`() = runTest {
        used[today] = 600
        used[today.minusDays(7)] = 600
        val saved = SavedStateHandle()
        val viewModel = viewModel(saved)
        viewModel.next()
        viewModel.load()
        runCurrent()
        assertFalse(viewModel.state.value.canGoForward)
        assertTrue(viewModel.state.value.canGoBack)
        viewModel.previous()
        runCurrent()
        assertEquals(LocalDate.parse("2026-12-14"), viewModel.state.value.period.start)
        assertTrue(viewModel.state.value.canGoForward)
        assertFalse(viewModel.state.value.canGoBack)
        assertEquals(viewModel.state.value.period, viewModel(saved).state.value.period)
        viewModel.setKind(PeriodKind.MONTH)
        assertEquals(Period(PeriodKind.MONTH, LocalDate.parse("2026-12-01")), viewModel.state.value.period)
    }
}
