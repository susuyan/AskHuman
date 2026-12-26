package com.naituw.humaninloop.feature.macssettings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AskHumanRadii
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DeviceIconRegistry
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.design.R as DesignR

/** Returns the localized display label for [DeviceIcon], matching iOS `DeviceIconPicker.swift`. */
@Composable
fun DeviceIcon.localizedLabel(): String = when (this) {
    DeviceIcon.SERVER -> stringResource(DesignR.string.server)
    DeviceIcon.CLOUD -> stringResource(DesignR.string.cloud_vm)
    DeviceIcon.ANDROID -> stringResource(R.string.ms_device_icon_android)
    DeviceIcon.ANDROID_TABLET -> stringResource(R.string.ms_device_icon_android_tablet)
    else -> defaultLabel
}

/**
 * Interactive 3-row × 4-column visual grid for picking any of the 12 canonical [DeviceIcon]
 * entries via [DeviceIconRegistry]. Selecting [defaultIcon] clears any manual override (`null`).
 */
@Composable
fun DeviceIconPicker(
    selectedOverride: DeviceIcon?,
    defaultIcon: DeviceIcon?,
    onSelect: (DeviceIcon?) -> Unit,
    modifier: Modifier = Modifier,
    defaultBadge: String = stringResource(DesignR.string.str_default),
    fallback: DeviceIcon = DeviceIcon.IMAC,
    columns: Int = 4,
) {
    val colors = AskHumanTheme.colors
    val effective = selectedOverride ?: defaultIcon ?: fallback
    val rows = remember(columns) { DeviceIconRegistry.all.chunked(columns.coerceAtLeast(2)) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .semantics { testTag = "device-icon-picker-grid" },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (rowItems in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for ((icon, vector) in rowItems) {
                    val isSelected = icon == effective
                    val isDefault = icon == defaultIcon
                    val shape = RoundedCornerShape(AskHumanRadii.option)
                    val borderColor = if (isSelected) colors.accent else colors.hairline
                    val bgColor = if (isSelected) {
                        colors.accent.copy(alpha = 0.14f)
                    } else {
                        colors.secondaryBackground
                    }
                    val iconTint = if (isSelected) colors.accent else colors.foreground
                    val label = icon.localizedLabel()

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(bgColor, shape)
                            .border(
                                width = if (isSelected) 1.5.dp else 0.75.dp,
                                color = borderColor,
                                shape = shape,
                            )
                            .selectable(selected = isSelected, role = Role.RadioButton) {
                                if (defaultIcon != null && icon == defaultIcon) {
                                    onSelect(null)
                                } else {
                                    onSelect(icon)
                                }
                            }
                            .padding(horizontal = 4.dp, vertical = 10.dp)
                            .semantics {
                                testTag = "device-icon-${icon.wireValue}"
                            },
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(16.dp)
                                    .background(colors.accent, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(11.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = vector,
                                contentDescription = label,
                                tint = iconTint,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = label,
                                color = if (isSelected) colors.accent else colors.foreground,
                                style = AskHumanTextStyles.caption2.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (isDefault) {
                                Text(
                                    text = defaultBadge,
                                    color = colors.secondaryForeground,
                                    style = MaterialTheme.typography.labelSmall,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                Spacer(modifier = Modifier.height(14.dp))
                            }
                        }
                    }
                }
                val missing = columns - rowItems.size
                repeat(missing) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Compact dropdown menu row for choosing a device icon inside Settings, matching iOS
 * `DeviceIconMenuRow`.
 */
@Composable
fun DeviceIconMenuRow(
    title: String,
    selectedOverride: DeviceIcon?,
    defaultIcon: DeviceIcon?,
    onSelect: (DeviceIcon?) -> Unit,
    modifier: Modifier = Modifier,
    defaultBadge: String = stringResource(DesignR.string.detected),
    fallback: DeviceIcon = DeviceIcon.ANDROID,
) {
    val colors = AskHumanTheme.colors
    val effective = selectedOverride ?: defaultIcon ?: fallback
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
            .clickable { expanded = true }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            color = colors.foreground,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = DeviceIconRegistry.iconFor(effective),
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = effective.localizedLabel(),
                    color = colors.accent,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                )
                Icon(
                    imageVector = Icons.Rounded.UnfoldMore,
                    contentDescription = null,
                    tint = colors.secondaryForeground,
                    modifier = Modifier.size(16.dp),
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                for ((icon, vector) in DeviceIconRegistry.all) {
                    val isSelected = icon == effective
                    val label = if (icon == defaultIcon) {
                        "${icon.localizedLabel()} ($defaultBadge)"
                    } else {
                        icon.localizedLabel()
                    }
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.Check else vector,
                                contentDescription = null,
                                tint = if (isSelected) colors.accent else colors.foreground,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        text = {
                            Text(
                                text = label,
                                color = if (isSelected) colors.accent else colors.foreground,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            expanded = false
                            if (defaultIcon != null && icon == defaultIcon) {
                                onSelect(null)
                            } else {
                                onSelect(icon)
                            }
                        },
                    )
                }
            }
        }
    }
}
