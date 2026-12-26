package com.naituw.humaninloop.feature.request

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanRadii
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.ConfirmChoiceView
import com.naituw.humaninloop.protocol.ConfirmView
import com.naituw.humaninloop.protocol.QuestionView
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.webview.WebInlineFilesConfig
import com.naituw.humaninloop.webview.WebLinkTarget
import com.naituw.humaninloop.webview.WebMarkdownCallbacks
import com.naituw.humaninloop.webview.WebMarkdownController
import com.naituw.humaninloop.webview.WebMarkdownView
import com.naituw.humaninloop.webview.WebNoteAnchor
import com.naituw.humaninloop.webview.WebNoteSelection
import com.naituw.humaninloop.webview.WideBlockItem
import com.naituw.humaninloop.webview.tintedCardSurfaceCss
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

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
    annotatable: Boolean,
    annotations: List<MessageAnnotationDraft>,
    pendingAnchor: WebNoteAnchor?,
    attachmentAnnotations: Map<String, AttachmentAnnotationGroup>,
    inlineFilesConfig: WebInlineFilesConfig,
    webController: WebMarkdownController,
    onAddAnnotation: (WebNoteSelection) -> Unit,
    onEditAnnotation: (Int) -> Unit,
    onOpenWideBlock: (WideBlockItem) -> Unit,
    onLinkClick: (String, WebLinkTarget) -> Unit,
    onOpenImageAttachment: (AssetRef) -> Unit,
    onOpenFileAttachment: (AssetRef, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val todoRefStates = remember(requestView.refs) {
        requestView.refs.associate { it.id to it.state }
    }
    val htmlCounts = remember(attachmentAnnotations) {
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
            if (isMarkdown) {
                val tableSurfaceCss = remember(colors.secondaryGroupedBackground, cardTint) {
                    tintedCardSurfaceCss(colors.secondaryGroupedBackground, cardTint)
                }
                WebMarkdownView(
                    text = bodyText,
                    darkTheme = colors.isDark,
                    tableSurfaceCss = tableSurfaceCss,
                    notes = remember(annotations) { annotations.map { it.toWebNoteItem() } },
                    pendingAnchor = pendingAnchor,
                    annotatable = annotatable,
                    maxAnnotations = MAX_MESSAGE_ANNOTATIONS,
                    allowsHtmlAnnotations = annotatable,
                    htmlAnnotationCounts = htmlCounts,
                    todoRefs = todoRefStates,
                    inlineFiles = inlineFilesConfig,
                    controller = webController,
                    callbacks = WebMarkdownCallbacks(
                        onLinkClick = onLinkClick,
                        onOpenWideBlock = onOpenWideBlock,
                        onAddAnnotation = onAddAnnotation,
                        onEditAnnotation = onEditAnnotation,
                    ),
                )
            } else {
                Text(
                    text = bodyText,
                    color = colors.foreground,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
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
    replyText: String,
    isEditingReply: Boolean,
    onStartEditReply: () -> Unit,
    onReplyTextChange: (String) -> Unit,
    onClearReply: () -> Unit,
    onMarkReceived: () -> Unit,
    onOpenImageAttachment: (AssetRef) -> Unit,
    onOpenFileAttachment: (AssetRef, Int) -> Unit,
    onOpenWideBlock: (WideBlockItem) -> Unit,
    onLinkClick: (String, WebLinkTarget) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    inlineFilesConfig: WebInlineFilesConfig = WebInlineFilesConfig(),
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val view = noteItem.view ?: return
    val ask = view.ask ?: return
    val isAwayReport = ask.awayReport
    val controller = remember(noteItem.id) { WebMarkdownController() }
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
            IconButton(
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
            if (ask.isMarkdown) {
                val tableSurfaceCss = remember(colors.secondaryGroupedBackground, noteCardTint) {
                    tintedCardSurfaceCss(colors.secondaryGroupedBackground, noteCardTint)
                }
                WebMarkdownView(
                    text = ask.message.text,
                    darkTheme = colors.isDark,
                    tableSurfaceCss = tableSurfaceCss,
                    todoRefs = todoRefs,
                    inlineFiles = inlineFilesConfig,
                    controller = controller,
                    callbacks = WebMarkdownCallbacks(
                        onLinkClick = onLinkClick,
                        onOpenWideBlock = onOpenWideBlock,
                    ),
                )
            } else {
                Text(
                    text = ask.message.text,
                    color = colors.foreground,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }

        if (files.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            IncomingAttachmentsStrip(
                files = files,
                attachmentAnnotations = emptyMap(),
                onOpenImage = onOpenImageAttachment,
                onOpenFile = onOpenFileAttachment,
            )
        }

        // Collapsible reply slot for notes that allow replying
        if (ask.noteReplyMode != com.naituw.humaninloop.protocol.NoteReplyMode.OFF) {
            Spacer(modifier = Modifier.height(10.dp))
            if (!isGrouped || isEditingReply) {
                OutlinedTextField(
                    value = replyText,
                    onValueChange = onReplyTextChange,
                    placeholder = { Text(stringResource(DesignR.string.reply_to_this_note)) },
                    minLines = 1,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { onTypingChanged(it.isFocused) },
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
                    IconButton(onClick = onClearReply, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(DesignR.string.clear),
                            tint = colors.secondaryForeground,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else {
                TextButton(onClick = onStartEditReply) {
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
                    val count = attachmentAnnotations["att:asset:${asset.assetId}"]?.itemCount ?: 0
                    val thumbBitmap = remember(asset.thumb) {
                        asset.thumb?.let { b64 ->
                            runCatching {
                                val bytes = Base64.decode(b64, Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                            }.getOrNull()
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
                    val count = attachmentAnnotations["att:asset:${asset.assetId}"]?.itemCount ?: 0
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
    onTakePhoto: () -> Unit,
    onPickPhotos: () -> Unit,
    onPickFiles: () -> Unit,
    onAnnotateReplyImage: (StagedReplyAttachment) -> Unit,
    onRemoveAttachment: (String) -> Unit,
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                question.options.forEachIndexed { optIdx, option ->
                    val selected = optIdx in item.selected
                    val shape = RoundedCornerShape(AskHumanRadii.option)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                            .clip(shape)
                            .background(
                                if (selected) colors.accent.copy(alpha = 0.12f) else colors.secondaryBackground,
                                shape,
                            )
                            .border(
                                width = if (selected) 1.5.dp else 0.5.dp,
                                color = if (selected) colors.accent else colors.hairline,
                                shape = shape,
                            )
                            .clickable(role = if (singleSelect) Role.RadioButton else Role.Checkbox) {
                                onToggleOption(optIdx)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .semantics { testTag = "option-$questionIndex-$optIdx" },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SelectionGlyph(selected = selected, singleSelect = singleSelect)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = option.text,
                                color = colors.foreground,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (option.recommended || option.todo) {
                                FlowChipRow {
                                    if (option.recommended) {
                                        AHChip(
                                            text = stringResource(DesignR.string.recommended),
                                            icon = Icons.Rounded.Star,
                                            tint = colors.warningInk,
                                        )
                                    }
                                    if (option.todo) {
                                        AHChip(
                                            text = "TODO",
                                            tint = colors.warningInk,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!selectOnly) {
            if (question.options.isNotEmpty()) Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = item.text,
                onValueChange = onTextChange,
                placeholder = { Text(stringResource(DesignR.string.answer)) },
                minLines = 1,
                maxLines = 8,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { onFocusChange(it.isFocused) }
                    .semantics { testTag = "reply-input-$questionIndex" },
            )

            // Reply attachments strip + pickers
            Spacer(modifier = Modifier.height(8.dp))
            if (item.attachments.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp),
                ) {
                    items(item.attachments, key = { it.id }) { att ->
                        StagedAttachmentChip(
                            attachment = att,
                            onAnnotate = if (att.isImage) { { onAnnotateReplyImage(att) } } else null,
                            onRemove = { onRemoveAttachment(att.id) },
                        )
                    }
                }
            }

            if (uploadProgress != null) {
                LinearProgressIndicator(
                    progress = { uploadProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                )
            }

            FlowChipRow {
                val canAddMore = item.attachments.size < MAX_REPLY_ATTACHMENTS
                OutlinedButton(
                    onClick = onTakePhoto,
                    enabled = canAddMore,
                ) {
                    Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(DesignR.string.take_photo), style = AskHumanTextStyles.footnote)
                }
                OutlinedButton(
                    onClick = onPickPhotos,
                    enabled = canAddMore,
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(DesignR.string.photo_library), style = AskHumanTextStyles.footnote)
                }
                OutlinedButton(
                    onClick = onPickFiles,
                    enabled = canAddMore,
                ) {
                    Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(DesignR.string.choose_file), style = AskHumanTextStyles.footnote)
                }
            }
        }
    }
}

@Composable
private fun SelectionGlyph(
    selected: Boolean,
    singleSelect: Boolean,
) {
    val colors = AskHumanTheme.colors
    val shape = if (singleSelect) CircleShape else RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(shape)
            .background(if (selected) colors.accent else Color.Transparent, shape)
            .border(
                width = if (selected) 0.dp else 1.5.dp,
                color = if (selected) colors.accent else colors.marker,
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            if (singleSelect) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(Color.White, CircleShape),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun StagedAttachmentChip(
    attachment: StagedReplyAttachment,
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
            .then(if (onAnnotate != null) Modifier.clickable(onClick = onAnnotate) else Modifier)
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
                        text = formatByteSize(attachment.size),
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
            IconButton(onClick = onRemove, modifier = Modifier.size(24.dp)) {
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
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(confirm.expiresAt) {
        while (confirm.expiresAt > 0L) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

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
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    confirm.context.forEach { field ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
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
                            Text(
                                text = displayValue,
                                color = colors.foreground,
                                style = if (field.kind.lowercase() == "path") {
                                    AskHumanTextStyles.code
                                } else {
                                    AskHumanTextStyles.footnote
                                },
                                maxLines = if (field.kind.lowercase() == "path") 2 else 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            val body = confirm.detail.bodyMd.ifBlank { confirm.detail.summary }
            if (body.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                if (confirm.detail.bodyMd.isNotBlank()) {
                    WebMarkdownView(
                        text = confirm.detail.bodyMd,
                        darkTheme = colors.isDark,
                        controller = webController,
                        callbacks = WebMarkdownCallbacks(
                            onLinkClick = onLinkClick,
                            onOpenWideBlock = onOpenWideBlock,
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

            if (confirm.expiresAt > 0L) {
                Spacer(modifier = Modifier.height(8.dp))
                val remainingSec = ((confirm.expiresAt - nowMs) / 1_000L).coerceAtLeast(0L)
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
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { next ->
                        if (inputSpec.maxChars <= 0 || next.length <= inputSpec.maxChars) {
                            onInputChange(next)
                        }
                    },
                    placeholder = { Text(inputSpec.placeholder) },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { onTypingChanged(it.isFocused) },
                )
            }
        }
    }
}

@Composable
private fun ConfirmChoiceCard(
    choice: ConfirmChoiceView,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val intentTint = when (choice.role.lowercase()) {
        "primary" -> colors.accent
        "destructive", "danger" -> colors.danger
        else -> colors.foreground
    }
    val shape = RoundedCornerShape(AskHumanRadii.confirmChoice)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
            .clip(shape)
            .background(
                if (selected) intentTint.copy(alpha = 0.14f) else colors.secondaryGroupedBackground,
                shape,
            )
            .border(
                width = if (selected) 1.5.dp else 0.5.dp,
                color = if (selected) intentTint else colors.hairline,
                shape = shape,
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(14.dp)
            .semantics { testTag = "confirm-choice-${choice.wireIndex}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SelectionGlyph(selected = selected, singleSelect = true)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = choice.label,
                    color = intentTint,
                    style = MaterialTheme.typography.titleSmall,
                )
                if (choice.recommended) {
                    AHChip(
                        text = stringResource(DesignR.string.recommended),
                        icon = Icons.Rounded.Star,
                        tint = colors.warningInk,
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
                    modifier = Modifier.fillMaxWidth(),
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
    messageAnnotations: List<MessageAnnotationDraft>,
    attachmentAnnotations: Map<String, AttachmentAnnotationGroup>,
    onRevealMessageAnnotation: (Int) -> Unit,
    onEditMessageAnnotation: (MessageAnnotationDraft) -> Unit,
    onDeleteMessageAnnotation: (Int) -> Unit,
    onDeleteAttachmentGroup: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val totalCount = messageAnnotations.size + attachmentAnnotations.values.sumOf { it.itemCount }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                text = stringResource(DesignR.string.tap_a_note_to_see_its_passage_swipe_left_to_edit_or_4864c9),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote,
            )

            messageAnnotations.forEachIndexed { idx, ann ->
                AHCard(
                    modifier = Modifier.clickable {
                        onDismiss()
                        onRevealMessageAnnotation(ann.id)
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
                        IconButton(onClick = { onEditMessageAnnotation(ann) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Edit, contentDescription = stringResource(DesignR.string.edit), modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { onDeleteMessageAnnotation(ann.id) }, modifier = Modifier.size(32.dp)) {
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

            attachmentAnnotations.values.filter { it.itemCount > 0 }.forEach { group ->
                AHCard(padding = 12.dp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = null,
                            tint = colors.annotationPurple,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = group.target.displayName,
                                color = colors.heading,
                                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = pluralStringResource(
                                    DesignR.plurals.arg_annotations,
                                    group.itemCount,
                                    group.itemCount,
                                ),
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.caption2,
                            )
                        }
                        IconButton(
                            onClick = { onDeleteAttachmentGroup(group.target.stableKey) },
                            modifier = Modifier.size(32.dp),
                        ) {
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
        }
    }
}
