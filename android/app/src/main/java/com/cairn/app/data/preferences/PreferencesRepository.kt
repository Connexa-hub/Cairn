package com.cairn.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

val Context.cairnDataStore: DataStore<Preferences> by preferencesDataStore(name = "cairn_prefs")

data class CairnPreferences(
    val onboardingDone: Boolean = false,
    val lockEnabled: Boolean = true,
    val autoLockMinutes: Int = 1,
    val darkTheme: Boolean = true,
    val dynamicColor: Boolean = false,
    val themeMode: String = "dark", // dark | light | system
    val accentColorArgb: Long = 0xFF00D632L,
    val screenshotProtection: Boolean = false,
    val simSelectionMode: String = "ask", // ask | sim1 | sim2
    val perContactSim: String = "", // "contactId=slot;..." slot 0/1
    val whatsappEnhancement: Boolean = true,
    val flashCall: Boolean = false,
    val unknownIdentification: Boolean = true,
    val blockedNumbers: Set<String> = emptySet(),
    val callWallpaperPath: String? = null,
    val callWallpaperIsVideo: Boolean = false,
    val sortByLastName: Boolean = false,
    val nameFormatLastFirst: Boolean = false,
    val hideDuplicates: Boolean = true,
    val contactsToDisplay: String = "all", // all | phone | favorites
    val defaultStorage: String = "device",
    val autoRecordCalls: Boolean = false,
    val noiseSuppression: Boolean = true,
    val callerIdDisplay: String = "name_number",
    val vibrateOnCall: Boolean = true,
    /**
     * What Cairn should call the user in greetings. Blank until the user
     * chooses a name (onboarding / My Profile / Settings); never hard-coded.
     */
    val profileName: String = "",
    /** Default avatar when a contact has no photo: cairn | initials | custom. */
    val avatarStyle: String = "cairn",
    /** App-storage path of the user's custom default-avatar picture. */
    val customAvatarPath: String? = null,
    /** Where Cairn opens on cold start: recents | contacts | home | dialpad. */
    val startRoute: String = "recents",
    /** Recent search queries, most recent first, capped at 12. */
    val searchHistory: List<String> = emptyList(),
    /** Recents catalogs repeated calls from one number into one row (v1.5.2). */
    val groupRepeatedCalls: Boolean = true,
    /** Separate "Phone" launcher entry beside Cairn (v1.5.2). */
    val showPhoneIcon: Boolean = true,
    val authEmail: String? = null,
    val lastArchivedCallTimestamp: Long = 0L
)

@Singleton
class PreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val store get() = context.cairnDataStore

    val preferences: Flow<CairnPreferences> = store.data.map { p ->
        CairnPreferences(
            onboardingDone = p[ONBOARDING_DONE] ?: false,
            lockEnabled = p[LOCK_ENABLED] ?: true,
            autoLockMinutes = p[AUTO_LOCK_MINUTES] ?: 1,
            darkTheme = p[DARK_THEME] ?: true,
            dynamicColor = p[DYNAMIC_COLOR] ?: false,
            themeMode = p[THEME_MODE] ?: if (p[DARK_THEME] == false) "light" else "dark",
            accentColorArgb = p[ACCENT_COLOR] ?: 0xFF00D632L,
            screenshotProtection = p[SCREENSHOT_PROTECTION] ?: false,
            simSelectionMode = p[SIM_SELECTION_MODE] ?: "ask",
            perContactSim = p[PER_CONTACT_SIM] ?: "",
            whatsappEnhancement = p[WHATSAPP_ENHANCEMENT] ?: true,
            flashCall = p[FLASH_CALL] ?: false,
            unknownIdentification = p[UNKNOWN_ID] ?: true,
            blockedNumbers = p[BLOCKED_NUMBERS] ?: emptySet(),
            callWallpaperPath = p[CALL_WALLPAPER],
            callWallpaperIsVideo = p[CALL_WALLPAPER_VIDEO] ?: false,
            sortByLastName = p[SORT_LAST_NAME] ?: false,
            nameFormatLastFirst = p[NAME_LAST_FIRST] ?: false,
            hideDuplicates = p[HIDE_DUPLICATES] ?: true,
            contactsToDisplay = p[CONTACTS_DISPLAY] ?: "all",
            defaultStorage = p[DEFAULT_STORAGE] ?: "device",
            autoRecordCalls = p[AUTO_RECORD] ?: false,
            noiseSuppression = p[NOISE_SUPPRESSION] ?: true,
            callerIdDisplay = p[CALLER_ID_DISPLAY] ?: "name_number",
            vibrateOnCall = p[VIBRATE_ON_CALL] ?: true,
            profileName = p[PROFILE_NAME] ?: "",
            avatarStyle = p[AVATAR_STYLE] ?: "cairn",
            customAvatarPath = p[CUSTOM_AVATAR_PATH],
            startRoute = p[START_ROUTE] ?: "recents",
            searchHistory = decodeSearchHistory(p[SEARCH_HISTORY]),
            groupRepeatedCalls = p[GROUP_REPEATED_CALLS] ?: true,
            showPhoneIcon = p[SHOW_PHONE_ICON] ?: true,
            authEmail = p[AUTH_EMAIL],
            lastArchivedCallTimestamp = p[LAST_ARCHIVED] ?: 0L
        )
    }

    suspend fun current(): CairnPreferences = preferences.first()

    suspend fun setOnboardingDone(done: Boolean) = edit { it[ONBOARDING_DONE] = done }
    suspend fun setLockEnabled(enabled: Boolean) = edit { it[LOCK_ENABLED] = enabled }
    suspend fun setAutoLockMinutes(minutes: Int) = edit { it[AUTO_LOCK_MINUTES] = minutes }
    suspend fun setDarkTheme(dark: Boolean) = edit { it[DARK_THEME] = dark }
    suspend fun setDynamicColor(dynamic: Boolean) = edit { it[DYNAMIC_COLOR] = dynamic }
    suspend fun setThemeMode(mode: String) = edit { it[THEME_MODE] = mode; it[DARK_THEME] = mode != "light" }
    suspend fun setAccentColor(argb: Long) = edit { it[ACCENT_COLOR] = argb }
    suspend fun setScreenshotProtection(on: Boolean) = edit { it[SCREENSHOT_PROTECTION] = on }
    suspend fun setSimSelectionMode(mode: String) = edit { it[SIM_SELECTION_MODE] = mode }
    suspend fun setPerContactSim(contactId: Long, slot: Int?) = edit { prefs ->
        val map = parsePerContactSim(prefs[PER_CONTACT_SIM] ?: "").toMutableMap()
        if (slot == null) map.remove(contactId) else map[contactId] = slot
        prefs[PER_CONTACT_SIM] = map.entries.joinToString(";") { "${it.key}=${it.value}" }
    }
    suspend fun setWhatsappEnhancement(on: Boolean) = edit { it[WHATSAPP_ENHANCEMENT] = on }
    suspend fun setFlashCall(on: Boolean) = edit { it[FLASH_CALL] = on }
    suspend fun setUnknownIdentification(on: Boolean) = edit { it[UNKNOWN_ID] = on }
    suspend fun setBlockedNumbers(numbers: Set<String>) = edit { it[BLOCKED_NUMBERS] = numbers }
    suspend fun setCallWallpaper(path: String?, isVideo: Boolean) = edit {
        if (path == null) it.remove(CALL_WALLPAPER) else it[CALL_WALLPAPER] = path
        it[CALL_WALLPAPER_VIDEO] = isVideo
    }
    suspend fun setSortByLastName(on: Boolean) = edit { it[SORT_LAST_NAME] = on }
    suspend fun setNameFormatLastFirst(on: Boolean) = edit { it[NAME_LAST_FIRST] = on }
    suspend fun setHideDuplicates(on: Boolean) = edit { it[HIDE_DUPLICATES] = on }
    suspend fun setContactsToDisplay(value: String) = edit { it[CONTACTS_DISPLAY] = value }
    suspend fun setDefaultStorage(value: String) = edit { it[DEFAULT_STORAGE] = value }
    suspend fun setAutoRecordCalls(on: Boolean) = edit { it[AUTO_RECORD] = on }
    suspend fun setNoiseSuppression(on: Boolean) = edit { it[NOISE_SUPPRESSION] = on }
    suspend fun setCallerIdDisplay(value: String) = edit { it[CALLER_ID_DISPLAY] = value }
    suspend fun setVibrateOnCall(on: Boolean) = edit { it[VIBRATE_ON_CALL] = on }
    suspend fun setStartRoute(route: String) = edit { it[START_ROUTE] = route }
    suspend fun setGroupRepeatedCalls(on: Boolean) = edit { it[GROUP_REPEATED_CALLS] = on }
    suspend fun setShowPhoneIcon(on: Boolean) = edit { it[SHOW_PHONE_ICON] = on }
    suspend fun setProfileName(name: String) = edit { it[PROFILE_NAME] = name.trim() }
    suspend fun setAvatarStyle(style: String) = edit { it[AVATAR_STYLE] = style }
    suspend fun setCustomAvatarPath(path: String?) = edit {
        if (path == null) it.remove(CUSTOM_AVATAR_PATH) else it[CUSTOM_AVATAR_PATH] = path
    }

    /** Replace the whole search history (trimmed, de-duplicated, max 12). */
    suspend fun setSearchHistory(history: List<String>) = edit {
        it[SEARCH_HISTORY] = encodeSearchHistory(history)
    }

    /**
     * Record [query] at the front of the search history. Blank queries are
     * ignored; an existing identical entry (case-insensitive) moves to the
     * front instead of duplicating. Capped at [MAX_SEARCH_HISTORY].
     */
    suspend fun addSearchHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        edit { prefs ->
            val existing = decodeSearchHistory(prefs[SEARCH_HISTORY])
                .filterNot { it.equals(trimmed, ignoreCase = true) }
            prefs[SEARCH_HISTORY] = encodeSearchHistory(listOf(trimmed) + existing)
        }
    }

    suspend fun clearSearchHistory() = edit { it.remove(SEARCH_HISTORY) }
    suspend fun setLastArchivedCallTimestamp(epoch: Long) = edit { it[LAST_ARCHIVED] = epoch }

    suspend fun setAuthEmail(email: String?) = edit {
        if (email == null) it.remove(AUTH_EMAIL) else it[AUTH_EMAIL] = email
        // Clean up any token an older build left in plain preferences;
        // tokens now live Keystore-wrapped in AuthTokenStore.
        it.remove(AUTH_TOKEN)
        it.remove(BACKEND_URL)
    }

    /**
     * Settings snapshot for encrypted backups. Deliberately excludes the
     * account email/token and device-local bookkeeping — a backup restores
     * how Cairn looks and behaves, not who is signed in.
     */
    fun snapshotJson(prefs: CairnPreferences): String = buildJsonObject {
        put("profileName", prefs.profileName)
        put("themeMode", prefs.themeMode)
        put("accentColorArgb", prefs.accentColorArgb)
        put("avatarStyle", prefs.avatarStyle)
        put("startRoute", prefs.startRoute)
        put("simSelectionMode", prefs.simSelectionMode)
        put("whatsappEnhancement", prefs.whatsappEnhancement)
        put("noiseSuppression", prefs.noiseSuppression)
        put("autoRecordCalls", prefs.autoRecordCalls)
        put("vibrateOnCall", prefs.vibrateOnCall)
        put("callerIdDisplay", prefs.callerIdDisplay)
        put("sortByLastName", prefs.sortByLastName)
        put("nameFormatLastFirst", prefs.nameFormatLastFirst)
        put("hideDuplicates", prefs.hideDuplicates)
        put("contactsToDisplay", prefs.contactsToDisplay)
        put("blockedNumbers", prefs.blockedNumbers.joinToString("\n"))
        put("groupRepeatedCalls", prefs.groupRepeatedCalls)
        put("showPhoneIcon", prefs.showPhoneIcon)
        put("lockEnabled", prefs.lockEnabled)
        put("autoLockMinutes", prefs.autoLockMinutes)
    }.toString()

    /** Apply a [snapshotJson] from a restored backup. Unknown keys ignored. */
    suspend fun applySnapshotJson(raw: String) {
        val obj = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            ?: return
        fun str(key: String) = (obj[key] as? JsonPrimitive)?.contentOrNull
        fun bool(key: String) = (obj[key] as? JsonPrimitive)?.booleanOrNull
        edit { prefs ->
            str("profileName")?.let { prefs[PROFILE_NAME] = it }
            str("themeMode")?.takeIf { it in setOf("dark", "light", "system") }?.let {
                prefs[THEME_MODE] = it; prefs[DARK_THEME] = it != "light"
            }
            (obj["accentColorArgb"] as? JsonPrimitive)?.longOrNull?.let {
                prefs[ACCENT_COLOR] = it
            }
            str("avatarStyle")?.let { prefs[AVATAR_STYLE] = it }
            str("startRoute")?.let { prefs[START_ROUTE] = it }
            str("simSelectionMode")?.let { prefs[SIM_SELECTION_MODE] = it }
            bool("whatsappEnhancement")?.let { prefs[WHATSAPP_ENHANCEMENT] = it }
            bool("noiseSuppression")?.let { prefs[NOISE_SUPPRESSION] = it }
            bool("autoRecordCalls")?.let { prefs[AUTO_RECORD] = it }
            bool("vibrateOnCall")?.let { prefs[VIBRATE_ON_CALL] = it }
            str("callerIdDisplay")?.let { prefs[CALLER_ID_DISPLAY] = it }
            bool("sortByLastName")?.let { prefs[SORT_LAST_NAME] = it }
            bool("nameFormatLastFirst")?.let { prefs[NAME_LAST_FIRST] = it }
            bool("hideDuplicates")?.let { prefs[HIDE_DUPLICATES] = it }
            str("contactsToDisplay")?.let { prefs[CONTACTS_DISPLAY] = it }
            str("blockedNumbers")?.let {
                prefs[BLOCKED_NUMBERS] = it.split("\n").filter { n -> n.isNotBlank() }.toSet()
            }
            bool("groupRepeatedCalls")?.let { prefs[GROUP_REPEATED_CALLS] = it }
            bool("showPhoneIcon")?.let { prefs[SHOW_PHONE_ICON] = it }
            bool("lockEnabled")?.let { prefs[LOCK_ENABLED] = it }
            (obj["autoLockMinutes"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()?.let {
                prefs[AUTO_LOCK_MINUTES] = it
            }
        }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        store.edit(block)
    }

    companion object {
        const val MAX_SEARCH_HISTORY = 12

        /**
         * Search history is stored as one newline-joined string so order
         * (most recent first) survives, unlike a string set. Newlines inside
         * a query are flattened to spaces on encode.
         */
        fun encodeSearchHistory(history: List<String>): String =
            history.asSequence()
                .map { it.replace('\n', ' ').replace('\r', ' ').trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .take(MAX_SEARCH_HISTORY)
                .joinToString("\n")

        fun decodeSearchHistory(raw: String?): List<String> =
            raw?.split("\n")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.take(MAX_SEARCH_HISTORY)
                ?: emptyList()

        fun parsePerContactSim(raw: String): Map<Long, Int> =
            raw.split(";").mapNotNull { part ->
                val kv = part.split("=")
                if (kv.size == 2) kv[0].toLongOrNull()?.let { id -> kv[1].toIntOrNull()?.let { id to it } } else null
            }.toMap()
        private val THEME_MODE = stringPreferencesKey("theme_mode")
        private val ACCENT_COLOR = longPreferencesKey("accent_color_argb")
        private val SCREENSHOT_PROTECTION = booleanPreferencesKey("screenshot_protection")
        private val SIM_SELECTION_MODE = stringPreferencesKey("sim_selection_mode")
        private val PER_CONTACT_SIM = stringPreferencesKey("per_contact_sim")
        private val WHATSAPP_ENHANCEMENT = booleanPreferencesKey("whatsapp_enhancement")
        private val FLASH_CALL = booleanPreferencesKey("flash_call")
        private val UNKNOWN_ID = booleanPreferencesKey("unknown_identification")
        private val BLOCKED_NUMBERS = stringSetPreferencesKey("blocked_numbers")
        private val CALL_WALLPAPER = stringPreferencesKey("call_wallpaper_path")
        private val CALL_WALLPAPER_VIDEO = booleanPreferencesKey("call_wallpaper_is_video")
        private val SORT_LAST_NAME = booleanPreferencesKey("sort_by_last_name")
        private val NAME_LAST_FIRST = booleanPreferencesKey("name_format_last_first")
        private val HIDE_DUPLICATES = booleanPreferencesKey("hide_duplicates")
        private val CONTACTS_DISPLAY = stringPreferencesKey("contacts_to_display")
        private val DEFAULT_STORAGE = stringPreferencesKey("default_storage")
        private val AUTO_RECORD = booleanPreferencesKey("auto_record_calls")
        private val NOISE_SUPPRESSION = booleanPreferencesKey("noise_suppression")
        private val CALLER_ID_DISPLAY = stringPreferencesKey("caller_id_display")
        private val VIBRATE_ON_CALL = booleanPreferencesKey("vibrate_on_call")
        private val PROFILE_NAME = stringPreferencesKey("profile_name")
        private val AVATAR_STYLE = stringPreferencesKey("avatar_style")
        private val CUSTOM_AVATAR_PATH = stringPreferencesKey("custom_avatar_path")
        private val START_ROUTE = stringPreferencesKey("start_route")
        private val SEARCH_HISTORY = stringPreferencesKey("search_history")
        private val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val LOCK_ENABLED = booleanPreferencesKey("lock_enabled")
        private val AUTO_LOCK_MINUTES = intPreferencesKey("auto_lock_minutes")
        private val DARK_THEME = booleanPreferencesKey("dark_theme")
        private val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val BACKEND_URL = stringPreferencesKey("backend_base_url")
        private val AUTH_TOKEN = stringPreferencesKey("auth_token")
        private val AUTH_EMAIL = stringPreferencesKey("auth_email")
        private val LAST_ARCHIVED = longPreferencesKey("last_archived_call_timestamp")
        private val GROUP_REPEATED_CALLS = booleanPreferencesKey("group_repeated_calls")
        private val SHOW_PHONE_ICON = booleanPreferencesKey("show_phone_icon")
    }
}
