package com.naituw.humaninloop.feature.inbox

import com.naituw.humaninloop.engine.PairingFailure
import com.naituw.humaninloop.engine.PairingStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingHelpersTest {

    @Test
    fun normalizePairingInputTrimsQuotesWhitespaceAndWrappedLines() {
        assertEquals("", normalizePairingInput("   \n\t  "))
        assertEquals("ahpair1.abcDEF123", normalizePairingInput("  \"ahpair1.abcDEF123\"  "))
        assertEquals(
            "ahpair1.partOnePartTwo",
            normalizePairingInput("ahpair1.partOne\n  PartTwo\n"),
        )
        assertEquals(
            "ahpair1.extracted99",
            normalizePairingInput("Pair with code: ahpair1.extracted99."),
        )
        assertEquals("not-a-ticket", normalizePairingInput("  not-a-ticket  "))
    }

    @Test
    fun isValidPairingCodeChecksPrefixAndNonEmptyBody() {
        assertTrue(isValidPairingCode("ahpair1.payload123"))
        assertTrue(isValidPairingCode("  'ahpair1.payload123'  "))
        assertFalse(isValidPairingCode("ahpair1."))
        assertFalse(isValidPairingCode("https://example.invalid/qr"))
        assertFalse(isValidPairingCode(""))
    }

    @Test
    fun sasGuidanceRequiresTheMacPendingSignal() {
        assertFalse(showsPairingSas(PairingStage.Connecting))
        assertFalse(showsPairingSas(PairingStage.WaitingForMac))
        assertTrue(showsPairingSas(PairingStage.MacConfirming))
        assertFalse(showsPairingSas(PairingStage.Finishing))
        assertFalse(isValidPairingCode("ahpair1.bad!payload"))
    }

    @Test
    fun formatSasCodeGroupsSixDigits() {
        assertEquals("123 456", formatSasCode("123456"))
        assertEquals("123 456", formatSasCode("123 456"))
        assertEquals("9876", formatSasCode(" 9876 "))
    }

    @Test
    fun formatCountdownClampsNegativeAndPadsSeconds() {
        assertEquals("5:00", formatCountdown(300_000L))
        assertEquals("1:05", formatCountdown(65_000L))
        assertEquals("0:09", formatCountdown(9_500L))
        assertEquals("0:00", formatCountdown(0L))
        assertEquals("0:00", formatCountdown(-5_000L))
    }

    @Test
    fun isPairingActiveCoversEveryPairingStage() {
        assertFalse(isPairingActive(null))
        assertTrue(isPairingActive(PairingStage.Connecting))
        assertTrue(isPairingActive(PairingStage.WaitingForMac))
        assertTrue(isPairingActive(PairingStage.MacConfirming))
        assertTrue(isPairingActive(PairingStage.Finishing))
        assertFalse(isPairingActive(PairingStage.Done("m1")))
        assertFalse(isPairingActive(PairingStage.Failed(PairingFailure.Timeout)))
    }

    @Test
    fun classifyPairingFailureCoversAllEightFailureVariants() {
        assertEquals(PairingFailureKind.INVALID_CODE, classifyPairingFailure(PairingFailure.InvalidCode))
        assertEquals(PairingFailureKind.EXPIRED, classifyPairingFailure(PairingFailure.Expired))
        assertEquals(PairingFailureKind.DIFFERENT_BROKER, classifyPairingFailure(PairingFailure.DifferentBroker))
        assertEquals(
            PairingFailureKind.BROKER_UNREACHABLE,
            classifyPairingFailure(PairingFailure.BrokerUnreachable("dns")),
        )
        assertEquals(PairingFailureKind.AUTH_FAILED, classifyPairingFailure(PairingFailure.AuthFailed))
        assertEquals(
            PairingFailureKind.REJECTED_CANCELLED,
            classifyPairingFailure(PairingFailure.Rejected("cancelled")),
        )
        assertEquals(
            PairingFailureKind.REJECTED_REFUSED,
            classifyPairingFailure(PairingFailure.Rejected("denied")),
        )
        assertEquals(PairingFailureKind.TIMEOUT, classifyPairingFailure(PairingFailure.Timeout))
        assertEquals(
            PairingFailureKind.GENERIC_FAILED,
            classifyPairingFailure(PairingFailure.Failed("unexpected")),
        )
    }
}
