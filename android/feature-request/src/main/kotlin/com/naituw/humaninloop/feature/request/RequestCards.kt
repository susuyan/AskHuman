package com.naituw.humaninloop.feature.request

import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.naituw.humaninloop.android.ClipboardHelper
import com.naituw.humaninloop.design.AHAnchoredComposerMenu
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHComposerCard
import com.naituw.humaninloop.design.AHComposerMenuItem
import com.naituw.humaninloop.design.AHComposerPlusButton
import com.naituw.humaninloop.design.AHComposerTextField
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanColumns
import com.naituw.humaninloop.design.AskHumanRadii
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.LocalReduceMotion
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.design.resolveCardBorderColor
import com.naituw.humaninloop.engine.AwayOverview
import com.naituw.humaninloop.engine.AwaySessionMode
import com.naituw.humaninloop.engine.EndAwayResult
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AwaySessionSetting
import com.naituw.humaninloop.protocol.ConfirmChoiceView
import com.naituw.humaninloop.protocol.ConfirmView
import com.naituw.humaninloop.protocol.NoteReplyMode
import com.naituw.humaninloop.protocol.QuestionView
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.TextAnnotationViewMode
import com.naituw.humaninloop.protocol.decodeThumbnailBytes
import com.naituw.humaninloop.webview.WebInlineFilesConfig
import com.naituw.humaninloop.webview.WebLinkTarget
import com.naituw.humaninloop.webview.WebMarkdownCallbacks
import com.naituw.humaninloop.webview.WebMarkdownController
import com.naituw.humaninloop.webview.WebMarkdownView
import com.naituw.humaninloop.webview.WebNoteAnchor
import com.naituw.humaninloop.webview.WideBlockItem
import com.naituw.humaninloop.webview.tintedCardSurfaceCss
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Tappable request header card showing 44dp `AgentBadge` + `SessionMarkChip`, session title +
 * `MarkLabelPill`, origin (`Agent · Project · Mac`), timestamp + compact model + red Max chip.
 */
@Composable
internal fun RequestHeaderCard(
    item: InboxItem,
    mark: SessionMarkDisplay?,
    onOpenSessionInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val info = item.view?.sessionInfo
    AHCard(
        modifier = modifier.clickable(onClick = onOpenSessionInfo),
        padding = 12.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AgentBadge(
                kind = item.summary.agent.kind,
                label = item.summary.agent.label,
                size = 44.dp,
                spoken = true,
                mark = mark,
                cutoutColor = colors.secondaryGroupedBackground,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.displayTitle,
                        color = colors.heading,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (mark != null) MarkLabelPill(mark)
                }
                val origin = listOf(
                    item.summary.agent.label,
                    item.summary.project.name,
                    item.macName,
                ).filter { it.isNotBlank() }.joinToString(" \u00b7 ")
                Text(
                    text = origin,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RelativeTimeText(
                        epochMillis = item.createdAtMs,
                        style = AskHumanTextStyles.caption2,
                    )
                    val modelCompact = listOfNotNull(
                        info?.model?.takeIf { it.isNotBlank() },
                        info?.reasoning?.takeIf { it.isNotBlank() }?.let { "($it)" },
                    ).joinToString(" ")
                    if (modelCompact.isNotBlank()) {
                        Text(
                            text = "\u00b7 $modelCompact",
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.caption2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (info?.maxMode == true) {
                        AHChip(text = stringResource(DesignR.string.max), tint = colors.danger)
                    }
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = stringResource(DesignR.string.session_info),
                tint = colors.marker,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

internal data class RequestBody(
    val document: RequestDocument,
    val annotatable: Boolean,
    val allowsHtml: Boolean,
    val annotations: List<MessageAnnotationDraft>,
    val remaining: Int,
    val pendingAnchor: WebNoteAnchor?,
    val inlineFiles: WebInlineFilesConfig,
    val callbacks: WebMarkdownCallbacks,
    val nativeHits: List<IntRange>,
    val selectedHit: Int?,
)

@Composable
private fun RequestBodyText(
    text: String,
    markdown: Boolean,
    body: RequestBody,
    tint: Color?,
    todoRefs: Map<String, String>,
    htmlCounts: Map<String, Int> = emptyMap(),
) {
    val colors = AskHumanTheme.colors
    if (markdown) {
        WebMarkdownView(
            text = text,
            darkTheme = colors.isDark,
            tableSurfaceCss = tintedCardSurfaceCss(colors.secondaryGroupedBackground, tint),
            notes = remember(body.annotations) { body.annotations.map { it.toWebNoteItem() } },
            pendingAnchor = body.pendingAnchor,
            annotatable = body.annotatable,
            maxAnnotations = body.annotations.size + body.remaining,
            allowsHtmlAnnotations = body.allowsHtml,
            htmlAnnotationCounts = htmlCounts,
            todoRefs = todoRefs,
            inlineFiles = body.inlineFiles,
            controller = body.document.controller,
            callbacks = body.callbacks,
        )
    } else {
        val highlighted = remember(text, body.nativeHits, body.selectedHit, colors.accent) {
            val builder = AnnotatedString.Builder(text)
            body.nativeHits.forEachIndexed { i, range ->
                val background = colors.accent.copy(alpha = if (i == body.selectedHit) 0.50f else 0.20f)
                builder.addStyle(SpanStyle(background = background), range.first, range.last + 1)
            }
            builder.toAnnotatedString()
        }
        Text(text = highlighted, color = colors.foreground, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Main message body card rendered with `WebMarkdownView` (with 5s fallback to `NativeMarkdownView`),
 * message text annotations, inline file links, `askhuman://todo/<id>` chips, and incoming attachments strip.
 */
@Composable
internal fun RequestMessageCard(
    requestView: RequestView,
    bodyText: String,
    isMarkdown: Boolean,
    isNote: Boolean,
    isAwayReport: Boolean,
    body: RequestBody,
    attachmentAnnotations: Map<String, AttachmentAnnotationGroup>,
    onOpenImageAttachment: (AssetRef) -> Unit,
    onOpenFileAttachment: (AssetRef, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val todoRefStates = remember(requestView.refs) {
        requestView.refs.associate { it.id to it.state }
    }
    val htmlCounts = remember(attachmentAnnotations.toMap()) {
        buildMap {
            for (group in attachmentAnnotations.values) {
                val target = group.target
                if (target is com.naituw.humaninloop.protocol.AttachmentAnnotationTarget.InlineHtml && group.itemCount > 0) {
                    put(target.blockIndex.toString(), group.itemCount)
                }
            }
        }
    }
    val cardTint = when {
        isAwayReport -> colors.awayReportTint
        isNote -> colors.noteTint
        else -> null
    }
    val files = requestView.ask?.message?.files.orEmpty()

    AHCard(modifier = modifier, tint = cardTint) {
        if (isAwayReport || isNote) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                AHChip(
                    text = stringResource(
                        if (isAwayReport) DesignR.string.away_report_no_reply_needed
                        else DesignR.string.note_no_reply_needed,
                    ),
                    tint = if (isAwayReport) colors.awayReportInk else colors.noteInk,
                )
            }
        }

        if (bodyText.isNotBlank()) {
            RequestBodyText(bodyText, isMarkdown, body, cardTint, todoRefStates, htmlCounts)
        }

        if (files.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            IncomingAttachmentsStrip(
                files = files,
                attachmentAnnotations = attachmentAnnotations,
                onOpenImage = onOpenImageAttachment,
                onOpenFile = onOpenFileAttachment,
            )
        }
    }
}

/**
 * Folded Agent Note / Away Report card rendered inside a mixed Session Page alongside an active
 * Question (or multiple Notes), with quick header Received button and collapsible inline reply box.
 */
@Composable
internal fun NoteVisitCard(
    noteItem: InboxItem,
    isGrouped: Boolean,
    item: QuestionComposerItem,
    actions: ReplyAttachmentActions,
    canReceive: Boolean,
    attachmentAnnotations: Map<String, AttachmentAnnotationGroup>,
    isEditingReply: Boolean,
    onStartEditReply: () -> Unit,
    onReplyTextChange: (String) -> Unit,
    onClearReply: () -> Unit,
    onMarkReceived: () -> Unit,
    onOpenImageAttachment: (AssetRef) -> Unit,
    onOpenFileAttachment: (AssetRef, Int) -> Unit,
    body: RequestBody,
    onTypingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val replyText = item.text
    val view = noteItem.view ?: return
    val ask = view.ask ?: return
    val isAwayReport = ask.awayReport
    val todoRefs = remember(view.refs) { view.refs.associate { it.id to it.state } }
    val files = ask.message.files
    val noteCardTint = if (isAwayReport) colors.awayReportTint else colors.noteTint

    AHCard(
        modifier = modifier,
        tint = noteCardTint,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AHChip(
                text = stringResource(if (isAwayReport) DesignR.string.away_report else DesignR.string.note),
                tint = if (isAwayReport) colors.awayReportInk else colors.noteInk,
            )
            RelativeTimeText(
                epochMillis = noteItem.createdAtMs,
                style = AskHumanTextStyles.caption2,
            )
            Spacer(modifier = Modifier.weight(1f))
            if (canReceive && !item.isAnswered) IconButton(
                onClick = onMarkReceived,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(DesignR.string.note_received),
                    tint = colors.noteInk,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (ask.message.text.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            RequestBodyText(ask.message.text, ask.isMarkdown, body, noteCardTint, todoRefs)
        }

        if (files.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            IncomingAttachmentsStrip(
                files = files,
                attachmentAnnotations = attachmentAnnotations,
                onOpenImage = onOpenImageAttachment,
                onOpenFile = onOpenFileAttachment,
            )
        }

        // Collapsible reply slot for notes that allow replying
        if (noteItem.replyMode != NoteReplyMode.OFF || item.text.isNotEmpty() || item.attachments.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            if (!isGrouped || isEditingReply || item.attachments.isNotEmpty()) {
                RequestInlineComposer(
                    value = replyText,
                    onValueChange = onReplyTextChange,
                    placeholder = stringResource(DesignR.string.reply_to_this_note),
                    fieldKey = "note-${noteItem.id}",
                    item = item,
                    actions = actions,
                    maxLines = 5,
                    onFocusChanged = onTypingChanged,
                    modifier = Modifier.semantics { testTag = "note-input-${noteItem.requestId}" },
                )
            } else if (replyText.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.secondaryBackground)
                        .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onStartEditReply)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = replyText,
                        color = colors.foreground,
                        style = AskHumanTextStyles.footnote,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(enabled = actions.enabled, onClick = onClearReply, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(DesignR.string.clear),
                            tint = colors.secondaryForeground,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else {
                TextButton(
                    onClick = onStartEditReply,
                    modifier = Modifier.semantics { testTag = "note-reply-${noteItem.requestId}" },
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(DesignR.string.reply_to_this_note))
                }
            }
        }
    }
}

/**
 * Incoming attachments strip: image thumbnail tiles (`96–140dp` square) + non-image `FileRow`s
 * showing purple annotation count badges and `"Too large"` warnings.
 */
@Composable
internal fun IncomingAttachmentsStrip(
    files: List<AssetRef>,
    attachmentAnnotations: Map<String, AttachmentAnnotationGroup>,
    onOpenImage: (AssetRef) -> Unit,
    onOpenFile: (AssetRef, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val images = remember(files) { files.filter { it.isImage || it.mime.startsWith("image/") } }
    val nonImages = remember(files) { files.filterNot { it.isImage || it.mime.startsWith("image/") } }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (images.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(images, key = { it.assetId }) { asset ->
                    val count = attachmentAnnotations.countForAsset(asset.assetId)
                    val thumbBitmap = remember(asset.thumb) {
                        decodeThumbnailBytes(asset.thumb)?.let { bytes ->
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.secondaryBackground)
                            .border(0.5.dp, colors.hairline, RoundedCornerShape(12.dp))
                            .clickable(enabled = !asset.gone) { onOpenImage(asset) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (thumbBitmap != null) {
                            Image(
                                bitmap = thumbBitmap,
                                contentDescription = asset.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = asset.name,
                                tint = colors.secondaryForeground,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        if (count > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(5.dp)
                                    .background(colors.annotationPurple, CircleShape)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = count.toString(),
                                    color = Color.White,
                                    style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                        }
                        if (asset.tooLarge) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(Color.Black.copy(alpha = 0.6f))
                                    .padding(vertical = 2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(DesignR.string.too_large),
                                    color = Color.White,
                                    style = AskHumanTextStyles.caption2,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (nonImages.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                nonImages.forEach { asset ->
                    val globalIndex = files.indexOfFirst { it.assetId == asset.assetId }.coerceAtLeast(0)
                    val count = attachmentAnnotations.countForAsset(asset.assetId)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.secondaryBackground)
                            .border(0.5.dp, colors.hairline, RoundedCornerShape(10.dp))
                            .clickable(enabled = !asset.gone) { onOpenFile(asset, globalIndex) }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = asset.name,
                                color = colors.foreground,
                                style = AskHumanTextStyles.subheadline,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = formatByteSize(asset.size),
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.caption2,
                            )
                        }
                        if (count > 0) {
                            AHChip(
                                text = count.toString(),
                                icon = Icons.AutoMirrored.Rounded.Notes,
                                tint = colors.annotationPurple,
                            )
                        }
                        if (asset.tooLarge) {
                            AHChip(
                                text = stringResource(DesignR.string.too_large),
                                icon = Icons.Rounded.Warning,
                                tint = colors.warningInk,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colors.marker,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Multi-question answer card with numbered badge (blue -> green once answered), `LandingFlash`
 * border highlight, radio/checkbox options, freeform text reply editor, and staged reply attachments.
 */
@Composable
internal fun QuestionCard(
    questionIndex: Int,
    totalQuestions: Int,
    question: QuestionView,
    item: QuestionComposerItem,
    singleSelect: Boolean,
    selectOnly: Boolean,
    isDirectAsk: Boolean,
    flashing: Boolean,
    uploadProgress: Float?,
    onToggleOption: (Int) -> Unit,
    onTextChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    actions: ReplyAttachmentActions,
    focusRequester: FocusRequester,
    showInlineComposer: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val answered = RequestComposerLogic.isQuestionAnswered(question, item)
    val flashTint by animateColorAsState(
        targetValue = if (flashing) colors.accent else Color.Transparent,
        animationSpec = tween(durationMillis = 360),
        label = "landing-flash",
    )

    AHCard(
        modifier = modifier
            .then(
                if (flashTint != Color.Transparent) {
                    Modifier.border(2.dp, flashTint, RoundedCornerShape(AskHumanRadii.card))
                } else Modifier,
            )
            .semantics { testTag = "question-card-$questionIndex" },
    ) {
        if (!isDirectAsk && (question.text.isNotBlank() || totalQuestions > 1)) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(bottom = 10.dp),
            ) {
                if (totalQuestions > 1) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .background(if (answered) colors.success else colors.accent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (answered) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                        } else {
                            Text(
                                text = (questionIndex + 1).toString(),
                                color = Color.White,
                                style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    }
                }
                if (question.text.isNotBlank()) {
                    Text(
                        text = question.text,
                        color = colors.heading,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (question.options.isNotEmpty()) {
            val haptic = LocalHapticFeedback.current
            val reduceMotion = LocalReduceMotion.current
            val recommendedInk = if (colors.isDark) Color(0xFFFFB340) else Color(0xFFB45309)
            val recommendedFill = if (colors.isDark) colors.warning else Color(0xFFF59E0B)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                question.options.forEachIndexed { optIdx, option ->
                    val selected = optIdx in item.selected
                    val shape = RoundedCornerShape(14.dp)
                    val unselectedBg = if (colors.isDark) {
                        colors.secondaryBackground.copy(alpha = 0.72f)
                    } else {
                        colors.secondaryBackground
                    }
                    val cardBg by animateColorAsState(
                        targetValue = if (selected) colors.accent.copy(alpha = 0.10f) else unselectedBg,
                        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 160),
                        label = "option-card-bg",
                    )
                    val cardBorder by animateColorAsState(
                        targetValue = if (selected) colors.accent else colors.hairline,
                        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 160),
                        label = "option-card-border",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                            .clip(shape)
                            .background(cardBg, shape)
                            .border(
                                width = if (selected) 1.dp else 0.5.dp,
                                color = cardBorder,
                                shape = shape,
                            )
                            .choice(selected, singleSelect, actions.enabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleOption(optIdx)
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp)
                            .semantics { testTag = "option-$questionIndex-$optIdx" },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SelectionGlyph(selected = selected, singleSelect = singleSelect)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = option.text,
                                color = if (selected) colors.heading else colors.foreground,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                ),
                            )
                            if (option.recommended || option.todo) {
                                FlowChipRow {
                                    if (option.recommended) {
                                        AHChip(
                                            text = stringResource(DesignR.string.recommended),
                                            icon = Icons.Rounded.Star,
                                            tint = recommendedInk,
                                            fill = recommendedFill,
                                        )
                                    }
                                    if (option.todo) {
                                        AHChip(
                                            text = stringResource(DesignR.string.todo),
                                            tint = recommendedInk,
                                            fill = recommendedFill,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!selectOnly && showInlineComposer) {
            if (question.options.isNotEmpty()) Spacer(modifier = Modifier.height(10.dp))
            RequestInlineComposer(
                value = item.text,
                onValueChange = onTextChange,
                placeholder = stringResource(DesignR.string.answer),
                fieldKey = "question-$questionIndex",
                item = item,
                actions = actions,
                maxLines = 8,
                focusRequester = focusRequester,
                onFocusChanged = onFocusChange,
                modifier = Modifier.semantics { testTag = "reply-input-$questionIndex" },
            )
            if (uploadProgress != null) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { uploadProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                )
            }
        }
    }
}

/**
 * Inset answer field backed by [AHComposerTextField] (`TextFieldState`), keeping CJK/voice IME
 * composition intact and revealing the caret plus adjacent attachment controls above the keyboard
 * and `SmartSendBar`. The surface matches the shared composer card: calm fill, no accent focus ring.
 */
@Composable
internal fun RequestInsetTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    fieldKey: Any? = Unit,
    minLines: Int = 1,
    maxLines: Int = 8,
    maxLength: Int? = null,
    singleLine: Boolean = false,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    extraBottomReveal: Dp = 54.dp,
    onFocusChanged: ((Boolean) -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var isFocused by remember { mutableStateOf(false) }
    val expanded = !singleLine && (isFocused || value.isNotEmpty())
    val shape = RoundedCornerShape(24.dp)
    val surface by animateColorAsState(
        targetValue = when {
            colors.isDark && !expanded -> Color(0xFF222225)
            colors.isDark -> Color(0xFF1D1D20)
            else -> colors.surface
        },
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 160),
        label = "inset-field-surface",
    )
    val unfocusedBorder = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
    val focusedBorder = if (colors.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.15f)
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) focusedBorder else unfocusedBorder,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 150),
        label = "inset-field-border",
    )
    val grownMinLines = if (expanded) maxOf(minLines, 3) else minLines
    val sizeAnim = if (reduceMotion) {
        Modifier
    } else {
        Modifier.animateContentSize(
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(surface, shape)
            .border(
                width = 0.75.dp,
                color = borderColor,
                shape = shape,
            )
            .then(sizeAnim),
        contentAlignment = if (singleLine || grownMinLines == 1) Alignment.CenterStart else Alignment.TopStart,
    ) {
        AHComposerTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            fieldKey = fieldKey,
            enabled = enabled,
            singleLine = singleLine,
            minLines = grownMinLines,
            maxLines = maxLines,
            maxLength = maxLength,
            textStyle = MaterialTheme.typography.bodyLarge,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                autoCorrectEnabled = true,
                imeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
            ),
            onKeyboardAction = if (singleLine) {
                KeyboardActionHandler {
                    keyboard?.hide()
                    focusManager.clearFocus()
                }
            } else {
                null
            },
            focusRequester = focusRequester,
            onFocusChanged = { focused ->
                isFocused = focused
                onFocusChanged?.invoke(focused)
            },
            extraBottomReveal = extraBottomReveal,
            modifier = modifier,
        )
    }
}

/**
 * Compact `+` attachment trigger integrated directly beneath freeform inputs, opening a
 * non-focusable anchored menu (`Photos`, `Camera`, `Files`) above the trigger without dismissing
 * the active software keyboard.
 */
internal data class ReplyAttachmentActions(
    val enabled: Boolean,
    val canAdd: Boolean,
    val onCamera: () -> Unit,
    val onPhotos: () -> Unit,
    val onFiles: () -> Unit,
    val onOpen: (StagedReplyAttachment) -> Unit,
    val onRemove: (String) -> Unit,
)

/**
 * Unified Grok Build–style inline composer for multi-question answers and folded note replies:
 * folds the `+` attachment button inside the pill when collapsed (`[+]  Answer…`) and expands into
 * a clean multi-line card with staged attachment thumbnails at top and `+` tucked at bottom-left,
 * eliminating the hanging outside `+` button that used to clip behind the bottom bar.
 */
@Composable
internal fun RequestInlineComposer(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    fieldKey: Any?,
    item: QuestionComposerItem,
    actions: ReplyAttachmentActions,
    modifier: Modifier = Modifier,
    maxLines: Int = 8,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    val expanded = isFocused || value.isNotEmpty() || item.attachments.isNotEmpty()

    AHComposerCard(
        focused = isFocused,
        expanded = expanded,
        showHandle = false,
        topContent = if (item.attachments.isNotEmpty()) {
            { StagedReplyAttachmentsRow(item, actions) }
        } else {
            null
        },
        leadingAction = {
            CompactAttachmentMenuButton(
                enabled = actions.enabled && actions.canAdd,
                attachmentCount = item.attachments.size,
                onTakePhoto = actions.onCamera,
                onPickPhotos = actions.onPhotos,
                onPickFiles = actions.onFiles,
            )
        },
    ) {
        AHComposerTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            fieldKey = fieldKey,
            enabled = actions.enabled,
            minLines = if (expanded) 3 else 1,
            maxLines = if (expanded) maxLines else 1,
            maxLength = com.naituw.humaninloop.protocol.Wire.MAX_ANSWER_TEXT_CHARS,
            textStyle = MaterialTheme.typography.bodyLarge,
            contentPadding = if (expanded) {
                PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = if (item.attachments.isNotEmpty()) 6.dp else 12.dp,
                    bottom = 8.dp,
                )
            } else {
                PaddingValues(start = 4.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)
            },
            focusRequester = focusRequester,
            onFocusChanged = { focused ->
                isFocused = focused
                onFocusChanged?.invoke(focused)
            },
            revealCaretOnEdit = true,
            extraBottomReveal = 56.dp,
            modifier = modifier,
        )
    }
}

@Composable
internal fun StagedReplyAttachmentsRow(
    item: QuestionComposerItem,
    actions: ReplyAttachmentActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (item.attachments.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(item.attachments, key = { it.id }) { file ->
                    StagedAttachmentChip(
                        attachment = file,
                        enabled = actions.enabled,
                        onAnnotate = if (file.preparing || file.error != null) null else ({ actions.onOpen(file) }),
                        onRemove = { actions.onRemove(file.id) },
                    )
                }
            }
            item.attachments.forEach { file ->
                file.error?.let { issue ->
                    val reason = issue.ifBlank { stringResource(R.string.req_reselect) }
                    Text(
                        text = "${file.name} · $reason",
                        color = AskHumanTheme.colors.danger,
                        style = AskHumanTextStyles.footnote,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CompactAttachmentMenuButton(
    enabled: Boolean,
    attachmentCount: Int,
    onTakePhoto: () -> Unit,
    onPickPhotos: () -> Unit,
    onPickFiles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val latestOnTakePhoto by rememberUpdatedState(onTakePhoto)
    val latestOnPickPhotos by rememberUpdatedState(onPickPhotos)
    val latestOnPickFiles by rememberUpdatedState(onPickFiles)
    val photosLabel = stringResource(DesignR.string.photo_library)
    val cameraLabel = stringResource(DesignR.string.take_photo)
    val filesLabel = stringResource(DesignR.string.choose_file)

    val menuItems = remember(photosLabel, cameraLabel, filesLabel, enabled) {
        listOf(
            AHComposerMenuItem(
                label = photosLabel,
                icon = Icons.Rounded.PhotoLibrary,
                enabled = enabled,
                onClick = { latestOnPickPhotos() },
            ),
            AHComposerMenuItem(
                label = cameraLabel,
                icon = Icons.Rounded.PhotoCamera,
                enabled = enabled,
                onClick = { latestOnTakePhoto() },
            ),
            AHComposerMenuItem(
                label = filesLabel,
                icon = Icons.Rounded.AttachFile,
                enabled = enabled,
                onClick = { latestOnPickFiles() },
            ),
        )
    }

    AHAnchoredComposerMenu(
        expanded = menuExpanded && enabled,
        onDismiss = { menuExpanded = false },
        items = menuItems,
        modifier = modifier,
    ) {
        AHComposerPlusButton(
            onClick = { menuExpanded = !menuExpanded },
            contentDescription = stringResource(DesignR.string.attachments),
            enabled = enabled,
            active = menuExpanded,
            badgeCount = attachmentCount,
        )
    }
}

@Composable
internal fun ReplyAttachmentStrip(item: QuestionComposerItem, actions: ReplyAttachmentActions) {
    Spacer(modifier = Modifier.height(8.dp))
    if (item.attachments.isNotEmpty()) {
        StagedReplyAttachmentsRow(item, actions, modifier = Modifier.padding(bottom = 8.dp))
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactAttachmentMenuButton(
            enabled = actions.enabled && actions.canAdd,
            attachmentCount = item.attachments.size,
            onTakePhoto = actions.onCamera,
            onPickPhotos = actions.onPhotos,
            onPickFiles = actions.onFiles,
        )
    }
}

/**
 * Sleek `22.dp` circular (single-select) or `7.dp`-rounded-square (multi-select) check indicator:
 * fills with [selectedColor] + crisp white checkmark when selected, delicate `1.5.dp` muted
 * outline when unselected.
 */
@Composable
internal fun SelectionGlyph(
    selected: Boolean,
    singleSelect: Boolean,
    selectedColor: Color = AskHumanTheme.colors.accent,
) {
    val colors = AskHumanTheme.colors
    val shape = if (singleSelect) CircleShape else RoundedCornerShape(7.dp)
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(shape)
            .background(if (selected) selectedColor else Color.Transparent, shape)
            .then(
                if (selected) {
                    Modifier
                } else {
                    Modifier.border(
                        width = 1.5.dp,
                        color = colors.marker.copy(alpha = 0.58f),
                        shape = shape,
                    )
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun StagedAttachmentChip(
    attachment: StagedReplyAttachment,
    enabled: Boolean,
    onAnnotate: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(colors.secondaryBackground, shape)
            .border(0.5.dp, colors.hairline, shape)
            .then(if (onAnnotate != null) Modifier.clickable(enabled = enabled, onClick = onAnnotate) else Modifier)
            .padding(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (attachment.isImage) {
                val model: Any? = attachment.localFile ?: attachment.bytes
                AsyncImage(
                    model = model,
                    contentDescription = attachment.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
            } else if (attachment.mime.startsWith("video/", ignoreCase = true)) {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.width(96.dp)) {
                Text(
                    text = attachment.name,
                    color = colors.foreground,
                    style = AskHumanTextStyles.caption2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = when {
                            attachment.preparing -> stringResource(R.string.req_preparing)
                            attachment.error != null -> stringResource(DesignR.string.failed)
                            else -> formatByteSize(attachment.size)
                        },
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2,
                    )
                    if (attachment.marks.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .background(colors.annotationPurple, CircleShape)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = attachment.marks.size.toString(),
                                color = Color.White,
                                style = AskHumanTextStyles.caption2,
                            )
                        }
                    }
                }
            }
            IconButton(enabled = enabled, onClick = onRemove, modifier = Modifier.size(24.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(DesignR.string.delete),
                    tint = colors.secondaryForeground,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Confirmation request UI (`ConfirmScreen` / `ConfirmCard`):
 * - Detail card with title, 2-column key-value `context` grid (`path` monospaced, `timestamp` localized),
 *   and `WebMarkdownView` body (`bodyMd` or `summary`)
 * - Styled choice cards (`primary`, `destructive`/`danger`, default + `Recommended` star chip)
 * - Conditional input card with `Required` badge and `N / maxChars` counter
 * - Live ticking expiry countdown
 */
@Composable
internal fun ConfirmRequestContent(
    confirm: ConfirmView,
    nowMs: Long,
    enabled: Boolean,
    inlineFiles: WebInlineFilesConfig,
    files: List<AssetRef>,
    onOpenImage: (AssetRef) -> Unit,
    onOpenFile: (AssetRef, Int) -> Unit,
    onRevealRect: (Float, Float) -> Unit,
    selectedWireIndex: Int?,
    inputText: String,
    webController: WebMarkdownController,
    onSelectChoice: (Int) -> Unit,
    onInputChange: (String) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    onOpenWideBlock: (WideBlockItem) -> Unit,
    onLinkClick: (String, WebLinkTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AHCard {
            Text(
                text = confirm.title,
                color = colors.heading,
                style = MaterialTheme.typography.titleMedium,
            )

            if (confirm.context.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    confirm.context.forEachIndexed { idx, field ->
                        if (idx > 0) {
                            AHInsetDivider(startIndent = 0.dp)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = field.label,
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote,
                                modifier = Modifier.width(96.dp),
                            )
                            val displayValue = when (field.kind.lowercase()) {
                                "timestamp" -> field.value.toLongOrNull()?.let { ms ->
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))
                                } ?: field.value
                                else -> field.value
                            }
                            val path = field.kind.equals("path", ignoreCase = true)
                            var expanded by remember(field.id, field.value) { mutableStateOf(false) }
                            Text(
                                text = displayValue,
                                color = colors.foreground,
                                style = if (path) AskHumanTextStyles.code else AskHumanTextStyles.footnote,
                                maxLines = if (!path) 4 else if (expanded) Int.MAX_VALUE else 1,
                                overflow = if (path && !expanded) TextOverflow.MiddleEllipsis else TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).then(
                                    if (path) Modifier.clickable { expanded = !expanded } else Modifier,
                                ),
                            )
                            if (path) {
                                TextButton(onClick = { ClipboardHelper.copyText(context, field.value, field.label) }) {
                                    Text(stringResource(DesignR.string.copy))
                                }
                            }
                        }
                    }
                }
            }

            val body = confirm.detail.bodyMd.ifBlank { confirm.detail.summary }
            if (body.isNotBlank()) {
                if (confirm.context.isNotEmpty()) {
                    AHInsetDivider(startIndent = 0.dp)
                }
                Spacer(modifier = Modifier.height(10.dp))
                if (confirm.detail.bodyMd.isNotBlank()) {
                    WebMarkdownView(
                        text = confirm.detail.bodyMd,
                        inlineFiles = inlineFiles,
                        darkTheme = colors.isDark,
                        controller = webController,
                        callbacks = WebMarkdownCallbacks(
                            onLinkClick = onLinkClick,
                            onOpenWideBlock = onOpenWideBlock,
                            onRevealRect = onRevealRect,
                        ),
                    )
                } else {
                    Text(
                        text = confirm.detail.summary,
                        color = colors.foreground,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            if (files.isNotEmpty()) {
                IncomingAttachmentsStrip(files, emptyMap(), onOpenImage, onOpenFile)
            }
            if (confirm.expiresAt > 0L) {
                Spacer(modifier = Modifier.height(8.dp))
                val remainingSec = ((confirm.expiresAt - nowMs + 999L) / 1_000L).coerceAtLeast(0L)
                val expiryText = if (remainingSec <= 0L) {
                    stringResource(DesignR.string.expired)
                } else {
                    val m = remainingSec / 60
                    val s = remainingSec % 60
                    if (m > 0) "${m}m ${s}s" else "${s}s"
                }
                AHChip(
                    text = expiryText,
                    tint = if (remainingSec <= 30L) colors.danger else colors.secondaryForeground,
                )
            }
        }

        // Styled choices
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            confirm.choices.forEach { choice ->
                ConfirmChoiceCard(
                    choice = choice,
                    enabled = enabled,
                    selected = selectedWireIndex == choice.wireIndex,
                    onClick = { onSelectChoice(choice.wireIndex) },
                )
            }
        }

        // Conditional input card
        val inputSpec = confirm.input
        if (inputSpec != null && RequestComposerLogic.isConfirmInputVisible(confirm, selectedWireIndex)) {
            AHCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = inputSpec.label,
                            color = colors.heading,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (inputSpec.required) {
                            AHChip(text = stringResource(DesignR.string.required), tint = colors.warningInk)
                        }
                    }
                    if (inputSpec.maxChars > 0) {
                        Text(
                            text = "${inputText.length}/${inputSpec.maxChars}",
                            color = if (inputText.length > inputSpec.maxChars) colors.danger else colors.secondaryForeground,
                            style = AskHumanTextStyles.caption2,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                RequestInsetTextField(
                    value = inputText,
                    enabled = enabled,
                    fieldKey = "confirm-input",
                    maxLength = inputSpec.maxChars.takeIf { it > 0 },
                    onValueChange = { next ->
                        if (inputSpec.maxChars <= 0 || next.length <= inputSpec.maxChars) {
                            onInputChange(next)
                        }
                    },
                    placeholder = inputSpec.placeholder,
                    minLines = 2,
                    maxLines = 6,
                    extraBottomReveal = 24.dp,
                    onFocusChanged = onTypingChanged,
                )
            }
        }
    }
}

@Composable
private fun ConfirmChoiceCard(
    choice: ConfirmChoiceView,
    enabled: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val haptic = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current
    val intentTint = when (choice.role.lowercase()) {
        "primary" -> colors.accent
        "destructive", "danger" -> colors.danger
        else -> colors.accent
    }
    val labelTint = when (choice.role.lowercase()) {
        "primary" -> colors.accent
        "destructive", "danger" -> colors.danger
        else -> colors.heading
    }
    val recommendedInk = if (colors.isDark) Color(0xFFFFB340) else Color(0xFFB45309)
    val recommendedFill = if (colors.isDark) colors.warning else Color(0xFFF59E0B)
    val shape = RoundedCornerShape(AskHumanRadii.card)
    val unselectedBorder = resolveCardBorderColor(colors = colors, tint = null)
    val cardBg by animateColorAsState(
        targetValue = if (selected) intentTint.copy(alpha = 0.10f) else colors.secondaryGroupedBackground,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 160),
        label = "confirm-choice-bg",
    )
    val borderMod = when {
        selected -> Modifier.border(width = 1.dp, color = intentTint, shape = shape)
        unselectedBorder != null -> Modifier.border(width = 0.5.dp, color = unselectedBorder, shape = shape)
        else -> Modifier
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
            .clip(shape)
            .background(cardBg, shape)
            .then(borderMod)
            .selectable(selected, enabled = enabled, role = Role.RadioButton) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(14.dp)
            .semantics { testTag = "confirm-choice-${choice.wireIndex}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SelectionGlyph(selected = selected, singleSelect = true, selectedColor = intentTint)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = choice.label,
                    color = labelTint,
                    style = MaterialTheme.typography.titleSmall,
                )
                if (choice.recommended) {
                    AHChip(
                        text = stringResource(DesignR.string.recommended),
                        icon = Icons.Rounded.Star,
                        tint = recommendedInk,
                        fill = recommendedFill,
                    )
                }
            }
            if (choice.description.isNotBlank()) {
                Text(
                    text = choice.description,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                )
            }
        }
    }
}

/**
 * Dialog for adding or editing a message text annotation (`max 2000 chars`).
 */
@Composable
internal fun AnnotationEditorDialog(
    quote: String,
    initialNote: String,
    isEditing: Boolean,
    onSave: (String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    var note by remember(quote, initialNote) { mutableStateOf(initialNote) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(quote, initialNote) {
        runCatching { focusRequester.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (isEditing) DesignR.string.edit_annotation else DesignR.string.add_annotation,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = colors.annotationPurple.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = quote.take(300),
                        color = colors.foreground,
                        style = AskHumanTextStyles.footnote,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= MAX_NOTE_CHARS) note = it },
                    placeholder = { Text(stringResource(DesignR.string.add_a_note_optional)) },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
                Text(
                    text = "${note.length}/$MAX_NOTE_CHARS",
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.caption2,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = note.trim().isNotEmpty(),
                onClick = { onSave(note.trim()) },
            ) {
                Text(stringResource(DesignR.string.save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.danger),
                    ) {
                        Text(stringResource(DesignR.string.delete))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(DesignR.string.cancel))
                }
            }
        },
    )
}

/**
 * Sheet listing all message & attachment annotations with tap-to-reveal (`an-flash`) and edit/delete actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnnotationListSheet(
    messageAnnotations: Map<String, List<MessageAnnotationDraft>>,
    groups: Map<String, List<AttachmentAnnotationGroup>>,
    onRevealMessageAnnotation: (String, Int) -> Unit,
    onEditMessageAnnotation: (String, MessageAnnotationDraft) -> Unit,
    onDeleteMessageAnnotation: (String, Int) -> Unit,
    onUpdateGroup: (String, AttachmentAnnotationGroup) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val totalCount = messageAnnotations.values.sumOf { it.size } + groups.values.flatten().sumOf { it.itemCount }
    var editing by remember { mutableStateOf<Triple<String, AttachmentAnnotationGroup, Int>?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AskHumanSpacing.pageMargin)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(DesignR.string.annotations_arg, totalCount),
                color = colors.heading,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.req_annotation_help),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote,
            )

            val passages = messageAnnotations.flatMap { (member, notes) ->
                notes.sortedBy { it.start }.map { member to it }
            }
            passages.forEachIndexed { idx, (member, ann) ->
                AHCard(
                    modifier = Modifier.clickable {
                        onDismiss()
                        onRevealMessageAnnotation(member, ann.id)
                    },
                    padding = 12.dp,
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .background(colors.annotationPurple, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = (idx + 1).toString(),
                                color = Color.White,
                                style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = ann.quote,
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.caption2,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = ann.note,
                                color = colors.foreground,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        IconButton(onClick = { onEditMessageAnnotation(member, ann) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Edit, contentDescription = stringResource(DesignR.string.edit), modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { onDeleteMessageAnnotation(member, ann.id) }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = stringResource(DesignR.string.delete),
                                tint = colors.danger,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            for ((member, entries) in groups) {
                for (group in entries) {
                    val order = (0 until group.itemCount).sortedBy { index ->
                        (group as? AttachmentAnnotationGroup.Text)?.entries?.get(index)?.let { it.start ?: it.lineStart } ?: index
                    }
                    for (index in order) {
                        val mode = when (group) {
                            is AttachmentAnnotationGroup.Html -> stringResource(DesignR.string.preview)
                            is AttachmentAnnotationGroup.Text -> if (group.entries[index].viewMode == TextAnnotationViewMode.RAW) {
                                stringResource(DesignR.string.source)
                            } else stringResource(DesignR.string.asset_view_rendered)
                            is AttachmentAnnotationGroup.Image -> "#${group.marks[index].number}"
                        }
                        AHCard(padding = 12.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${group.target.displayName} · $mode", style = AskHumanTextStyles.footnote)
                                    if (group is AttachmentAnnotationGroup.Text) {
                                        Text(group.entries[index].quote, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(group.noteAt(index), color = colors.foreground)
                                }
                                IconButton(onClick = { editing = Triple(member, group, index) }) {
                                    Icon(Icons.Rounded.Edit, stringResource(DesignR.string.edit))
                                }
                                IconButton(onClick = { onUpdateGroup(member, group.withNote(index, null)) }) {
                                    Icon(Icons.Rounded.Delete, stringResource(DesignR.string.delete), tint = colors.danger)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { (member, group, index) ->
        AnnotationEditorDialog(
            quote = (group as? AttachmentAnnotationGroup.Text)?.entries?.get(index)?.quote ?: group.target.displayName,
            initialNote = group.noteAt(index),
            isEditing = true,
            onSave = {
                onUpdateGroup(member, group.withNote(index, it))
                editing = null
            },
            onDelete = {
                onUpdateGroup(member, group.withNote(index, null))
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

private fun AttachmentAnnotationGroup.noteAt(index: Int): String = when (this) {
    is AttachmentAnnotationGroup.Image -> marks[index].note.orEmpty()
    is AttachmentAnnotationGroup.Html -> entries[index].note.orEmpty()
    is AttachmentAnnotationGroup.Text -> entries[index].note
}

@Composable
internal fun EscalatedAwayStatus(away: AwayOverview, mac: MacState?, agentKey: String?, backend: RemoteBackend) {
    val session = agentKey?.substringAfter(':')?.takeIf { AwayOverview.modeOf(it, mac) == AwaySessionMode.AWAY }
    val scope = rememberCoroutineScope()
    var ending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val offline = stringResource(DesignR.string.offline)
    val failed = stringResource(DesignR.string.failed)
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = AskHumanSpacing.pageMargin)) {
        if (away.isGlobal || session != null) {
            val label = if (session != null) stringResource(DesignR.string.this_session_only)
                else away.globalMacs.joinToString { it.name }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(DesignR.string.away_mode_is_on) + " · " + label,
                    modifier = Modifier.weight(1f),
                )
                TextButton(enabled = !ending, onClick = {
                    ending = true
                    scope.launch {
                        try {
                            if (session != null && mac != null) {
                                if (mac.link != MacLink.ONLINE) {
                                    error = mac.name + " · " + offline
                                } else {
                                    val setting = if (mac.isGlobalAway) AwaySessionSetting.NORMAL else AwaySessionSetting.FOLLOW
                                    backend.setSessionAway(mac.id, session, setting)
                                    error = null
                                }
                                return@launch
                            }
                            val results = backend.endAllAwayResults()
                            error = results.filterValues { it != EndAwayResult.PUBLISHED }.entries.joinToString("\n") { (id, result) ->
                                val name = away.macs.firstOrNull { it.id == id }?.name ?: id
                                "$name · " + if (result == EndAwayResult.OFFLINE) offline else failed
                            }.ifBlank { null }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (problem: Exception) {
                            error = problem.localizedMessage ?: failed
                        } finally {
                            ending = false
                        }
                    }
                }) { Text(stringResource(DesignR.string.end_away_mode)) }
            }
        }
        error?.let { Text(it, color = AskHumanTheme.colors.danger) }
    }
}
