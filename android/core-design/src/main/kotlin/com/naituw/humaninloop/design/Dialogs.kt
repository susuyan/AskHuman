package com.naituw.humaninloop.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.markdown.LinkAction
import com.naituw.humaninloop.markdown.LinkPolicy
import java.net.URI

/** Resolved confirmation target for [LinkPromptDialog]. */
@Immutable
sealed interface LinkPromptTarget {
    val url: String

    /** Web link (`http`/`https`) displaying its host before opening Custom Tabs / browser. */
    data class Browser(override val url: String, val host: String) : LinkPromptTarget

    /** Custom URI scheme displaying the complete URL before launching an external app. */
    data class ExternalApp(override val url: String) : LinkPromptTarget
}

/**
 * Applies [LinkPolicy] to determine whether [rawUrl] requires a confirmation prompt before
 * leaving AskHuman. Refused schemes (`javascript`, `vbscript`, `file`, `data`), in-app todo links,
 * and `mailto`/`tel` links return `null` (never prompted).
 */
fun linkPromptTargetFor(rawUrl: String): LinkPromptTarget? {
    val trimmed = rawUrl.trim()
    return when (LinkPolicy.action(trimmed)) {
        LinkAction.Browser -> {
            val host = runCatching { URI(trimmed).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: trimmed
            LinkPromptTarget.Browser(url = trimmed, host = host)
        }
        LinkAction.App -> LinkPromptTarget.ExternalApp(url = trimmed)
        LinkAction.System, is LinkAction.Todo, LinkAction.Ignore -> null
    }
}

/**
 * Confirmation dialog matching iOS `LinkPrompt` / `LinkPresenter`: displays the destination
 * host (for HTTP/HTTPS) or full URL (for custom schemes) before opening externally.
 */
@Composable
fun LinkPromptDialog(
    target: LinkPromptTarget?,
    onConfirm: (LinkPromptTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    if (target == null) return
    val colors = AskHumanTheme.colors
    val title = when (target) {
        is LinkPromptTarget.Browser -> stringResource(R.string.open_this_link)
        is LinkPromptTarget.ExternalApp -> stringResource(R.string.open_in_another_app)
    }
    val confirmLabel = when (target) {
        is LinkPromptTarget.Browser -> stringResource(R.string.open_arg, target.host)
        is LinkPromptTarget.ExternalApp -> stringResource(R.string.open)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                color = colors.heading,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                text = target.url,
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote.copy(fontFamily = FontFamily.Monospace),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(target) }) {
                Text(
                    text = confirmLabel,
                    color = colors.accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.cancel),
                    color = colors.secondaryForeground,
                )
            }
        },
        containerColor = colors.surface,
    )
}

/**
 * Reusable Material 3 destructive confirmation dialog (Cancel request, Unpair Mac, Forget all
 * pairings, Delete todo, Clear history) with optional bullet summary lines.
 */
@Composable
fun DestructiveConfirmDialog(
    visible: Boolean,
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    details: List<String> = emptyList(),
    cancelLabel: String = stringResource(R.string.cancel),
) {
    if (!visible) return
    val colors = AskHumanTheme.colors

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = {
            Text(
                text = title,
                color = colors.heading,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = message,
                    color = colors.foreground,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (details.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (line in details) {
                            Text(
                                text = "\u2022 $line",
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.danger),
            ) {
                Text(
                    text = confirmLabel,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = cancelLabel,
                    color = colors.secondaryForeground,
                )
            }
        },
        containerColor = colors.surface,
    )
}
