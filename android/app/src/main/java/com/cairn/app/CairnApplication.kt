package com.cairn.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.cairn.app.worker.ArchiveSync
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class CairnApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // No crash reporting SDK, no analytics SDK, no ad SDK is ever
        // initialized here. The only background work is the archival
        // safety net (6-hourly reconcile; no-ops without permissions).
        ArchiveSync.enqueuePeriodic(this)
    }
}
