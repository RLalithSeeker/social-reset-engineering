package com.socialreset.app.passes

import app.cash.turbine.test
import com.socialreset.app.core.model.ResetType
import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.result.RejectionReason
import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.social.UnlockGrant
import com.socialreset.app.testing.VirtualTimeSource
import com.socialreset.app.testing.testDatabase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PassManagerTest {
    private val time = FakeTimeSource(elapsedMillis = 50_000)
    private val dao = testDatabase().passDao()
    private val passes = PassManager(dao, time)

    private fun grant(id: String = "g", seconds: Long = 600) = UnlockGrant(
        grantId = id, sessionId = "s", targetDeviceId = "local", policyId = "p", packageName = "a",
        issuedAt = time.wallClockSeconds(), expiresAt = time.wallClockSeconds() + seconds, resetType = ResetType.FRIEND_ACCEPTED,
    )

    @Test
    fun `a keeper pass opens one app until it ends`() = runTest {
        passes.grantKeeper("a", 10)
        assertNull(passes.activeFor("b"))
        time.advance(599)
        assertNotNull(passes.activeFor("a"))
        time.advance(1)
        assertNull(passes.activeFor("a"))
    }

    @Test
    fun `turning the clock back does not make a pass longer`() = runTest {
        passes.grantKeeper("a", 10)
        time.advance(300)
        time.wallSeconds -= 86_400
        assertEquals(time.wallSeconds + 300, passes.activeFor("a")!!.expiresAt)
        time.advance(300)
        assertNull(passes.activeFor("a"))
    }

    @Test
    fun `a reboot ends keeper and peer passes but not an emergency pass`() = runTest {
        passes.grantKeeper("a", 30)
        passes.redeem(grant())
        val emergency = passes.startEmergency(60)
        time.reboot(downtimeSeconds = 60)
        assertEquals(listOf(emergency), passes.active())
        time.advance(3540)
        assertEquals(emptyList<Pass>(), passes.active())
    }

    @Test
    fun `a clock set before the start ends an emergency pass after a reboot`() = runTest {
        passes.startEmergency(30)
        time.reboot()
        time.wallSeconds -= 7200
        assertEquals(emptyList<Pass>(), passes.active())
    }

    @Test
    fun `a grant works once, also after the pass was ended`() = runTest {
        val pass = (passes.redeem(grant()) as Outcome.Ok).value
        assertEquals(PassSource.PEER, pass.source)
        passes.end(pass.id)
        assertNull(passes.activeFor("a"))
        assertEquals(RejectionReason.REPLAYED, (passes.redeem(grant()) as Outcome.Rejected).reason)
        assertEquals(RejectionReason.EXPIRED, (passes.redeem(grant("g2", seconds = 0)) as Outcome.Rejected).reason)
    }

    @Test
    fun `only the offered emergency lengths exist`() {
        assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { passes.startEmergency(10_000) } }
    }

    @Test
    fun `observers hear about the end of a pass`() = runTest {
        val passes = PassManager(testDatabase().passDao(), VirtualTimeSource(this, 1_770_000_000))
        passes.observeActive().test {
            assertEquals(emptyList<Pass>(), awaitItem())
            val pass = passes.grantKeeper("a", 5)
            assertEquals(listOf(pass), awaitItem())
            assertEquals(emptyList<Pass>(), awaitItem())
            assertEquals(300_000L, testScheduler.currentTime)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
