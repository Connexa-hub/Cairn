package com.cairn.app.data.local.dao

import androidx.paging.PagingSource
import androidx.room.*
import androidx.sqlite.db.SupportSQLiteQuery
import com.cairn.app.data.local.entity.CallLogEntity
import com.cairn.app.data.local.entity.CallLogFts
import com.cairn.app.data.local.entity.CallType
import kotlinx.coroutines.flow.Flow

@Dao
interface CallLogDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(call: CallLogEntity): Long

    /** Bulk archival insert path — used by the initial import and the WorkManager archiver, batched ~500/txn by the caller. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(calls: List<CallLogEntity>): List<Long>

    @Update
    suspend fun update(call: CallLogEntity)

    @Query("UPDATE call_logs SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String?)

    @Query("DELETE FROM call_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Undo path for Recents swipe-delete: restores the exact archived row. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun restore(call: CallLogEntity)

    @Query("SELECT * FROM call_logs WHERE id = :id")
    suspend fun getById(id: Long): CallLogEntity?

    @Query("SELECT * FROM call_logs WHERE id = :id")
    fun observeById(id: Long): Flow<CallLogEntity?>

    /** Primary timeline feed: reverse-chronological, keyset-paginated via Room Paging 3 (no OFFSET scans). */
    @Query("SELECT * FROM call_logs ORDER BY timestampEpoch DESC, id DESC")
    fun pagingAll(): PagingSource<Int, CallLogEntity>

    @Query("SELECT * FROM call_logs WHERE contactId = :contactId ORDER BY timestampEpoch DESC")
    fun pagingForContact(contactId: Long): PagingSource<Int, CallLogEntity>

    @Query("""
        SELECT * FROM call_logs
        WHERE timestampEpoch BETWEEN :startEpoch AND :endEpoch
        ORDER BY timestampEpoch DESC
    """)
    fun pagingForRange(startEpoch: Long, endEpoch: Long): PagingSource<Int, CallLogEntity>

    /**
     * FTS search over name/number/note. The `query` should already be FTS-escaped
     * (see SearchQueryParser) — e.g. wrapped tokens with `*` for prefix match.
     */
    @Query("""
        SELECT call_logs.* FROM call_logs
        JOIN call_logs_fts ON call_logs.id = call_logs_fts.rowid
        WHERE call_logs_fts MATCH :ftsQuery
        ORDER BY call_logs.timestampEpoch DESC
    """)
    fun pagingSearch(ftsQuery: String): PagingSource<Int, CallLogEntity>

    /** Structured filter search — built dynamically by SearchQueryParser + QueryBuilder for combined filters
     * like "missed calls in March longer than 1 minute ending in 4421". */
    @RawQuery(observedEntities = [CallLogEntity::class])
    fun pagingFiltered(query: SupportSQLiteQuery): PagingSource<Int, CallLogEntity>

    @Query("SELECT * FROM call_logs WHERE normalizedNumber LIKE '%' || :lastDigits ORDER BY timestampEpoch DESC")
    fun pagingEndsWith(lastDigits: String): PagingSource<Int, CallLogEntity>

    @Query("SELECT * FROM call_logs WHERE normalizedNumber LIKE :firstDigits || '%' ORDER BY timestampEpoch DESC")
    fun pagingStartsWith(firstDigits: String): PagingSource<Int, CallLogEntity>

    @Query("SELECT * FROM call_logs WHERE callType = :type ORDER BY timestampEpoch DESC")
    fun pagingByType(type: CallType): PagingSource<Int, CallLogEntity>

    // ---- Dashboard / stats (kept cheap via stats_cache + narrow aggregate queries) ----

    @Query("SELECT COUNT(*) FROM call_logs")
    suspend fun totalCount(): Long

    @Query("SELECT MIN(timestampEpoch) FROM call_logs")
    suspend fun oldestTimestamp(): Long?

    @Query("SELECT SUM(durationSeconds) FROM call_logs")
    suspend fun totalDurationSeconds(): Long?

    @Query("SELECT AVG(durationSeconds) FROM call_logs WHERE durationSeconds > 0")
    suspend fun averageDurationSeconds(): Double?

    @Query("""
        SELECT * FROM call_logs
        WHERE durationSeconds = (SELECT MAX(durationSeconds) FROM call_logs)
        LIMIT 1
    """)
    suspend fun longestCall(): CallLogEntity?

    @Query("""
        SELECT contactId, COUNT(*) as cnt FROM call_logs
        WHERE contactId IS NOT NULL
        GROUP BY contactId ORDER BY cnt DESC LIMIT 1
    """)
    suspend fun mostContactedContactId(): ContactCallCount?

    @Query("""
        SELECT strftime('%Y-%m', timestampEpoch / 1000, 'unixepoch') as period, COUNT(*) as cnt
        FROM call_logs
        WHERE timestampEpoch >= :sinceEpoch
        GROUP BY period ORDER BY period ASC
    """)
    suspend fun monthlyActivity(sinceEpoch: Long): List<PeriodCount>

    @Query("""
        SELECT strftime('%Y', timestampEpoch / 1000, 'unixepoch') as period, COUNT(*) as cnt
        FROM call_logs
        GROUP BY period ORDER BY period ASC
    """)
    suspend fun yearlyActivity(): List<PeriodCount>

    @Query("""
        SELECT strftime('%Y-%m-%d', timestampEpoch / 1000, 'unixepoch') as period, COUNT(*) as cnt
        FROM call_logs
        WHERE timestampEpoch BETWEEN :startEpoch AND :endEpoch
        GROUP BY period
    """)
    suspend fun dailyHeatmap(startEpoch: Long, endEpoch: Long): List<PeriodCount>

    @Query("SELECT DISTINCT strftime('%Y', timestampEpoch / 1000, 'unixepoch') FROM call_logs ORDER BY 1 DESC")
    suspend fun availableYears(): List<String>

    @Query("SELECT MAX(timestampEpoch) FROM call_logs")
    suspend fun maxTimestamp(): Long?

    /**
     * After a contacts import, link previously-unmatched calls to contacts by
     * exact normalized number. Suffix matching is handled at archive time.
     */
    @Query("""
        UPDATE call_logs SET contactId = (
            SELECT p.contactId FROM phone_numbers p
            WHERE p.normalizedNumber = call_logs.normalizedNumber LIMIT 1
        )
        WHERE contactId IS NULL
          AND normalizedNumber IN (SELECT normalizedNumber FROM phone_numbers)
    """)
    suspend fun relinkUnmatchedCalls(): Int
    // ---- 1.1 history summaries joined with contact photo/favorite ----

    @Query("""
        SELECT cl.id AS id, cl.contactId AS contactId, cl.rawNumber AS rawNumber,
               cl.callType AS callType, cl.timestampEpoch AS timestampEpoch,
               cl.durationSeconds AS durationSeconds,
               cl.contactNameSnapshot AS contactNameSnapshot,
               c.displayName AS contactDisplayName, c.photoUri AS photoUri,
               cl.simSlot AS simSlot, cl.simLabel AS simLabel,
               (SELECT p.label FROM phone_numbers p WHERE p.contactId = cl.contactId ORDER BY p.id ASC LIMIT 1) AS contactLabel,
               COALESCE(c.isFavorite, 0) AS isFavorite
        FROM call_logs cl LEFT JOIN contacts c ON c.id = cl.contactId
        ORDER BY cl.timestampEpoch DESC, cl.id DESC
    """)
    fun pagingSummaries(): PagingSource<Int, CallSummary>

    @Query("""
        SELECT cl.id AS id, cl.contactId AS contactId, cl.rawNumber AS rawNumber,
               cl.callType AS callType, cl.timestampEpoch AS timestampEpoch,
               cl.durationSeconds AS durationSeconds,
               cl.contactNameSnapshot AS contactNameSnapshot,
               c.displayName AS contactDisplayName, c.photoUri AS photoUri,
               cl.simSlot AS simSlot, cl.simLabel AS simLabel,
               (SELECT p.label FROM phone_numbers p WHERE p.contactId = cl.contactId ORDER BY p.id ASC LIMIT 1) AS contactLabel,
               COALESCE(c.isFavorite, 0) AS isFavorite
        FROM call_logs cl LEFT JOIN contacts c ON c.id = cl.contactId
        WHERE cl.callType = :type
        ORDER BY cl.timestampEpoch DESC, cl.id DESC
    """)
    fun pagingSummariesByType(type: CallType): PagingSource<Int, CallSummary>

    @Query("""
        SELECT cl.id AS id, cl.contactId AS contactId, cl.rawNumber AS rawNumber,
               cl.callType AS callType, cl.timestampEpoch AS timestampEpoch,
               cl.durationSeconds AS durationSeconds,
               cl.contactNameSnapshot AS contactNameSnapshot,
               c.displayName AS contactDisplayName, c.photoUri AS photoUri,
               cl.simSlot AS simSlot, cl.simLabel AS simLabel,
               (SELECT p.label FROM phone_numbers p WHERE p.contactId = cl.contactId ORDER BY p.id ASC LIMIT 1) AS contactLabel,
               COALESCE(c.isFavorite, 0) AS isFavorite
        FROM call_logs cl LEFT JOIN contacts c ON c.id = cl.contactId
        ORDER BY cl.timestampEpoch DESC, cl.id DESC LIMIT :limit
    """)
    fun observeRecentSummaries(limit: Int): Flow<List<CallSummary>>

    @Query("""
        SELECT cl.id AS id, cl.contactId AS contactId, cl.rawNumber AS rawNumber,
               cl.callType AS callType, cl.timestampEpoch AS timestampEpoch,
               cl.durationSeconds AS durationSeconds,
               cl.contactNameSnapshot AS contactNameSnapshot,
               c.displayName AS contactDisplayName, c.photoUri AS photoUri,
               cl.simSlot AS simSlot, cl.simLabel AS simLabel,
               (SELECT p.label FROM phone_numbers p WHERE p.contactId = cl.contactId ORDER BY p.id ASC LIMIT 1) AS contactLabel,
               COALESCE(c.isFavorite, 0) AS isFavorite
        FROM call_logs cl LEFT JOIN contacts c ON c.id = cl.contactId
        WHERE cl.callType IN ('MISSED', 'REJECTED')
        ORDER BY cl.timestampEpoch DESC, cl.id DESC
    """)
    fun pagingSummariesMissed(): PagingSource<Int, CallSummary>

    @Query("SELECT COUNT(*) FROM call_logs WHERE callType IN ('MISSED','REJECTED') AND timestampEpoch >= :sinceEpoch")
    fun observeMissedCountSince(sinceEpoch: Long): Flow<Int>
}

data class CallSummary(
    val id: Long,
    val contactId: Long?,
    val rawNumber: String,
    val callType: CallType,
    val timestampEpoch: Long,
    val durationSeconds: Int,
    val contactNameSnapshot: String?,
    val contactDisplayName: String?,
    val photoUri: String?,
    val isFavorite: Boolean,
    val simSlot: Int? = null,
    val simLabel: String? = null,
    val contactLabel: String? = null
) {
    val displayName: String
        get() = contactDisplayName?.takeIf { it.isNotBlank() }
            ?: contactNameSnapshot?.takeIf { it.isNotBlank() }
            ?: rawNumber
}

data class ContactCallCount(val contactId: Long, val cnt: Int)
data class PeriodCount(val period: String, val cnt: Int)
