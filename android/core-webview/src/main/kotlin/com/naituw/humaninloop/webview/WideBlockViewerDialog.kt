package com.naituw.humaninloop.webview

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.markdown.MarkdownHtml
import java.io.ByteArrayInputStream

/**
 * Full-screen landscape-capable modal dialog for reading wide Markdown tables, code blocks,
 * Mermaid diagrams, and expanded interactive HTML previews (mirroring iOS `WideBlockViewer.swift`).
 *
 * Automatically unlocks orientation on phones while open (restoring the previous orientation on
 * dismiss) and provides a manual Rotate button in the top bar.
 */
@Composable
fun WideBlockViewerDialog(
    item: WideBlockItem,
    onDismiss: () -> Unit,
    darkTheme: Boolean = isSystemInDarkTheme(),
    allowsHtmlAnnotations: Boolean = false,
    htmlEntries: List<HtmlAnnotationEntry> = emptyList(),
    canAddHtmlAnnotation: Boolean = true,
    findController: WebFindController? = null,
    onAddHtmlAnnotation: (payload: HtmlAnnotationKind, viewport: HtmlViewport?, note: String?) -> Unit = { _, _, _ -> },
    onUpdateHtmlAnnotationNote: (number: Int, note: String?) -> Unit = { _, _ -> },
    onDeleteHtmlAnnotation: (number: Int) -> Unit = {},
    onLinkClick: (url: String, target: WebLinkTarget) -> Unit = { _, _ -> },
    onCopyText: (String) -> Unit = {},
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        WideBlockViewerContent(
            item = item,
            onClose = onDismiss,
            darkTheme = darkTheme,
            allowsHtmlAnnotations = allowsHtmlAnnotations,
            htmlEntries = htmlEntries,
            canAddHtmlAnnotation = canAddHtmlAnnotation,
            findController = findController,
            onAddHtmlAnnotation = onAddHtmlAnnotation,
            onUpdateHtmlAnnotationNote = onUpdateHtmlAnnotationNote,
            onDeleteHtmlAnnotation = onDeleteHtmlAnnotation,
            onLinkClick = onLinkClick,
            onCopyText = onCopyText,
        )
    }
}

/**
 * Full-screen content for [WideBlockViewerDialog] (also embeddable directly inside a Nav route).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WideBlockViewerContent(
    item: WideBlockItem,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = isSystemInDarkTheme(),
    allowsHtmlAnnotations: Boolean = false,
    htmlEntries: List<HtmlAnnotationEntry> = emptyList(),
    canAddHtmlAnnotation: Boolean = true,
    findController: WebFindController? = null,
    onAddHtmlAnnotation: (payload: HtmlAnnotationKind, viewport: HtmlViewport?, note: String?) -> Unit = { _, _, _ -> },
    onUpdateHtmlAnnotationNote: (number: Int, note: String?) -> Unit = { _, _ -> },
    onDeleteHtmlAnnotation: (number: Int) -> Unit = {},
    onLinkClick: (url: String, target: WebLinkTarget) -> Unit = { _, _ -> },
    onCopyText: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val config = LocalConfiguration.current
    val haptic = LocalHapticFeedback.current
    val isCompactPhone = config.smallestScreenWidthDp < 600

    // Unlock landscape orientation on phones while viewer is open and restore on close.
    DisposableEffect(activity, isCompactPhone) {
        if (activity != null && isCompactPhone && activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            if (activity != null && isCompactPhone && !activity.isChangingConfigurations) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    var wrapCode by rememberSaveable(item.id) {
        mutableStateOf((item.content as? WideBlockContent.Code)?.initialWrap ?: false)
    }
    var cardMode by rememberSaveable(item.id) {
        mutableStateOf((item.content as? WideBlockContent.Table)?.initialCard ?: false)
    }
    var showSource by rememberSaveable(item.id) {
        mutableStateOf(
            when (val c = item.content) {
                is WideBlockContent.Mermaid -> c.svg == null
                is WideBlockContent.Html -> c.initialSource
                else -> false
            },
        )
    }
    var fitTrigger by rememberSaveable(item.id) { mutableIntStateOf(0) }

    val hasModeControls = when (val c = item.content) {
        is WideBlockContent.Code -> true
        is WideBlockContent.Table -> c.hasRows
        is WideBlockContent.Mermaid -> true
        is WideBlockContent.Html -> true
    }

    val isMermaidWithSvg = (item.content as? WideBlockContent.Mermaid)?.svg != null

    val resolvedTitle = when (val c = item.content) {
        is WideBlockContent.Code -> c.language?.takeIf { it.isNotBlank() } ?: stringResource(DesignR.string.code)
        else -> item.title
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = resolvedTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(DesignR.string.close))
                        }
                    },
                    actions = {
                        if (isMermaidWithSvg) {
                            IconButton(
                                onClick = { fitTrigger += 1 },
                                enabled = !showSource,
                            ) {
                                Icon(Icons.Rounded.FitScreen, contentDescription = stringResource(DesignR.string.fit_to_width))
                            }
                        }
                        if (isCompactPhone && activity != null) {
                            IconButton(
                                onClick = {
                                    val isLandscape = config.screenWidthDp > config.screenHeightDp
                                    activity.requestedOrientation = if (isLandscape) {
                                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    } else {
                                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.ScreenRotation, contentDescription = stringResource(DesignR.string.rotate))
                            }
                        }
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText(resolvedTitle, item.copyText))
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCopyText(item.copyText)
                            },
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(DesignR.string.copy))
                        }
                    },
                )

                if (hasModeControls) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 1.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WideBlockModeControls(
                                content = item.content,
                                wrapCode = wrapCode,
                                onWrapChange = { wrapCode = it },
                                cardMode = cardMode,
                                onCardModeChange = { cardMode = it },
                                showSource = showSource,
                                onShowSourceChange = { showSource = it },
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.surface),
        ) {
            when (val content = item.content) {
                is WideBlockContent.Code -> {
                    ZoomableContentSurface(
                        resetKey = "code-$wrapCode",
                    ) {
                        SelectableCodeText(
                            text = content.text,
                            wrap = wrapCode,
                        )
                    }
                }

                is WideBlockContent.Table -> {
                    if (cardMode && content.html != null) {
                        StaticFragmentWebView(
                            fragmentHtml = content.html,
                            isCardMode = true,
                            isSvg = false,
                            darkTheme = darkTheme,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (content.html != null) {
                        ZoomableContentSurface(
                            resetKey = "table-$cardMode",
                        ) {
                            StaticFragmentWebView(
                                fragmentHtml = content.html,
                                isCardMode = false,
                                isSvg = false,
                                darkTheme = darkTheme,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    } else {
                        ZoomableContentSurface(
                            resetKey = "table-md-$cardMode",
                        ) {
                            SelectableCodeText(text = content.markdown, wrap = cardMode)
                        }
                    }
                }

                is WideBlockContent.Mermaid -> {
                    if (!showSource && content.svg != null) {
                        // A single zoom owner can reset both the scale and scroll position.
                        StaticFragmentWebView(
                            fragmentHtml = content.svg,
                            fitTrigger = fitTrigger,
                            isCardMode = false,
                            isSvg = true,
                            darkTheme = darkTheme,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        ZoomableContentSurface(
                            resetKey = "mermaid-src",
                        ) {
                            SelectableCodeText(text = content.source, wrap = false)
                        }
                    }
                }

                is WideBlockContent.Html -> {
                    if (!showSource) {
                        HtmlSandboxViewer(
                            source = content.source,
                            look = item.htmlLook,
                            darkTheme = darkTheme,
                            allowsAnnotations = allowsHtmlAnnotations && content.blockIndex != null,
                            entries = htmlEntries,
                            canAddAnnotation = canAddHtmlAnnotation,
                            initialTool = content.initialTool,
                            initialSelectionJson = item.htmlSelectionJson,
                            findController = findController,
                            onAddAnnotation = onAddHtmlAnnotation,
                            onUpdateAnnotationNote = onUpdateHtmlAnnotationNote,
                            onDeleteAnnotation = onDeleteHtmlAnnotation,
                            onLinkClick = onLinkClick,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        ZoomableContentSurface(
                            resetKey = "html-src",
                        ) {
                            SelectableCodeText(text = content.source, wrap = false)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WideBlockModeControls(
    content: WideBlockContent,
    wrapCode: Boolean,
    onWrapChange: (Boolean) -> Unit,
    cardMode: Boolean,
    onCardModeChange: (Boolean) -> Unit,
    showSource: Boolean,
    onShowSourceChange: (Boolean) -> Unit,
) {
    when (content) {
        is WideBlockContent.Code -> {
            FilterChip(
                selected = wrapCode,
                onClick = { onWrapChange(!wrapCode) },
                label = { Text(stringResource(DesignR.string.wrap)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.WrapText,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }

        is WideBlockContent.Table -> {
            SingleChoiceSegmentedButtonRow {
                SegmentedButton(
                    selected = !cardMode,
                    onClick = { onCardModeChange(false) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) { Text(stringResource(DesignR.string.table)) }
                SegmentedButton(
                    selected = cardMode,
                    onClick = { onCardModeChange(true) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) { Text(stringResource(DesignR.string.card)) }
            }
        }

        is WideBlockContent.Mermaid -> {
            SingleChoiceSegmentedButtonRow {
                SegmentedButton(
                    selected = !showSource,
                    onClick = { onShowSourceChange(false) },
                    enabled = content.svg != null,
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) { Text(stringResource(DesignR.string.diagram)) }
                SegmentedButton(
                    selected = showSource,
                    onClick = { onShowSourceChange(true) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) { Text(stringResource(DesignR.string.mermaid_source)) }
            }
        }

        is WideBlockContent.Html -> {
            SingleChoiceSegmentedButtonRow {
                SegmentedButton(
                    selected = !showSource,
                    onClick = { onShowSourceChange(false) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) { Text(stringResource(DesignR.string.preview)) }
                SegmentedButton(
                    selected = showSource,
                    onClick = { onShowSourceChange(true) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) { Text(stringResource(DesignR.string.source)) }
            }
        }
    }
}

@Composable
private fun ZoomableContentSurface(
    resetKey: String,
    content: @Composable () -> Unit,
) {
    var scale by remember(resetKey) { mutableFloatStateOf(1f) }
    var offset by remember(resetKey) { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(resetKey) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(0.5f, 4f)
                    scale = nextScale
                    offset = if (nextScale <= 1.01f && zoom <= 1f) {
                        Offset.Zero
                    } else {
                        offset + pan
                    }
                }
            }
            .pointerInput(resetKey) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2f
                        }
                    },
                )
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        ) {
            content()
        }
    }
}

@Composable
private fun SelectableCodeText(
    text: String,
    wrap: Boolean,
) {
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val scrollModifier = if (wrap) {
        Modifier
            .fillMaxSize()
            .verticalScroll(vScroll)
    } else {
        Modifier
            .fillMaxSize()
            .verticalScroll(vScroll)
            .horizontalScroll(hScroll)
    }
    SelectionContainer(
        modifier = scrollModifier.padding(14.dp),
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            softWrap = wrap,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Script-free offline WebView for rendering wide HTML tables (both table grid and stacked card
 * mode) and Mermaid SVGs with full `style.css` + Android typography fidelity.
 */
@Composable
private fun StaticFragmentWebView(
    fragmentHtml: String,
    isCardMode: Boolean,
    isSvg: Boolean,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    fitTrigger: Int = 0,
) {
    val context = LocalContext.current
    val fontScale = LocalDensity.current.fontScale
    val baseStylesheet = remember(context) {
        runCatching {
            context.assets.open("webmarkdown/style.css").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("")
    }

    val documentHtml = remember(fragmentHtml, isCardMode, isSvg, darkTheme, fontScale, baseStylesheet) {
        buildStaticFragmentDocument(
            fragmentHtml = fragmentHtml,
            baseStylesheet = baseStylesheet,
            isCardMode = isCardMode,
            isSvg = isSvg,
            darkTheme = darkTheme,
            fontScale = fontScale,
        )
    }

    var lastLoaded by remember { mutableStateOf<String?>(null) }
    var lastFit by remember { mutableIntStateOf(fitTrigger) }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                WebViewHardening.configureOfflineWebView(
                    webView = this,
                    // Card mode uses no author scripts; table column labels are populated in Kotlin.
                    javaScriptEnabled = false,
                    transparentBackground = true,
                )
                settings.setSupportZoom(!isCardMode)
                settings.builtInZoomControls = !isCardMode
                settings.displayZoomControls = false
                settings.useWideViewPort = !isCardMode
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean = true

                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse = WebMarkdownAssetHandler.emptyResponse(403, "Forbidden")

                    override fun onRenderProcessGone(
                        view: WebView,
                        detail: RenderProcessGoneDetail,
                    ): Boolean = true
                }
            }
        },
        update = { view ->
            if (isSvg && lastFit != fitTrigger) {
                lastFit = fitTrigger
                view.scrollTo(0, 0)
                // WebView clamps the largest supported zoom-out to the SVG viewport minimum.
                view.zoomBy(0.01f)
            }
            if (lastLoaded != documentHtml) {
                lastLoaded = documentHtml
                view.loadDataWithBaseURL(
                    "https://appassets.androidplatform.net/",
                    documentHtml,
                    "text/html",
                    "utf-8",
                    null,
                )
            }
        },
        onRelease = { view ->
            view.webViewClient = WebViewClient()
            view.stopLoading()
            view.destroy()
        },
    )
}

// render.js sends table.outerHTML before it installs card labels. Keep this document script-free.
internal fun labelTableCards(html: String): String {
    val header = Regex("""(?is)<thead\b[^>]*>.*?<tr\b[^>]*>(.*?)</tr>""").find(html)
        ?.groupValues?.get(1) ?: return html
    val labels = Regex("""(?is)<t[hd]\b[^>]*>(.*?)</t[hd]>""").findAll(header).map {
        val label = MarkdownHtml.columnLabel(it.groupValues[1])
        SourceTextHtmlBuilder.escapeHtml(label).replace("\"", "&quot;")
    }.toList()
    var column = 0
    var inBody = false
    return Regex("""(?i)</?tbody\b|<tr\b|<t[dh]\b""").replace(html) { tag ->
        when (tag.value.lowercase()) {
            "<tbody" -> inBody = true
            "</tbody" -> inBody = false
            "<tr" -> column = 0
            else -> if (inBody) {
                val label = labels.getOrNull(column++).orEmpty()
                return@replace """${tag.value} data-label="$label" data-col-label="$label""""
            }
        }
        tag.value
    }
}

internal fun buildStaticFragmentDocument(
    fragmentHtml: String,
    baseStylesheet: String,
    isCardMode: Boolean,
    isSvg: Boolean,
    darkTheme: Boolean,
    fontScale: Float,
): String {
    val bodyPx = (17f * fontScale.coerceIn(0.5f, 3.5f))
    val fg = if (darkTheme) "#dedee2" else "#303033"
    val heading = if (darkTheme) "#f5f5f7" else "#18181b"
    val marker = if (darkTheme) "#aaadb4" else "#737783"
    val rowLine = if (darkTheme) "#f6f8ff29" else "#0a142321"
    val border = if (darkTheme) "rgba(84, 84, 88, 0.65)" else "rgba(60, 60, 67, 0.29)"
    val surface = if (darkTheme) "#1c1c1e" else "#ffffff"
    val scheme = if (darkTheme) "dark" else "light"
    val mainClass = if (isCardMode) " class=\"table-block is-card\"" else ""
    val viewport = "width=device-width, initial-scale=1" + if (isSvg) ", minimum-scale=1" else ""
    val fragment = if (isCardMode) labelTableCards(fragmentHtml) else fragmentHtml
    val extraCss = if (isSvg) {
        "body{margin:0;padding:12px;box-sizing:border-box;} main svg{display:block;width:100%!important;max-width:100%!important;height:auto!important;}"
    } else if (isCardMode) {
        "body{padding:12px 12px 28px;box-sizing:border-box;} main{display:flow-root;width:100%;} a{pointer-events:none;}"
    } else {
        "body{padding:12px;box-sizing:border-box;} main{display:flow-root;width:max-content;} a{pointer-events:none;}"
    }
    return """
        <!doctype html>
        <html data-theme="$scheme">
        <head>
        <meta charset="utf-8">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; img-src data:; base-uri 'none'; form-action 'none'">
        <meta name="viewport" content="$viewport">
        <meta name="color-scheme" content="$scheme">
        <style>
        $baseStylesheet
        :root {
          color-scheme: $scheme;
          --fg: $fg;
          --heading: $heading;
          --marker: $marker;
          --row-line: $rowLine;
          --border: $border;
          --surface: $surface;
        }
        body {
          font-family: system-ui, "Roboto", "Noto Sans CJK SC", sans-serif;
          font-size: ${bodyPx}px;
          line-height: 1.43;
          background: transparent;
          color: var(--fg);
        }
        $extraCss
        </style>
        </head>
        <body>
        <main$mainClass>$fragment</main>
        </body>
        </html>
    """.trimIndent()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
