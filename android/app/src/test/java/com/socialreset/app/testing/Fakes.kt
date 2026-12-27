package com.socialreset.app.testing

import androidx.room.Room
import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.crypto.B64
import com.socialreset.app.crypto.InMemorySignatureService
import com.socialreset.app.data.db.AppDatabase
import com.socialreset.app.network.ApiClient
import com.socialreset.app.network.RelayAuth
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.Rule
import com.socialreset.app.rules.RuleRepository
import com.socialreset.app.usage.UsageRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import org.robolectric.RuntimeEnvironment
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

val UTC: ZoneId = ZoneId.of("UTC")
val CHAT = AppRef("com.example.chat", "Chat")
val VIDEO = AppRef("com.example.video", "Video")

fun epoch(local: String, zone: ZoneId = UTC): Long = LocalDateTime.parse(local).atZone(zone).toEpochSecond()

/** Runs every query on the calling thread, so tests are deterministic. */
fun testDatabase(): AppDatabase =
    Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()

fun testSigner(): InMemorySignatureService {
    val generator = KeyPairGenerator.getInstance("EC")
    generator.initialize(ECGenParameterSpec("secp256r1"))
    val pair = generator.generateKeyPair()
    return InMemorySignatureService(pair.private, B64.encode(pair.public.encoded))
}

fun testAuth(time: TimeSource = FakeTimeSource()) = RelayAuth(time) {
    ApiClient.DeviceRegistration("local", "token", time.wallClockSeconds() + 300)
}

/** Wall clock and monotonic clock that move with the test's virtual time. */
class VirtualTimeSource(private val scope: TestScope, private val startSeconds: Long) : TimeSource {
    override fun wallClockSeconds() = startSeconds + scope.currentTime / 1000
    override fun elapsedRealtimeMillis() = scope.currentTime
    override fun bootId() = "boot"
}

class FakeRules(vararg rules: Rule) : RuleRepository {
    private val state = MutableStateFlow(rules.toList())
    override fun observe() = state
    override fun snapshot() = state.value
    override suspend fun upsert(rule: Rule) { state.value = state.value.filterNot { it.id == rule.id } + rule }
    override suspend fun remove(id: String) { state.value = state.value.filterNot { it.id == id } }
}

class FakeUsage(var today: Map<String, Long> = emptyMap(), var days: Map<LocalDate, Map<String, Long>> = emptyMap()) : UsageRepository {
    override fun hasAccess() = true
    override suspend fun onScreen(): List<String> = emptyList()
    override suspend fun todaySeconds() = today
    override suspend fun dailySeconds(from: LocalDate, toInclusive: LocalDate) = days.filterKeys { it in from..toInclusive }
}
