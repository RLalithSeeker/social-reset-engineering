package com.socialreset.app.keeper

import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.data.db.dao.KeeperDao
import com.socialreset.app.data.db.entities.MemoryNoteEntity
import com.socialreset.app.data.db.entities.SettingEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Answers written by an AI service on the internet. The code is ready, the service is not: until then nobody is asked and nothing is sent. */
const val ONLINE_ANSWERS = false

interface KeeperRepository {
    val profile: Flow<KeeperProfile>
    suspend fun save(profile: KeeperProfile)

    /** Newest first. */
    val notes: Flow<List<MemoryNote>>
    suspend fun addNote(text: String)
    suspend fun deleteNote(id: Long)
    suspend fun clearNotes()
}

class KeeperRepositoryImpl(
    private val dao: KeeperDao,
    private val timeSource: TimeSource,
    private val online: Boolean = ONLINE_ANSWERS,
) : KeeperRepository {
    override val profile: Flow<KeeperProfile> = dao.observe(PROFILE).distinctUntilChanged().map { raw ->
        raw?.let { runCatching { JSON.decodeFromString<KeeperProfile>(it) }.getOrNull() }?.normalized() ?: KeeperProfile()
    }.map { if (online) it else it.copy(cloud = false) }

    override suspend fun save(profile: KeeperProfile) =
        // Unanswered rather than no, so that everybody is asked once it exists.
        dao.put(SettingEntity(PROFILE, JSON.encodeToString((if (online) profile else profile.copy(cloud = null)).normalized())))

    override val notes: Flow<List<MemoryNote>> =
        dao.observeNotes().map { rows -> rows.map { MemoryNote(it.id, it.text, it.createdAt) } }

    override suspend fun addNote(text: String) {
        val clean = text.trim().take(MemoryNote.MAX_TEXT)
        if (clean.isNotEmpty()) dao.addNote(MemoryNoteEntity(text = clean, createdAt = timeSource.wallClockSeconds()))
    }

    override suspend fun deleteNote(id: Long) = dao.deleteNote(id)

    override suspend fun clearNotes() = dao.clearNotes()

    private companion object {
        const val PROFILE = "keeper.profile"
        val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
