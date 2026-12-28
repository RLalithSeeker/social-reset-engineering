package com.socialreset.app.network

import com.socialreset.app.core.logging.Log
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Keeps one relay socket open: reconnects with growing pauses and pings so the relay does not hang up. */
class RelayConnection(
    private val client: WebSocketClient,
    private val auth: RelayAuth,
    private val deviceId: () -> String,
    private val scope: CoroutineScope,
    private val onEvent: suspend (RelayEvent) -> Unit,
    private val onConnected: suspend () -> Unit = {},
    private val initialBackoffMillis: Long = 1_000,
    private val maxBackoffMillis: Long = 60_000,
    private val pingMillis: Long = 90_000,
    private val jitter: () -> Double = { Random.nextDouble(0.8, 1.2) },
) {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private var job: Job? = null

    @Volatile
    private var eventsSeen = 0
    private val retryNow = Channel<Unit>(Channel.CONFLATED)

    /** Idempotent. When already running but waiting to retry, tries again at once. */
    @Synchronized
    fun start() {
        if (job?.isActive == true) {
            retryNow.trySend(Unit)
            return
        }
        job = scope.launch { run() }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
    }

    /** Google woke the phone because something waits. A socket from before the phone slept looks alive and is not. */
    suspend fun wake() {
        if (!_connected.value) return start()
        val before = eventsSeen
        delay(WAKE_GRACE_MILLIS)
        if (eventsSeen != before) return
        stop()
        start()
    }

    private sealed interface Signal {
        data object Open : Signal
        data class Event(val event: RelayEvent) : Signal
        data object Closed : Signal
    }

    private suspend fun run() {
        var backoff = initialBackoffMillis
        while (true) {
            val useful = try {
                session()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Relay connection failed", e)
                false
            }
            if (useful) {
                backoff = initialBackoffMillis
            } else {
                // Accepted and dropped at once is how the relay refuses a token.
                auth.invalidate()
            }
            while (retryNow.tryReceive().isSuccess) Unit
            withTimeoutOrNull((backoff * jitter()).toLong()) { retryNow.receive() }
            backoff = (backoff * 2).coerceAtMost(maxBackoffMillis)
        }
    }

    /** Runs one socket until it closes. True when it lived long enough to have been accepted. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun session(): Boolean {
        val signals = Channel<Signal>(Channel.UNLIMITED)
        val socket = client.connect(deviceId(), auth.token(), object : WebSocketClient.Listener {
            override fun onEvent(event: RelayEvent) { signals.trySend(Signal.Event(event)) }
            override fun onConnected() { signals.trySend(Signal.Open) }
            override fun onClosed(reason: String) { signals.trySend(Signal.Closed) }
            override fun onFailure(error: Throwable) { signals.trySend(Signal.Closed) }
        })
        var useful = false
        try {
            while (true) {
                when (val signal = withTimeoutOrNull(pingMillis) { signals.receive() }) {
                    null -> {
                        useful = useful || _connected.value
                        if (!socket.send("ping")) return useful
                    }
                    Signal.Open -> {
                        _connected.value = true
                        onConnected()
                    }
                    is Signal.Event -> {
                        useful = true
                        eventsSeen++
                        onEvent(signal.event)
                        // Tells the relay that they arrived. The next regular ping may never come: connections are short.
                        if (signals.isEmpty) socket.send("ping")
                    }
                    Signal.Closed -> return useful
                }
            }
        } finally {
            _connected.value = false
            socket.cancel()
        }
    }

    private companion object {
        const val WAKE_GRACE_MILLIS = 1_500L
    }
}
