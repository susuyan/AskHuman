package com.naituw.humaninloop.webview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ViewerBehaviorTest {
    @Test
    fun webHeightsDoNotCrossLayoutOrContentKeys() {
        WebHeightsCache.clear()
        WebHeightsCache.put("Aa", 100f, fontScale = 1f, widthDp = 360.1f)
        WebHeightsCache.put("Aa", 80f, fontScale = 1f, widthDp = 400f)
        assertEquals(100f, WebHeightsCache.get("Aa", 1f, 360.3f))
        assertEquals(80f, WebHeightsCache.get("Aa", 1f, 400f))
        assertNull(WebHeightsCache.get("Aa", 1f, 320f))
        assertNull(WebHeightsCache.get("Aa", 1.25f, 360f))
        assertNull(WebHeightsCache.get("Aa", null, 360f))
        assertNull(WebHeightsCache.get("BB", 1f, 360f)) // Same String hash as Aa.
    }

    @Test
    fun imageStrokesMustStartInsideTheLoadedImage() {
        val viewport = Rect(0f, 0f, 400f, 800f)
        val unknown = computeAspectFitRect(Size.Zero, viewport)
        val image = computeAspectFitRect(Size(800f, 400f), viewport)
        val center = viewport.center
        for (tool in ImageAnnotationTool.entries) {
            assertNull(imageMarkFromGesture(tool, center, center, unknown))
            assertNull(imageMarkFromGesture(tool, Offset(100f, 299f), center, image))
            assertNull(imageMarkFromGesture(tool, Offset(100f, 510f), center, image))
        }
        assertEquals(
            ImageMarkGeometry.Arrow(0.5, 0.5, 1.0, 0.0),
            imageMarkFromGesture(ImageAnnotationTool.Arrow, center, Offset(500f, 10f), image),
        )
        assertEquals(
            ImageMarkGeometry.Pin(0.5, 0.5),
            imageMarkFromGesture(ImageAnnotationTool.Pin, center, center, image),
        )
    }

    @Test
    fun undoRestoresDeletedMarkAndNoteWithoutTouchingAnotherImage() {
        val history = ImageUndoHistory()
        val a = ImageMark(1, ImageMarkGeometry.Pin(0.2, 0.2), "first")
        val b = ImageMark(2, ImageMarkGeometry.Pin(0.7, 0.7), "second")
        history.record("one", listOf(a, b))
        history.record("two", emptyList())
        var restored: List<ImageMark>? = null
        history.undo(
            "one", listOf(b.copy(number = 1)),
            restore = { _, marks -> restored = marks },
            add = { _, _ -> error("unexpected add") },
            update = { _, _, _ -> error("unexpected update") },
            remove = { error("unexpected delete") },
        )
        assertEquals(listOf(a, b), restored)
        assertFalse(history.canUndo("one"))
        assertTrue(history.canUndo("two"))
    }

    @Test
    fun legacyHostCanUndoDeleteEditAndAddAfterRenumbering() {
        val history = ImageUndoHistory()
        val a = ImageMark(1, ImageMarkGeometry.Pin(0.2, 0.2))
        val b = ImageMark(2, ImageMarkGeometry.Pin(0.7, 0.7))
        history.record("one", listOf(a))
        history.record("one", listOf(a, b))
        history.record("one", listOf(a.copy(note = "edited"), b))
        val marks = mutableListOf(b.copy(number = 1))
        fun undo() {
            history.undo(
                "one", marks, restore = null,
                add = { _, geometry ->
                    marks.add(ImageMark(marks.size + 1, geometry))
                    marks.size
                },
                update = { _, number, note ->
                    marks[number - 1] = marks[number - 1].copy(note = note.ifEmpty { null })
                },
                remove = { marks.removeAt(it - 1) },
            )
        }
        undo()
        assertEquals(listOf(b.copy(number = 1), a.copy(number = 2, note = "edited")), marks)
        undo()
        assertNull(marks.last().note)
        undo()
        assertEquals(a.geometry, marks.single().geometry)
        assertFalse(history.canUndo("one"))
    }

    @Test
    fun onePdfHitCanSpanMultipleLinesAndHasOneNavigationTarget() {
        val bounds = listOf(Rect(100f, 20f, 160f, 32f), Rect(10f, 36f, 36f, 48f))
        val hit = requireNotNull(pdfMatch(3, bounds))
        assertEquals(bounds, hit.bounds)
        assertEquals(20f, hit.top)
        assertEquals(32f, hit.bottom)
        assertNull(pdfMatch(3, emptyList()))
        assertTrue(pdfMatchesCase("A Test\r\nCase", 2, "Test Case"))
        assertFalse(pdfMatchesCase("A Test\r\nCase", 2, "Test case"))
        assertFalse(pdfMatchesCase("Test", 4, "Test"))
        assertEquals(pdfRenderWidth(800, 1.02f), pdfRenderWidth(800, 1.08f))
        assertTrue(pdfRenderWidth(800, 1.5f) > pdfRenderWidth(800, 1f))
    }

    @Test
    fun newPdfQueryCancelsOldWorkAndNavigationUsesTheHit() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val first = PdfSearchHighlight(0, 10f, 500f, 30f, 515f)
        val next = first.copy(top = 700f, bottom = 715f)
        val controller = PdfViewerController { _, query, sensitive ->
            if (query == "old") {
                started.complete(Unit)
                awaitCancellation()
            }
            assertTrue(sensitive)
            listOf(first, next)
        }
        controller.activeFile = File("test.pdf")
        val navigation = mutableListOf<Float>()
        controller.onJumpToMatch = { navigation.add(it.top) }
        val old = async { controller.search("old") }
        started.await()
        assertEquals(2, controller.search("new", caseSensitive = true).size)
        old.join()
        assertTrue(old.isCancelled)
        controller.nextMatch()
        assertEquals(listOf(500f, 700f), navigation)
        assertEquals(1, controller.activeMatchIndex.value)
    }

    @Test
    fun svgFitsTheViewportAtMinimumZoom() {
        val document = buildStaticFragmentDocument(
            fragmentHtml = """<svg viewBox="0 0 1200 240" width="1200"></svg>""",
            baseStylesheet = "",
            isCardMode = false,
            isSvg = true,
            darkTheme = false,
            fontScale = 1f,
        )
        assertTrue(document.contains("initial-scale=1, minimum-scale=1"))
        assertTrue(document.contains("width:100%!important"))
        assertTrue(document.contains("height:auto!important"))
    }

    @Test
    fun tableCardsReuseEscapedHeaderLabelsForEveryRow() {
        val html = """<table><thead><tr><th>A<br>B</th><th><b>"C"</b></th></tr></thead>
            <tbody><tr><td>1</td><td>2</td></tr><tr><td>3</td><td>4</td></tr></tbody></table>"""
        val cards = labelTableCards(html)
        assertEquals(2, Regex("data-col-label=\"A B\"").findAll(cards).count())
        assertEquals(2, Regex("data-label=\"&quot;C&quot;\"").findAll(cards).count())
        assertTrue(cards.contains(">3</td>"))
    }
}
