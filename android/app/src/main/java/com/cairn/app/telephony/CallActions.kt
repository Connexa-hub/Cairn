package com.cairn.app.telephony

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.app.role.RoleManager
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

/** Placing calls / messages from anywhere in Cairn, default-dialer aware. */
object CallActions {

    fun isDefaultDialer(context: Context): Boolean {
        val tm = context.getSystemService(TelecomManager::class.java) ?: return false
        return tm.defaultDialerPackage == context.packageName
    }

    /** Place a call on the system-default SIM/account. See the SIM overload. */
    fun placeCall(context: Context, number: String) = placeCall(context, number, null)

    /**
     * Place a call, optionally pinned to SIM slot [simSlot] (0 = SIM 1,
     * 1 = SIM 2; null = system default / let Telecom decide).
     *
     * When Cairn is the default phone app, TelecomManager routes it
     * through our InCallService with the chosen phone account in the
     * extras bundle. Otherwise ACTION_CALL carries the same account as an
     * intent extra (honoured by AOSP and most OEM dialers), or ACTION_DIAL
     * opens the system dialer pre-filled when we lack CALL_PHONE.
     */
    fun placeCall(context: Context, number: String, simSlot: Int?) {
        val clean = number.trim()
        if (clean.isEmpty()) return
        val uri = Uri.fromParts("tel", clean, null)
        val hasCallPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
        val handle = simSlot?.let { SimSelection.handleForSlot(context, it) }
        try {
            if (isDefaultDialer(context) && hasCallPermission) {
                val tm = context.getSystemService(TelecomManager::class.java)
                val extras = handle?.let {
                    Bundle().apply {
                        putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it)
                    }
                }
                tm?.placeCall(uri, extras)
                return
            }
            val action = if (hasCallPermission) Intent.ACTION_CALL else Intent.ACTION_DIAL
            val intent = Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (handle != null) {
                // TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE's value; spelled
                // out because ACTION_CALL receivers read it as an extra.
                intent.putExtra("android.telecom.extra.PHONE_ACCOUNT_HANDLE", handle)
            }
            if (simSlot != null) {
                // Legacy OEM slot hint (MediaTek/Infinix stock dialers).
                intent.putExtra("com.android.phone.extra.slot", simSlot)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    // ---- WhatsApp ----

    private const val WHATSAPP_PACKAGE = "com.whatsapp"
    private const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"

    /**
     * Best-effort installed check. Note Android 11+ package visibility:
     * without a <queries> entry for WhatsApp in the manifest this can
     * report false on some devices even when WhatsApp is present, which is
     * why [openWhatsApp] still attempts the launch and reports its result.
     */
    fun isWhatsAppInstalled(context: Context): Boolean =
        listOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE).any { pkg ->
            runCatching {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, 0)
                true
            }.getOrDefault(false)
        }

    /**
     * Digits for a wa.me / api.whatsapp.com link: formatting stripped and
     * an international "00" prefix folded. A leading local "0" is left
     * as-is — WhatsApp needs a country code, and guessing one from the
     * device locale would silently message the wrong country when the
     * user travels. Pure, for unit tests.
     */
    fun whatsappDigits(number: String): String {
        val digits = number.filter { it.isDigit() }
        return if (digits.startsWith("00") && digits.length > 2) digits.drop(2) else digits
    }

    /**
     * Open a WhatsApp chat with [number]. Returns true when WhatsApp (or
     * WhatsApp Business) accepted the intent, false when neither is
     * installed / the number has no digits — callers can then fall back
     * to SMS or a toast. Never opens a browser as a surprise fallback.
     */
    fun openWhatsApp(context: Context, number: String): Boolean {
        val digits = whatsappDigits(number)
        if (digits.isEmpty()) return false
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$digits")
        for (pkg in listOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE)) {
            val intent = Intent(Intent.ACTION_VIEW, uri)
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching { context.startActivity(intent) }.isSuccess
            if (launched) return true
        }
        return false
    }

    fun sendMessage(context: Context, number: String) {
        val clean = number.trim()
        if (clean.isEmpty()) return
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", clean, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun shareText(context: Context, title: String, text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(
                Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** True when the ROLE_DIALER request flow is available (API 29+). */
    fun roleRequestSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun hasCallPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Intent that asks the system to make Cairn the default phone app, or
     * null when Cairn already is. API 29+ uses the RoleManager dialer role
     * (the Infinix HOT 9 / Android 10 path); older devices get the legacy
     * TelecomManager change-default-dialer dialog.
     */
    fun requestDefaultDialerIntent(context: Context): Intent? {
        if (isDefaultDialer(context)) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_DIALER) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_DIALER)
            ) {
                return roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
            }
            // Role unavailable: fall through to the legacy dialog below.
        }
        return Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
            .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
    }

    /** Open the system "new contact" editor pre-filled with [number]. */
    fun addContact(context: Context, number: String) {
        val clean = number.trim()
        if (clean.isEmpty()) return
        val insert = Intent(Intent.ACTION_INSERT).apply {
            type = ContactsContract.Contacts.CONTENT_TYPE
            putExtra(ContactsContract.Intents.Insert.PHONE, clean)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(insert) }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_INSERT_OR_EDIT, Uri.fromParts("tel", clean, null))
                        .setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
