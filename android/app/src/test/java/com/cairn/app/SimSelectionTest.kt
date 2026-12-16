package com.cairn.app

import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.telephony.BlockedNumbers
import com.cairn.app.telephony.CallActions
import com.cairn.app.telephony.SimOption
import com.cairn.app.telephony.SimSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimSelectionTest {

    private fun options(vararg slots: Int): List<SimOption> =
        slots.map { SimOption(slot = it, label = "SIM ${it + 1}", carrier = "Carrier $it", handle = null) }

    // --- resolveSlot: ask / sim1 / sim2 ---

    @Test fun askWithDualSimAsks() {
        val prefs = CairnPreferences(simSelectionMode = "ask")
        assertNull(SimSelection.resolveSlot(prefs, contactId = 7L, options = options(0, 1)))
        assertNull(SimSelection.resolveSlot(prefs, contactId = null, options = options(0, 1)))
    }

    @Test fun sim1AndSim2ModesPinSlot() {
        assertEquals(
            0,
            SimSelection.resolveSlot(
                CairnPreferences(simSelectionMode = "sim1"), null, options(0, 1)
            )
        )
        assertEquals(
            1,
            SimSelection.resolveSlot(
                CairnPreferences(simSelectionMode = "sim2"), null, options(0, 1)
            )
        )
    }

    @Test fun unknownModeAsks() {
        assertNull(
            SimSelection.resolveSlot(
                CairnPreferences(simSelectionMode = "whatever"), null, options(0, 1)
            )
        )
    }

    @Test fun singleSimNeverAsks() {
        val prefs = CairnPreferences(simSelectionMode = "ask")
        assertEquals(0, SimSelection.resolveSlot(prefs, 7L, options(0)))
        // Only SIM 2 populated: that slot, whatever the mode says.
        assertEquals(
            1,
            SimSelection.resolveSlot(
                CairnPreferences(simSelectionMode = "sim1"), null, options(1)
            )
        )
    }

    @Test fun noSimsResolvesNull() {
        assertNull(
            SimSelection.resolveSlot(
                CairnPreferences(simSelectionMode = "sim1"), 7L, emptyList()
            )
        )
    }

    // --- resolveSlot: per-contact memory ---

    @Test fun perContactBeatsGlobalMode() {
        val prefs = CairnPreferences(simSelectionMode = "sim1", perContactSim = "7=1;9=0")
        assertEquals(1, SimSelection.resolveSlot(prefs, 7L, options(0, 1)))
        assertEquals(0, SimSelection.resolveSlot(prefs, 9L, options(0, 1)))
        // A contact without a memory falls back to the global mode.
        assertEquals(0, SimSelection.resolveSlot(prefs, 42L, options(0, 1)))
    }

    @Test fun perContactBeatsAsk() {
        val prefs = CairnPreferences(simSelectionMode = "ask", perContactSim = "7=1")
        assertEquals(1, SimSelection.resolveSlot(prefs, 7L, options(0, 1)))
        assertNull(SimSelection.resolveSlot(prefs, 8L, options(0, 1)))
    }

    @Test fun stalePerContactSlotIsIgnored() {
        // Remembered SIM 2, but slots present are 0 and 2 (odd hardware):
        // do not pin to a dead slot; fall through to mode, then ask.
        val ask = CairnPreferences(simSelectionMode = "ask", perContactSim = "7=1")
        assertNull(SimSelection.resolveSlot(ask, 7L, options(0, 2)))
        val sim1 = CairnPreferences(simSelectionMode = "sim1", perContactSim = "7=1")
        assertEquals(0, SimSelection.resolveSlot(sim1, 7L, options(0, 2)))
    }

    @Test fun nullContactSkipsPerContact() {
        val prefs = CairnPreferences(simSelectionMode = "ask", perContactSim = "7=1")
        assertNull(SimSelection.resolveSlot(prefs, null, options(0, 1)))
    }

    // --- parsePerContactSim ---

    @Test fun parsePerContactSimBasics() {
        assertEquals(emptyMap<Long, Int>(), SimSelection.parsePerContactSim(""))
        assertEquals(mapOf(7L to 1), SimSelection.parsePerContactSim("7=1"))
        assertEquals(
            mapOf(7L to 1, 9L to 0, 123L to 1),
            SimSelection.parsePerContactSim("7=1;9=0;123=1")
        )
    }

    @Test fun parsePerContactSimToleratesJunk() {
        assertEquals(
            mapOf(7L to 1, 9L to 0),
            SimSelection.parsePerContactSim(" 7 = 1 ;;junk;9=0;bad=x;=1;5=;6=-1;7=1")
        )
        // Later entries win.
        assertEquals(mapOf(7L to 0), SimSelection.parsePerContactSim("7=1;7=0"))
    }

    // --- BlockedNumbers ---

    @Test fun blockedExactAndFormatted() {
        val blocked = setOf("+234 803 123 4567")
        assertTrue(BlockedNumbers.isBlocked("+2348031234567", blocked))
        assertTrue(BlockedNumbers.isBlocked("00234 803 123 4567", blocked))
        assertFalse(BlockedNumbers.isBlocked("+234 803 123 4568", blocked))
    }

    @Test fun blockedLocalMatchesInternational() {
        assertTrue(BlockedNumbers.isBlocked("0803 123 4567", setOf("+2348031234567")))
        assertTrue(BlockedNumbers.isBlocked("+2348031234567", setOf("08031234567")))
    }

    @Test fun blockedShortCodesDoNotFuzzyMatch() {
        assertFalse(BlockedNumbers.isBlocked("12345", setOf("2345")))
        assertTrue(BlockedNumbers.isBlocked("12345", setOf("12345")))
        assertFalse(BlockedNumbers.isBlocked(null, setOf("08031234567")))
        assertFalse(BlockedNumbers.isBlocked("08031234567", emptySet()))
        assertFalse(BlockedNumbers.isBlocked("", setOf("")))
    }

    // --- WhatsApp digits ---

    @Test fun whatsappDigitsNormalises() {
        assertEquals("2348031234567", CallActions.whatsappDigits("+234 803-123-4567"))
        assertEquals("2348031234567", CallActions.whatsappDigits("00234 803 123 4567"))
        assertEquals("08031234567", CallActions.whatsappDigits("0803 123 4567"))
        assertEquals("", CallActions.whatsappDigits("no digits"))
    }
}
