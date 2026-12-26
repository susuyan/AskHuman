package com.naituw.humaninloop.webview

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure Kotlin bridge parser and script command builder for `notes.js` (mirroring iOS `NotesPage.swift`).
 */
object NotesBridgeParser {
    fun parseSelection(payloadJson: String): WebNoteSelection? {
        val trimmed = payloadJson.trim()
        if (trimmed.isEmpty() || trimmed == "null") return null
        val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
        val quote = obj.optStringOrNull("quote")?.takeIf { it.isNotEmpty() } ?: return null
        val start = obj.optIntOrNull("start") ?: return null
        val end = obj.optIntOrNull("end") ?: return null
        if (start < 0 || end <= start) return null
        return WebNoteSelection(
            quote = quote,
            start = start,
            end = end,
            overlapId = obj.optIntOrNull("overlapId"),
        )
    }

    fun parseNoteTapId(payloadJson: String): Int? {
        val trimmed = payloadJson.trim()
        if (trimmed.isEmpty() || trimmed == "null") return null
        val parsed = trimmed.toDoubleOrNull() ?: return null
        if (!parsed.isFinite() || parsed != kotlin.math.round(parsed) || kotlin.math.abs(parsed) >= 1_000_000_000.0) {
            return null
        }
        return parsed.toInt()
    }

    fun parsePositions(payloadJson: String): List<WebNotePosition> {
        val arr = runCatching { JSONArray(payloadJson) }.getOrNull() ?: return emptyList()
        val out = ArrayList<WebNotePosition>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optIntOrNull("id") ?: continue
            val start = obj.optIntOrNull("start") ?: continue
            val end = obj.optIntOrNull("end") ?: continue
            val rawLocated = obj.opt("located")
            if (rawLocated !is Boolean) continue
            out.add(WebNotePosition(id = id, start = start, end = end, located = rawLocated))
        }
        return out
    }

    fun setNotesScript(notes: List<WebNoteItem>): String =
        "window.AH && window.AH.setNotes && window.AH.setNotes(${WebJson.notesToJson(notes)})"

    fun setPendingScript(anchor: WebNoteAnchor?): String =
        "window.AH && window.AH.setPending && window.AH.setPending(${WebJson.anchorToJson(anchor)})"

    fun locateScript(id: Int): String =
        "window.AH && window.AH.locate ? window.AH.locate($id) : -1"

    fun flashScript(id: Int): String =
        "window.AH && window.AH.flash && window.AH.flash($id)"

    const val CLEAR_SELECTION_SCRIPT: String =
        "window.AH && window.AH.clearSelection && window.AH.clearSelection()"

    const val NEAREST_HEADING_SCRIPT: String =
        "window.AH && window.AH.nearestHeading ? window.AH.nearestHeading() : null"

    /**
     * Resolves what the text-selection floating ActionMode should offer for [selection].
     */
    fun menuOfferFor(
        selection: WebNoteSelection?,
        annotatable: Boolean,
        existingNoteIds: Set<Int>,
        annotationCount: Int,
        maxAnnotations: Int = WebAnnotationLimits.MAX_MESSAGE_ANNOTATIONS,
    ): AnnotationMenuOffer? {
        if (!annotatable || selection == null) return null
        val overlap = selection.overlapId
        if (overlap != null && existingNoteIds.contains(overlap)) {
            return AnnotationMenuOffer.Edit(overlap)
        }
        if (annotationCount >= maxAnnotations) {
            return AnnotationMenuOffer.LimitReached(maxAnnotations)
        }
        return AnnotationMenuOffer.Add(selection)
    }
}
