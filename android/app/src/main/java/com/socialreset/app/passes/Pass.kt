package com.socialreset.app.passes

enum class PassSource { KEEPER, PEER, EMERGENCY }

data class Pass(
    val id: String,
    /** Null covers every app. */
    val packageName: String?,
    val source: PassSource,
    val issuedAt: Long,
    /** Unix seconds; follows the monotonic clock, so it stays right when the user edits the time. */
    val expiresAt: Long,
) {
    fun covers(pkg: String): Boolean = packageName == null || packageName == pkg
}
