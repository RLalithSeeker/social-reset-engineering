package com.socialreset.app.social

import com.socialreset.app.core.model.ResetType
import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.result.RejectionReason
import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.data.repository.PeerRepository
import com.socialreset.app.data.repository.SessionRepository
import com.socialreset.app.network.ApiClient
import com.socialreset.app.network.RelayEvent
import com.socialreset.app.network.ResetRelayApi
import com.socialreset.app.passes.PassManager
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.BlockCause
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.UTC
import com.socialreset.app.testing.VIDEO
import com.socialreset.app.testing.testAuth
import com.socialreset.app.testing.testDatabase
import com.socialreset.app.testing.testSigner
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/** Two phones with real databases and keys, joined by an in-memory relay that stores and forwards. */
@RunWith(RobolectricTestRunner::class)
class ResetFlowTest {
    private val time = FakeTimeSource()
    private var online = true

    private inner class Phone(val id: String) : ResetRelayApi, ResetCoordinator.Listener {
        val db = testDatabase()
        val signer = testSigner()
        val peers = PeerRepository(db.trustedPeerDao())
        val sessions = SessionRepository(db.resetSessionDao())
        val passes = PassManager(db.passDao(), time)
        val sent = mutableListOf<RelayEvent>()
        val heard = mutableListOf<String>()
        val coordinator = ResetCoordinator({ id }, signer, testAuth(time), this, peers, sessions, passes, time, this, yesPerDay = { 2 }, zone = { UTC })

        suspend fun trust(other: Phone) =
            peers.upsertPinned(TrustedPeer(other.id, other.id, other.signer.publicKey(), "F", 0, PeerStatus.ACTIVE, 1))

        suspend fun receive(events: List<RelayEvent>) =
            events.toList().map { coordinator.handleInbound(RelayEvent.parse(it.toRequestBody())!!) }

        override fun onIncomingRequest(session: ResetSession, from: TrustedPeer) {
            heard += "request ${session.appLabel} ${session.requestedSeconds}"
        }

        override fun onAnswered(session: ResetSession, from: TrustedPeer, granted: Boolean) {
            heard += "answer $granted"
        }

        override suspend fun createResetSession(
            bearerToken: String, sessionId: String, requesterDeviceId: String, peerDeviceId: String,
            blockedPackage: String, resetType: ResetType, ttlSeconds: Int?, requestId: String,
        ): ApiClient.ResetSessionStatus {
            if (!online) throw IOException("offline")
            return ApiClient.ResetSessionStatus(
                sessionId, requesterDeviceId, peerDeviceId, blockedPackage, resetType, time.wallClockSeconds() + ttlSeconds!!, "ACTIVE",
            )
        }

        override suspend fun relayEvent(bearerToken: String, event: RelayEvent, requestId: String): ApiClient.RelayStatus {
            if (!online) throw IOException("offline")
            sent += event
            return ApiClient.RelayStatus(event.eventId, "relayed")
        }
    }

    private val me = Phone("me")
    private val ana = Phone("ana")
    private val cause = BlockCause.LimitReached(DailyLimit("Chat", listOf(CHAT), 30), 1800)

    private suspend fun ask(): String {
        me.trust(ana)
        ana.trust(me)
        val session = (me.coordinator.requestReset("ana", CHAT, cause, minutes = 20) as Outcome.Ok).value
        ana.receive(me.sent)
        return session.sessionId
    }

    private fun reason(outcome: Outcome<*>) = (outcome as Outcome.Rejected).reason

    @Test
    fun `an accepted request opens the app for the granted time`() = runTest {
        val id = ask()
        assertEquals(listOf("request Chat 1200"), ana.heard)
        assertEquals(id, ana.coordinator.incoming.first().single().sessionId)
        assertTrue(ana.coordinator.acceptRequest(id, grantSeconds = 1200) is Outcome.Ok)
        assertEquals(emptyList<ResetSession>(), ana.coordinator.incoming.first())
        me.receive(ana.sent)
        val pass = me.passes.activeFor(CHAT.packageName)!!
        assertEquals(1200L, pass.expiresAt - pass.issuedAt)
        assertEquals(listOf("answer true"), me.heard)
        // The relay delivers its backlog again after a reconnect.
        assertTrue(me.receive(ana.sent).all { it is Outcome.Rejected })
        assertEquals(1, me.passes.active().size)
    }

    @Test
    fun `acceptance and grant that arrive together both count`() = runTest {
        ana.coordinator.acceptRequest(ask())
        ana.sent.map { event -> async { me.coordinator.handleInbound(event) } }.awaitAll()
        assertNotNull(me.passes.activeFor(CHAT.packageName))
    }

    @Test
    fun `a declined request opens nothing and says so`() = runTest {
        val id = ask()
        assertTrue(ana.coordinator.declineRequest(id) is Outcome.Ok)
        me.receive(ana.sent)
        assertNull(me.passes.activeFor(CHAT.packageName))
        assertEquals(listOf("answer false"), me.heard)
        assertEquals("declined", me.sessions.byId(id)!!.failureReason)
        assertTrue(ana.coordinator.acceptRequest(id) is Outcome.Rejected)
    }

    @Test
    fun `a request nobody answers expires on both sides`() = runTest {
        val id = ask()
        time.advance(30 * 60)
        assertTrue(ana.coordinator.acceptRequest(id) is Outcome.Rejected)
        listOf(me, ana).forEach {
            it.coordinator.expireStale()
            assertEquals("expired", it.sessions.byId(id)!!.failureReason)
            assertEquals(emptyList<ResetSession>(), it.sessions.open())
        }
    }

    @Test
    fun `a request that waited too long at the relay is not shown`() = runTest {
        me.trust(ana)
        ana.trust(me)
        me.coordinator.requestReset("ana", CHAT, cause, 10)
        time.advance(3600)
        assertTrue(ana.receive(me.sent).single() is Outcome.Rejected)
        assertEquals(emptyList<String>(), ana.heard)
    }

    @Test
    fun `a revoked peer can neither ask nor open anything`() = runTest {
        val id = ask()
        ana.coordinator.acceptRequest(id)
        me.coordinator.revokePeer("ana")
        assertTrue(me.receive(ana.sent).all { it is Outcome.Rejected })
        assertNull(me.passes.activeFor(CHAT.packageName))
        assertEquals(RejectionReason.PEER_REVOKED, reason(me.coordinator.requestReset("ana", CHAT, cause, 10)))
        ana.receive(me.sent.takeLast(1))
        assertEquals(PeerStatus.REVOKED, ana.peers.byId("me")!!.status)
    }

    @Test
    fun `the one who asked cannot answer for the other`() = runTest {
        val id = ask()
        assertTrue(me.coordinator.acceptRequest(id) is Outcome.Rejected)
        ana.coordinator.acceptRequest(id)
        // Ana's own signed answer, readdressed to look like it came from the one who asked.
        val forged = ana.sent.first().copy(senderDeviceId = "me", recipientDeviceId = "ana")
        assertTrue(ana.coordinator.handleInbound(forged) is Outcome.Rejected)
    }

    @Test
    fun `without a connection the request fails cleanly and leaves nothing waiting`() = runTest {
        me.trust(ana)
        online = false
        assertEquals(RejectionReason.NETWORK, reason(me.coordinator.requestReset("ana", CHAT, cause, 10)))
        assertEquals(emptyList<ResetSession>(), me.coordinator.outgoing.first())
    }

    @Test
    fun `a changed key is not accepted for a known peer`() = runTest {
        me.trust(ana)
        val pinned = me.peers.byId("ana")!!
        assertEquals(false, me.peers.upsertPinned(pinned.copy(publicKey = "other")))
        assertEquals(pinned.publicKey, me.peers.byId("ana")!!.publicKey)
    }

    private suspend fun askFor(app: AppRef, whom: String = "ana") = me.coordinator.requestReset(whom, app, cause, 10)

    private suspend fun yes() {
        val session = (askFor(CHAT) as Outcome.Ok).value
        ana.receive(me.sent.takeLast(1))
        ana.coordinator.acceptRequest(session.sessionId)
        me.receive(ana.sent)
    }

    @Test
    fun `all friends together open only so much a day`() = runTest {
        val ben = Phone("ben")
        me.trust(ana)
        me.trust(ben)
        ana.trust(me)
        repeat(2) { yes() }
        val stop = me.coordinator.whyNotAsk(VIDEO.packageName)!!
        assertEquals(NoAsking.Reason.SPENT, stop.reason)
        assertEquals("another friend does not help", RejectionReason.NOT_NOW, reason(askFor(VIDEO, "ben")))
        time.advance(stop.until - time.wallClockSeconds())
        assertNull("a new day", me.coordinator.whyNotAsk(VIDEO.packageName))
    }

    @Test
    fun `a no counts for everybody, for this app and for half an hour`() = runTest {
        val ben = Phone("ben")
        val id = ask()
        me.trust(ben)
        time.advance(20 * 60)
        ana.coordinator.declineRequest(id)
        me.receive(ana.sent)
        assertEquals(NoAsking.Reason.REFUSED, me.coordinator.whyNotAsk(CHAT.packageName)!!.reason)
        assertEquals(RejectionReason.NOT_NOW, reason(askFor(CHAT, "ben")))
        assertNull(me.coordinator.whyNotAsk(VIDEO.packageName))
        time.advance(29 * 60)
        assertNotNull(me.coordinator.whyNotAsk(CHAT.packageName))
        time.advance(60)
        assertNull(me.coordinator.whyNotAsk(CHAT.packageName))
    }

    @Test
    fun `asking the next one takes the first question back`() = runTest {
        val ben = Phone("ben")
        val id = ask()
        me.trust(ben)
        askFor(CHAT, "ben")
        assertEquals("ben", me.coordinator.outgoing.first().single().peerDeviceId)
        ana.coordinator.acceptRequest(id)
        me.receive(ana.sent)
        assertNull("too late to say yes", me.passes.activeFor(CHAT.packageName))
        ana.receive(me.sent.filter { it.recipientDeviceId == "ana" }.takeLast(1))
        assertEquals(emptyList<ResetSession>(), ana.coordinator.incoming.first())
    }

    @Test
    fun `friends are not asked all day long, and what was never sent does not count`() = runTest {
        me.trust(ana)
        online = false
        repeat(12) { askFor(CHAT) }
        online = true
        repeat(AskPolicy.ASKS_PER_DAY) { assertTrue(askFor(CHAT) is Outcome.Ok) }
        assertEquals(NoAsking.Reason.TOO_MANY, me.coordinator.whyNotAsk(CHAT.packageName)!!.reason)
    }
}
