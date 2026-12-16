package com.cairn.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherIconTest {

    @Test fun everyPresetMapsToItself() {
        LauncherIcons.presets.forEach { preset ->
            assertEquals(preset, LauncherIcons.presetFor(preset.argb))
            assertTrue(LauncherIcons.isExactPreset(preset.argb))
        }
    }

    @Test fun defaultAccentIsGreenPreset() {
        assertEquals("Green", LauncherIcons.presetFor(0xFF00D632L).aliasSuffix)
    }

    @Test fun customColourMapsToNearestPreset() {
        // A custom orange-red sits closest to the Orange preset.
        assertEquals("Orange", LauncherIcons.presetFor(0xFFFF8A3DL).aliasSuffix)
        // A custom deep blue sits closest to Blue, not Teal/Purple.
        assertEquals("Blue", LauncherIcons.presetFor(0xFF1E88E5L).aliasSuffix)
        assertFalse(LauncherIcons.isExactPreset(0xFFFF8A3DL))
    }

    @Test fun monochromePresetsAreCovered() {
        assertEquals("Black", LauncherIcons.presetFor(0xFF111111L).aliasSuffix)
        assertEquals("White", LauncherIcons.presetFor(0xFFF5F5F5L).aliasSuffix)
        // Near-white custom colour still lands on the White alias.
        assertEquals("White", LauncherIcons.presetFor(0xFFEEEEEE).aliasSuffix)
    }

    @Test fun aliasSuffixesAreUnique() {
        val suffixes = LauncherIcons.presets.map { it.aliasSuffix }
        assertEquals(suffixes.size, suffixes.toSet().size)
        assertEquals(9, suffixes.size)
    }
}
