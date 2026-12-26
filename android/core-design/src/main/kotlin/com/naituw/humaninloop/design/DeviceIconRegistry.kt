package com.naituw.humaninloop.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DesktopMac
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.protocol.DeviceIcon

/**
 * Maps all 12 protocol [DeviceIcon] entries to distinct monochrome Material vector icons.
 */
object DeviceIconRegistry {
    fun iconFor(deviceIcon: DeviceIcon): ImageVector = when (deviceIcon) {
        DeviceIcon.MACBOOK -> Icons.Rounded.LaptopMac
        DeviceIcon.MAC_MINI -> Icons.Rounded.Dns
        DeviceIcon.MAC_STUDIO -> Icons.Rounded.ViewInAr
        DeviceIcon.IMAC -> Icons.Rounded.DesktopMac
        DeviceIcon.MAC_PRO -> Icons.Rounded.Storage
        DeviceIcon.PC -> Icons.Rounded.DesktopWindows
        DeviceIcon.SERVER -> Icons.Rounded.Hub
        DeviceIcon.CLOUD -> Icons.Rounded.Cloud
        DeviceIcon.IPHONE -> Icons.Rounded.PhoneIphone
        DeviceIcon.IPAD -> Icons.Rounded.TabletMac
        DeviceIcon.ANDROID -> Icons.Rounded.PhoneAndroid
        DeviceIcon.ANDROID_TABLET -> Icons.Rounded.TabletAndroid
    }

    /** Convenience overload accepting an optional wire icon string with fallback to [DeviceIcon.IMAC]. */
    fun iconForWireValue(wireValue: String?, fallback: DeviceIcon = DeviceIcon.IMAC): ImageVector =
        iconFor(DeviceIcon.fromWireValue(wireValue) ?: fallback)

    /** Ordered list of all 12 device icons paired with their monochrome vector glyph. */
    val all: List<Pair<DeviceIcon, ImageVector>> = DeviceIcon.entries.map { it to iconFor(it) }
}

/**
 * Rounded accent-gradient tile showing a paired Mac or device icon (`38.dp` default), matching
 * `MacsScreen` on iOS.
 */
@Composable
fun DeviceIconBadge(
    deviceIcon: DeviceIcon,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
) {
    val accent = AskHumanTheme.colors.accent
    val shape = RoundedCornerShape(size * 0.26f)
    val tileBrush = Brush.verticalGradient(
        colors = listOf(accent.mixedWith(Color.White, 0.16f), accent),
    )

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(tileBrush, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DeviceIconRegistry.iconFor(deviceIcon),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(size * 0.56f),
        )
    }
}
