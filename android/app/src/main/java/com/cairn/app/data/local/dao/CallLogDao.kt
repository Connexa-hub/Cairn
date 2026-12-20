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
               COALESCE(c.isFavorite, 0) AS isFavorite,
               cl.normalizedNumber AS normalizedNumber,
               cl.normalizedNumber AS groupKey,
               1 AS groupCount,
               CASE WHEN cl.callType IN ('MISSED', 'REJECTED') THEN 1 ELSE 0 END AS missedCount,
               '' AS groupDay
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
               COALESCE(c.isFavorite, 0) AS isFavorite,
               cl.normalizedNumber AS normalizedNumber,
               cl.normalizedNumber AS groupKey,
               1 AS groupCount,
               CASE WHEN cl.callType IN ('MISSED', 'REJECTED') THEN 1 ELSE 0 END AS missedCount,
               '' AS groupDay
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
               COALESCE(c.isFavorite, 0) AS isFavorite,
               cl.normalizedNumber AS normalizedNumber,
               cl.normalizedNumber AS groupKey,
               1 AS groupCount,
               CASE WHEN cl.callType IN ('MISSED', 'REJECTED') THEN 1 ELSE 0 END AS missedCount,
               '' AS groupDay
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
               COALESCE(c.isFavorite, 0) AS isFavorite,
               cl.normalizedNumber AS normalizedNumber,
               cl.normalizedNumber AS groupKey,
               1 AS groupCount,
               CASE WHEN cl.callType IN ('MISSED', 'REJECTED') THEN 1 ELSE 0 END AS missedCount,
               '' AS groupDay
        FROM call_logs cl LEFT JOIN contacts c ON c.id = cl.contactId
        WHERE cl.callType IN ('MISSED', 'REJECTED')
        ORDER BY cl.timestampEpoch DESC, cl.id DESC
    """)
    fun pagingSummariesMissed(): PagingSource<Int, CallSummary>

    @Query("SELECT COUNT(*) FROM call_logs WHERE callType IN ('MISSED','REJECTED') AND timestampEpoch >= :sinceEpoch")
    fun observeMissedCountSince(sinceEpoch: Long): Flow<Int>

    // ---- Grouped Recents: one row per number + direction + local day ----
    // v1.6.0 (Akinade's correction): directions are never summed —
    // incoming x10 today and one outgoing call today are two rows.
    // The group-key CASE mirrors RecentsGrouping.canonicalKey: Nigerian
    // +234/00234/234/0 forms and the bare 10-digit national form are one
    // number; withheld/private numbers catalog together. Grouping runs
    // in SQL (GROUP BY + MAX(timestamp) bare-column row = latest call)
    // so paging never loads the whole archive into the UI.

    @Query(GROUPED_SUMMARIES_ALL)
    fun pagingGroupedSummaries(): PagingSource<Int, CallSummary>

    @Query(GROUPED_SUMMARIES_MISSED)
    fun pagingGroupedSummariesMissed(): PagingSource<Int, CallSummary>

    @Query(GROUPED_SUMMARIES_ALL_LIMIT)
    fun observeGroupedRecentSummaries(limit: Int): Flow<List<CallSummary>>

    /** Every archived call for one group, newest first (call-detail history). */
    @Query("SELECT * FROM call_logs WHERE " + GROUP_KEY_PLAIN + " = :groupKey ORDER BY timestampEpoch DESC, id DESC")
    fun observeGroupCalls(groupKey: String): Flow<List<CallLogEntity>>

    @Query("SELECT * FROM call_logs WHERE " + GROUP_KEY_PLAIN + " = :groupKey ORDER BY timestampEpoch DESC, id DESC")
    suspend fun getGroupCalls(groupKey: String): List<CallLogEntity>

    /** Delete a whole catalog group from the archive (undo restores the rows). */
    @Query("DELETE FROM call_logs WHERE " + GROUP_KEY_PLAIN + " = :groupKey")
    suspend fun deleteGroup(groupKey: String): Int


    /** Calls in one Recents row: same number, same direction, same local day. */
    @Query(
        "SELECT * FROM call_logs WHERE " + GROUP_KEY_PLAIN + " = :groupKey " +
            "AND callType = :type " +
            "AND date(timestampEpoch / 1000, 'unixepoch', 'localtime') = :day " +
            "ORDER BY timestampEpoch DESC, id DESC"
    )
    suspend fun getDayDirectionGroupCalls(
        groupKey: String, type: CallType, day: String
    ): List<CallLogEntity>

    /** Delete only one Recents row's calls (number+direction+day); undo restores. */
    @Query(
        "DELETE FROM call_logs WHERE " + GROUP_KEY_PLAIN + " = :groupKey " +
            "AND callType = :type " +
            "AND date(timestampEpoch / 1000, 'unixepoch', 'localtime') = :day"
    )
    suspend fun deleteDayDirectionGroup(
        groupKey: String, type: CallType, day: String
    ): Int

    /**
     * Archive catalog: every number with archived calls, one entry each,
     * with the exact direction split. Latest call supplies name/number.
     */
    @Query(CATALOG_QUERY)
    fun observeCatalog(): Flow<List<CatalogEntry>>

    /** Undo path for group delete: restores the exact archived rows. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun restoreAll(calls: List<CallLogEntity>)
}

/** Canonical group key for a call_logs row aliased `cl`. */
private const val GROUP_KEY_CL = """
    CASE
        WHEN cl.normalizedNumber IS NULL OR cl.normalizedNumber = ''
            OR cl.normalizedNumber IN ('-1', '-2')
            OR lower(trim(cl.rawNumber)) IN
                ('', '-1', '-2', 'unknown', 'private', 'withheld',
                 'anonymous', 'restricted', 'unknown number', 'private number')
            THEN 'withheld'
        WHEN cl.normalizedNumber LIKE '00234%' AND length(cl.normalizedNumber) = 15
            THEN '0' || substr(cl.normalizedNumber, 6)
        WHEN cl.normalizedNumber LIKE '+234%' AND length(cl.normalizedNumber) = 14
            THEN '0' || substr(cl.normalizedNumber, 5)
        WHEN cl.normalizedNumber LIKE '234%' AND length(cl.normalizedNumber) = 13
            THEN '0' || substr(cl.normalizedNumber, 4)
        WHEN length(cl.normalizedNumber) = 10
            AND substr(cl.normalizedNumber, 1, 1) IN ('7', '8', '9')
            THEN '0' || cl.normalizedNumber
        WHEN cl.normalizedNumber LIKE '00%' AND length(cl.normalizedNumber) > 4
            THEN substr(cl.normalizedNumber, 3)
        ELSE replace(cl.normalizedNumber, '+', '')
    END
"""

/** Same key for an unaliased call_logs row (detail/delete queries). */
private const val GROUP_KEY_PLAIN = """
    CASE
        WHEN normalizedNumber IS NULL OR normalizedNumber = ''
            OR normalizedNumber IN ('-1', '-2')
            OR lower(trim(rawNumber)) IN
                ('', '-1', '-2', 'unknown', 'private', 'withheld',
                 'anonymous', 'restricted', 'unknown number', 'private number')
            THEN 'withheld'
        WHEN normalizedNumber LIKE '00234%' AND length(normalizedNumber) = 15
            THEN '0' || substr(normalizedNumber, 6)
        WHEN normalizedNumber LIKE '+234%' AND length(normalizedNumber) = 14
            THEN '0' || substr(normalizedNumber, 5)
        WHEN normalizedNumber LIKE '234%' AND length(normalizedNumber) = 13
            THEN '0' || substr(normalizedNumber, 4)
        WHEN length(normalizedNumber) = 10
            AND substr(normalizedNumber, 1, 1) IN ('7', '8', '9')
            THEN '0' || normalizedNumber
        WHEN normalizedNumber LIKE '00%' AND length(normalizedNumber) > 4
            THEN substr(normalizedNumber, 3)
        ELSE replace(normalizedNumber, '+', '')
    END
"""

private const val GROUPED_SELECT = """
    SELECT latest.id AS id, latest.contactId AS contactId,
           latest.rawNumber AS rawNumber, latest.callType AS callType,
           latest.timestampEpoch AS timestampEpoch,
           latest.durationSeconds AS durationSeconds,
           latest.contactNameSnapshot AS contactNameSnapshot,
           c.displayName AS contactDisplayName, c.photoUri AS photoUri,
           latest.simSlot AS simSlot, latest.simLabel AS simLabel,
           (SELECT p.label FROM phone_numbers p
             WHERE p.contactId = latest.contactId ORDER BY p.id ASC LIMIT 1)
               AS contactLabel,
           COALESCE(c.isFavorite, 0) AS isFavorite,
           latest.normalizedNumber AS normalizedNumber,
           latest.groupKey AS groupKey,
           latest.groupCount AS groupCount,
           latest.missedCount AS missedCount,
           latest.groupDay AS groupDay
    FROM (
        SELECT cl.*, COUNT(*) AS groupCount,
               SUM(CASE WHEN cl.callType IN ('MISSED', 'REJECTED')
                        THEN 1 ELSE 0 END) AS missedCount,
               MAX(cl.timestampEpoch) AS latestEpoch,
               date(cl.timestampEpoch / 1000, 'unixepoch', 'localtime') AS groupDay,
               (""" + GROUP_KEY_CL + """) AS groupKey
        FROM call_logs cl
"""

private const val GROUPED_TAIL = """
        GROUP BY groupKey, cl.callType, groupDay
    ) latest LEFT JOIN contacts c ON c.id = latest.contactId
    ORDER BY latest.timestampEpoch DESC, latest.id DESC
"""

private const val GROUPED_SUMMARIES_ALL = GROUPED_SELECT + GROUPED_TAIL

private const val GROUPED_SUMMARIES_MISSED = GROUPED_SELECT +
    " WHERE cl.callType IN ('MISSED', 'REJECTED') " + GROUPED_TAIL

private const val GROUPED_SUMMARIES_ALL_LIMIT =
    GROUPED_SELECT + GROUPED_TAIL + " LIMIT :limit"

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
    val contactLabel: String? = null,
    val normalizedNumber: String = "",
    /** Canonical Recents group key (see RecentsGrouping); raw normalized when ungrouped. */
    val groupKey: String = "",
    /** Calls cataloged into this row (1 = single call, no count chip). */
    val groupCount: Int = 1,
    /** Missed/rejected calls inside the group (groupCount on a missed row). */
    val missedCount: Int = 0,
    /** Local calendar day (yyyy-MM-dd) of a grouped row; empty when ungrouped. */
    val groupDay: String = ""
) {
    val displayName: String
        get() = contactDisplayName?.takeIf { it.isNotBlank() }
            ?: contactNameSnapshot?.takeIf { it.isNotBlank() }
            ?: rawNumber
}

data class ContactCallCount(val contactId: Long, val cnt: Int)
data class PeriodCount(val period: String, val cnt: Int)

private const val CATALOG_QUERY = """
    SELECT latest.groupKey AS groupKey,
           latest.id AS latestCallId,
           latest.contactId AS contactId,
           latest.rawNumber AS rawNumber,
           latest.contactNameSnapshot AS contactNameSnapshot,
           c.displayName AS contactDisplayName,
           c.photoUri AS photoUri,
           COALESCE(c.isFavorite, 0) AS isFavorite,
           latest.totalCount AS totalCount,
           latest.incomingCount AS incomingCount,
           latest.outgoingCount AS outgoingCount,
           latest.missedCount AS missedCount,
           latest.rejectedCount AS rejectedCount,
           latest.blockedCount AS blockedCount,
           latest.unknownCount AS unknownCount,
           latest.timestampEpoch AS lastTimestampEpoch,
           latest.totalDurationSeconds AS totalDurationSeconds
    FROM (
        SELECT cl.*, COUNT(*) AS totalCount,
               CAST(SUM(CASE WHEN cl.callType = 'INCOMING' THEN 1 ELSE 0 END)
                    AS INTEGER) AS incomingCount,
               CAST(SUM(CASE WHEN cl.callType = 'OUTGOING' THEN 1 ELSE 0 END)
                    AS INTEGER) AS outgoingCount,
               CAST(SUM(CASE WHEN cl.callType = 'MISSED' THEN 1 ELSE 0 END)
                    AS INTEGER) AS missedCount,
               CAST(SUM(CASE WHEN cl.callType = 'REJECTED' THEN 1 ELSE 0 END)
                    AS INTEGER) AS rejectedCount,
               CAST(SUM(CASE WHEN cl.callType = 'BLOCKED' THEN 1 ELSE 0 END)
                    AS INTEGER) AS blockedCount,
               CAST(SUM(CASE WHEN cl.callType = 'UNKNOWN' THEN 1 ELSE 0 END)
                    AS INTEGER) AS unknownCount,
               CAST(COALESCE(SUM(cl.durationSeconds), 0) AS INTEGER)
                    AS totalDurationSeconds,
               MAX(cl.timestampEpoch) AS latestEpoch,
               (""" + GROUP_KEY_CL + """) AS groupKey
        FROM call_logs cl
        GROUP BY groupKey
    ) latest LEFT JOIN contacts c ON c.id = latest.contactId
    ORDER BY latest.timestampEpoch DESC, latest.id DESC
"""

/** One archive-catalog entry: a number and its exact direction split. */
data class CatalogEntry(
    val groupKey: String,
    val latestCallId: Long,
    val contactId: Long?,
    val rawNumber: String,
    val contactNameSnapshot: String?,
    val contactDisplayName: String?,
    val photoUri: String?,
    val isFavorite: Boolean,
    val totalCount: Int,
    val incomingCount: Int,
    val outgoingCount: Int,
    val missedCount: Int,
    val rejectedCount: Int,
    val blockedCount: Int,
    val unknownCount: Int,
    val lastTimestampEpoch: Long,
    val totalDurationSeconds: Int
) {
    val displayName: String
        get() = contactDisplayName?.takeIf { it.isNotBlank() }
            ?: contactNameSnapshot?.takeIf { it.isNotBlank() }
            ?: rawNumber
}
