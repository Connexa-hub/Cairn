package com.cairn.app.widget

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.cairn.app.MainActivity
import com.cairn.app.R
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.telephony.SimSelection
import com.cairn.app.ui.navigation.Routes
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * Home-screen quick-dial widget: up to four favorite contacts (big initial
 * avatars, tap to call) over a black/green Cairn card, with Dial/Search
 * pills. Empty slots become shortcuts, so the widget is useful before any
 * favorite exists. Data comes from [WidgetUpdater]'s cache — never the DB.
 */
class CairnWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val views = buildRemoteViews(context)
        appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
    }

    companion object {
        private val SLOT_CONTAINERS = intArrayOf(
            R.id.widget_slot_0, R.id.widget_slot_1, R.id.widget_slot_2, R.id.widget_slot_3
        )
        private val SLOT_AVATARS = intArrayOf(
            R.id.widget_avatar_0, R.id.widget_avatar_1, R.id.widget_avatar_2, R.id.widget_avatar_3
        )
        private val SLOT_NAMES = intArrayOf(
            R.id.widget_name_0, R.id.widget_name_1, R.id.widget_name_2, R.id.widget_name_3
        )

        // Vivid avatar palette matching CairnAvatar in-app (hex, widget-safe).
        private val AVATAR_COLORS = intArrayOf(
            0xFF00D632.toInt(), 0xFF2E7CF6.toInt(), 0xFFFFB800.toInt(),
            0xFF8B5CF6.toInt(), 0xFFFF5C8A.toInt(), 0xFF00B8A9.toInt(),
            0xFFFF6B35.toInt(), 0xFF4C6FFF.toInt()
        )
        private const val SHORTCUT_DARK = 0xFF262626.toInt()

        private data class Shortcut(val label: String, val glyph: String, val route: String)

        private val SHORTCUTS = listOf(
            Shortcut("Dial", "D", Routes.dialer()),
            Shortcut("People", "P", Routes.CONTACTS),
            Shortcut("Search", "S", Routes.SEARCH),
            Shortcut("History", "H", Routes.timeline())
        )

        fun buildRemoteViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_cairn)
            val favorites = WidgetUpdater.cachedFavorites(context)
            // Accent + SIM mode from DataStore. The provider runs on the
            // app's main thread for a broadcast, so the read is tightly
            // time-boxed and any failure falls back to defaults — a widget
            // update must never ANR or crash the launcher binding.
            val prefs = runCatching {
                runBlocking {
                    withTimeoutOrNull(600) {
                        PreferencesRepository(context.applicationContext).current()
                    }
                }
            }.getOrNull() ?: CairnPreferences()
            val accent = prefs.accentColorArgb.toInt()
            // Widget card is dark: white-C Icon H, handset in the accent.
            views.setImageViewBitmap(R.id.widget_logo, cairnMarkBitmap(accent))
            val onAccent = if (luminance(accent) > 0.45f) Color.BLACK else Color.WHITE
            // Pin widget calls to the chosen SIM when the mode names one;
            // "ask" leaves the system default (a widget cannot show the
            // in-app SIM picker).
            val simHandle = when (prefs.simSelectionMode) {
                "sim1" -> SimSelection.handleForSlot(context, 0)
                "sim2" -> SimSelection.handleForSlot(context, 1)
                else -> null
            }
            val canCallDirectly = ContextCompat.checkSelfPermission(
                context, Manifest.permission.CALL_PHONE
            ) == PackageManager.PERMISSION_GRANTED

            for (slot in 0 until WidgetUpdater.MAX_FAVORITES) {
                val favorite = favorites.getOrNull(slot)
                if (favorite != null) {
                    views.setTextViewText(SLOT_NAMES[slot], firstName(favorite.name))
                    views.setImageViewBitmap(
                        SLOT_AVATARS[slot],
                        // Default avatar style applies on the widget too:
                        // "cairn" shows Icon H (white C, accent handset);
                        // initials/custom keep initials here (a widget
                        // cannot safely decode the custom picture file).
                        if (prefs.avatarStyle == "cairn") {
                            cairnAvatarBitmap(accent)
                        } else {
                            avatarBitmap(
                                PhoneGrouping.initials(favorite.name),
                                colorFor(favorite.name), Color.WHITE
                            )
                        }
                    )
                    views.setContentDescription(
                        SLOT_CONTAINERS[slot], "Call ${favorite.name}"
                    )
                    val action = if (canCallDirectly) Intent.ACTION_CALL else Intent.ACTION_DIAL
                    val callIntent = Intent(action, Uri.fromParts("tel", favorite.number, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (simHandle != null) {
                        callIntent.putExtra(
                            "android.telecom.extra.PHONE_ACCOUNT_HANDLE", simHandle
                        )
                    }
                    views.setOnClickPendingIntent(
                        SLOT_CONTAINERS[slot],
                        PendingIntent.getActivity(
                            context, 100 + slot, callIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                } else {
                    val shortcut = SHORTCUTS[(slot - favorites.size).coerceAtLeast(0) % SHORTCUTS.size]
                    val isDial = shortcut.label == "Dial"
                    views.setTextViewText(SLOT_NAMES[slot], shortcut.label)
                    views.setImageViewBitmap(
                        SLOT_AVATARS[slot],
                        avatarBitmap(
                            shortcut.glyph,
                            // Dial shortcut carries the user's accent.
                            if (isDial) accent else SHORTCUT_DARK,
                            if (isDial) onAccent else Color.WHITE
                        )
                    )
                    views.setContentDescription(SLOT_CONTAINERS[slot], "Open ${shortcut.label}")
                    views.setOnClickPendingIntent(
                        SLOT_CONTAINERS[slot],
                        routePendingIntent(context, 200 + slot, shortcut.route)
                    )
                }
            }

            views.setOnClickPendingIntent(
                R.id.widget_btn_dial,
                routePendingIntent(context, 300, Routes.dialer())
            )
            // Accent where RemoteViews allows it without replacing the
            // pill drawables (layout/drawables are not ours to restyle):
            // the Search pill label takes the accent colour.
            runCatching { views.setTextColor(R.id.widget_btn_search, accent) }
            views.setOnClickPendingIntent(
                R.id.widget_btn_search,
                routePendingIntent(context, 301, Routes.SEARCH)
            )
            views.setOnClickPendingIntent(
                R.id.widget_header,
                routePendingIntent(context, 302, Routes.HOME)
            )
            return views
        }

        private fun routePendingIntent(context: Context, requestCode: Int, route: String): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, route)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        /** Relative luminance of an ARGB colour, for on-accent contrast. */
        private fun luminance(argb: Int): Float {
            fun channel(value: Int): Float {
                val c = value / 255f
                return if (c <= 0.03928f) c / 12.92f
                else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
            }
            return 0.2126f * channel(Color.red(argb)) +
                0.7152f * channel(Color.green(argb)) +
                0.0722f * channel(Color.blue(argb))
        }

        private fun firstName(name: String): String =
            name.trim().split(Regex("\\s+")).firstOrNull()?.take(12) ?: name

        private fun colorFor(name: String): Int {
            val key = name.trim().lowercase()
            if (key.isEmpty()) return AVATAR_COLORS[0]
            return AVATAR_COLORS[abs(key.hashCode()) % AVATAR_COLORS.size]
        }

        /**
         * Icon H (bold C holding a handset) rendered for RemoteViews:
         * white C for the dark widget card, handset in the user's accent
         * (grey fallback for a near-black accent). Transparent background.
         */
        private fun cairnMarkBitmap(accent: Int): Bitmap {
            val size = 168
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val cPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = size * 0.27f
                strokeCap = Paint.Cap.ROUND
            }
            val inset = cPaint.strokeWidth / 2f
            canvas.drawArc(
                RectF(inset, inset, size - inset, size - inset),
                45f, 270f, false, cPaint
            )
            val handset = if (luminance(accent) < 0.08f) 0xFFBDBDBD.toInt() else accent
            val hPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = handset
                style = Paint.Style.STROKE
                strokeWidth = size * 0.145f
                strokeCap = Paint.Cap.ROUND
            }
            val r = size * 0.27f
            canvas.drawArc(
                RectF(size / 2f - r, size * 0.54f - r, size / 2f + r, size * 0.54f + r),
                160f, 200f, false, hPaint
            )
            return bitmap
        }

        /** Icon H on a subtle dark disc, as a favorite-slot avatar. */
        private fun cairnAvatarBitmap(accent: Int): Bitmap {
            val size = 168
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SHORTCUT_DARK }
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, disc)
            val mark = cairnMarkBitmap(accent)
            val inset = size * 0.10f
            canvas.drawBitmap(
                mark, null,
                RectF(inset, inset, size - inset, size - inset), null
            )
            return bitmap
        }

        /** Circular initial avatar rendered to a bitmap for RemoteViews. */
        private fun avatarBitmap(text: String, background: Int, foreground: Int): Bitmap {
            val size = 168
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background }
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, circlePaint)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = foreground
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = if (text.length > 1) size * 0.38f else size * 0.46f
            }
            val baseline = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(text, size / 2f, baseline, textPaint)
            return bitmap
        }
    }
}
