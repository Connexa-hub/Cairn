package com.cairn.app.data.backup

import android.content.Context
import android.util.Log
import com.cairn.app.BuildConfig
import com.cairn.app.data.local.db.CairnDatabase
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.data.security.AuthTokenStore
import com.cairn.app.data.security.BackupCrypto
import com.cairn.app.data.security.BackupException
import com.cairn.app.data.security.DbKeyManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates the whole backup lifecycle. The API layer only ever sees
 * bytes that already went through [BackupCrypto.encrypt] — this class is
 * the single choke point where a plaintext export exists transiently on
 * local disk, never on the wire.
 *
 * Backup format v2: a zip ([BackupArchive]) of the plaintext SQLite export
 * + settings snapshot + recordings/photos, encrypted with AES-256-GCM
 * under a key derived from the user's backup passphrase. Legacy v1 files
 * (bare database, "CAIRN1") restore through the same path.
 *
 * Restore is two-phase and atomic: [prepareRestore] decrypts and fully
 * validates into a staged, device-encrypted database file without touching
 * live data; [applyPreparedRestore] swaps it in only after the user
 * confirms the summary. Any failure before the swap leaves the current
 * archive untouched.
 */
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: CairnDatabase,
    private val keyManager: DbKeyManager,
    private val preferences: PreferencesRepository,
    private val tokenStore: AuthTokenStore,
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    private val backupDir get() = File(context.filesDir, "backups").apply { mkdirs() }

    /** Preconfigured Cairn backup service — users never enter a URL. */
    private fun api(): BackupApi = Retrofit.Builder()
        .baseUrl(BuildConfig.BACKEND_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(BackupApi::class.java)

    // ---- Local backup ----

    suspend fun createEncryptedBackup(passphrase: CharArray): File =
        withContext(Dispatchers.IO) {
            val plain = File(backupDir, "export_${System.currentTimeMillis()}.db")
            try {
                database.exportPlaintextBlocking(plain.absolutePath)
                val prefs = preferences.current()
                val extras = collectExtraFiles(prefs.customAvatarPath, prefs.callWallpaperPath)
                val manifest = BackupManifest(
                    createdAtEpoch = System.currentTimeMillis(),
                    appVersion = BuildConfig.VERSION_NAME,
                    contacts = countRows("contacts"),
                    calls = countRows("call_logs"),
                    notes = countRows("notes"),
                    tags = countRows("tags"),
                    recordings = extras.keys.count { it.startsWith("recordings/") },
                    includesSettings = true
                )
                val payload = BackupArchive.build(
                    manifest = manifest,
                    databaseBytes = plain.readBytes(),
                    preferencesJson = preferences.snapshotJson(prefs),
                    extraFiles = extras
                )
                val encrypted = BackupCrypto.encrypt(payload, passphrase)
                val outFile = File(
                    backupDir, "cairn-backup-${System.currentTimeMillis()}.enc"
                )
                // Write-then-rename: a crash mid-write can't leave a
                // truncated file that looks like a finished backup.
                val tmp = File(backupDir, outFile.name + ".tmp")
                tmp.writeBytes(encrypted.toByteArray())
                check(tmp.renameTo(outFile)) { "backup write failed" }
                outFile
            } finally {
                plain.delete() // never leave a plaintext copy on disk
                passphrase.fill('\u0000')
            }
        }

    private fun countRows(table: String): Int = runCatching {
        database.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM $table").use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
    }.getOrDefault(0)

    /** Recordings, contact photos, custom avatar + call wallpaper files. */
    private fun collectExtraFiles(
        customAvatarPath: String?,
        callWallpaperPath: String?
    ): Map<String, ByteArray> {
        val extras = LinkedHashMap<String, ByteArray>()
        listOf("recordings", "contact_photos").forEach { dirName ->
            File(context.filesDir, dirName).listFiles()
                ?.filter { it.isFile }
                ?.forEach { extras["$dirName/${it.name}"] = it.readBytes() }
        }
        customAvatarPath?.let { path ->
            File(path).takeIf { it.isFile }?.let {
                extras["files/custom_avatar_${it.name}"] = it.readBytes()
            }
        }
        callWallpaperPath?.let { path ->
            File(path).takeIf { it.isFile }?.let {
                extras["files/call_wallpaper_${it.name}"] = it.readBytes()
            }
        }
        return extras
    }

    fun listLocalBackups(): List<File> =
        backupDir.listFiles { f ->
            f.extension == "enc" && f.name != "pre_restore.db.enc"
        }?.sortedByDescending { it.lastModified() }.orEmpty()

    fun deleteLocalBackup(file: File): Boolean = file.delete()

    /** A validated, staged restore waiting for user confirmation. */
    class PreparedRestore internal constructor(
        val summary: RestoreSummary,
        internal val stagedEncryptedDb: File,
        internal val parsed: BackupArchive.Parsed
    )

    /**
     * Phase 1: decrypt + validate + stage. Live data is not touched.
     * Throws [BackupException] with a plain-language message on any problem.
     */
    suspend fun prepareRestore(
        encryptedFile: File,
        passphrase: CharArray
    ): PreparedRestore = withContext(Dispatchers.IO) {
        val payload = try {
            BackupCrypto.decryptBytes(encryptedFile.readBytes(), passphrase)
        } finally {
            passphrase.fill('\u0000')
        }
        val parsed = BackupArchive.parse(payload)

        val stagedPlain = File(backupDir, "restore_staged_plain.db")
        val stagedEncrypted = File(backupDir, "restore_staged_encrypted.db")
        stagedPlain.delete(); stagedEncrypted.delete()
        try {
            stagedPlain.writeBytes(parsed.databaseBytes)
            val counts = validateAndConvert(stagedPlain, stagedEncrypted)
            val manifest = parsed.manifest
            val summary = RestoreSummary(
                createdAtEpoch = manifest?.createdAtEpoch
                    ?: encryptedFile.lastModified().takeIf { it > 0 },
                appVersion = manifest?.appVersion?.takeIf { it.isNotBlank() },
                contacts = counts["contacts"] ?: manifest?.contacts ?: 0,
                calls = counts["call_logs"] ?: manifest?.calls ?: 0,
                notes = counts["notes"] ?: manifest?.notes ?: 0,
                tags = counts["tags"] ?: manifest?.tags ?: 0,
                recordings = parsed.extraFiles.keys.count {
                    it.startsWith("recordings/")
                },
                includesSettings = parsed.preferencesJson != null,
                legacyFormat = parsed.legacyFormat
            )
            PreparedRestore(summary, stagedEncrypted, parsed)
        } catch (e: BackupException) {
            stagedPlain.delete(); stagedEncrypted.delete()
            throw e
        } catch (e: Exception) {
            stagedPlain.delete(); stagedEncrypted.delete()
            // Never surface the raw message (it can contain key material).
            Log.e(TAG, "prepareRestore failed: ${e.javaClass.simpleName}")
            throw BackupException.Generic(
                "Cairn couldn't open that backup, so nothing was changed. " +
                    "Try again, or use another copy of the backup."
            )
        } finally {
            stagedPlain.delete()
        }
    }

    /**
     * Validate the plaintext export and convert it to a database encrypted
     * with this device's key.
     *
     * The conversion MUST use ATTACH + sqlcipher_export. The previous build
     * ran `PRAGMA rekey` on the plaintext file, which SQLCipher rejects
     * ("PRAGMA rekey can only be run on an existing encrypted database") —
     * that was the restore failure users saw. rekey changes the key of an
     * already-encrypted database; it cannot encrypt a plaintext one.
     *
     * Returns row counts read from the validated database.
     */
    private fun validateAndConvert(plainDb: File, encryptedOut: File): Map<String, Int> {
        System.loadLibrary("sqlcipher")
        val devicePassphrase = keyManager.getOrCreatePassphraseString()
        val counts = mutableMapOf<String, Int>()
        val raw = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
            plainDb.absolutePath, "", null,
            net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE, null
        )
        try {
            raw.rawQuery("PRAGMA integrity_check", null).use { c ->
                val ok = c.moveToFirst() &&
                    c.getString(0).equals("ok", ignoreCase = true)
                if (!ok) throw BackupException.Corrupt()
            }
            // Must actually be a Cairn archive, not any SQLite file.
            val tables = mutableSetOf<String>()
            raw.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table'", null
            ).use { c -> while (c.moveToNext()) tables += c.getString(0) }
            if (!tables.containsAll(setOf("contacts", "call_logs"))) {
                throw BackupException.Corrupt()
            }
            listOf("contacts", "call_logs", "notes", "tags").forEach { table ->
                if (table in tables) {
                    raw.rawQuery("SELECT COUNT(*) FROM $table", null).use { c ->
                        if (c.moveToFirst()) counts[table] = c.getInt(0)
                    }
                }
            }
            // System call-log ids are per-device; a restored archive's ids
            // would collide with this device's sequence. Clear them (the
            // composite dedupe index still prevents duplicates).
            runCatching { raw.execSQL("UPDATE call_logs SET systemCallId = NULL") }

            val escapedPath = encryptedOut.absolutePath.replace("'", "''")
            val escapedKey = devicePassphrase.replace("'", "''")
            raw.execSQL("ATTACH DATABASE '$escapedPath' AS encrypted KEY '$escapedKey'")
            try {
                raw.rawQuery("SELECT sqlcipher_export('encrypted')", null)
                    .use { it.moveToFirst() }
            } finally {
                raw.execSQL("DETACH DATABASE encrypted")
            }
        } finally {
            raw.close()
        }

        // Prove the staged file opens with this device's key before it is
        // ever offered as a restore.
        val verify = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
            encryptedOut.absolutePath, devicePassphrase, null,
            net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY, null
        )
        try {
            verify.rawQuery("PRAGMA integrity_check", null).use { c ->
                val ok = c.moveToFirst() &&
                    c.getString(0).equals("ok", ignoreCase = true)
                if (!ok) throw BackupException.Corrupt()
            }
        } finally {
            verify.close()
        }
        return counts
    }

    fun cancelPreparedRestore(prepared: PreparedRestore) {
        prepared.stagedEncryptedDb.delete()
    }

    /**
     * Phase 2: swap the staged database in. Caller restarts the process
     * afterwards so Room/Hilt reopen the new file. On failure the
     * pre-restore safety copy is put back.
     */
    suspend fun applyPreparedRestore(prepared: PreparedRestore) =
        withContext(Dispatchers.IO) {
            val dbFile = context.getDatabasePath(CairnDatabase.DB_NAME)
            val safety = File(backupDir, "pre_restore.db.enc")
            CairnDatabase.closeInstance()
            try {
                if (dbFile.exists()) dbFile.copyTo(safety, overwrite = true)
                File(dbFile.path + "-wal").delete()
                File(dbFile.path + "-shm").delete()
                prepared.stagedEncryptedDb.copyTo(dbFile, overwrite = true)
                prepared.stagedEncryptedDb.delete()

                restoreExtraFiles(prepared.parsed)
                prepared.parsed.preferencesJson?.let {
                    preferences.applySnapshotJson(it)
                }
                // Restored archive may be older than this device's
                // watermark; reset so the next archival run re-reads the
                // full system log (dedupe indexes absorb the overlap).
                preferences.setLastArchivedCallTimestamp(0L)
            } catch (e: Exception) {
                Log.e(TAG, "applyPreparedRestore failed: ${e.javaClass.simpleName}")
                // Roll back to the safety copy so Cairn still opens.
                runCatching {
                    if (safety.exists()) {
                        File(dbFile.path + "-wal").delete()
                        File(dbFile.path + "-shm").delete()
                        safety.copyTo(dbFile, overwrite = true)
                    }
                }
                throw BackupException.Generic(
                    "Restore didn't finish, so Cairn put your current " +
                        "archive back. Nothing was lost."
                )
            }
        }

    private suspend fun restoreExtraFiles(parsed: BackupArchive.Parsed) {
        parsed.extraFiles.forEach { (name, bytes) ->
            when {
                name.startsWith("recordings/") || name.startsWith("contact_photos/") -> {
                    val dir = File(context.filesDir, name.substringBefore('/'))
                        .apply { mkdirs() }
                    File(dir, name.substringAfter('/')).writeBytes(bytes)
                }
                name.startsWith("files/custom_avatar_") -> {
                    val file = File(
                        context.filesDir,
                        name.removePrefix("files/custom_avatar_")
                    )
                    file.writeBytes(bytes)
                    preferences.setCustomAvatarPath(file.absolutePath)
                    preferences.setAvatarStyle("custom")
                }
                name.startsWith("files/call_wallpaper_") -> {
                    val file = File(
                        context.filesDir,
                        name.removePrefix("files/call_wallpaper_")
                    )
                    file.writeBytes(bytes)
                    val isVideo = file.extension.lowercase() in
                        setOf("mp4", "mov", "mkv", "webm")
                    preferences.setCallWallpaper(file.absolutePath, isVideo)
                }
            }
        }
    }

    // ---- Cairn account + cloud backup ----

    suspend fun register(email: String, password: String): String =
        withContext(Dispatchers.IO) {
            cloudCall {
                api().register(AuthRequest(email.trim(), password))
                val auth = api().login(AuthRequest(email.trim(), password))
                tokenStore.save(auth.accessToken)
                preferences.setAuthEmail(email.trim())
                email.trim()
            }
        }

    suspend fun login(email: String, password: String): String =
        withContext(Dispatchers.IO) {
            cloudCall {
                val auth = api().login(AuthRequest(email.trim(), password))
                tokenStore.save(auth.accessToken)
                preferences.setAuthEmail(email.trim())
                email.trim()
            }
        }

    suspend fun signOut() {
        tokenStore.clear()
        preferences.setAuthEmail(null)
    }

    private fun requireToken(): String = tokenStore.load()
        ?: throw BackupException.Generic("Sign in to your Cairn account first.")

    suspend fun uploadBackup(encryptedFile: File, deviceName: String): BackupMeta =
        withContext(Dispatchers.IO) {
            cloudCall {
                val part = MultipartBody.Part.createFormData(
                    "file", encryptedFile.name,
                    encryptedFile.asRequestBody("application/octet-stream".toMediaType())
                )
                val deviceBody = deviceName.toRequestBody("text/plain".toMediaType())
                api().upload("Bearer ${requireToken()}", part, deviceBody)
            }
        }

    suspend fun listRemoteBackups(): List<BackupMeta> = withContext(Dispatchers.IO) {
        cloudCall { api().list("Bearer ${requireToken()}") }
    }

    suspend fun downloadBackup(id: String): File = withContext(Dispatchers.IO) {
        cloudCall {
            val body = api().download("Bearer ${requireToken()}", id)
            val out = File(backupDir, "cairn-backup-cloud-$id.enc")
            val tmp = File(backupDir, out.name + ".tmp")
            body.byteStream().use { input ->
                tmp.outputStream().use { input.copyTo(it) }
            }
            check(tmp.renameTo(out)) { "download write failed" }
            out
        }
    }

    suspend fun deleteRemoteBackup(id: String) = withContext(Dispatchers.IO) {
        cloudCall { api().delete("Bearer ${requireToken()}", id) }
        Unit
    }

    /**
     * Map network failures to plain language. The backup service sleeps
     * when idle (free tier), so a slow first request is normal — say so
     * instead of showing a raw timeout.
     */
    private suspend fun <T> cloudCall(block: suspend () -> T): T {
        try {
            return block()
        } catch (e: BackupException) {
            throw e
        } catch (e: HttpException) {
            throw BackupException.Generic(
                when (e.code()) {
                    401 -> "That email or password doesn't match. " +
                        "Check them and try again."
                    409 -> "An account with that email already exists. " +
                        "Sign in instead."
                    413 -> "That backup is too large for cloud storage. " +
                        "Keep it as a local backup instead."
                    429 -> "Too many attempts. Wait a few minutes, then try again."
                    else -> "The backup service had a problem. Try again in a moment."
                }
            )
        } catch (e: IOException) {
            Log.e(TAG, "cloud call failed: ${e.javaClass.simpleName}")
            throw BackupException.Generic(
                "Couldn't reach your backup service. It may be waking up — " +
                    "wait a few seconds and try again."
            )
        }
    }

    private companion object {
        const val TAG = "CairnBackup"
    }
}
