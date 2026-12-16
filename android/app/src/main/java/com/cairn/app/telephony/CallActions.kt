package com.cairn.app.telephony

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.app.role.RoleManager
import android.os.Build
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

/** Placing calls / messages from anywhere in Cairn, default-dialer aware. */
object CallActions {

    fun isDefaultDialer(context: Context): Boolean {
        val tm = context.getSystemService(TelecomManager::class.java) ?: return false
        return tm.defaultDialerPackage == context.packageName
    }

    /**
     * Place a call. When Cairn is the default phone app, TelecomManager
     * routes it through our InCallService. Otherwise ACTION_CALL (with
     * permission) or ACTION_DIAL (opens the system dialer pre-filled).
     */
    fun placeCall(context: Context, number: String) {
        val clean = number.trim()
        if (clean.isEmpty()) return
        val uri = Uri.fromParts("tel", clean, null)
        val hasCallPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
        try {
            if (isDefaultDialer(context) && hasCallPermission) {
                val tm = context.getSystemService(TelecomManager::class.java)
                tm?.placeCall(uri, null)
                return
            }
            val action = if (hasCallPermission) Intent.ACTION_CALL else Intent.ACTION_DIAL
            context.startActivity(Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: SecurityException) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        } catch (e: Exception) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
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
