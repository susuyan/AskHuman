package com.naituw.humaninloop.android

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidBiometricGateTest {
    @Test
    fun bypassRequiresBothExplicitNoEnrollmentAndNoDeviceLock() {
        val none = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
        assertTrue(AndroidBiometricGate.preflight(none, false) === BiometricOutcome.UnavailableAllowed)
        assertNull(AndroidBiometricGate.preflight(none, true))
        assertNull(AndroidBiometricGate.preflight(BiometricManager.BIOMETRIC_SUCCESS, true))
        assertFalse(AndroidBiometricGate.preflight(none, null)!!.isAllowed)
        assertFalse(AndroidBiometricGate.preflight(BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE, false)!!.isAllowed)
        assertFalse(AndroidBiometricGate.preflight(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE, false)!!.isAllowed)
    }

    @Test
    fun noPromptErrorCanAuthorizeATask() {
        for (error in listOf(
            BiometricPrompt.ERROR_HW_UNAVAILABLE,
            BiometricPrompt.ERROR_NO_BIOMETRICS,
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
            BiometricPrompt.ERROR_HW_NOT_PRESENT,
            BiometricPrompt.ERROR_LOCKOUT,
        )) {
            val result = AndroidBiometricGate.promptError(error, "Try again")
            assertTrue(result is BiometricOutcome.Failed)
            assertFalse(result.isAllowed)
        }
        assertTrue(AndroidBiometricGate.promptError(BiometricPrompt.ERROR_CANCELED, "Cancel") is BiometricOutcome.Cancelled)
    }
}
