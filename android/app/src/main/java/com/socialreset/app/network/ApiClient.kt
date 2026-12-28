package com.socialreset.app.network

import com.socialreset.app.core.model.Protocol
import com.socialreset.app.core.model.ResetType
import com.socialreset.app.crypto.CanonicalJson
import com.socialreset.app.crypto.SignatureService
import com.socialreset.app.keeper.Intent
import com.socialreset.app.keeper.KeeperReply
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.TimeUnit

interface ResetRelayApi {
    suspend fun createResetSession(
        bearerToken: String,
        sessionId: String,
        requesterDeviceId: String,
        peerDeviceId: String,
        blockedPackage: String,
        resetType: ResetType,
        ttlSeconds: Int? = null,
        requestId: String = UUID.randomUUID().toString(),
    ): ApiClient.ResetSessionStatus

    suspend fun relayEvent(
        bearerToken: String,
        event: RelayEvent,
        requestId: String = event.eventId,
    ): ApiClient.RelayStatus
}

interface KeeperApi {
    suspend fun keeperReply(bearerToken: String, body: Map<String, Any?>): KeeperReply
}

interface ProgressApi {
    suspend fun putProgress(bearerToken: String, recipientDeviceId: String, payload: Map<String, Any?>, signature: String)
    suspend fun getProgress(bearerToken: String): List<ApiClient.ProgressItem>
    suspend fun deleteProgress(bearerToken: String)
}

class ApiClient(
    private val baseUrl: String,
    private val httpClient: OkHttpClient = RelayHttp.client,
    private val retryPolicy: RetryPolicy = RetryPolicy(),
) : ResetRelayApi, KeeperApi, ProgressApi {
    data class ProgressItem(val senderDeviceId: String, val payload: Map<String, Any?>, val signature: String)

    private val keeperClient = httpClient.newBuilder().callTimeout(KEEPER_TIMEOUT_SECONDS, TimeUnit.SECONDS).build()

    data class DeviceRegistration(
        val deviceId: String,
        val accessToken: String,
        val expiresAtEpochSeconds: Long,
    )

    data class PairingSession(
        val sessionId: String,
        val code: String,
        val expiresAtEpochSeconds: Long,
    )

    data class PairingStatus(
        val sessionId: String,
        val status: String,
        val peerDeviceId: String? = null,
        val peerDisplayName: String? = null,
        val peerSigningPublicKey: String? = null,
        val peerEphemeralPublicKey: String? = null,
    )

    data class ResetSessionStatus(
        val sessionId: String,
        val requesterDeviceId: String,
        val peerDeviceId: String,
        val blockedPackage: String,
        val resetType: ResetType,
        val expiresAtEpochSeconds: Long,
        val state: String,
    )

    data class RelayStatus(
        val eventId: String,
        val status: String,
    )

    suspend fun registerDevice(
        deviceId: String,
        displayName: String,
        signer: SignatureService,
        timestampSeconds: Long,
    ): DeviceRegistration = retryPolicy.run {
        val publicKey = signer.publicKey()
        // Proves this phone holds the private key; the id and public key alone are not secret.
        val proof = mapOf(
            "kind" to "REGISTER",
            "v" to Protocol.VERSION,
            "deviceId" to deviceId,
            "signingPublicKey" to publicKey,
            "timestamp" to timestampSeconds,
        )
        val obj = postJson(
            path = "/v1/devices/register",
            bearerToken = null,
            body = mapOf(
                "deviceId" to deviceId,
                "protocolVersion" to Protocol.VERSION,
                "displayName" to displayName,
                "signingPublicKey" to publicKey,
                "timestamp" to timestampSeconds,
                "signature" to signer.sign(proof),
            )
        )
        DeviceRegistration(
            deviceId = obj.requireString("deviceId"),
            accessToken = obj.requireString("accessToken"),
            expiresAtEpochSeconds = obj.requireInstant("expiresAt"),
        )
    }

    suspend fun createPairingSession(
        bearerToken: String,
        creatorEphemeralPublicKey: String? = null,
        requestId: String = UUID.randomUUID().toString(),
    ): PairingSession = retryPolicy.run {
        val obj = postJson(
            path = "/v1/pairing/sessions",
            bearerToken = bearerToken,
            body = mapOf(
                "requestId" to requestId,
                "creatorEphemeralPublicKey" to creatorEphemeralPublicKey,
            ),
        )
        PairingSession(
            sessionId = obj.requireString("sessionId"),
            code = obj.requireString("code"),
            expiresAtEpochSeconds = obj.requireInstant("expiresAt"),
        )
    }

    suspend fun joinPairingSession(
        bearerToken: String,
        pairingSessionId: String,
        code: String,
        deviceId: String,
        signingPublicKey: String,
        ephemeralPublicKey: String,
        requestId: String = UUID.randomUUID().toString(),
    ): PairingStatus = retryPolicy.run {
        val obj = postJson(
            path = "/v1/pairing/sessions/${pairingSessionId.pathSegment()}/join",
            bearerToken = bearerToken,
            body = mapOf(
                "code" to code,
                "deviceId" to deviceId,
                "signingPublicKey" to signingPublicKey,
                "ephemeralPublicKey" to ephemeralPublicKey,
                "protocolVersion" to Protocol.VERSION,
                "requestId" to requestId,
            )
        )
        obj.toPairingStatus()
    }

    suspend fun completePairingSession(
        bearerToken: String,
        pairingSessionId: String,
        requestId: String = UUID.randomUUID().toString(),
    ): PairingStatus = retryPolicy.run {
        val obj = postJson(
            path = "/v1/pairing/sessions/${pairingSessionId.pathSegment()}/complete",
            bearerToken = bearerToken,
            body = mapOf("requestId" to requestId),
        )
        obj.toPairingStatus()
    }

    override suspend fun createResetSession(
        bearerToken: String,
        sessionId: String,
        requesterDeviceId: String,
        peerDeviceId: String,
        blockedPackage: String,
        resetType: ResetType,
        ttlSeconds: Int?,
        requestId: String,
    ): ResetSessionStatus = retryPolicy.run {
        val obj = postJson(
            path = "/v1/sessions",
            bearerToken = bearerToken,
            body = mapOf(
                "sessionId" to sessionId,
                "requestId" to requestId,
                "requesterDeviceId" to requesterDeviceId,
                "peerDeviceId" to peerDeviceId,
                "blockedPackage" to blockedPackage,
                "resetType" to resetType.name,
                "ttl_seconds" to ttlSeconds,
            )
        )
        obj.toResetSessionStatus()
    }

    override suspend fun relayEvent(
        bearerToken: String,
        event: RelayEvent,
        requestId: String,
    ): RelayStatus = retryPolicy.run {
        val obj = postRawJson(
            path = "/v1/sessions/${event.sessionId}/events",
            bearerToken = bearerToken,
            body = event.toRequestBody(requestId),
        )
        RelayStatus(
            eventId = obj.requireString("eventId"),
            status = obj.string("status") ?: "relayed",
        )
    }

    suspend fun getResetSession(
        bearerToken: String,
        sessionId: String,
    ): ResetSessionStatus = retryPolicy.run {
        getJson("/v1/sessions/$sessionId", bearerToken).toResetSessionStatus()
    }

    /** No retries: someone is waiting, and the phone has its own answer. */
    override suspend fun keeperReply(bearerToken: String, body: Map<String, Any?>): KeeperReply {
        val obj = executeJson(
            request("/v1/keeper/reply", bearerToken).post(CanonicalJson.encode(body).toRequestBody(JSON)).build(),
            keeperClient,
        )
        return KeeperReply(
            intent = Intent.entries.firstOrNull { it.name == obj.string("intent") },
            minutes = (obj["minutes"] as? JsonPrimitive)?.intOrNull,
            verdict = obj.string("verdict"),
            reply = obj.requireString("reply").filterNot { it.isISOControl() }.trim().take(MAX_REPLY),
            remember = obj.string("remember"),
        )
    }

    override suspend fun putProgress(
        bearerToken: String,
        recipientDeviceId: String,
        payload: Map<String, Any?>,
        signature: String,
    ) {
        val body = CanonicalJson.encode(mapOf("payload" to payload, "signature" to signature))
        retryPolicy.run {
            executeJson(request("/v1/progress/${recipientDeviceId.pathSegment()}", bearerToken).put(body.toRequestBody(JSON)).build())
        }
    }

    override suspend fun getProgress(bearerToken: String): List<ProgressItem> = retryPolicy.run {
        val items = getJson("/v1/progress", bearerToken)["items"] as? JsonArray
        items.orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            ProgressItem(
                senderDeviceId = item.string("senderDeviceId") ?: return@mapNotNull null,
                payload = (item["payload"] as? JsonObject)?.let(RelayEvent::toMap) ?: return@mapNotNull null,
                signature = item.string("signature") ?: return@mapNotNull null,
            )
        }
    }

    override suspend fun deleteProgress(bearerToken: String) {
        retryPolicy.run { executeJson(request("/v1/progress", bearerToken).delete().build()) }
    }

    /** Where Google can wake this phone when a request is waiting. */
    suspend fun putPushToken(bearerToken: String, token: String) {
        val body = CanonicalJson.encode(mapOf("token" to token))
        retryPolicy.run { executeJson(request("/v1/devices/me/push-token", bearerToken).put(body.toRequestBody(JSON)).build()) }
    }

    /** Everything the relay knows about this phone. */
    suspend fun deleteDevice(bearerToken: String) {
        retryPolicy.run { executeJson(request("/v1/devices/me", bearerToken).delete().build()) }
    }

    private suspend fun postJson(path: String, bearerToken: String?, body: Map<String, Any?>): JsonObject =
        postRawJson(path, bearerToken, CanonicalJson.encode(body))

    private suspend fun postRawJson(path: String, bearerToken: String?, body: String): JsonObject =
        executeJson(request(path, bearerToken).post(body.toRequestBody(JSON)).build())

    private suspend fun getJson(path: String, bearerToken: String): JsonObject =
        executeJson(request(path, bearerToken).get().build())

    private fun request(path: String, bearerToken: String?): Request.Builder =
        Request.Builder().url(baseUrl.trimEnd('/') + path).applyBearer(bearerToken)

    private suspend fun executeJson(request: Request, client: OkHttpClient = httpClient): JsonObject =
        // Interruptible, so that a caller who stops waiting really stops waiting.
        runInterruptible(Dispatchers.IO) {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw ApiException(response.code, body.take(200))
                if (body.isBlank()) return@use JsonObject(emptyMap())
                val parsed = try {
                    JSON_PARSER.parseToJsonElement(body)
                } catch (e: SerializationException) {
                    null
                }
                parsed as? JsonObject ?: throw ApiException(response.code, "response was not a JSON object")
            }
        }

    private fun String.pathSegment(): String = URLEncoder.encode(this, Charsets.UTF_8.name()).replace("+", "%20")

    private fun JsonObject.toResetSessionStatus(): ResetSessionStatus =
        ResetSessionStatus(
            sessionId = requireString("sessionId"),
            requesterDeviceId = requireString("requesterDeviceId"),
            peerDeviceId = requireString("peerDeviceId"),
            blockedPackage = requireString("blockedPackage"),
            resetType = ResetType.valueOf(requireString("resetType")),
            expiresAtEpochSeconds = requireInstant("expiresAt"),
            state = requireString("state"),
        )

    private fun JsonObject.toPairingStatus(): PairingStatus =
        PairingStatus(
            sessionId = requireString("sessionId"),
            status = requireString("status"),
            peerDeviceId = string("peerDeviceId"),
            peerDisplayName = string("peerDisplayName"),
            peerSigningPublicKey = string("peerSigningPublicKey"),
            peerEphemeralPublicKey = string("peerEphemeralPublicKey"),
        )

    private fun Request.Builder.applyBearer(token: String?): Request.Builder =
        if (token.isNullOrBlank()) this else header("Authorization", "Bearer $token")

    class ApiException(val statusCode: Int, message: String) : Exception("HTTP $statusCode: $message")

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        val JSON_PARSER = Json { ignoreUnknownKeys = true }
        const val MAX_REPLY = 280
        const val KEEPER_TIMEOUT_SECONDS = 10L
    }
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.requireString(key: String): String =
    string(key) ?: throw ApiClient.ApiException(200, "missing string field $key")

private fun JsonObject.requireInstant(key: String): Long =
    string(key)?.let { parseApiInstant(it).epochSecond }
        ?: (this[key] as? JsonPrimitive)?.longOrNull
        ?: (this[key] as? JsonPrimitive)?.intOrNull?.toLong()
        ?: throw ApiClient.ApiException(200, "missing timestamp field $key")

private fun parseApiInstant(value: String): Instant =
    runCatching { Instant.parse(value) }
        .getOrElse { LocalDateTime.parse(value).toInstant(ZoneOffset.UTC) }
