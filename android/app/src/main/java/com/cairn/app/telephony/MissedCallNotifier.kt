package com.cairn.app.telephony

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.cairn.app.MainActivity
import com.cairn.app.R
import com.cairn.app.ui.navigation.Routes

/**
 * Cairn's own missed-call notification (v1.5.2).
 *
 * Before this, Cairn posted nothing for a missed call: the only
 * notification was the system's, whose tap fired a call-log VIEW intent
 * Cairn did not handle — Android showed an "open with" contacts chooser
 * that did not even list Cairn. Now Cairn (as default phone app) posts
 * its own: tap goes straight to Recents (Missed tab) via an explicit
 * intent, never a chooser; Call back / Message actions for a single
 * missed call; multiple missed calls collapse into one summary.
 * Opening Recents clears it. The manifest call-log intent filters
 * cover the system notification's tap as well.
 */
object MissedCallNotifier {

    const val CHANNEL_MISSED = "cairn_missed_calls"
    private const val NOTIFICATION_ID = 4202
    private const val REQUEST_CONTENT = 11
    private const val REQUEST_CALLBACK = 12
    private const val REQUEST_MESSAGE = 13

    data class MissedEntry(
        val number: String?,
        val displayName: String?,
        val atMillis: Long
    ) {
        val title: String
            get() = displayName?.takeIf { it.isNotBlank() }
                ?: number?.takeIf { it.isNotBlank() }
                ?: "Unknown caller"
    }

    private val entries = mutableListOf<MissedEntry>()

    /** Pure summary decision, unit-tested. */
    data class Summary(
        val title: String,
        val text: String,
        val lines: List<String>,
        val single: MissedEntry?
    )

    fun summarize(missed: List<MissedEntry>): Summary? {
        if (missed.isEmpty()) return null
        val newestFirst = missed.sortedByDescending { it.atMillis }
        return if (newestFirst.size == 1) {
            val only = newestFirst.first()
            Summary(
                title = "Missed call",
                text = only.title,
                lines = listOf(only.title),
                single = only
            )
        } else {
            Summary(
                title = "${newestFirst.size} missed calls",
                text = newestFirst.joinToString(", ") { it.title },
                lines = newestFirst.map { it.title },
                single = null
            )
        }
    }

    /** Record a missed call and (re)post the summary notification. */
    fun post(context: Context, entry: MissedEntry) {
        synchronized(entries) {
            entries.add(entry)
            // Keep the summary bounded; the archive holds the full list.
            while (entries.size > 20) entries.removeAt(0)
        }
        show(context)
    }

    /** Opening Recents acknowledges missed calls: clear list + shade. */
    fun clear(context: Context) {
        synchronized(entries) { entries.clear() }
        runCatching {
            context.getSystemService(NotificationManager::class.java)
                ?.cancel(NOTIFICATION_ID)
        }
    }

    private fun show(context: Context) {
        val summary = synchronized(entries) { summarize(entries.toList()) }
            ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return
        if (!manager.areNotificationsEnabled()) return
        createChannel(context, manager)

        // Explicit intent into Cairn Recents (Missed tab) — no chooser,
        // ever. EXTRA_ROUTE is allowlisted in MainActivity/LockRouting,
        // and the app lock still gates it when enabled.
        val contentIntent = PendingIntent.getActivity(
            context, REQUEST_CONTENT,
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, Routes.timeline(missed = true))
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(summary.title)
            .setContentText(summary.text)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setNumber(summary.lines.size)
            .setContentIntent(contentIntent)
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    context, REQUEST_CONTENT + 100,
                    Intent(context, CallActionReceiver::class.java)
                        .setAction(CallActionReceiver.ACTION_CLEAR_MISSED),
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
                )
            )
        if (summary.lines.size > 1) {
            val style = NotificationCompat.InboxStyle()
                .setBigContentTitle(summary.title)
            summary.lines.forEach { style.addLine(it) }
            builder.setStyle(style)
        }
        summary.single?.number?.takeIf { it.isNotBlank() }?.let { number ->
            builder.addAction(
                R.drawable.ic_stat_call, "Call back",
                PendingIntent.getBroadcast(
                    context, REQUEST_CALLBACK,
                    Intent(context, CallActionReceiver::class.java)
                        .setAction(CallActionReceiver.ACTION_CALLBACK)
                        .putExtra(CallActionReceiver.EXTRA_NUMBER, number),
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
                )
            )
            builder.addAction(
                R.drawable.ic_stat_call, "Message",
                PendingIntent.getActivity(
                    context, REQUEST_MESSAGE,
                    Intent(
                        Intent.ACTION_SENDTO,
                        Uri.fromParts("smsto", number, null)
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
                )
            )
        }
        runCatching { manager.notify(NOTIFICATION_ID, builder.build()) }
    }

    private fun createChannel(context: Context, manager: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_MISSED,
            "Missed calls",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Missed Cairn calls"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setShowBadge(true)
        }
        runCatching { manager.createNotificationChannel(channel) }
    }
}
