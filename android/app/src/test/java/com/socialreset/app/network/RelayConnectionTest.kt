package com.socialreset.app.network

import com.socialreset.app.testing.testAuth
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.WebSocket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RelayConnectionTest {
    private val connectedAt = mutableListOf<Long>()
    private lateinit var listener: WebSocketClient.Listener
    private val socket = mockk<WebSocket>(relaxed = true) { every { send(any<String>()) } returns true }

    private fun TestScope.connection(): RelayConnection {
        val client = mockk<WebSocketClient>()
        every { client.connect(any(), any(), any()) } answers {
            connectedAt += currentTime
            listener = thirdArg()
            socket
        }
        return RelayConnection(client, testAuth(), { "me" }, backgroundScope, onEvent = {}, jitter = { 1.0 })
    }

    @Test
    fun `reconnects with growing pauses and starts over after a good connection`() = runTest {
        val connection = connection()
        connection.start()
        runCurrent()
        repeat(3) {
            listener.onFailure(Exception("down"))
            advanceTimeBy(8_001)
        }
        assertEquals(listOf(0L, 1_000L), connectedAt.take(2))
        assertEquals(4, connectedAt.size)

        listener.onConnected()
        runCurrent()
        assertTrue(connection.connected.value)
        advanceTimeBy(90_001) // one ping interval: it was a real connection
        verify { socket.send("ping") }
        val lost = currentTime
        listener.onClosed("bye")
        runCurrent()
        assertFalse(connection.connected.value)
        advanceTimeBy(1_001)
        assertEquals(lost + 1_000, connectedAt.last())
    }

    @Test
    fun `start while waiting retries at once and stop ends it`() = runTest {
        val connection = connection()
        connection.start()
        runCurrent()
        listener.onFailure(Exception("down"))
        runCurrent()
        connection.start()
        runCurrent()
        assertEquals(listOf(0L, 0L), connectedAt)
        connection.stop()
        listener.onFailure(Exception("down"))
        advanceTimeBy(120_000)
        assertEquals(2, connectedAt.size)
        verify { socket.cancel() }
    }

    @Test
    fun `a wake-up opens a new socket, unless the old one just brought something`() = runTest {
        val connection = connection()
        connection.start()
        runCurrent()
        listener.onConnected()
        val first = launch { connection.wake() }
        runCurrent()
        listener.onEvent(mockk(relaxed = true))
        advanceTimeBy(2_000)
        assertTrue(first.isCompleted)
        assertEquals(1, connectedAt.size)

        launch { connection.wake() }
        advanceTimeBy(2_000)
        assertEquals(2, connectedAt.size)
    }

    @Test
    fun `what arrived is confirmed at once, because the connection may end before the next ping`() = runTest {
        connection().start()
        runCurrent()
        listener.onConnected()
        repeat(3) { listener.onEvent(mockk(relaxed = true)) }
        runCurrent()
        verify(exactly = 1) { socket.send("ping") }
    }

    @Test
    fun `a wake-up without a connection starts one`() = runTest {
        connection().wake()
        runCurrent()
        assertEquals(1, connectedAt.size)
    }
}
