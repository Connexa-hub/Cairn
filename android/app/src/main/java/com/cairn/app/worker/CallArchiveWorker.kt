package com.cairn.app.worker

import android.content.Context
import android.provider.CallLog
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.cairn.app.data.local.entity.CallLogEntity
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.data.repository.CallLogRepository
import com.cairn.app.data.repository.ContactRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Reconciles Android's system call log into the permanent encrypted archive.
 *
 * Idempotent by construction, two ways: a persisted watermark in DataStore
 * (so steady-state runs only read new rows) and a unique index on the system
 * call-log id (so overlapping/repeated runs insert nothing twice). The
 * watermark is rewound by a day on each run to catch calls whose system row
 * was finalized late; the unique index absorbs the overlap.
 *
 * Only ever reads the system call log — never deletes or modifies it.
 */
@HiltWorker
class CallArchiveWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val callLogRepository: CallLogRepository,
    private val contactRepository: ContactRepository,
    private val contactsImporter: ContactsImporter,
    private val preferences: PreferencesRepository
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Refresh contacts first so new/edited contacts link to calls even
        // on periodic runs (not only after the permission flow).
        try { contactsImporter.importAll() } catch (_: Exception) { }
        return try {
            val watermark = preferences.current().lastArchivedCallTimestamp
            val since = if (watermark > 0) watermark - REWIND_MS else 0L
            var maxSeen = watermark
            val contactCache = mutableMapOf<String, Long?>()
            val nameCache = mutableMapOf<String, String?>()

            readSystemCallLogSince(since) { batch ->
                val enriched = batch.map { entry ->
                    if (entry.timestampEpoch > maxSeen) maxSeen = entry.timestampEpoch
                    val key = entry.normalizedNumber
                    if (key !in contactCache) {
                        val contact = contactRepository.findByNumber(key)
                        contactCache[key] = contact?.id
                        nameCache[key] = contact?.displayName
                    }
                    entry.copy(
                        contactId = contactCache[key],
                        // Keep the system's cached name when no contact matches;
                        // never erase it with null.
                        contactNameSnapshot = nameCache[key] ?: entry.contactNameSnapshot
                    )
                }
                callLogRepository.insertBatch(enriched)
            }
            if (maxSeen > watermark) preferences.setLastArchivedCallTimestamp(maxSeen)
            Result.success()
        } catch (e: SecurityException) {
            // Permission not granted yet — not a failure, just nothing to do.
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount >= 3) Result.failure() else Result.retry()
        }
    }

    /** Streams the system call log in batches so a decade of history never sits in memory at once. */
    private suspend fun readSystemCallLogSince(
        sinceEpoch: Long,
        onBatch: suspend (List<CallLogEntity>) -> Unit
    ) {
        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
            CallLog.Calls.PHONE_ACCOUNT_ID
        )
        val cursor = applicationContext.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            "${CallLog.Calls.DATE} > ?",
            arrayOf(sinceEpoch.toString()),
            "${CallLog.Calls.DATE} ASC"
        ) ?: return

        cursor.use { c ->
            val idIdx = c.getColumnIndexOrThrow(CallLog.Calls._ID)
            val numberIdx = c.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
            val nameIdx = c.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
            val typeIdx = c.getColumnIndexOrThrow(CallLog.Calls.TYPE)
            val dateIdx = c.getColumnIndexOrThrow(CallLog.Calls.DATE)
            val durationIdx = c.getColumnIndexOrThrow(CallLog.Calls.DURATION)
            val simIdx = c.getColumnIndexOrThrow(CallLog.Calls.PHONE_ACCOUNT_ID)

            var batch = mutableListOf<CallLogEntity>()
            while (c.moveToNext()) {
                val rawNumber = c.getString(numberIdx) ?: "Unknown"
                batch += CallLogEntity(
                    rawNumber = rawNumber,
                    normalizedNumber = normalizeNumber(rawNumber),
                    contactNameSnapshot = c.getString(nameIdx),
                    callType = mapSystemType(c.getInt(typeIdx)),
                    timestampEpoch = c.getLong(dateIdx),
                    durationSeconds = c.getInt(durationIdx),
                    simLabel = c.getString(simIdx),
                    systemCallId = c.getLong(idIdx)
                )
                if (batch.size >= BATCH_SIZE) {
                    onBatch(batch)
                    batch = mutableListOf()
                }
            }
            if (batch.isNotEmpty()) onBatch(batch)
        }
    }

    private fun mapSystemType(systemType: Int): CallType = when (systemType) {
        CallLog.Calls.INCOMING_TYPE -> CallType.INCOMING
        CallLog.Calls.OUTGOING_TYPE -> CallType.OUTGOING
        CallLog.Calls.MISSED_TYPE -> CallType.MISSED
        CallLog.Calls.REJECTED_TYPE -> CallType.REJECTED
        CallLog.Calls.BLOCKED_TYPE -> CallType.BLOCKED
        else -> CallType.UNKNOWN
    }

    companion object {
        private const val BATCH_SIZE = 500
        private const val REWIND_MS = 24L * 60 * 60 * 1000
    }
}
