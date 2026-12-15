package com.cairn.app

import com.cairn.app.data.security.BackupCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupCryptoTest {

    @Test fun roundTrip() {
        val plain = "SQLite format 3\u0000fake-db-bytes".toByteArray()
        val encrypted = BackupCrypto.encrypt(plain, "correct horse battery".toCharArray())
        val restored = BackupCrypto.decrypt(
            BackupCrypto.EncryptedBackup.fromByteArray(encrypted.toByteArray()),
            "correct horse battery".toCharArray()
        )
        assertArrayEquals(plain, restored)
    }

    @Test fun wrongPassphraseFails() {
        val encrypted = BackupCrypto.encrypt("data".toByteArray(), "right-passphrase".toCharArray())
        assertThrows(Exception::class.java) {
            BackupCrypto.decrypt(encrypted, "wrong-passphrase".toCharArray())
        }
    }

    @Test fun rejectsNonCairnFile() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.EncryptedBackup.fromByteArray(ByteArray(64) { 1 })
        }
    }

    @Test fun rejectsAbsurdIterationCount() {
        val encrypted = BackupCrypto.encrypt("data".toByteArray(), "passphrase-ok".toCharArray())
        val bytes = encrypted.toByteArray()
        // iterations field is right after the 6-byte magic; set it huge
        bytes[6] = 0x7F; bytes[7] = 0xFF.toByte(); bytes[8] = 0xFF.toByte(); bytes[9] = 0xFF.toByte()
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.EncryptedBackup.fromByteArray(bytes)
        }
    }
}
