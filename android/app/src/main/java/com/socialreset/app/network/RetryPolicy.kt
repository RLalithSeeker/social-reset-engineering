package com.socialreset.app.network

import kotlinx.coroutines.delay
import java.io.IOException

/** Repeats what can succeed on a second try: lost connections, 429 and 5xx. Everything else fails at once. */
class RetryPolicy(
    private val maxAttempts: Int = 3,
    private val initialDelayMillis: Long = 250,
    private val maxDelayMillis: Long = 2_000,
) {
    suspend fun <T> run(block: suspend () -> T): T {
        var delayMillis = initialDelayMillis
        repeat(maxAttempts - 1) {
            try {
                return block()
            } catch (e: Exception) {
                if (!e.isTransient()) throw e
            }
            delay(delayMillis)
            delayMillis = (delayMillis * 2).coerceAtMost(maxDelayMillis)
        }
        return block()
    }

    private fun Exception.isTransient(): Boolean = when (this) {
        is IOException -> true
        is ApiClient.ApiException -> statusCode == 429 || statusCode in 500..599
        else -> false
    }
}
