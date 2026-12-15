package com.cairn.app.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/** Imports/refreshes contacts from the system address book. */
@HiltWorker
class ContactsImportWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val importer: ContactsImporter
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        importer.importAll()
        Result.success()
    } catch (e: SecurityException) {
        Result.success() // permission not granted; nothing to import
    } catch (e: Exception) {
        if (runAttemptCount >= 3) Result.failure() else Result.retry()
    }
}

/**
 * Single place that knows how archival work is scheduled:
 * - [enqueueSyncNow]: contacts import first, then call archival (so calls
 *   link to contacts), as one unique chain.
 * - [enqueuePeriodic]: 6-hourly safety net in case a broadcast is missed.
 * - [enqueueCallArchive]: lightweight reconcile after a call ends.
 */
object ArchiveSync {
    private const val SYNC_NOW = "cairn_sync_now"
    private const val PERIODIC = "cairn_periodic_archive"
    private const val CALL_RECONCILE = "call_archive_reconcile"

    fun enqueueSyncNow(context: Context) {
        WorkManager.getInstance(context)
            .beginUniqueWork(SYNC_NOW, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<ContactsImportWorker>().build())
            .then(OneTimeWorkRequestBuilder<CallArchiveWorker>().build())
            .enqueue()
    }

    fun enqueueCallArchive(context: Context) {
        val request = OneTimeWorkRequestBuilder<CallArchiveWorker>()
            .setInitialDelay(5, TimeUnit.SECONDS) // let the system finalize the call row
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(CALL_RECONCILE, ExistingWorkPolicy.KEEP, request)
    }

    fun enqueuePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<CallArchiveWorker>(6, TimeUnit.HOURS).build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
