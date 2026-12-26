package com.naituw.humaninloop.feature.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.FocusedWidthContainer
import com.naituw.humaninloop.design.LocalFloatingTabBarInset
import com.naituw.humaninloop.design.R as DesignR

/**
 * First-run onboarding screen shown before any Mac is paired.
 * Presents a 3-step guide (Install AskHuman on Mac -> Pair with QR Code -> Stay in the loop),
 * a primary "Pair a Mac" CTA, and an optional subtle "Try Demo Mode" trigger.
 */
@Composable
fun OnboardingScreen(
    onPairMac: () -> Unit,
    modifier: Modifier = Modifier,
    onStartDemoMode: (() -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    val floatingBarInset = LocalFloatingTabBarInset.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.groupedBackground),
    ) {
        FocusedWidthContainer(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                Icon(
                    imageVector = Icons.Rounded.Devices,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(64.dp),
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(DesignR.string.answer_your_agents_from_here),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(DesignR.string.pair_this_phone_with_askhuman_on_your_mac_questions_a0a8ca),
                        color = colors.secondaryForeground,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }

                AHCard(padding = AskHumanSpacing.pageMargin) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        OnboardingStepRow(
                            number = 1,
                            text = stringResource(DesignR.string.on_the_mac_open_askhuman_settings_remote_control_70c1f5),
                        )
                        OnboardingStepRow(
                            number = 2,
                            text = stringResource(DesignR.string.choose_pair_a_new_phone_to_show_a_qr_code_and_a_a3d1f3),
                        )
                        OnboardingStepRow(
                            number = 3,
                            text = stringResource(DesignR.string.scan_the_qr_code_here_or_paste_the_code),
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onPairMac,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .semantics { testTag = "pair-a-mac" },
                    ) {
                        Text(
                            text = stringResource(DesignR.string.pair_a_mac),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    if (onStartDemoMode != null) {
                        TextButton(
                            onClick = onStartDemoMode,
                            modifier = Modifier.semantics { testTag = "try-demo-mode" },
                        ) {
                            Text(
                                text = stringResource(R.string.inbox_try_demo_mode),
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.Medium),
                            )
                        }
                        Text(
                            text = stringResource(R.string.inbox_demo_mode_caption),
                            color = colors.secondaryForeground,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                Spacer(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .height(floatingBarInset + 16.dp),
                )
            }
        }
    }
}

@Composable
private fun OnboardingStepRow(
    number: Int,
    text: String,
) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(colors.accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                color = Color.White,
                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.Bold),
            )
        }
        Text(
            text = text,
            color = colors.foreground,
            style = AskHumanTextStyles.subheadline,
            modifier = Modifier.weight(1f),
        )
    }
}
