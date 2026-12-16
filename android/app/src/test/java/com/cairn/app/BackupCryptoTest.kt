package com.cairn.app

import com.cairn.app.data.backup.BackupArchive
import com.cairn.app.data.backup.BackupManifest
import com.cairn.app.data.security.BackupCrypto
import com.cairn.app.data.security.BackupException
import com.cairn.app.ui.screens.editor.SystemContactsWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {

    @Test fun roundTrip() {
        val plain = "SQLite format 3\u0000fake-db-bytes".toByteArray()
        val encrypted = BackupCrypto.encrypt(plain, "correct horse battery".toCharArray())
        val restored = BackupCrypto.decryptBytes(
            encrypted.toByteArray(), "correct horse battery".toCharArray()
        )
        assertArrayEquals(plain, restored)
    }

    @Test fun wrongPassphraseIsDistinctError() {
        val encrypted = BackupCrypto.encrypt("data".toByteArray(), "right-passphrase".toCharArray())
        assertThrows(BackupException.WrongPassphrase::class.java) {
            BackupCrypto.decryptBytes(encrypted.toByteArray(), "wrong-passphrase".toCharArray())
        }
    }

    @Test fun corruptedFileIsDistinctFromWrongPassphrase() {
        val encrypted = BackupCrypto.encrypt("data".toByteArray(), "right-passphrase".toCharArray())
        val bytes = encrypted.toByteArray()
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex] + 1).toByte()
        assertThrows(BackupException.Corrupt::class.java) {
            BackupCrypto.decryptBytes(bytes, "right-passphrase".toCharArray())
        }
    }

    @Test fun truncatedFileIsCorrupt() {
        val encrypted = BackupCrypto.encrypt("data".toByteArray(), "right-passphrase".toCharArray())
        val bytes = encrypted.toByteArray().copyOf(20)
        assertThrows(BackupException::class.java) {
            BackupCrypto.decryptBytes(bytes, "right-passphrase".toCharArray())
        }
    }

    @Test fun rejectsNonCairnFile() {
        assertThrows(BackupException.NotACairnBackup::class.java) {
            BackupCrypto.EncryptedBackup.fromByteArray(ByteArray(64) { 1 })
        }
    }

    @Test fun rejectsAbsurdIterationCount() {
        val encrypted = BackupCrypto.encrypt("data".toByteArray(), "passphrase-ok".toCharArray())
        val bytes = encrypted.toByteArray()
        bytes[6] = 0x7F; bytes[7] = 0xFF.toByte(); bytes[8] = 0xFF.toByte(); bytes[9] = 0xFF.toByte()
        assertThrows(BackupException.Unsupported::class.java) {
            BackupCrypto.EncryptedBackup.fromByteArray(bytes)
        }
    }

    @Test fun emptyPassphraseRejected() {
        assertThrows(BackupException.EmptyPassphrase::class.java) {
            BackupCrypto.encrypt("data".toByteArray(), CharArray(0))
        }
    }

    @Test fun unicodeAndLongPassphraseRoundTrip() {
        val pass = "pässwörd-🔐-" + "x".repeat(200)
        val plain = ByteArray(100_000) { (it % 251).toByte() }
        val encrypted = BackupCrypto.encrypt(plain, pass.toCharArray())
        assertArrayEquals(plain, BackupCrypto.decryptBytes(encrypted.toByteArray(), pass.toCharArray()))
    }

    /** Backups made by v1.4.2 and earlier ("CAIRN1", no checksum) still open. */
    @Test fun legacyV1BackupStillDecrypts() {
        val plain = "SQLite format 3\u0000legacy-db".toByteArray()
        val v2 = BackupCrypto.encrypt(plain, "legacy-pass".toCharArray())
        // Re-serialize the same ciphertext in the v1 layout.
        val v1Bytes = v2.copy(formatVersion = 1).toByteArray()
        assertEquals("CAIRN1", String(v1Bytes.copyOf(6), Charsets.US_ASCII))
        assertArrayEquals(plain, BackupCrypto.decryptBytes(v1Bytes, "legacy-pass".toCharArray()))
        // Wrong passphrase on a legacy file: plain-language failure, no crash.
        assertThrows(BackupException::class.java) {
            BackupCrypto.decryptBytes(v1Bytes, "nope-nope".toCharArray())
        }
    }

    @Test fun archiveRoundTripWithManifestAndFiles() {
        val db = "SQLite format 3\u0000db-bytes".toByteArray()
        val manifest = BackupManifest(
            createdAtEpoch = 123L, appVersion = "1.5.0",
            contacts = 3, calls = 9, notes = 1, tags = 2,
            recordings = 1, includesSettings = true
        )
        val payload = BackupArchive.build(
            manifest, db, """{"themeMode":"dark"}""",
            mapOf("recordings/a.m4a" to byteArrayOf(1, 2, 3))
        )
        val parsed = BackupArchive.parse(payload)
        assertEquals(3, parsed.manifest?.contacts)
        assertEquals(9, parsed.manifest?.calls)
        assertArrayEquals(db, parsed.databaseBytes)
        assertTrue(parsed.preferencesJson!!.contains("dark"))
        assertArrayEquals(byteArrayOf(1, 2, 3), parsed.extraFiles["recordings/a.m4a"])
        assertTrue(!parsed.legacyFormat)
    }

    @Test fun legacyBareDatabasePayloadParses() {
        val db = "SQLite format 3\u0000old-db".toByteArray()
        val parsed = BackupArchive.parse(db)
        assertTrue(parsed.legacyFormat)
        assertArrayEquals(db, parsed.databaseBytes)
    }

    @Test fun archiveRejectsTraversalAndGarbage() {
        assertThrows(BackupException::class.java) {
            BackupArchive.parse(byteArrayOf(1, 2, 3, 4, 5))
        }
        assertTrue(!BackupArchive.isSafeEntryName("../evil"))
        assertTrue(!BackupArchive.isSafeEntryName("/abs/path"))
        assertTrue(BackupArchive.isSafeEntryName("recordings/a.m4a"))
    }

    @Test fun accountCandidatesOrderedLocalFirstSimExcluded() {
        val ordered = SystemContactsWriter.orderAccountCandidates(
            localAccount = SystemContactsWriter.AccountCandidate("Phone", "com.android.local"),
            existingAccounts = listOf(
                SystemContactsWriter.AccountCandidate("SIM1", "com.android.contacts.sim", 50),
                SystemContactsWriter.AccountCandidate("user@example.com", "com.google", 10),
                SystemContactsWriter.AccountCandidate("other", "com.example", 99),
                SystemContactsWriter.AccountCandidate(null, null, 5)
            )
        )
        assertEquals("com.android.local", ordered[0].accountType)
        assertEquals(null, ordered[1].accountType)
        assertEquals("com.google", ordered[2].accountType)
        assertEquals("com.example", ordered[3].accountType)
        assertTrue(ordered.none { it.accountType?.contains("sim") == true })
    }
}
