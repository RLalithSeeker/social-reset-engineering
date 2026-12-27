package com.socialreset.app.data.repository

import com.socialreset.app.data.db.dao.RuleDao
import com.socialreset.app.rules.Rule
import com.socialreset.app.rules.RuleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class RuleRepositoryImpl(
    private val dao: RuleDao,
    scope: CoroutineScope,
) : RuleRepository {
    /** Null until the first read, so observers never mistake "loading" for "no rules". */
    private val cached = dao.observeAll()
        .map { rows -> rows.mapNotNull { it.toDomain() } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    override fun observe(): Flow<List<Rule>> = cached.filterNotNull()

    override fun snapshot(): List<Rule> = cached.value.orEmpty()

    override suspend fun upsert(rule: Rule) = dao.upsert(rule.toEntity())

    override suspend fun remove(id: String) = dao.delete(id)
}
