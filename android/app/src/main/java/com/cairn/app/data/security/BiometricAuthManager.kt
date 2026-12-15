package com.cairn.app.data.security

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.Executor

sealed class AuthResult {
    object Success : AuthResult()
    data class Error(val message: String) : AuthResult()
    object Cancelled : AuthResult()
}

/**
 * Gates access to the vault behind biometrics, falling back to the device
 * PIN/pattern/password (never a Cairn-specific PIN stored anywhere) via
 * BIOMETRIC_STRONG | DEVICE_CREDENTIAL. Successful auth here is what
 * authorizes [DbKeyManager] to be read.
 */
class BiometricAuthManager(private val activity: FragmentActivity, private val executor: Executor) {

    fun canAuthenticate(): Boolean {
        val manager = BiometricManager.from(activity)
        // BIOMETRIC_STRONG | DEVICE_CREDENTIAL is unsupported on API 28-29;
        // there the legacy check (biometric weak or device credential via
        // setDeviceCredentialAllowed) is the compatible path.
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            manager.canAuthenticate()
        }
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun authenticate() = callbackFlow {
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    trySend(AuthResult.Success)
                    close()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    trySend(AuthResult.Error(errString.toString()))
                    close()
                }

                override fun onAuthenticationFailed() {
                    trySend(AuthResult.Error("Authentication failed"))
                }
            }
        )

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Cairn")
            .setSubtitle("Your archive is encrypted on this device")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        val info = builder.build()

        prompt.authenticate(info)
        awaitClose { }
    }
}
