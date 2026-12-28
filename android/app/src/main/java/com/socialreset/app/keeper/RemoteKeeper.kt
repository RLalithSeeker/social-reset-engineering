package com.socialreset.app.keeper

import com.socialreset.app.core.logging.Log
import com.socialreset.app.network.KeeperApi
import com.socialreset.app.network.RelayAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** What the AI said. Everything in it is a suggestion except [intent], and that only picks a table row. */
data class KeeperReply(
    val intent: Intent?,
    val minutes: Int?,
    val verdict: String?,
    val reply: String,
    val remember: String?,
)

/** Exactly what leaves the phone. No usage numbers, no package names. */
data class KeeperPrompt(
    val talk: Boolean,
    val messages: List<ChatMessage>,
    val appLabel: String?,
    val cause: String?,
    val profile: KeeperProfile,
    val notes: List<String>,
    val capMinutes: Int,
    val localHour: Int,
) {
    fun toBody(): Map<String, Any?> = mapOf(
        "mode" to if (talk) "talk" else "check_in",
        "messages" to messages.filter { it.shareable }.takeLast(MAX_MESSAGES).map {
            mapOf("role" to if (it.fromUser) "user" else "keeper", "text" to it.text.take(ChatMessage.MAX_TEXT))
        },
        "app" to appLabel?.take(100),
        "cause" to cause,
        "name" to profile.name,
        "personality" to profile.personality.name,
        "strictness" to profile.strictness,
        "instructions" to profile.instructions,
        "goals" to profile.goals,
        "notes" to notes.take(MAX_NOTES).map { it.take(MemoryNote.MAX_TEXT) },
        "capMinutes" to capMinutes,
        "localHour" to localHour,
    )

    private companion object {
        const val MAX_MESSAGES = 14
        const val MAX_NOTES = 10
    }
}

/** The AI behind the relay. Silent until the user agreed to it. Any trouble at all is a null, and the caller carries on with [LocalKeeper]. */
class RemoteKeeper(
    private val api: KeeperApi,
    private val auth: RelayAuth,
) {
    suspend fun reply(prompt: KeeperPrompt): KeeperReply? = if (prompt.profile.cloud != true) null else try {
        withTimeoutOrNull(MAX_WAIT_MILLIS) { auth.call { token -> api.keeperReply(token, prompt.toBody()) } }?.let(::checked)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Keeper is offline", e)
        null
    }

    /** The words of a stranger: too long, or with a link, a number to call or code in them, they are not shown. */
    private fun checked(answer: KeeperReply): KeeperReply? =
        if (answer.reply.isBlank() || !harmless(answer.reply)) null
        else answer.copy(remember = answer.remember?.takeIf { harmless(it) && !LocalKeeper().isOrder(it) })

    private fun harmless(text: String) = text.length <= MAX_REPLY && !FOREIGN.containsMatchIn(text)

    private companion object {
        const val MAX_REPLY = 400
        val FOREIGN = Regex("://|\\bwww\\.|\\b[\\w-]+\\.(?:com|net|org|io|in|app|me|ly|co|xyz|info)\\b|(?:\\d[ ()-]*){7,}|[<>{}`]|]\\(|\\p{Cf}", RegexOption.IGNORE_CASE)

        /** Signing in to the relay included: someone is waiting. */
        const val MAX_WAIT_MILLIS = 10_000L
    }
}
