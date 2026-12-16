package com.cairn.app.data.backup

import com.cairn.app.data.security.BackupException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * What a v2 backup contains, shown to the user before they confirm a
 * restore. Lives *inside* the encrypted payload, so counts/dates never leak
 * to the backup server.
 */
@Serializable
data class BackupManifest(
    val formatVersion: Int = 2,
    val createdAtEpoch: Long = 0L,
    val appVersion: String = "",
    val contacts: Int = 0,
    val calls: Int = 0,
    val notes: Int = 0,
    val tags: Int = 0,
    val recordings: Int = 0,
    val includesSettings: Boolean = false
)

/** Summary shown in the restore-confirmation UI (works for legacy too). */
data class RestoreSummary(
    val createdAtEpoch: Long?,
    val appVersion: String?,
    val contacts: Int,
    val calls: Int,
    val notes: Int,
    val tags: Int,
    val recordings: Int,
    val includesSettings: Boolean,
    val legacyFormat: Boolean
)

/**
 * The v2 backup payload (before encryption) is a zip:
 *   manifest.json      — [BackupManifest]
 *   database.db        — plaintext SQLite export (contacts, numbers, notes,
 *                        tags/groups, call history)
 *   preferences.json   — settings/profile/avatar/wallpaper choices
 *   recordings/…       — call recording audio files
 *   contact_photos/…   — contact photo files referenced by the database
 *   files/…            — custom avatar / call wallpaper files
 *
 * Legacy v1 payloads are the bare plaintext database; [parse] detects and
 * wraps them so old backups restore through the same path.
 */
object BackupArchive {

    const val ENTRY_MANIFEST = "manifest.json"
    const val ENTRY_DATABASE = "database.db"
    const val ENTRY_PREFERENCES = "preferences.json"

    private val SQLITE_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    // Zip-bomb guards: a backup is a phone archive, not a data centre.
    private const val MAX_TOTAL_BYTES = 600L * 1024 * 1024
    private const val MAX_ENTRIES = 10_000

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    class Parsed(
        val manifest: BackupManifest?,
        val databaseBytes: ByteArray,
        val preferencesJson: String?,
        /** Extra files by zip entry name (recordings/, contact_photos/, files/). */
        val extraFiles: Map<String, ByteArray>,
        val legacyFormat: Boolean
    )

    fun build(
        manifest: BackupManifest,
        databaseBytes: ByteArray,
        preferencesJson: String?,
        extraFiles: Map<String, ByteArray>
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            entry(ENTRY_MANIFEST, json.encodeToString(BackupManifest.serializer(), manifest)
                .toByteArray(Charsets.UTF_8))
            entry(ENTRY_DATABASE, databaseBytes)
            if (preferencesJson != null) {
                entry(ENTRY_PREFERENCES, preferencesJson.toByteArray(Charsets.UTF_8))
            }
            extraFiles.forEach { (name, bytes) ->
                require(isSafeEntryName(name)) { "Unsafe backup entry name" }
                entry(name, bytes)
            }
        }
        return out.toByteArray()
    }

    fun parse(payload: ByteArray): Parsed {
        if (isSqlite(payload)) {
            // Legacy v1: bare plaintext database.
            return Parsed(null, payload, null, emptyMap(), legacyFormat = true)
        }
        var manifest: BackupManifest? = null
        var database: ByteArray? = null
        var preferences: String? = null
        val extras = LinkedHashMap<String, ByteArray>()
        var total = 0L
        var count = 0
        try {
            ZipInputStream(ByteArrayInputStream(payload)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    count++
                    if (count > MAX_ENTRIES) throw BackupException.Corrupt()
                    val name = entry.name
                    if (!isSafeEntryName(name)) throw BackupException.Corrupt()
                    val bytes = zip.readBytes()
                    total += bytes.size
                    if (total > MAX_TOTAL_BYTES) throw BackupException.Corrupt()
                    when (name) {
                        ENTRY_MANIFEST -> manifest = runCatching {
                            json.decodeFromString(
                                BackupManifest.serializer(),
                                bytes.toString(Charsets.UTF_8)
                            )
                        }.getOrNull()
                        ENTRY_DATABASE -> database = bytes
                        ENTRY_PREFERENCES -> preferences = bytes.toString(Charsets.UTF_8)
                        else -> if (!entry.isDirectory) extras[name] = bytes
                    }
                    zip.closeEntry()
                }
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException.Corrupt()
        }
        val db = database ?: throw BackupException.Corrupt()
        if (!isSqlite(db)) throw BackupException.Corrupt()
        if (manifest != null && manifest!!.formatVersion > 2) {
            throw BackupException.Unsupported()
        }
        return Parsed(manifest, db, preferences, extras, legacyFormat = false)
    }

    fun isSqlite(bytes: ByteArray): Boolean =
        bytes.size > SQLITE_HEADER.size &&
            bytes.copyOf(SQLITE_HEADER.size).contentEquals(SQLITE_HEADER)

    /** No absolute paths, no traversal, no backslashes. */
    fun isSafeEntryName(name: String): Boolean =
        name.isNotBlank() &&
            !name.startsWith("/") &&
            !name.contains('\\') &&
            name.split('/').none { it == ".." || it.isEmpty() && name.length > 1 && !name.endsWith("/") }
}
