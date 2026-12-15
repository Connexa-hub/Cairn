package com.cairn.app.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the SQLCipher database passphrase.
 *
 * The passphrase is 32 random bytes, hex-encoded to a 64-char ASCII string.
 * Hex (rather than raw bytes) is deliberate: the same string can be used in
 * `PRAGMA rekey` during backup restore, and it avoids any ambiguity about
 * zero bytes / encoding in SQLCipher's passphrase handling. It is stored
 * wrapped by an Android Keystore key (hardware-backed on supported devices).
 * The UI-layer biometric/device-credential gate (see BiometricAuthManager)
 * controls when the app opens; the wrapping key itself does not require
 * per-use authentication, so background archival workers can still write.
 */
@Singleton
class DbKeyManager @Inject constructor(@ApplicationContext private val context: Context) {

    private val keystoreAlias = "cairn_db_wrapping_key"
    private val passphraseFileName = "db_passphrase.enc"

    private fun getOrCreateWrappingKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(keystoreAlias, null) as? SecretKey)?.let { return it }

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        keyGen.init(
            KeyGenParameterSpec.Builder(
                keystoreAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(false) // UI gate handles unlock; workers need background access
                .build()
        )
        return keyGen.generateKey()
    }

    /** Passphrase bytes for SupportOpenHelperFactory (ASCII hex). */
    fun getOrCreatePassphrase(): ByteArray = getOrCreatePassphraseString().toByteArray(Charsets.US_ASCII)

    /** Passphrase as a string, for PRAGMA rekey during restore. Never log this. */
    fun getOrCreatePassphraseString(): String {
        val file = File(context.filesDir, passphraseFileName)
        if (!file.exists()) {
            val random = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val hex = random.joinToString("") { "%02x".format(it) }
            writeWrapped(file, hex.toByteArray(Charsets.US_ASCII))
            return hex
        }
        return String(readWrapped(file), Charsets.US_ASCII)
    }

    private fun writeWrapped(file: File, plaintext: ByteArray) {
        val key = getOrCreateWrappingKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        // Write-then-rename so a crash mid-write can't leave a truncated key file.
        val tmp = File(file.parentFile, "$passphraseFileName.tmp")
        tmp.writeBytes(iv + ciphertext)
        tmp.renameTo(file)
    }

    private fun readWrapped(file: File): ByteArray {
        val key = getOrCreateWrappingKey()
        val bytes = file.readBytes()
        require(bytes.size > 12) { "Stored database key is corrupted" }
        val iv = bytes.copyOfRange(0, 12)
        val ciphertext = bytes.copyOfRange(12, bytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }
}
