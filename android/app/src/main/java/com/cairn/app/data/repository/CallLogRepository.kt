package com.cairn.app.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.cairn.app.data.local.dao.CallLogDao
import com.cairn.app.data.local.dao.CallSummary
import com.cairn.app.data.local.dao.PeriodCount
import com.cairn.app.data.local.db.CairnDatabase
import com.cairn.app.data.local.entity.CallLogEntity
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.domain.usecase.SearchQueryParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton

data class DashboardStats(
    val totalCalls: Long,
    val oldestRecordEpoch: Long?,
    val totalDurationSeconds: Long,
    val averageDurationSeconds: Double,
    val longestCall: CallLogEntity?,
    val mostContactedContactId: Long?,
    val monthlyActivity: List<PeriodCount>,
    val yearlyActivity: List<PeriodCount>
)

private const val PAGE_SIZE = 50

@Singleton
class CallLogRepository @Inject constructor(
    private val dao: CallLogDao,
    private val database: CairnDatabase
) {
    private fun pager(source: () -> androidx.paging.PagingSource<Int, CallLogEntity>) =
        Pager(PagingConfig(pageSize = PAGE_SIZE, prefetchDistance = PAGE_SIZE, enablePlaceholders = false)) {
            source()
        }.flow

    fun timeline(): Flow<PagingData<CallLogEntity>> = pager { dao.pagingAll() }

    /**
     * Recents feed. Grouped (default) catalogs repeated calls into one
     * row per number + direction + local day with that direction's
     * count (v1.6.0 — directions never sum together); ungrouped is the
     * legacy one-row-per-call archive view. The Missed tab shows
     * missed and rejected groups, each with its own count.
     */
    fun historySummaries(
        type: CallType? = null,
        grouped: Boolean = true
    ): Flow<PagingData<CallSummary>> =
        Pager(PagingConfig(pageSize = PAGE_SIZE, prefetchDistance = PAGE_SIZE, enablePlaceholders = false)) {
            when {
                grouped && type == CallType.MISSED -> dao.pagingGroupedSummariesMissed()
                grouped && type == null -> dao.pagingGroupedSummaries()
                type == null -> dao.pagingSummaries()
                type == CallType.MISSED -> dao.pagingSummariesMissed()
                else -> dao.pagingSummariesByType(type)
            }
        }.flow

    fun recentSummaries(limit: Int = 20): Flow<List<CallSummary>> =
        dao.observeGroupedRecentSummaries(limit)

    /** Archive catalog: every number with calls + exact direction split. */
    fun catalog(): Flow<List<com.cairn.app.data.local.dao.CatalogEntry>> =
        dao.observeCatalog()

    fun missedCountSince(sinceEpoch: Long): Flow<Int> = dao.observeMissedCountSince(sinceEpoch)

    fun forContact(contactId: Long): Flow<PagingData<CallLogEntity>> = pager { dao.pagingForContact(contactId) }

    fun forRange(start: LocalDate, end: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Flow<PagingData<CallLogEntity>> {
        val startEpoch = start.atStartOfDay(zone).toInstant().toEpochMilli()
        val endEpoch = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return pager { dao.pagingForRange(startEpoch, endEpoch) }
    }

    fun byType(type: CallType): Flow<PagingData<CallLogEntity>> = pager { dao.pagingByType(type) }

    /** The single entry point for the Search screen — parses natural language, then runs one indexed query. */
    fun search(rawQuery: String, nowYear: Int = LocalDate.now().year): Flow<PagingData<CallLogEntity>> {
        val parsed = SearchQueryParser.parse(rawQuery, nowYear)
        val hasStructuredFilters = parsed.callType != null || parsed.yearMonth != null ||
            parsed.year != null || parsed.minDurationSeconds != null ||
            parsed.endsWithDigits != null || parsed.startsWithDigits != null ||
            parsed.rangeStartEpoch != null

        return if (hasStructuredFilters) {
            val sql = SearchQueryParser.buildRawQuery(parsed)
            pager { dao.pagingFiltered(sql) }
        } else {
            val ftsTokens = rawQuery.trim().split(Regex("\\s+"))
                .map { it.replace(Regex("[^a-zA-Z0-9]"), "") }
                .filter { it.isNotBlank() }
                .joinToString(" ") { "$it*" }
            if (ftsTokens.isBlank()) {
                // Punctuation-only query: no FTS tokens; return no rows
                // rather than an invalid MATCH '*' query.
                pager { dao.pagingFiltered(androidx.sqlite.db.SimpleSQLiteQuery("SELECT * FROM call_logs WHERE 1 = 0")) }
            } else {
                pager { dao.pagingSearch(ftsTokens) }
            }
        }
    }

    /** Archive Explorer: filter by call type and/or calendar year (null = any). */
    fun archiveFiltered(type: CallType?, year: Int?): Flow<PagingData<CallLogEntity>> {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<Any?>()
        if (type != null) { clauses += "callType = ?"; args += type.name }
        if (year != null) {
            val zone = ZoneId.systemDefault()
            clauses += "timestampEpoch >= ? AND timestampEpoch < ?"
            args += LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
            args += LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        }
        val where = if (clauses.isEmpty()) "" else " WHERE " + clauses.joinToString(" AND ")
        val sql = "SELECT * FROM call_logs$where ORDER BY timestampEpoch DESC"
        return pager { dao.pagingFiltered(androidx.sqlite.db.SimpleSQLiteQuery(sql, args.toTypedArray())) }
    }

    suspend fun addOrUpdateNote(callId: Long, note: String?) = dao.setNote(callId, note)

    suspend fun insertArchived(entry: CallLogEntity) = dao.insert(entry)

    /** Batched insert used by the initial full-history import and by the archival worker. */
    suspend fun insertBatch(entries: List<CallLogEntity>, batchSize: Int = 500) {
        entries.chunked(batchSize).forEach { chunk -> dao.insertAll(chunk) }
    }

    suspend fun dashboardStats(): DashboardStats {
        val total = dao.totalCount()
        val oldest = dao.oldestTimestamp()
        val totalDuration = dao.totalDurationSeconds() ?: 0
        val avgDuration = dao.averageDurationSeconds() ?: 0.0
        val longest = dao.longestCall()
        val mostContacted = dao.mostContactedContactId()?.contactId
        val since = LocalDate.now().minusMonths(12).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val monthly = dao.monthlyActivity(since)
        val yearly = dao.yearlyActivity()

        return DashboardStats(
            totalCalls = total,
            oldestRecordEpoch = oldest,
            totalDurationSeconds = totalDuration,
            averageDurationSeconds = avgDuration,
            longestCall = longest,
            mostContactedContactId = mostContacted,
            monthlyActivity = monthly,
            yearlyActivity = yearly
        )
    }

    suspend fun availableYears(): List<String> = dao.availableYears()

    suspend fun runIntegrityCheck(): Boolean = withContext(Dispatchers.IO) {
        database.runIntegrityCheckBlocking()
    }

    suspend fun vacuum() = withContext(Dispatchers.IO) {
        database.vacuumBlocking()
    }
}
