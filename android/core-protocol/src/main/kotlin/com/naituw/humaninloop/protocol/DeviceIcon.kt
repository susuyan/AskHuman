package com.naituw.humaninloop.protocol

import java.util.Locale

/**
 * Canonical hardware device icon identifiers synced across Desktop, iOS, Android, and the Mac daemon.
 * Mirrors `AHProtocol/DeviceIcon.swift` and `src-tauri/src/ios/device_icon.rs`.
 */
enum class DeviceIcon(
    val wireValue: String,
    val defaultLabel: String,
) {
    MACBOOK("macbook", "MacBook"),
    MAC_MINI("mac-mini", "Mac mini"),
    MAC_STUDIO("mac-studio", "Mac Studio"),
    IMAC("imac", "iMac"),
    MAC_PRO("mac-pro", "Mac Pro"),
    PC("pc", "PC"),
    SERVER("server", "Server"),
    CLOUD("cloud", "Cloud VM"),
    IPHONE("iphone", "iPhone"),
    IPAD("ipad", "iPad"),
    ANDROID("android", "Android phone"),
    ANDROID_TABLET("android-tablet", "Android tablet");

    companion object {
        private val byWireValue: Map<String, DeviceIcon> = entries.associateBy { it.wireValue }

        /**
         * Forward-compatible parser: trims and lowercases [wireValue], returning `null` for unknown values.
         */
        fun fromWireValue(wireValue: String?): DeviceIcon? {
            val trimmed = wireValue?.trim()?.lowercase(Locale.ROOT) ?: return null
            if (trimmed.isEmpty()) return null
            return byWireValue[trimmed]
        }

        /**
         * Resolves the displayed icon: local override > peer/detected icon > fallback.
         */
        fun effective(
            override: String?,
            reported: String?,
            fallback: DeviceIcon = IMAC,
        ): DeviceIcon = fromWireValue(override) ?: fromWireValue(reported) ?: fallback
    }
}
