package com.socialreset.app.pairing

import com.socialreset.app.crypto.DeviceIdentityManager
import com.socialreset.app.crypto.KeyAgreementService
import com.socialreset.app.network.ApiClient
import com.socialreset.app.testing.testAuth
import com.socialreset.app.testing.testSigner
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PairingCoordinatorTest {
    /** Everything the relay was told. */
    private val relaySaw = mutableListOf<String>()
    private var creatorKey = ""
    private var joinerKey = ""
    private val alice = testSigner().publicKey()
    private val bob = testSigner().publicKey()

    private val relay = mockk<ApiClient> {
        coEvery { createPairingSession(any(), any(), any()) } answers {
            creatorKey = secondArg()
            ApiClient.PairingSession("sid", "relayCode", 1_000)
        }
        coEvery { joinPairingSession(any(), any(), any(), any(), any(), any(), any()) } answers {
            relaySaw += args.map { it.toString() }
            joinerKey = arg(5)
            status("alice", alice, creatorKey)
        }
        coEvery { completePairingSession(any(), any(), any()) } answers { status("bob", bob, joinerKey) }
    }

    private fun status(id: String, key: String, ephemeral: String) = mockk<ApiClient.PairingStatus> {
        every { sessionId } returns "sid"
        every { peerDeviceId } returns id
        every { peerDisplayName } returns id
        every { peerSigningPublicKey } returns key
        every { peerEphemeralPublicKey } returns ephemeral
    }

    private fun phone(id: String, key: String) = PairingCoordinator(
        mockk<DeviceIdentityManager> {
            every { deviceId } returns id
            every { publicKey() } returns key
        },
        KeyAgreementService(), relay, testAuth(), mockk(),
    )

    @Test
    fun `both phones show the same words and the relay never learns the secret`() = runTest {
        val a = phone("alice", alice)
        val created = a.createPairing()
        val b = phone("bob", bob).joinPairing(PairingInvite.parse(created.invite)!!)
        assertEquals(b.fingerprint, a.completeCreatedPairing(created.sessionId, created.code).fingerprint)
        val secret = created.code.substringAfter('.')
        assertEquals(22, secret.length)
        assertFalse(relaySaw.any { secret in it })
    }

    @Test
    fun `the words depend on the secret`() = runTest {
        val a = phone("alice", alice)
        val created = a.createPairing()
        val b = phone("bob", bob).joinPairing(PairingInvite("sid", "relayCode." + "A".repeat(22)))
        assertNotEquals(b.fingerprint, a.completeCreatedPairing(created.sessionId, created.code).fingerprint)
    }
}
