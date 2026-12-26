package com.naituw.humaninloop.android

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Outcome of a fresh device-owner confirmation check prior to starting a remote Agent task.
 */
sealed interface BiometricOutcome {
    /** User successfully passed biometric or device-credential confirmation. */
    data object Authenticated : BiometricOutcome

    /**
     * Device has neither biometric hardware/enrollment nor a lock-screen credential.
     * Mirrors iOS `BiometricGate`: nothing locks the phone, so task creation proceeds.
     */
    data object UnavailableAllowed : BiometricOutcome

    /** User dismissed or cancelled the authentication prompt. */
    data class Cancelled(val message: String) : BiometricOutcome

    /** Terminal authentication error (lockout, hardware error, etc.). */
    data class Failed(val errorCode: Int, val message: String) : BiometricOutcome

    val isAllowed: Boolean
        get() = this is Authenticated || this is UnavailableAllowed
}

/**
 * Android `BiometricPrompt` helper matching iOS `BiometricGate` (never caches approval).
 *
 * Uses `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` on Android 11+ (API 30+) and `BIOMETRIC_WEAK or
 * DEVICE_CREDENTIAL` on Android 8–10 (API 26–29) where combining `BIOMETRIC_STRONG` with
 * `DEVICE_CREDENTIAL` throws `IllegalArgumentException`.
 */
object AndroidBiometricGate {

    fun supportedAuthenticators(sdkInt: Int = Build.VERSION.SDK_INT): Int =
        if (sdkInt >= Build.VERSION_CODES.R) {
            Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
        } else {
            Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
        }

    /**
     * Returns true if the device currently has biometric or lock-screen credential protection.
     */
    fun canConfirmDeviceOwner(context: Context): Boolean {
        val status = BiometricManager.from(context).canAuthenticate(supportedAuthenticators())
        if (status == BiometricManager.BIOMETRIC_SUCCESS) return true
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return keyguard?.isDeviceSecure == true
    }

    /**
     * Prompts the user with a fresh `BiometricPrompt`. Must be called on the main thread (or from
     * a coroutine; prompt invocation automatically posts onto the main executor).
     */
    suspend fun confirm(
        activity: FragmentActivity,
        title: String,
        subtitle: String? = null,
        description: String? = null,
    ): BiometricOutcome {
        if (!canConfirmDeviceOwner(activity)) {
            return BiometricOutcome.UnavailableAllowed
        }

        val authenticators = supportedAuthenticators()
        val promptInfoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setAllowedAuthenticators(authenticators)
            .setConfirmationRequired(true)

        if (!subtitle.isNullOrBlank()) {
            promptInfoBuilder.setSubtitle(subtitle)
        }
        if (!description.isNullOrBlank()) {
            promptInfoBuilder.setDescription(description)
        }

        val promptInfo = try {
            promptInfoBuilder.build()
        } catch (err: IllegalArgumentException) {
            return BiometricOutcome.Failed(BiometricPrompt.ERROR_HW_UNAVAILABLE, err.message ?: "invalid prompt config")
        }

        val executor = ContextCompat.getMainExecutor(activity)
        return suspendCancellableCoroutine { cont ->
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (cont.isActive) cont.resume(BiometricOutcome.Authenticated)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (!cont.isActive) return
                    val message = errString.toString()
                    val outcome = when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_CANCELED -> BiometricOutcome.Cancelled(message)

                        BiometricPrompt.ERROR_NO_BIOMETRICS,
                        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
                        BiometricPrompt.ERROR_HW_NOT_PRESENT -> BiometricOutcome.UnavailableAllowed

                        else -> BiometricOutcome.Failed(errorCode, message)
                    }
                    cont.resume(outcome)
                }

                override fun onAuthenticationFailed() {
                    // Single biometric attempt did not match; prompt stays open for retry/PIN.
                }
            }

            val prompt = BiometricPrompt(activity, executor, callback)
            cont.invokeOnCancellation {
                executor.execute { runCatching { prompt.cancelAuthentication() } }
            }
            executor.execute {
                if (cont.isActive && !activity.isFinishing && !activity.isDestroyed) {
                    prompt.authenticate(promptInfo)
                } else if (cont.isActive) {
                    cont.resume(BiometricOutcome.Cancelled("activity no longer active"))
                }
            }
        }
    }

    /**
     * Convenience wrapper matching iOS `BiometricGate.confirm(reason:) -> Bool`.
     */
    suspend fun confirmAllowed(
        activity: FragmentActivity,
        title: String,
        subtitle: String? = null,
        description: String? = null,
    ): Boolean = confirm(activity, title, subtitle, description).isAllowed
}
