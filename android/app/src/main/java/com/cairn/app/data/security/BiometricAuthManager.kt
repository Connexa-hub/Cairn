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
 * Whether authentication can run right now, and if not, why — so the UI can
 * explain inline instead of a toggle silently doing nothing.
 */
sealed class AuthAvailability {
    object Available : AuthAvailability()
    /** No fingerprint/face enrolled and no device PIN/pattern/password. */
    object NoDeviceLock : AuthAvailability()
    /** Hardware present but nothing enrolled yet. */
    object NoneEnrolled : AuthAvailability()
    /** No biometric hardware and no device credential fallback. */
    object NoHardware : AuthAvailability()
    /** Temporarily unavailable (e.g. too many attempts / sensor busy). */
    data class Unavailable(val reason: String) : AuthAvailability()

    val canAuthenticate: Boolean get() = this is Available

    val explanation: String
        get() = when (this) {
            Available -> "Fingerprint, face, or device PIN is ready."
            NoDeviceLock ->
                "This device has no screen lock, so Cairn has nothing to " +
                    "verify you with. Set a PIN, pattern, or password in " +
                    "your device settings first."
            NoneEnrolled ->
                "No fingerprint or face is enrolled and no device PIN is " +
                    "set. Add one in your device settings, then turn the " +
                    "app lock on."
            NoHardware ->
                "This device has no biometric hardware and no device " +
                    "credential set, so the app lock can't engage."
            is Unavailable -> reason
        }
}

/**
 * Gates access to the vault behind biometrics, falling back to the device
 * PIN/pattern/password (never a Cairn-specific PIN stored anywhere) via
 * BIOMETRIC_WEAK | DEVICE_CREDENTIAL — WEAK (not STRONG) so face unlock on
 * devices like the Infinix HOT 9 counts. Successful auth here is what
 * authorizes [DbKeyManager] to be read.
 */
class BiometricAuthManager(private val activity: FragmentActivity, private val executor: Executor) {

    companion object {
        /**
         * True while a system prompt is on screen. Auto-lock must not fire
         * for the pause/resume the prompt itself causes (notably with
         * auto-lock = "Now"), so CairnNavHost checks this before locking.
         */
        @Volatile
        var promptShowing: Boolean = false
            private set
    }


    fun availability(): AuthAvailability {
        val manager = BiometricManager.from(activity)
        // BIOMETRIC_WEAK | DEVICE_CREDENTIAL is unsupported on API 28-29;
        // there the legacy check (biometric weak or device credential via
        // setDeviceCredentialAllowed) is the compatible path.
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            manager.canAuthenticate()
        }
        return when (result) {
            BiometricManager.BIOMETRIC_SUCCESS -> AuthAvailability.Available
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                AuthAvailability.NoneEnrolled
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                AuthAvailability.NoHardware
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                AuthAvailability.Unavailable(
                    "Biometrics are temporarily unavailable on this device. " +
                        "Try again in a moment, or use your device PIN."
                )
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                AuthAvailability.Unavailable(
                    "Android needs a security update before biometrics can " +
                        "be used. Your device PIN still works."
                )
            else -> AuthAvailability.Unavailable(
                "Authentication isn't available right now (code $result)."
            )
        }
    }

    fun canAuthenticate(): Boolean = availability().canAuthenticate

    /**
     * One prompt. A failed attempt (wrong finger) is NOT terminal — the
     * system prompt stays up and lets the user retry or fall back to PIN,
     * so [AuthResult.Error] is only emitted for terminal errors.
     * User/system cancellation maps to [AuthResult.Cancelled]. Cancelling
     * collection (e.g. the composable leaving composition) dismisses the
     * prompt via [BiometricPrompt.cancelAuthentication].
     */
    fun authenticate(
        title: String = "Unlock Cairn",
        subtitle: String = "Your archive is encrypted on this device"
    ) = callbackFlow {
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    trySend(AuthResult.Success)
                    close()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    trySend(
                        if (cancelled) AuthResult.Cancelled
                        else AuthResult.Error(errString.toString())
                    )
                    close()
                }

                override fun onAuthenticationFailed() {
                    // Non-terminal: the prompt remains and counts attempts
                    // itself. Emitting an error here used to paint a scary
                    // red banner behind a still-open prompt.
                }
            }
        )

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        promptShowing = true
        prompt.authenticate(builder.build())
        awaitClose {
            promptShowing = false
            runCatching { prompt.cancelAuthentication() }
        }
    }
}
