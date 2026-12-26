package com.socialreset.app.network

import com.socialreset.app.core.time.TimeSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The relay's access token. It lives five minutes, so it is fetched on demand, replaced
 * before it runs out, and replaced once more if the relay says 401 anyway.
 */
class RelayAuth(
    private val timeSource: TimeSource,
    private val register: suspend () -> ApiClient.DeviceRegistration,
) {
    private data class Token(val value: String, val refreshAtElapsedMillis: Long)

    private val mutex = Mutex()

    @Volatile
    private var token: Token? = null

    val hasToken: Boolean get() = token != null

    suspend fun token(): String = fresh(rejected = null)

    /** Runs [block] with a valid token and repeats it once with a new one after a 401. */
    suspend fun <T> call(block: suspend (token: String) -> T): T {
        val first = token()
        return try {
            block(first)
        } catch (e: ApiClient.ApiException) {
            if (e.statusCode != 401) throw e
            block(fresh(rejected = first))
        }
    }

    fun invalidate() {
        token = null
    }

    private suspend fun fresh(rejected: String?): String = mutex.withLock {
        val current = token
        if (current != null && current.value != rejected && timeSource.elapsedRealtimeMillis() < current.refreshAtElapsedMillis) {
            return@withLock current.value
        }
        val asked = timeSource.wallClockSeconds()
        val registration = register()
        // This phone's clock may be off, so the server's expiry is only trusted within bounds.
        val lifetime = (registration.expiresAtEpochSeconds - asked - MARGIN_SECONDS).coerceIn(MIN_SECONDS, MAX_SECONDS)
        token = Token(registration.accessToken, timeSource.elapsedRealtimeMillis() + lifetime * 1000)
        registration.accessToken
    }

    private companion object {
        const val MARGIN_SECONDS = 30L
        const val MIN_SECONDS = 60L
        const val MAX_SECONDS = 270L
    }
}
