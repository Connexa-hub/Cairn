package com.cairn.app

import android.telecom.DisconnectCause
import com.cairn.app.data.local.dao.CallSummary
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.domain.RecentsGrouping
import com.cairn.app.telephony.CallScreenLogic
import com.cairn.app.telephony.MissedCallNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.5.2: repeated calls catalog into one Recents row with a count, and
 * missed calls get Cairn's own notification decision logic.
 * Numbers here are fictional test numbers.
 */
class RecentsGroupingTest {

    private fun call(
        id: Long,
        number: String,
        type: CallType,
        at: Long,
        name: String? = null
    ) = CallSummary(
        id = id,
        contactId = null,
        rawNumber = number,
        callType = type,
        timestampEpoch = at,
        durationSeconds = 0,
        contactNameSnapshot = name,
        contactDisplayName = name,
        photoUri = null,
        isFavorite = false
    )

    @Test fun nigerianFormsAreOneNumber() {
        val key = RecentsGrouping.canonicalKey("08031234567")
        assertEquals(key, RecentsGrouping.canonicalKey("+234 803 123 4567"))
        assertEquals(key, RecentsGrouping.canonicalKey("002348031234567"))
        assertEquals(key, RecentsGrouping.canonicalKey("2348031234567"))
        assertEquals(key, RecentsGrouping.canonicalKey("8031234567"))
        assertEquals(key, RecentsGrouping.canonicalKey("(0803) 123-4567"))
    }

    @Test fun withheldNumbersCatalogTogether() {
        assertEquals(
            RecentsGrouping.WITHHELD_KEY,
            RecentsGrouping.canonicalKey("")
        )
        assertEquals(
            RecentsGrouping.WITHHELD_KEY,
            RecentsGrouping.canonicalKey("Private")
        )
        assertEquals(
            RecentsGrouping.WITHHELD_KEY,
            RecentsGrouping.canonicalKey("-1")
        )
        assertEquals(
            RecentsGrouping.WITHHELD_KEY,
            RecentsGrouping.canonicalKey(null)
        )
    }

    @Test fun tenCallsBecomeOneRowWithCount() {
        val calls = (1..10).map { i ->
            call(
                id = i.toLong(),
                number = if (i % 2 == 0) "+2348031234567" else "08031234567",
                type = CallType.MISSED,
                at = i * 1_000L,
                name = "Ada"
            )
        }.reversed()
        val grouped = RecentsGrouping.group(calls)
        assertEquals(1, grouped.size)
        assertEquals(10, grouped.first().groupCount)
        assertEquals(10, grouped.first().missedCount)
        assertEquals("×10", RecentsGrouping.countLabel(grouped.first().groupCount))
        // Latest call is the row.
        assertEquals(10_000L, grouped.first().timestampEpoch)
    }

    @Test fun mixedTypesKeepLatestTypeAndMissedIndicator() {
        val calls = listOf(
            call(3, "08031234567", CallType.OUTGOING, 3_000),
            call(2, "08031234567", CallType.MISSED, 2_000),
            call(1, "08031234567", CallType.INCOMING, 1_000)
        )
        val grouped = RecentsGrouping.group(calls)
        assertEquals(1, grouped.size)
        assertEquals(CallType.OUTGOING, grouped.first().callType)
        assertEquals(3, grouped.first().groupCount)
        assertEquals(1, grouped.first().missedCount)
    }

    @Test fun missedTabGroupsOnlyMissedWithMissedCount() {
        val calls = listOf(
            call(4, "08031234567", CallType.OUTGOING, 4_000),
            call(3, "08031234567", CallType.MISSED, 3_000),
            call(2, "08031234567", CallType.REJECTED, 2_000),
            call(1, "09059876543", CallType.INCOMING, 1_000)
        )
        val grouped = RecentsGrouping.group(calls, missedOnly = true)
        assertEquals(1, grouped.size)
        assertEquals(2, grouped.first().groupCount)
        assertEquals(2, grouped.first().missedCount)
        assertEquals(3_000L, grouped.first().timestampEpoch)
    }

    @Test fun groupsOrderedByLatestCall() {
        val calls = listOf(
            call(1, "08031234567", CallType.INCOMING, 1_000),
            call(2, "09059876543", CallType.INCOMING, 5_000),
            call(3, "08031234567", CallType.INCOMING, 9_000)
        )
        val grouped = RecentsGrouping.group(calls)
        assertEquals(2, grouped.size)
        assertEquals("08031234567", grouped.first().rawNumber)
        assertEquals(2, grouped.first().groupCount)
    }

    @Test fun singleCallHasNoCountChip() {
        assertNull(RecentsGrouping.countLabel(1))
        assertEquals("×2", RecentsGrouping.countLabel(2))
        assertEquals("×50", RecentsGrouping.countLabel(50))
    }

    @Test fun searchFindsGroupByNameOrEitherNumberForm() {
        val group = RecentsGrouping.group(
            listOf(call(1, "+2348031234567", CallType.MISSED, 1_000, "Ada"))
        ).first()
        assertTrue(RecentsGrouping.matchesSearch(group, "ada"))
        assertTrue(RecentsGrouping.matchesSearch(group, "0803123"))
        assertTrue(RecentsGrouping.matchesSearch(group, "+234803"))
        assertFalse(RecentsGrouping.matchesSearch(group, "bola"))
    }

    @Test fun missedCallDecision() {
        // Rang, never answered, caller gave up -> missed.
        assertTrue(
            CallScreenLogic.isMissedCall(
                wasIncomingRinging = true,
                wasAnswered = false,
                disconnectCauseCode = DisconnectCause.MISSED
            )
        )
        assertTrue(
            CallScreenLogic.isMissedCall(
                wasIncomingRinging = true,
                wasAnswered = false,
                disconnectCauseCode = DisconnectCause.REMOTE
            )
        )
        // Answered -> not missed. User rejected -> not missed.
        assertFalse(
            CallScreenLogic.isMissedCall(
                wasIncomingRinging = true,
                wasAnswered = true,
                disconnectCauseCode = DisconnectCause.LOCAL
            )
        )
        assertFalse(
            CallScreenLogic.isMissedCall(
                wasIncomingRinging = true,
                wasAnswered = false,
                disconnectCauseCode = DisconnectCause.REJECTED
            )
        )
        // Outgoing never missed.
        assertFalse(
            CallScreenLogic.isMissedCall(
                wasIncomingRinging = false,
                wasAnswered = false,
                disconnectCauseCode = DisconnectCause.MISSED
            )
        )
    }

    @Test fun missedSummarySingleAndGrouped() {
        assertNull(MissedCallNotifier.summarize(emptyList()))
        val single = MissedCallNotifier.summarize(
            listOf(MissedCallNotifier.MissedEntry("08031234567", "Ada", 1_000))
        )!!
        assertEquals("Missed call", single.title)
        assertEquals("Ada", single.text)
        assertEquals("08031234567", single.single?.number)

        val many = MissedCallNotifier.summarize(
            listOf(
                MissedCallNotifier.MissedEntry("08031234567", "Ada", 1_000),
                MissedCallNotifier.MissedEntry("09059876543", null, 2_000),
                MissedCallNotifier.MissedEntry(null, null, 3_000)
            )
        )!!
        assertEquals("3 missed calls", many.title)
        assertNull(many.single)
        // Newest first in the inbox lines.
        assertEquals("Unknown caller", many.lines.first())
    }
}
