package com.naituw.humaninloop.android

import android.os.Build
import androidx.biometric.BiometricManager.Authenticators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectivityAndBiometricTest {

    @Test
    fun connectivityTransitionsIncrementGenerationOnlyOnRealChanges() {
        val initial = NetworkAvailability()
        assertFalse(initial.isConnected)
        assertEquals(0L, initial.generation)

        val wifi = ConnectivityEvaluator.transition(
            previous = initial,
            isConnected = true,
            isValidated = true,
            isMetered = false,
            transports = setOf(NetworkTransport.WIFI),
            networkId = "100",
        )
        assertTrue(wifi.isConnected)
        assertTrue(wifi.isValidated)
        assertFalse(wifi.isMetered)
        assertEquals(NetworkTransport.WIFI, wifi.transport)
        assertEquals(1L, wifi.generation)

        // Identical update must not bump generation.
        val wifiSame = ConnectivityEvaluator.transition(
            previous = wifi,
            isConnected = true,
            isValidated = true,
            isMetered = false,
            transports = setOf(NetworkTransport.WIFI),
            networkId = "100",
        )
        assertEquals(wifi.generation, wifiSame.generation)

        // Handoff to metered cellular must change fingerprint and bump generation.
        val cellular = ConnectivityEvaluator.transition(
            previous = wifiSame,
            isConnected = true,
            isValidated = true,
            isMetered = true,
            transports = setOf(NetworkTransport.CELLULAR),
            networkId = "101",
        )
        assertEquals(NetworkTransport.CELLULAR, cellular.transport)
        assertTrue(cellular.isMetered)
        assertNotEquals(wifi.interfaceFingerprint, cellular.interfaceFingerprint)
        assertEquals(2L, cellular.generation)

        // Loss of network bumps generation again.
        val lost = ConnectivityEvaluator.evaluate(capabilities = null, networkId = null, previous = cellular)
        assertFalse(lost.isConnected)
        assertEquals(NetworkTransport.NONE, lost.transport)
        assertEquals(3L, lost.generation)
    }

    @Test
    fun connectivityMonitorStartsAndStopsIdempotently() {
        val monitor = AndroidConnectivityMonitor(RuntimeEnvironment.getApplication())
        monitor.start()
        monitor.start()
        monitor.stop()
        monitor.stop()
    }

    @Test
    fun biometricAuthenticatorsRespectApiLevelCompatibility() {
        assertEquals(
            Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL,
            AndroidBiometricGate.supportedAuthenticators(Build.VERSION_CODES.Q),
        )
        assertEquals(
            Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL,
            AndroidBiometricGate.supportedAuthenticators(Build.VERSION_CODES.R),
        )
        assertTrue(BiometricOutcome.Authenticated.isAllowed)
        assertTrue(BiometricOutcome.UnavailableAllowed.isAllowed)
        assertFalse(BiometricOutcome.Cancelled("user cancelled").isAllowed)
        assertFalse(BiometricOutcome.Failed(7, "lockout").isAllowed)
    }

    @Test
    fun externalFileOpenerRefusesAskHumanAndDangerousSchemes() {
        assertTrue(ExternalFileOpener.isAllowedExternalUrl("https://example.com/docs"))
        assertTrue(ExternalFileOpener.isAllowedExternalUrl("http://example.org"))
        assertTrue(ExternalFileOpener.isAllowedExternalUrl("mailto:dev@example.invalid"))

        assertFalse(ExternalFileOpener.isAllowedExternalUrl("askhuman://todo/abc123"))
        assertFalse(ExternalFileOpener.isAllowedExternalUrl("file:///Users/me/secret.txt"))
        assertFalse(ExternalFileOpener.isAllowedExternalUrl("javascript:alert(1)"))
        assertFalse(ExternalFileOpener.isAllowedExternalUrl("data:text/html,<h1>x</h1>"))
        assertFalse(ExternalFileOpener.isAllowedExternalUrl("not-a-url"))
    }

    @Test
    fun clipboardHelperRoundTripsPlainText() {
        val context = RuntimeEnvironment.getApplication()
        assertTrue(ClipboardHelper.copyText(context, "ahpair1.sample-token"))
        assertEquals("ahpair1.sample-token", ClipboardHelper.readPlainText(context))
    }
}
