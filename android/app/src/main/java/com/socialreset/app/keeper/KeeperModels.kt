package com.socialreset.app.keeper

import com.socialreset.app.passes.Pass
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.BlockCause
import kotlinx.serialization.Serializable

enum class Personality { GENTLE, BLUNT, PLAYFUL, WITTY, ENCOURAGING, REFLECTIVE, SKEPTICAL, CONCISE }

@Serializable
data class KeeperProfile(
    val name: String = "Keeper",
    val personality: Personality = Personality.GENTLE,
    /** 1..5 */
    val strictness: Int = 3,
    val instructions: String = "",
    val goals: String = "",
    /** Whether the AI service may read what is typed to the Keeper. Null: not asked yet, which counts as no. */
    val cloud: Boolean? = null,
) {
    /** Inside every limit the server and the policy table rely on. */
    fun normalized() = copy(
        name = name.trim().take(MAX_NAME).ifBlank { "Keeper" },
        strictness = strictness.coerceIn(1, 5),
        instructions = instructions.trim().take(MAX_TEXT),
        goals = goals.trim().take(MAX_TEXT),
    )

    companion object {
        const val MAX_NAME = 24
        const val MAX_TEXT = 500
    }
}

data class MemoryNote(val id: Long, val text: String, val createdAt: Long) {
    companion object {
        const val MAX_TEXT = 200
    }
}

/** Why the user wants the app open. The only thing the AI is asked to judge. */
enum class Intent { NEED, BREAK, VAGUE, URGE }

sealed interface Verdict {
    data class Pass(val minutes: Int) : Verdict
    data class Hold(val seconds: Long) : Verdict
    data object Ask : Verdict
}

@Serializable
data class ChatMessage(
    val fromUser: Boolean,
    val text: String,
    /** Written while the user allowed the AI. Anything else never leaves the phone, also after a later yes. */
    val shareable: Boolean = false,
) {
    companion object {
        const val MAX_TEXT = 500
    }
}

data class CheckInState(
    val app: AppRef,
    val cause: BlockCause,
    val messages: List<ChatMessage>,
    val thinking: Boolean,
    /** Minutes on the table; take them with acceptOffer(). */
    val offer: Int?,
    /** Unix seconds. While set, no message can be sent. */
    val holdUntil: Long?,
    val passStarted: Pass?,
    /** True when the last answer came from the phone instead of the server. */
    val offline: Boolean,
    val rememberSuggestion: String?,
    /** The most that may be chosen instead of [offer]. */
    val most: Int? = null,
)
