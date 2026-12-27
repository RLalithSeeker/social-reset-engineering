package com.socialreset.app.usage

import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.data.db.dao.JournalDao
import com.socialreset.app.data.db.entities.UsageDayEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Screen time per package, from Android's own usage events. Needs Usage access. */
interface UsageRepository {
    fun hasAccess(): Boolean

    /** Per package, since local midnight. Without access: only what was saved earlier today. */
    suspend fun todaySeconds(): Map<String, Long>

    /** The packages on screen right now, the latest first; more than one in split screen. Empty when unknown. */
    suspend fun onScreen(): List<String>

    /** One entry per date that has data; dates without any are missing. */
    suspend fun dailySeconds(from: LocalDate, toInclusive: LocalDate): Map<LocalDate, Map<String, Long>>
}

/** The platform half, so everything above it runs in a plain test. */
interface UsageEventSource {
    fun hasAccess(): Boolean
    fun events(fromMillis: Long, toMillis: Long): List<UsageEvent>
}

class UsageRepositoryImpl(
    private val source: UsageEventSource,
    private val journal: JournalDao,
    private val timeSource: TimeSource,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : UsageRepository {
    override fun hasAccess(): Boolean = source.hasAccess()

    override suspend fun todaySeconds(): Map<String, Long> = today().let { dailySeconds(it, it)[it].orEmpty() }

    override suspend fun onScreen(): List<String> {
        if (!source.hasAccess()) return emptyList()
        return withContext(io) {
            val end = timeSource.wallClockSeconds() * 1000
            val start = end - LOOKBACK_MILLIS
            UsageFolder.fold(source.events(start, end), start, end)
                .filter { it.toMillis == end }.sortedByDescending { it.fromMillis }.map { it.packageName }.distinct()
        }
    }

    override suspend fun dailySeconds(from: LocalDate, toInclusive: LocalDate): Map<LocalDate, Map<String, Long>> {
        val result = sortedMapOf<LocalDate, MutableMap<String, Long>>()
        journal.usage(from.toString(), toInclusive.toString()).forEach {
            result.getOrPut(LocalDate.parse(it.date)) { mutableMapOf() }[it.packageName] = it.seconds
        }
        // Android drops old events, so an old day can shrink between reads. The larger number is the true one.
        val fresh = read(maxOf(from, today().minusDays(EVENT_RETENTION_DAYS)), minOf(toInclusive, today()))
        fresh.forEach { (date, apps) ->
            val day = result.getOrPut(date) { mutableMapOf() }
            apps.forEach { (pkg, seconds) -> day[pkg] = maxOf(seconds, day[pkg] ?: 0) }
        }
        return result
    }

    /** Copies recent days into the database before Android forgets them. */
    suspend fun save() {
        val today = today()
        val days = dailySeconds(today.minusDays(EVENT_RETENTION_DAYS), today)
        journal.saveUsage(
            days.flatMap { (date, apps) -> apps.map { UsageDayEntity(date.toString(), it.key, it.value) } }
        )
    }

    /** The days begin at other moments in a new time zone, so what was saved in the old one is counted again. */
    suspend fun recount() {
        if (!source.hasAccess()) return
        journal.forgetUsage(today().minusDays(EVENT_RETENTION_DAYS).toString())
        save()
    }

    private suspend fun read(from: LocalDate, to: LocalDate): Map<LocalDate, Map<String, Long>> {
        if (from > to || !source.hasAccess()) return emptyMap()
        return withContext(io) {
            val start = from.startMillis()
            val end = minOf(to.plusDays(1).startMillis(), timeSource.wallClockSeconds() * 1000)
            if (end <= start) return@withContext emptyMap()
            // Look back a little: an app opened before midnight has its only "resumed" event there.
            UsageFolder.fold(source.events(start - LOOKBACK_MILLIS, end), start - LOOKBACK_MILLIS, end)
                .splitByDay(start, end)
        }
    }

    private fun List<UsageInterval>.splitByDay(start: Long, end: Long): Map<LocalDate, Map<String, Long>> {
        val millis = sortedMapOf<LocalDate, MutableMap<String, Long>>()
        forEach { interval ->
            var from = maxOf(interval.fromMillis, start)
            val until = minOf(interval.toMillis, end)
            while (from < until) {
                val date = Instant.ofEpochMilli(from).atZone(zone()).toLocalDate()
                val stop = minOf(until, date.plusDays(1).startMillis())
                millis.getOrPut(date) { mutableMapOf() }.merge(interval.packageName, stop - from, Long::plus)
                from = stop
            }
        }
        return millis.mapValues { (_, apps) -> apps.mapValues { it.value / 1000 }.filterValues { it > 0 } }
    }

    private fun today(): LocalDate = Instant.ofEpochSecond(timeSource.wallClockSeconds()).atZone(zone()).toLocalDate()

    private fun LocalDate.startMillis(): Long = atStartOfDay(zone()).toInstant().toEpochMilli()

    private companion object {
        const val LOOKBACK_MILLIS = 6 * 3600_000L

        /**
         * Android keeps its events in files of a day and may drop one after seven. Where a file is missing, an app
         * looks as if it had been open all along, so stay clear of the edge: this many days, the
         * look back, and the day a file can begin early make less than seven.
         */
        const val EVENT_RETENTION_DAYS = 4L
    }
}
