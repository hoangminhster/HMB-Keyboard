package com.example.ime

data class HistorySnapshot(
    val text: String,
    val wordMeta: TelexMeta = TelexMeta(),
)

/**
 * Lưu trữ lịch sử gõ phím hỗ trợ Undo / Redo đầy đủ cho cả InputMethodService và bản xem trước.
 */
class TypingHistory(private val maxDepth: Int = 100) {
    private val undoStack = ArrayDeque<HistorySnapshot>()
    private val redoStack = ArrayDeque<HistorySnapshot>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /**
     * Ghi nhận trạng thái trước khi thực hiện thay đổi sang [newSnapshot].
     */
    fun recordChange(previous: HistorySnapshot, next: HistorySnapshot) {
        if (previous.text == next.text) return
        if (undoStack.lastOrNull()?.text != previous.text) {
            undoStack.addLast(previous)
            while (undoStack.size > maxDepth) {
                undoStack.removeFirst()
            }
        }
        redoStack.clear()
    }

    fun undo(current: HistorySnapshot): HistorySnapshot? {
        if (undoStack.isEmpty()) return null
        val previous = undoStack.removeLast()
        redoStack.addLast(current)
        while (redoStack.size > maxDepth) {
            redoStack.removeFirst()
        }
        return previous
    }

    fun redo(current: HistorySnapshot): HistorySnapshot? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeLast()
        undoStack.addLast(current)
        while (undoStack.size > maxDepth) {
            undoStack.removeFirst()
        }
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
