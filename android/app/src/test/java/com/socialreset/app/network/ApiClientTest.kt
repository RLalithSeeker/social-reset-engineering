package com.socialreset.app.network

import com.socialreset.app.crypto.CanonicalJson
import com.socialreset.app.crypto.SignatureService
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: ApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = ApiClient(server.url("/").toString(), retryPolicy = RetryPolicy(maxAttempts = 1))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun registerDeviceMatchesBackendShape() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"deviceId":"dev-1","accessToken":"token","expiresAt":"2026-09-06T10:00:00Z"}"""
                )
        )

        val result = client.registerDevice(
            deviceId = "dev-1",
            displayName = "Phone",
            signer = object : SignatureService {
                override fun sign(signedFields: Map<String, Any?>) = CanonicalJson.encode(signedFields).hashCode().toString()
                override fun publicKey() = "pub"
            },
            timestampSeconds = 1_770_000_000,
        )
        // The relay rebuilds these exact bytes in security.registration_message.
        val proof = """{"deviceId":"dev-1","kind":"REGISTER","signingPublicKey":"pub","timestamp":1770000000,"v":1}"""
        val request = server.takeRequest()

        assertEquals("/v1/devices/register", request.path)
        val sent = request.body.readUtf8()
        assertTrue(sent.contains(""""protocolVersion":1"""))
        assertTrue(sent.contains(""""signature":"${proof.hashCode()}""""))
        assertEquals("token", result.accessToken)
    }

    @Test
    fun createPairingUsesBearerToken() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody(
                    """{"sessionId":"pair-1","code":"ABCDEF12","expiresAt":"2026-09-06T10:00:00Z"}"""
                )
        )

        client.createPairingSession("secret-token", creatorEphemeralPublicKey = "eph", requestId = "req-1")
        val request = server.takeRequest()

        assertEquals("Bearer secret-token", request.getHeader("Authorization"))
        assertEquals("""{"creatorEphemeralPublicKey":"eph","requestId":"req-1"}""", request.body.readUtf8())
    }

    @Test
    fun createPairingAcceptsTimezoneLessBackendTimestampAsUtc() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody(
                    """{"sessionId":"pair-1","code":"ABCDEF12","expiresAt":"2026-09-06T10:00:00.355540"}"""
                )
        )

        val result = client.createPairingSession("secret-token", creatorEphemeralPublicKey = "eph")

        assertEquals(1788688800L, result.expiresAtEpochSeconds)
    }

    @Test
    fun joinPairingReadsPeerFields() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"sessionId":"pair-1","status":"joined","peerDeviceId":"dev-a","peerDisplayName":"A","peerSigningPublicKey":"sig","peerEphemeralPublicKey":"eph"}"""
                )
        )

        val result = client.joinPairingSession(
            bearerToken = "secret-token",
            pairingSessionId = "pair-1",
            code = "code",
            deviceId = "dev-b",
            signingPublicKey = "sig-b",
            ephemeralPublicKey = "eph-b",
            requestId = "join-1",
        )

        assertEquals("dev-a", result.peerDeviceId)
        assertEquals("sig", result.peerSigningPublicKey)
    }

    @Test
    fun pushTokenAndDeleteReachTheRoutesOfThePhoneItself() = runTest {
        repeat(2) { server.enqueue(MockResponse().setResponseCode(204)) }
        client.putPushToken("token", "abc")
        client.deleteDevice("token")
        val put = server.takeRequest()
        assertEquals("PUT /v1/devices/me/push-token", "${put.method} ${put.path}")
        assertEquals("""{"token":"abc"}""", put.body.readUtf8())
        val delete = server.takeRequest()
        assertEquals("DELETE /v1/devices/me", "${delete.method} ${delete.path}")
        assertEquals("Bearer token", delete.getHeader("Authorization"))
    }
}
