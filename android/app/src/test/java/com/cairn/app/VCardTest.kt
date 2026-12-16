package com.cairn.app

import com.cairn.app.domain.VCard
import com.cairn.app.domain.VCardAddress
import com.cairn.app.domain.VCardContact
import com.cairn.app.domain.VCardEmail
import com.cairn.app.domain.VCardPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VCardTest {

    @Test fun roundTripPreservesContact() {
        val contact = VCardContact(
            displayName = "Ada Lovelace",
            firstName = "Ada",
            lastName = "Lovelace",
            phones = listOf(
                VCardPhone("+234 801 234 5678", "mobile"),
                VCardPhone("01 234 5678", "home")
            ),
            emails = listOf(VCardEmail("ada@example.com", "work")),
            addresses = listOf(
                VCardAddress(
                    street = "12 Analytical Way, Block B",
                    city = "Lagos",
                    region = "Lagos State",
                    postalCode = "100001",
                    country = "Nigeria",
                    label = "home"
                )
            ),
            note = "Met at the archive; bring the ledger, please.",
            isFavorite = true
        )

        val parsed = VCard.parse(VCard.encode(listOf(contact)))

        assertEquals(1, parsed.size)
        assertEquals(contact, parsed.first())
    }

    @Test fun roundTripMultipleContactsAndEscaping() {
        val contacts = listOf(
            VCardContact(displayName = "Smith; John, Jr.", phones = listOf(VCardPhone("+1-555-0100"))),
            VCardContact(displayName = "No Number", note = "Line one\nLine two \\ backslash")
        )

        val parsed = VCard.parse(VCard.encode(contacts))

        assertEquals(2, parsed.size)
        assertEquals("Smith; John, Jr.", parsed[0].displayName)
        assertEquals("+1-555-0100", parsed[0].phones.single().number)
        assertEquals("Line one\nLine two \\ backslash", parsed[1].note)
    }

    @Test fun parsesForeignCardSkippingPhotoAndGroups() {
        val text = """
            BEGIN:VCARD
            VERSION:3.0
            N:Okafor;Chidi;;;
            FN:Chidi Okafor
            item1.TEL;TYPE=CELL:+234 802 000 1111
            item1.X-ABLabel:mobile
            EMAIL;TYPE=INTERNET:chidi@example.com
            ADR;TYPE=WORK:;;5 Marina Road;Lagos;;100001;Nigeria
            PHOTO;ENCODING=b;TYPE=JPEG:/9j/4AAQSkZJRgABAQAAAQABAAD
             abcdefghijklmnopqrstuvwxyz0123456789
            END:VCARD
        """.trimIndent()

        val parsed = VCard.parse(text)

        assertEquals(1, parsed.size)
        val contact = parsed.first()
        assertEquals("Chidi Okafor", contact.displayName)
        assertEquals("Chidi", contact.firstName)
        assertEquals("Okafor", contact.lastName)
        assertEquals(listOf(VCardPhone("+234 802 000 1111", "mobile")), contact.phones)
        assertEquals("chidi@example.com", contact.emails.single().address)
        assertEquals("Lagos", contact.addresses.single().city)
        assertEquals("work", contact.addresses.single().label)
    }

    @Test fun nameFallsBackToStructuredNameAndNamelessCardsSkipped() {
        val text = """
            BEGIN:VCARD
            VERSION:3.0
            N:Bello;Aisha;;;
            TEL;TYPE=WORK:0803 555 0101
            END:VCARD
            BEGIN:VCARD
            VERSION:3.0
            TEL:+234 900 000 0000
            END:VCARD
        """.trimIndent()

        val parsed = VCard.parse(text)

        assertEquals(1, parsed.size)
        assertEquals("Aisha Bello", parsed.first().displayName)
        assertEquals("work", parsed.first().phones.single().label)
    }

    @Test fun longLinesFoldAndUnfold() {
        val longNote = "x".repeat(300)
        val encoded = VCard.encode(listOf(VCardContact(displayName = "Long", note = longNote)))

        assertTrue(encoded.lines().all { it.length <= 75 })
        assertEquals(longNote, VCard.parse(encoded).single().note)
    }

    @Test fun emptyAndGarbageInputParseToNothing() {
        assertTrue(VCard.parse("").isEmpty())
        assertTrue(VCard.parse("not a vcard at all").isEmpty())
    }
}
