package com.naituw.humaninloop.feature.macssettings

import com.naituw.humaninloop.design.DeviceIconRegistry
import com.naituw.humaninloop.protocol.DeviceIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidDeliveryStatusTest {

    @Test
    fun defaultDetectedIconIsAndroidAndIconGridFormsThreeByFour() {
        assertEquals(DeviceIcon.ANDROID, MacsSettingsState().detectedDeviceIcon)

        val rows = DeviceIconRegistry.all.chunked(4)
        assertEquals(3, rows.size)
        assertTrue(rows.all { it.size == 4 })
        assertTrue(DeviceIconRegistry.all.any { it.first == DeviceIcon.ANDROID })
        assertTrue(DeviceIconRegistry.all.any { it.first == DeviceIcon.ANDROID_TABLET })
    }

    @Test
    fun resolveAndroidDeliveryModeSeparatesActivePausedAndForegroundOnly() {
        assertEquals(
            AndroidDeliveryMode.LIVE_MQTT_KEEPALIVE,
            resolveAndroidDeliveryMode(serviceActive = true, backgroundServiceEnabled = true),
        )
        assertEquals(
            AndroidDeliveryMode.BACKGROUND_PAUSED,
            resolveAndroidDeliveryMode(serviceActive = false, backgroundServiceEnabled = true),
        )
        assertEquals(
            AndroidDeliveryMode.LIVE_MQTT_KEEPALIVE,
            resolveAndroidDeliveryMode(serviceActive = true, backgroundServiceEnabled = false),
        )
        assertEquals(
            AndroidDeliveryMode.FOREGROUND_ONLY,
            resolveAndroidDeliveryMode(serviceActive = false, backgroundServiceEnabled = false),
        )
        assertEquals(
            AndroidDeliveryMode.FOREGROUND_ONLY,
            resolveAndroidDeliveryMode(serviceActive = false),
        )
        assertEquals(
            AndroidDeliveryMode.LIVE_MQTT_KEEPALIVE,
            resolveAndroidDeliveryMode(serviceActive = true),
        )
    }

    @Test
    fun resolveBackgroundKeepaliveStatusCoversActivePausedAndUnpaired() {
        assertEquals(
            BackgroundKeepaliveStatus.ACTIVE,
            resolveBackgroundKeepaliveStatus(
                serviceActive = true,
                backgroundServiceEnabled = true,
                hasPairedMacs = true,
            ),
        )
        assertEquals(
            BackgroundKeepaliveStatus.PAIR_MAC_TO_ENABLE,
            resolveBackgroundKeepaliveStatus(
                serviceActive = false,
                backgroundServiceEnabled = true,
                hasPairedMacs = false,
            ),
        )
        assertEquals(
            BackgroundKeepaliveStatus.PAUSED,
            resolveBackgroundKeepaliveStatus(
                serviceActive = false,
                backgroundServiceEnabled = false,
                hasPairedMacs = false,
            ),
        )
        assertEquals(
            BackgroundKeepaliveStatus.PAUSED,
            resolveBackgroundKeepaliveStatus(
                serviceActive = false,
                backgroundServiceEnabled = false,
                hasPairedMacs = true,
            ),
        )
        assertEquals(
            BackgroundKeepaliveStatus.PAUSED,
            resolveBackgroundKeepaliveStatus(
                serviceActive = false,
                backgroundServiceEnabled = true,
                hasPairedMacs = true,
            ),
        )
    }
}
