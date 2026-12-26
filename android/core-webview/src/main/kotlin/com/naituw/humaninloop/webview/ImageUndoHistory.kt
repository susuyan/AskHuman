package com.naituw.humaninloop.webview

/**
 * Each successful add, edit or delete has one before-image. The host renumbers marks on
 * deletion, so a mark number alone cannot identify the operation that must be reversed.
 */
internal class ImageUndoHistory {
    private val stacks = mutableMapOf<String, ArrayDeque<List<ImageMark>>>()

    fun record(imageId: String, marks: List<ImageMark>) {
        val stack = stacks.getOrPut(imageId) { ArrayDeque() }
        stack.addLast(marks.toList())
        if (stack.size > WebAnnotationLimits.MAX_ATTACHMENT_ANNOTATIONS_PER_TARGET) stack.removeFirst()
    }

    fun canUndo(imageId: String): Boolean = stacks[imageId]?.isNotEmpty() == true

    fun undo(
        imageId: String,
        current: List<ImageMark>,
        restore: ((String, List<ImageMark>) -> Unit)?,
        add: (String, ImageMarkGeometry) -> Int?,
        update: (String, Int, String) -> Unit,
        remove: (Int) -> Unit,
    ) {
        val stack = stacks[imageId] ?: return
        val previous = stack.lastOrNull() ?: return
        if (restore != null) {
            restore(imageId, previous)
        } else {
            // Older hosts can only append a restored mark. Match by content, including
            // duplicate marks, so later undos still work after the order changes.
            val remaining = current.toMutableList()
            val missing = previous.filter { old ->
                val index = remaining.indexOfFirst { it.geometry == old.geometry && it.note == old.note }
                if (index >= 0) remaining.removeAt(index)
                index < 0
            }
            val before = missing.singleOrNull()
            val after = remaining.singleOrNull()
            when {
                missing.isEmpty() && after != null -> remove(after.number)
                remaining.isEmpty() && before != null -> {
                    val number = add(imageId, before.geometry) ?: return
                    before.note?.let { update(imageId, number, it) }
                }
                before != null && after != null && before.geometry == after.geometry ->
                    update(imageId, after.number, before.note.orEmpty())
                else -> return
            }
        }
        stack.removeLast()
    }
}
