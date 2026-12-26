package com.naituw.humaninloop.webview

import android.content.Context
import android.graphics.Rect
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.webkit.WebView
import com.naituw.humaninloop.design.R as DesignR
import kotlin.math.abs

/**
 * Custom [WebView] supporting:
 * 1. Injecting `"Annotate"` / `"Edit annotation"` / `"Annotation limit reached (20)"` into
 *    Android's floating text-selection [ActionMode] menu (matching iOS `AnnotatingWebView.swift`).
 * 2. Clean horizontal-vs-vertical touch disambiguation so horizontal scrolling inside wide tables
 *    and code blocks is never stolen by an enclosing Compose `LazyColumn` / `HorizontalPager`,
 *    while vertical swipes scroll the parent screen naturally.
 * 3. Optional scroll locking (used by [HtmlSandboxViewer] while the marquee `Area` drag tool is active).
 */
class AnnotatingAndroidWebView(context: Context) : WebView(context) {
    /** Provides the annotation menu item for the current text selection, or `null` if unavailable. */
    var annotationMenuOffer: (() -> AnnotationMenuOffer?)? = null

    /** Invoked when the user taps the injected annotation menu item. */
    var onAnnotationMenuChosen: ((AnnotationMenuOffer) -> Unit)? = null

    /** Customizable labels for the injected ActionMode item. */
    var annotateLabel: String = runCatching {
        context.getString(DesignR.string.html_annotate_uselabel)
    }.getOrDefault("Annotate")
    var editAnnotationLabel: String = runCatching {
        context.getString(DesignR.string.edit_annotation)
    }.getOrDefault("Edit annotation")
    var limitReachedLabelProvider: (Int) -> String = { limit ->
        runCatching {
            context.getString(DesignR.string.annotation_limit_reached_arg, limit)
        }.getOrDefault("Annotation limit reached ($limit)")
    }

    /** When `true`, vertical scroll gestures pass through to the parent container (message mode). */
    var embeddedInParentScroller: Boolean = false

    /** When `true`, disallows parent interception for all drags (HTML marquee area selection mode). */
    var captureAllTouchDrags: Boolean = false

    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var axisLocked: Axis = Axis.None

    private enum class Axis { None, Horizontal, Vertical }

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? {
        if (callback == null) return super.startActionMode(null)
        return super.startActionMode(wrapActionModeCallback(callback))
    }

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? {
        if (callback == null) return super.startActionMode(null, type)
        return super.startActionMode(wrapActionModeCallback(callback), type)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (captureAllTouchDrags) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return super.onTouchEvent(event)
        }

        if (embeddedInParentScroller) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    axisLocked = Axis.None
                }

                MotionEvent.ACTION_MOVE -> {
                    if (axisLocked == Axis.None) {
                        val dx = abs(event.x - downX)
                        val dy = abs(event.y - downY)
                        if (dx > touchSlop || dy > touchSlop) {
                            axisLocked = if (dx > dy * 1.15f) Axis.Horizontal else Axis.Vertical
                            if (axisLocked == Axis.Horizontal) {
                                parent?.requestDisallowInterceptTouchEvent(true)
                            }
                        }
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (axisLocked == Axis.Horizontal) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    axisLocked = Axis.None
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun wrapActionModeCallback(delegate: ActionMode.Callback): ActionMode.Callback {
        return if (delegate is ActionMode.Callback2) {
            object : ActionMode.Callback2() {
                override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                    val created = delegate.onCreateActionMode(mode, menu)
                    injectAnnotationItem(menu)
                    return created
                }

                override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                    val prepared = delegate.onPrepareActionMode(mode, menu)
                    injectAnnotationItem(menu)
                    return prepared
                }

                override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                    if (item.itemId == MENU_ITEM_ANNOTATE_ID) {
                        val offer = annotationMenuOffer?.invoke()
                        if (offer != null && offer !is AnnotationMenuOffer.LimitReached) {
                            onAnnotationMenuChosen?.invoke(offer)
                        }
                        mode.finish()
                        return true
                    }
                    return delegate.onActionItemClicked(mode, item)
                }

                override fun onDestroyActionMode(mode: ActionMode) {
                    delegate.onDestroyActionMode(mode)
                }

                override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
                    delegate.onGetContentRect(mode, view, outRect)
                }
            }
        } else {
            object : ActionMode.Callback {
                override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                    val created = delegate.onCreateActionMode(mode, menu)
                    injectAnnotationItem(menu)
                    return created
                }

                override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                    val prepared = delegate.onPrepareActionMode(mode, menu)
                    injectAnnotationItem(menu)
                    return prepared
                }

                override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                    if (item.itemId == MENU_ITEM_ANNOTATE_ID) {
                        val offer = annotationMenuOffer?.invoke()
                        if (offer != null && offer !is AnnotationMenuOffer.LimitReached) {
                            onAnnotationMenuChosen?.invoke(offer)
                        }
                        mode.finish()
                        return true
                    }
                    return delegate.onActionItemClicked(mode, item)
                }

                override fun onDestroyActionMode(mode: ActionMode) {
                    delegate.onDestroyActionMode(mode)
                }
            }
        }
    }

    private fun injectAnnotationItem(menu: Menu) {
        menu.removeItem(MENU_ITEM_ANNOTATE_ID)
        val offer = annotationMenuOffer?.invoke() ?: return
        val (title, enabled) = when (offer) {
            is AnnotationMenuOffer.Add, AnnotationMenuOffer.InlineHtml -> annotateLabel to true
            is AnnotationMenuOffer.Edit -> editAnnotationLabel to true
            is AnnotationMenuOffer.LimitReached -> limitReachedLabelProvider(offer.limit) to false
        }
        menu.add(Menu.NONE, MENU_ITEM_ANNOTATE_ID, 0, title).apply {
            isEnabled = enabled
            setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM or MenuItem.SHOW_AS_ACTION_WITH_TEXT)
        }
    }

    companion object {
        const val MENU_ITEM_ANNOTATE_ID: Int = 0x4148_414E
    }
}
