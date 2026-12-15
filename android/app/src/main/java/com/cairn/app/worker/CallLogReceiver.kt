package com.cairn.app.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager

/**
 * Fires on call state changes. Only the transition back to IDLE matters:
 * that's when the system call-log row is finalized. We then nudge
 * [CallArchiveWorker] to reconcile anything newer than the watermark.
 * Exported=false in the manifest — system broadcasts are still delivered,
 * but other apps can't spoof-trigger the archiver.
 */
class CallLogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
        if (state == TelephonyManager.EXTRA_STATE_IDLE) {
            ArchiveSync.enqueueCallArchive(context)
        }
    }
}
