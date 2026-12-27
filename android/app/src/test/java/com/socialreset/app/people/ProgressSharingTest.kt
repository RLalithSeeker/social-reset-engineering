package com.socialreset.app.people

import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.crypto.CanonicalJson
import com.socialreset.app.data.repository.PeerRepository
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.focus.FocusPlan
import com.socialreset.app.insights.InsightsRepository
import com.socialreset.app.network.ApiClient
import com.socialreset.app.network.ProgressApi
import com.socialreset.app.network.RelayEvent
import com.socialreset.app.passes.PassManager
import com.socialreset.app.social.PeerStatus
import com.socialreset.app.social.TrustedPeer
import com.socialreset.app.testing.FakeUsage
import com.socialreset.app.testing.UTC
import com.socialreset.app.testing.testAuth
import com.socialreset.app.testing.testDatabase
import com.socialreset.app.testing.testSigner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class ProgressSharingTest {
    private val time = FakeTimeSource()

    /** The relay's table: (sender, recipient) to payload and signature. */
    private val table = mutableMapOf<Pair<String, String>, Pair<Map<String, Any?>, String>>()
    private var online = true

    private inner class Phone(val id: String) : ProgressApi {
        val db = testDatabase()
        val signer = testSigner()
        val peers = PeerRepository(db.trustedPeerDao())
        val focus = FocusManager(db.focusDao(), time)
        private val insights = InsightsRepository(
            FakeUsage(), db.journalDao(), db.focusDao(), PassManager(db.passDao(), time), time, { UTC },
        )
        val sharing = ProgressSharing(
            { id }, signer, this, testAuth(time), peers, db.peerProgressDao(), db.keeperDao(), insights, time,
            CoroutineScope(Dispatchers.Unconfined), { UTC },
        )

        suspend fun trust(other: Phone) =
            peers.upsertPinned(TrustedPeer(other.id, other.id, other.signer.publicKey(), "F", 0, PeerStatus.ACTIVE, 1))

        override suspend fun putProgress(bearerToken: String, recipientDeviceId: String, payload: Map<String, Any?>, signature: String) {
            if (!online) throw IOException()
            // Through JSON, as on the wire.
            table[id to recipientDeviceId] =
                RelayEvent.toMap(Json.parseToJsonElement(CanonicalJson.encode(payload)).jsonObject) to signature
        }

        override suspend fun getProgress(bearerToken: String): List<ApiClient.ProgressItem> =
            table.filterKeys { it.second == id }.map { (key, value) -> ApiClient.ProgressItem(key.first, value.first, value.second) }

        override suspend fun deleteProgress(bearerToken: String) {
            if (!online) throw IOException()
            table.keys.removeAll { it.first == id }
        }
    }

    private val me = Phone("me")
    private val ana = Phone("ana")

    private suspend fun pairAndFocus() {
        me.trust(ana)
        ana.trust(me)
        ana.focus.start("Study", FocusPlan.Regular(10), emptyList())
        time.advance(600)
        ana.focus.settle()
    }

    @Test
    fun `nothing is shared until it is switched on`() = runTest {
        pairAndFocus()
        ana.sharing.sync()
        assertTrue(table.isEmpty())
        ana.sharing.setEnabled(true)
        assertTrue(ana.sharing.enabled.value)
        assertTrue(me.sharing.sync() is Outcome.Ok)
        val progress = me.sharing.peers.first().single()
        assertEquals(Triple("ana", 1, 600L), Triple(progress.peerDeviceId, progress.sessions, progress.focusSeconds))
        assertFalse(table.values.single().first.keys.any { it.contains("screen", true) || it.contains("total", true) })
    }

    @Test
    fun `tampered, replayed or misaddressed progress is dropped`() = runTest {
        pairAndFocus()
        ana.sharing.setEnabled(true)
        val key = "ana" to "me"
        val (payload, signature) = table.getValue(key)

        table[key] = (payload + ("sessions" to 99L)) to signature
        me.sharing.sync()
        assertEquals(emptyList<PeerProgress>(), me.sharing.peers.first())

        val elsewhere = payload + ("recipientDeviceId" to "bob")
        table[key] = elsewhere to ana.signer.sign(elsewhere)
        me.sharing.sync()
        assertEquals(emptyList<PeerProgress>(), me.sharing.peers.first())

        val newer = payload + ("sessions" to 2L) + ("updatedAt" to time.wallSeconds + 10)
        table[key] = newer to ana.signer.sign(newer)
        me.sharing.sync()
        table[key] = payload to signature
        me.sharing.sync()
        assertEquals(2, me.sharing.peers.first().single().sessions)
    }

    @Test
    fun `switching off removes the data, later if the relay is away`() = runTest {
        pairAndFocus()
        ana.sharing.setEnabled(true)
        online = false
        ana.sharing.setEnabled(false)
        assertEquals(1, table.size)
        online = true
        ana.sharing.sync()
        assertTrue(table.isEmpty())
    }

    @Test
    fun `a revoked peer disappears from the list`() = runTest {
        pairAndFocus()
        ana.sharing.setEnabled(true)
        me.sharing.sync()
        me.peers.revoke("ana")
        assertEquals(emptyList<PeerProgress>(), me.sharing.peers.first())
    }
}
