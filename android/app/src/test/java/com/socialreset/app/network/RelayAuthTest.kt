package com.socialreset.app.network

import com.socialreset.app.core.time.FakeTimeSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class RelayAuthTest {
    private val time = FakeTimeSource()
    private var registrations = 0
    private var lifetime = 300L
    private val auth = RelayAuth(time) {
        registrations++
        ApiClient.DeviceRegistration("me", "token-$registrations", time.wallClockSeconds() + lifetime)
    }

    @Test
    fun `a token is reused and replaced before it runs out`() = runTest {
        assertEquals("token-1", auth.token())
        time.advance(200)
        assertEquals("token-1", auth.token())
        time.advance(90)
        assertEquals("token-2", auth.token())
    }

    @Test
    fun `a wrong wall clock neither keeps a dead token nor asks for one every time`() = runTest {
        lifetime = 1_000_000
        auth.token()
        time.advance(271)
        assertEquals("token-2", auth.token())
        lifetime = -5_000
        time.advance(271)
        assertEquals("token-3", auth.token())
        assertEquals("token-3", auth.token())
    }

    @Test
    fun `a 401 is retried once with a new token`() = runTest {
        val used = mutableListOf<String>()
        val result = auth.call { token ->
            used += token
            if (token == "token-1") throw ApiClient.ApiException(401, "expired")
            "ok"
        }
        assertEquals("ok" to listOf("token-1", "token-2"), result to used)
    }

    @Test
    fun `a second 401 and other errors are passed on`() = runTest {
        for ((status, expected) in listOf(401 to 2, 403 to 1)) {
            var calls = 0
            try {
                auth.call<Unit> { calls++; throw ApiClient.ApiException(status, "no") }
                fail()
            } catch (e: ApiClient.ApiException) {
                assertEquals(status to expected, e.statusCode to calls)
            }
        }
    }

    @Test
    fun `only errors that can pass are retried`() = runTest {
        suspend fun attempts(error: Exception): Int {
            var calls = 0
            runCatching { RetryPolicy(maxAttempts = 3).run<Unit> { calls++; throw error } }
            return calls
        }
        assertEquals(3, attempts(IOException("reset")))
        assertEquals(3, attempts(ApiClient.ApiException(429, "")))
        assertEquals(3, attempts(ApiClient.ApiException(503, "")))
        assertEquals(1, attempts(ApiClient.ApiException(400, "")))
        assertEquals(1, attempts(ApiClient.ApiException(401, "")))
        assertEquals(1, attempts(IllegalStateException()))
    }
}
