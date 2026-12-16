package com.cairn.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

/** One favorite shown on the home-screen widget. */
data class WidgetFavorite(val name: String, val number: String)

/**
 * Widget data bridge.
 *
 * The widget runs in the launcher's process and cannot open Cairn's
 * SQLCipher database (Hilt graph, key management, lock state), so favorites
 * are cached here in plain SharedPreferences — name + number only, the same
 * data the widget displays on the home screen. The app refreshes the cache
 * whenever it runs (MainActivity collects favorite summaries); callers that
 * toggle a favorite should also call [cacheFavorites]/[refresh] for an
 * instant update.
 */
object WidgetUpdater {

    internal const val PREFS_NAME = "cairn_widget"
    internal const val KEY_COUNT = "fav_count"
    internal const val MAX_FAVORITES = 4

    internal fun nameKey(index: Int) = "fav_${index}_name"
    internal fun numberKey(index: Int) = "fav_${index}_number"

    /** Cache up to four favorites and redraw every Cairn widget. */
    fun cacheFavorites(context: Context, favorites: List<WidgetFavorite>) {
        val top = favorites
            .filter { it.name.isNotBlank() && it.number.isNotBlank() }
            .take(MAX_FAVORITES)
        val editor = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_COUNT, top.size)
        top.forEachIndexed { index, favorite ->
            editor.putString(nameKey(index), favorite.name)
            editor.putString(numberKey(index), favorite.number)
        }
        for (index in top.size until MAX_FAVORITES) {
            editor.remove(nameKey(index)).remove(numberKey(index))
        }
        editor.apply()
        refresh(context)
    }

    /** Redraw every placed Cairn widget from the cached favorites. */
    fun refresh(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, CairnWidgetProvider::class.java)
            )
            if (ids.isNotEmpty()) {
                val views = CairnWidgetProvider.buildRemoteViews(appContext)
                ids.forEach { id -> manager.updateAppWidget(id, views) }
            }
        }
    }

    internal fun cachedFavorites(context: Context): List<WidgetFavorite> {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(KEY_COUNT, 0).coerceIn(0, MAX_FAVORITES)
        return (0 until count).mapNotNull { index ->
            val name = prefs.getString(nameKey(index), null)
            val number = prefs.getString(numberKey(index), null)
            if (name.isNullOrBlank() || number.isNullOrBlank()) null
            else WidgetFavorite(name, number)
        }
    }
}
