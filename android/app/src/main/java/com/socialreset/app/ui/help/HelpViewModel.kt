package com.socialreset.app.ui.help

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.backup.Backup
import com.socialreset.app.core.logging.Log
import com.socialreset.app.keeper.KeeperRepository
import com.socialreset.app.rules.RuleRepository
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface HelpNews {
    data object Saved : HelpNews
    data object SaveFailed : HelpNews
    data class Restored(val rules: Int) : HelpNews
    data object NotABackup : HelpNews

    /** The relay could not be reached, so nothing at all was deleted. */
    data object DeleteFailed : HelpNews
}

data class HelpUiState(val busy: Boolean = false, val news: HelpNews? = null)

class HelpViewModel(
    private val rules: RuleRepository,
    private val keeper: KeeperRepository,
    /** Deletes what the relay knows, if it knows anything. Throws when it cannot. */
    private val forgetOnRelay: suspend () -> Unit,
    /** Empties the app and ends it. */
    private val wipe: () -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow(HelpUiState())
    val state: StateFlow<HelpUiState> = _state.asStateFlow()

    fun save(open: () -> OutputStream?) = work(HelpNews.SaveFailed) {
        val text = Backup.of(rules.observe().first(), keeper.profile.first()).toText()
        withContext(io) { open()!!.use { it.write(text.toByteArray()) } }
        HelpNews.Saved
    }

    fun restore(open: () -> InputStream?) = work(HelpNews.NotABackup) {
        val bytes = withContext(io) { open()!!.use { it.readUpTo(Backup.MAX_BYTES + 1) } }
        val backup = (if (bytes.size > Backup.MAX_BYTES) null else Backup.fromText(bytes.decodeToString()))
            ?: return@work HelpNews.NotABackup
        val new = backup.rulesToAdd(rules.observe().first())
        new.forEach { rules.upsert(it) }
        keeper.save(backup.applyTo(keeper.profile.first()))
        HelpNews.Restored(new.size)
    }

    fun deleteEverything() = work(HelpNews.DeleteFailed) {
        forgetOnRelay()
        wipe()
        null
    }

    fun newsSeen() = _state.update { it.copy(news = null) }

    private fun work(failed: HelpNews, block: suspend () -> HelpNews?) {
        if (_state.value.busy) return
        _state.value = HelpUiState(busy = true)
        viewModelScope.launch {
            val news = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Work of the help page failed", e)
                failed
            }
            _state.value = HelpUiState(news = news)
        }
    }

    private fun InputStream.readUpTo(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < limit) {
            val count = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (count < 0) break
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }
}
