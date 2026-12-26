package com.socialreset.app.ui.limits

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.AppContainer
import com.socialreset.app.core.logging.Log
import com.socialreset.app.insights.DaySummary
import com.socialreset.app.rules.AppRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

data class PickableApp(
    val app: AppRef,
    /** Null when Android has no reading for it. */
    val averageSeconds: Long?,
)

data class AppPickerUiState(
    val loading: Boolean = true,
    val failed: Boolean = false,
    val query: String = "",
    val apps: List<PickableApp> = emptyList(),
    val selected: List<AppRef> = emptyList(),
) {
    val matches: List<PickableApp>
        get() = query.trim().let { text -> if (text.isEmpty()) apps else apps.filter { it.app.label.contains(text, ignoreCase = true) } }

    fun isSelected(app: AppRef): Boolean = selected.any { it.packageName == app.packageName }
}

/** The apps on this phone, the already chosen ones first, then the most used ones. */
class AppPickerViewModel(
    initial: List<AppRef>,
    private val saved: SavedStateHandle,
    private val installedApps: suspend () -> List<AppRef>,
    private val averages: suspend () -> Map<String, Long>,
) : ViewModel() {
    private val onTop = initial
    private val _state = MutableStateFlow(
        AppPickerUiState(
            query = saved.get<String>(QUERY).orEmpty(),
            selected = saved.get<String>(SELECTED)
                ?.let { runCatching { Json.decodeFromString<List<AppRef>>(it) }.getOrNull() } ?: initial,
        )
    )
    val state: StateFlow<AppPickerUiState> = _state.asStateFlow()
    private var loading: Job? = null

    init {
        load()
    }

    fun load() {
        if (loading?.isActive == true) return
        _state.update { it.copy(loading = it.apps.isEmpty(), failed = false) }
        loading = viewModelScope.launch {
            try {
                val seconds = averages()
                val installed = installedApps()
                val top = onTop.map { it.packageName }.toSet()
                // A chosen app stays on the list after it was uninstalled, or it could not be removed.
                val rest = installed.filter { it.packageName !in top }
                    .sortedWith(compareByDescending<AppRef> { seconds[it.packageName] ?: 0 }.thenBy { it.label.lowercase() })
                val all = (onTop + rest).map { PickableApp(it, seconds[it.packageName]) }
                _state.update { it.copy(loading = false, apps = all) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Could not list the apps", e)
                _state.update { it.copy(loading = false, failed = it.apps.isEmpty()) }
            }
        }
    }

    fun search(query: String) {
        saved[QUERY] = query
        _state.update { it.copy(query = query) }
    }

    fun toggle(app: AppRef) {
        val now = _state.value
        val selected = if (now.isSelected(app)) now.selected.filterNot { it.packageName == app.packageName } else now.selected + app
        saved[SELECTED] = Json.encodeToString(selected)
        _state.update { it.copy(selected = selected) }
    }

    companion object {
        private const val QUERY = "query"
        private const val SELECTED = "selected"

        fun create(container: AppContainer, saved: SavedStateHandle, initial: List<AppRef>) = AppPickerViewModel(
            initial = initial,
            saved = saved,
            installedApps = {
                withContext(Dispatchers.IO) { container.packageCatalog.launchableApps().map { AppRef(it.packageName, it.label) } }
            },
            averages = {
                try {
                    val today = LocalDate.now()
                    averageSeconds(container.insightsRepository.days(today.minusDays(7), today.minusDays(1)))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The list is still useful in alphabetical order.
                    Log.w("Could not read last week", e)
                    emptyMap()
                }
            },
        )
    }
}

/** Per app and day, over the days that have a reading. Apps under a minute are left out. */
internal fun averageSeconds(days: List<DaySummary>): Map<String, Long> {
    val measured = days.filter { it.totalSeconds > 0 }
    if (measured.isEmpty()) return emptyMap()
    return measured.flatMap { it.byApp.entries }.groupBy({ it.key }, { it.value })
        .mapValues { it.value.sum() / measured.size }.filterValues { it >= 60 }
}
