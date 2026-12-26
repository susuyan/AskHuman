package com.naituw.humaninloop.app

import com.naituw.humaninloop.design.AdaptiveLayoutMode
import com.naituw.humaninloop.design.computeAdaptiveLayoutMode
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.feature.macssettings.NotificationPermissionState

internal const val RAIL_WIDTH_DP = 80
internal const val DIVIDER_WIDTH_DP = 1

internal data class ShellLayout(val rail: Boolean, val mode: AdaptiveLayoutMode)

internal fun shellLayout(width: Float, fontScale: Float): ShellLayout {
    val available = width - RAIL_WIDTH_DP - DIVIDER_WIDTH_DP
    val rail = computeAdaptiveLayoutMode(available, fontScale) == AdaptiveLayoutMode.Tiled
    return ShellLayout(rail, computeAdaptiveLayoutMode(if (rail) available else width, fontScale))
}

internal enum class DestinationState { ExitDemo, Waiting, Offline, Unpaired, Ended, Open }

internal fun destinationState(
    demo: Boolean,
    loaded: Boolean,
    link: MacLink?,
    present: Boolean,
): DestinationState = when {
    demo -> DestinationState.ExitDemo
    !loaded -> DestinationState.Waiting
    link == null -> DestinationState.Unpaired
    link == MacLink.CONNECTING -> DestinationState.Waiting
    link != MacLink.ONLINE -> DestinationState.Offline
    present -> DestinationState.Open
    else -> DestinationState.Ended
}

internal fun permissionState(granted: Boolean, requested: Boolean, canRetry: Boolean) = when {
    granted -> NotificationPermissionState.GRANTED
    canRetry -> NotificationPermissionState.RETRY
    requested -> NotificationPermissionState.DENIED
    else -> NotificationPermissionState.NOT_DETERMINED
}
