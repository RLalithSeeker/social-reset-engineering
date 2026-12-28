package com.socialreset.app.rules

import kotlinx.coroutines.flow.Flow

/**
 * Read model for enforcement. The accessibility callback runs on the main thread and must
 * not touch the database, so [snapshot] is the cached view the enforcement path reads and
 * [observe] is what keeps it fresh.
 */
interface RuleRepository {
    fun observe(): Flow<List<Rule>>
    fun snapshot(): List<Rule>
    suspend fun upsert(rule: Rule)
    suspend fun remove(id: String)
}

/** The rule that keeps its id comes last: until then nothing it covers is without a limit. */
suspend fun RuleRepository.upsertPerApp(limit: DailyLimit) = limit.perApp().asReversed().forEach { upsert(it) }
