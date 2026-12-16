package com.cairn.app.data.security

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Plain-language backup failures. The [userMessage] is the only text the UI
 * may show — raw exception messages must never reach the screen (a previous
 * build surfaced a SQLCipher error containing key material).
 */
sealed class BackupException(val userMessage: String) : Exception(userMessage) {
    class WrongPassphrase : BackupException(
        "That passphrase doesn't match this backup. Check it and try again."
    )
    class Corrupt : BackupException(
        "This backup file looks damaged, so Cairn didn't change anything. " +
            "Try another copy of the backup if you have one."
    )
    class NotACairnBackup : BackupException("That file isn't a Cairn backup.")
    class Unsupported : BackupException(
        "This backup was made by a newer version of Cairn. Update Cairn, then restore it."
    )
    class EmptyPassphrase : BackupException("Enter a backup passphrase first.")
    class Generic(message: String) : BackupException(message)
}

/**
 * Zero-knowledge backup encryption. The server (Render) only ever receives
 * the output of [encrypt]; the passphrase is never transmitted, cached, or
 * logged. If the user forgets it, the backup is permanently unrecoverable —
 * a deliberate trade-off stated in the UI.
 *
 * Format v2 ("CAIRN2"), self-describing:
 *   [magic 6B][iterations 4B][saltLen 1B][salt][nonceLen 1B][nonce]
 *   [SHA-256 of ciphertext 32B][AES-256-GCM ciphertext]
 * The checksum lets restore tell a damaged file (checksum mismatch) apart
 * from a wrong passphrase (checksum fine, GCM tag fails) — otherwise the
 * two are cryptographically indistinguishable.
 *
 * Format v1 ("CAIRN1", no checksum) is still readable so backups made by
 * v1.4.2 and earlier restore fine.
 */
object BackupCrypto {

    private const val PBKDF2_ITERATIONS = 600_000
    private const val KEY_LENGTH_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val CHECKSUM_BYTES = 32
    private val MAGIC_V1 = "CAIRN1".toByteArray(Charsets.US_ASCII)
    private val MAGIC_V2 = "CAIRN2".toByteArray(Charsets.US_ASCII)

    data class EncryptedBackup(
        val salt: ByteArray,
        val nonce: ByteArray,
        val iterations: Int,
        val ciphertext: ByteArray,
        val formatVersion: Int = 2
    ) {
        fun toByteArray(): ByteArray {
            val out = ByteArrayOutputStream()
            DataOutputStream(out).use { d ->
                d.write(if (formatVersion >= 2) MAGIC_V2 else MAGIC_V1)
                d.writeInt(iterations)
                d.writeByte(salt.size); d.write(salt)
                d.writeByte(nonce.size); d.write(nonce)
                if (formatVersion >= 2) {
                    d.write(MessageDigest.getInstance("SHA-256").digest(ciphertext))
                }
                d.write(ciphertext)
            }
            return out.toByteArray()
        }

        companion object {
            fun fromByteArray(bytes: ByteArray): EncryptedBackup {
                if (bytes.size <= MAGIC_V2.size + 16) throw BackupException.NotACairnBackup()
                val din = DataInputStream(bytes.inputStream())
                val magic = ByteArray(MAGIC_V2.size).also { din.readFully(it) }
                val version = when {
                    magic.contentEquals(MAGIC_V2) -> 2
                    magic.contentEquals(MAGIC_V1) -> 1
                    else -> throw BackupException.NotACairnBackup()
                }
                try {
                    val iterations = din.readInt()
                    // Bound the work a corrupt/hostile file can make us do.
                    if (iterations !in 100_000..2_000_000) throw BackupException.Unsupported()
                    val saltLen = din.readByte().toInt()
                    if (saltLen !in 8..64) throw BackupException.Corrupt()
                    val salt = ByteArray(saltLen).also { din.readFully(it) }
                    val nonceLen = din.readByte().toInt()
                    if (nonceLen !in 8..32) throw BackupException.Corrupt()
                    val nonce = ByteArray(nonceLen).also { din.readFully(it) }
                    val checksum = if (version >= 2) {
                        ByteArray(CHECKSUM_BYTES).also { din.readFully(it) }
                    } else null
                    val ciphertext = din.readBytes()
                    if (ciphertext.isEmpty()) throw BackupException.Corrupt()
                    if (checksum != null) {
                        val actual = MessageDigest.getInstance("SHA-256").digest(ciphertext)
                        if (!MessageDigest.isEqual(checksum, actual)) {
                            throw BackupException.Corrupt()
                        }
                    }
                    return EncryptedBackup(salt, nonce, iterations, ciphertext, version)
                } catch (e: BackupException) {
                    throw e
                } catch (e: Exception) {
                    // Truncated header etc. — damaged file, plain language.
                    throw BackupException.Corrupt()
                }
            }
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        if (passphrase.isEmpty()) throw BackupException.EmptyPassphrase()
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_LENGTH_BITS)
        try {
            val keyBytes = factory.generateSecret(spec).encoded
            return SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    fun encrypt(plaintext: ByteArray, passphrase: CharArray): EncryptedBackup {
        if (passphrase.isEmpty()) throw BackupException.EmptyPassphrase()
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
        val key = deriveKey(passphrase, salt, PBKDF2_ITERATIONS)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, nonce))
        val ciphertext = cipher.doFinal(plaintext)
        return EncryptedBackup(salt, nonce, PBKDF2_ITERATIONS, ciphertext, formatVersion = 2)
    }

    fun decrypt(backup: EncryptedBackup, passphrase: CharArray): ByteArray {
        if (passphrase.isEmpty()) throw BackupException.EmptyPassphrase()
        val key = deriveKey(passphrase, backup.salt, backup.iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, backup.nonce))
        return try {
            cipher.doFinal(backup.ciphertext)
        } catch (e: AEADBadTagException) {
            // v2 files already passed their checksum, so this is the
            // passphrase. v1 has no checksum: wrong passphrase or damage
            // look identical, and the message covers both honestly.
            if (backup.formatVersion >= 2) throw BackupException.WrongPassphrase()
            throw BackupException.Generic(
                "Couldn't open this backup — the passphrase may be wrong, " +
                    "or the file may be damaged. Nothing was changed."
            )
        }
    }

    /** Convenience: parse + decrypt in one step. */
    fun decryptBytes(bytes: ByteArray, passphrase: CharArray): ByteArray =
        decrypt(EncryptedBackup.fromByteArray(bytes), passphrase)
}
