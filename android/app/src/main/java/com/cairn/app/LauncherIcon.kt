package com.cairn.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Accent presets and the matching launcher-icon activity-aliases (v1.4.1).
 *
 * Android launcher icons are static resources — an app cannot recolour its
 * home-screen icon to an arbitrary runtime colour. What it *can* do is
 * ship one activity-alias per preset icon and enable exactly one of them.
 * So: preset accents recolour the launcher icon exactly; a custom accent
 * recolours everything in-app exactly and maps the launcher icon to the
 * nearest preset. That limitation is stated in Appearance, not hidden.
 */
data class AccentPreset(
    val name: String,
    val argb: Long,
    /** Activity-alias class suffix, e.g. ".MainActivityGreen". */
    val aliasSuffix: String
)

object LauncherIcons {
    val presets: List<AccentPreset> = listOf(
        AccentPreset("Cairn Green", 0xFF00D632L, "Green"),
        AccentPreset("Blue", 0xFF2D9CDBL, "Blue"),
        AccentPreset("Purple", 0xFF9B51E0L, "Purple"),
        AccentPreset("Pink", 0xFFFF4D8DL, "Pink"),
        AccentPreset("Orange", 0xFFFF7A33L, "Orange"),
        AccentPreset("Red", 0xFFFF3B30L, "Red"),
        AccentPreset("Teal", 0xFF00B8A9L, "Teal"),
        AccentPreset("Black", 0xFF111111L, "Black"),
        AccentPreset("White", 0xFFF5F5F5L, "White")
    )

    /** Exact preset for [argb], or the nearest preset for a custom colour. */
    fun presetFor(argb: Long): AccentPreset {
        presets.firstOrNull { it.argb == argb }?.let { return it }
        fun channel(value: Long, shift: Int) = ((value shr shift) and 0xFF).toInt()
        return presets.minByOrNull { preset ->
            val dr = channel(argb, 16) - channel(preset.argb, 16)
            val dg = channel(argb, 8) - channel(preset.argb, 8)
            val db = channel(argb, 0) - channel(preset.argb, 0)
            dr * dr + dg * dg + db * db
        } ?: presets.first()
    }

    fun isExactPreset(argb: Long): Boolean = presets.any { it.argb == argb }

    /**
     * Enable the aliases matching [accentArgb] and disable the rest.
     * Cairn has two launcher entries in one package (v1.5.2): "Cairn"
     * (contacts/archive, MainActivity<Accent>) and "Phone" (dialer,
     * PhoneActivity<Accent>), each recoloured by accent exactly like
     * before. [showPhoneIcon] hides the Phone entry entirely when off.
     * No-op when already correct. DONT_KILL_APP keeps the running app
     * (and any live call UI) alive; some launchers take a few seconds
     * to show the recoloured icon, which is normal Android behaviour.
     */
    fun sync(context: Context, accentArgb: Long, showPhoneIcon: Boolean = true) {
        runCatching {
            val pm = context.packageManager
            val wanted = presetFor(accentArgb).aliasSuffix
            presets.forEach { preset ->
                syncAlias(
                    pm, context.packageName,
                    "MainActivity${preset.aliasSuffix}",
                    shouldEnable = preset.aliasSuffix == wanted,
                    defaultEnabled = preset.aliasSuffix == "Green"
                )
                syncAlias(
                    pm, context.packageName,
                    "PhoneActivity${preset.aliasSuffix}",
                    shouldEnable = showPhoneIcon &&
                        preset.aliasSuffix == wanted,
                    defaultEnabled = preset.aliasSuffix == "Green"
                )
            }
        }
    }

    private fun syncAlias(
        pm: PackageManager,
        packageName: String,
        classSuffix: String,
        shouldEnable: Boolean,
        defaultEnabled: Boolean
    ) {
        val component = ComponentName(packageName, "$packageName.$classSuffix")
        val state = pm.getComponentEnabledSetting(component)
        val enabled = state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT &&
                defaultEnabled)
        if (enabled != shouldEnable) {
            pm.setComponentEnabledSetting(
                component,
                if (shouldEnable) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                },
                PackageManager.DONT_KILL_APP
            )
        }
    }
}
