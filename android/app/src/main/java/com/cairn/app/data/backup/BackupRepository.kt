package com.cairn.app.data.backup

import android.content.Context
import com.cairn.app.data.local.db.CairnDatabase
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.data.security.BackupCrypto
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
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates the whole backup lifecycle. The API layer only ever sees
 * bytes that already went through [BackupCrypto.encrypt] — this class is
 * the single choke point where a plaintext DB export exists transiently
 * on local disk, never on the wire.
 *
 * Backup format: a plaintext SQLite export of the archive (via SQLCipher
 * sqlcipher_export), encrypted with AES-256-GCM under a key derived from
 * the user's backup passphrase. Because the inner file is plaintext, a
 * backup can be restored on a different device: restore decrypts it,
 * re-keys it with this device's DB passphrase, and swaps it in.
 */
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: CairnDatabase,
    private val keyManager: DbKeyManager,
    private val preferences: PreferencesRepository,
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    private val backupDir get() = File(context.filesDir, "backups").apply { mkdirs() }

    /** Build an API client for the user-configured backend URL. */
    private suspend fun api(): BackupApi {
        val baseUrl = preferences.current().backendBaseUrl.trim()
        require(baseUrl.startsWith("https://")) { "Backend URL must start with https://" }
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(BackupApi::class.java)
    }

    // ---- Local backup ----

    suspend fun createEncryptedBackup(passphrase: CharArray): File = withContext(Dispatchers.IO) {
        val plain = File(backupDir, "export_${System.currentTimeMillis()}.db")
        try {
            database.exportPlaintextBlocking(plain.absolutePath)
            val encrypted = BackupCrypto.encrypt(plain.readBytes(), passphrase)
            val outFile = File(backupDir, "cairn_backup_${System.currentTimeMillis()}.enc")
            outFile.writeBytes(encrypted.toByteArray())
            outFile
        } finally {
            plain.delete() // never leave a plaintext copy on disk longer than necessary
            passphrase.fill('\u0000')
        }
    }

    fun listLocalBackups(): List<File> =
        // pre_restore.db.enc is the raw device-encrypted safety copy, not a
        // CAIRN1 passphrase backup; never offer it for restore.
        backupDir.listFiles { f -> f.extension == "enc" && f.name != "pre_restore.db.enc" }
            ?.sortedByDescending { it.lastModified() }.orEmpty()

    fun deleteLocalBackup(file: File): Boolean = file.delete()

    /**
     * Restore an encrypted backup: decrypt, validate, re-key with this
     * device's DB passphrase, and swap in as the live database. The caller
     * must restart the process afterwards so Hilt/Room reopen the new file.
     * A safety copy of the pre-restore DB is kept in backups/pre_restore.db.enc
     * (still encrypted with the device key) until the next successful backup.
     */
    suspend fun restoreEncryptedBackup(encryptedFile: File, passphrase: CharArray): Unit =
        withContext(Dispatchers.IO) {
            val plainBytes = try {
                val encrypted = BackupCrypto.EncryptedBackup.fromByteArray(encryptedFile.readBytes())
                BackupCrypto.decrypt(encrypted, passphrase)
            } finally {
                passphrase.fill('\u0000')
            }
            val header = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
            require(plainBytes.size > header.size && plainBytes.copyOf(header.size).contentEquals(header)) {
                "Decrypted backup is not a valid Cairn database"
            }

            val dbFile = context.getDatabasePath(CairnDatabase.DB_NAME)
            val staged = File(backupDir, "restore_staged.db")
            staged.writeBytes(plainBytes)

            // Re-key the plaintext export with this device's passphrase so the
            // normal Room/SQLCipher open path works after the swap.
            System.loadLibrary("sqlcipher")
            val devicePassphrase = keyManager.getOrCreatePassphraseString()
            val raw = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                staged.absolutePath, "", null,
                net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE, null
            )
            try {
                // System call-log ids are per-device; a restored archive's ids
                // would collide with this device's own sequence and silently
                // drop new calls via the unique index. Clear them (the
                // composite dedupe index still prevents duplicates).
                try { raw.execSQL("UPDATE call_logs SET systemCallId = NULL") } catch (_: Exception) { }
                raw.execSQL("PRAGMA rekey = '${devicePassphrase.replace("'", "''")}'")
            } finally {
                raw.close()
            }

            CairnDatabase.closeInstance()
            // Safety copy of the current (device-encrypted) DB, then swap.
            if (dbFile.exists()) {
                dbFile.copyTo(File(backupDir, "pre_restore.db.enc"), overwrite = true)
            }
            File(dbFile.path + "-wal").delete()
            File(dbFile.path + "-shm").delete()
            staged.copyTo(dbFile, overwrite = true)
            staged.delete()
            // The restored archive may be older than this device's watermark;
            // reset it so the next archival run re-reads the full system log
            // (dedupe indexes absorb the overlap) instead of skipping calls
            // made after the backup was taken.
            preferences.setLastArchivedCallTimestamp(0L)
        }

    // ---- Cloud backup (optional, user's own backend) ----

    suspend fun register(email: String, password: String): String = withContext(Dispatchers.IO) {
        // Backend register returns the user (201); log in to obtain a token.
        api().register(AuthRequest(email.trim(), password))
        val auth = api().login(AuthRequest(email.trim(), password))
        preferences.setAuth(auth.accessToken, email.trim())
        email.trim()
    }

    suspend fun login(email: String, password: String): String = withContext(Dispatchers.IO) {
        val auth = api().login(AuthRequest(email.trim(), password))
        preferences.setAuth(auth.accessToken, email.trim())
        email.trim()
    }

    suspend fun signOut() = preferences.setAuth(null, null)

    private suspend fun requireToken(): String =
        preferences.current().authToken ?: throw IllegalStateException("Sign in to your backend first")

    suspend fun uploadBackup(encryptedFile: File, deviceName: String): BackupMeta =
        withContext(Dispatchers.IO) {
            val part = MultipartBody.Part.createFormData(
                "file", encryptedFile.name,
                encryptedFile.asRequestBody("application/octet-stream".toMediaType())
            )
            val deviceBody = deviceName.toRequestBody("text/plain".toMediaType())
            api().upload("Bearer ${requireToken()}", part, deviceBody)
        }

    suspend fun listRemoteBackups(): List<BackupMeta> =
        withContext(Dispatchers.IO) { api().list("Bearer ${requireToken()}") }

    suspend fun downloadBackup(id: String): File = withContext(Dispatchers.IO) {
        val body = api().download("Bearer ${requireToken()}", id)
        val out = File(backupDir, "cairn_backup_remote_$id.enc")
        body.byteStream().use { input -> out.outputStream().use { input.copyTo(it) } }
        out
    }

    suspend fun deleteRemoteBackup(id: String) =
        withContext(Dispatchers.IO) { api().delete("Bearer ${requireToken()}", id) }
}
