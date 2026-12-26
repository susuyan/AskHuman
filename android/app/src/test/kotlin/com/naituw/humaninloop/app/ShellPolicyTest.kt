package com.naituw.humaninloop.app

import com.naituw.humaninloop.design.AdaptiveLayoutMode
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.feature.macssettings.NotificationPermissionState
import org.junit.Assert.assertEquals
import org.junit.Test

class ShellPolicyTest {
    @Test
    fun aRailNeverTurnsATiledDetailIntoAnOverlay() {
        val cases = mapOf(
            599 to AdaptiveLayoutMode.Stack,
            600 to AdaptiveLayoutMode.NarrowOverlay,
            699 to AdaptiveLayoutMode.NarrowOverlay,
            700 to AdaptiveLayoutMode.Tiled,
            780 to AdaptiveLayoutMode.Tiled,
            781 to AdaptiveLayoutMode.Tiled,
        )
        for ((width, mode) in cases) {
            val shell = shellLayout(width.toFloat(), 1f)
            assertEquals(mode, shell.mode)
            assertEquals(width >= 781, shell.rail)
        }
        assertEquals(AdaptiveLayoutMode.Stack, shellLayout(1100f, 1.5f).mode)
    }

    @Test
    fun onlyAnAuthoritativeMissingRequestIsEnded() {
        assertEquals(DestinationState.Waiting, destinationState(false, false, null, false))
        assertEquals(DestinationState.Unpaired, destinationState(false, true, null, false))
        assertEquals(DestinationState.Offline, destinationState(false, true, MacLink.BROKER_DOWN, false))
        assertEquals(DestinationState.Offline, destinationState(false, true, MacLink.MAC_OFFLINE, false))
        assertEquals(DestinationState.Waiting, destinationState(false, true, MacLink.CONNECTING, false))
        assertEquals(DestinationState.Ended, destinationState(false, true, MacLink.ONLINE, false))
        assertEquals(DestinationState.Open, destinationState(false, true, MacLink.ONLINE, true))
        assertEquals(DestinationState.ExitDemo, destinationState(true, true, MacLink.ONLINE, true))
    }

    @Test
    fun permissionDenialLeadsToAUsableAction() {
        assertEquals(NotificationPermissionState.NOT_DETERMINED, permissionState(false, false, false))
        assertEquals(NotificationPermissionState.RETRY, permissionState(false, true, true))
        assertEquals(NotificationPermissionState.DENIED, permissionState(false, true, false))
        assertEquals(NotificationPermissionState.GRANTED, permissionState(true, true, false))
    }
}
