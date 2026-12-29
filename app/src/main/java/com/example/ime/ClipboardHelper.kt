package com.example.ime

import android.content.ClipboardManager
import android.content.Context

/**
 * Đọc bảng nhớ tạm hệ thống và lưu danh sách ngắn các mục gần đây ngay trong bộ nhớ phiên.
 */
object ClipboardHelper {

    private const val MAX_ITEMS = 12
    private val sessionHistory = mutableListOf<String>()

    fun getRecentClips(context: Context): List<String> {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val primary = runCatching {
            val clip = cm?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(context)?.toString()?.trim()
            } else {
                null
            }
        }.getOrNull()

        if (!primary.isNullOrEmpty()) {
            sessionHistory.remove(primary)
            sessionHistory.add(0, primary)
            while (sessionHistory.size > MAX_ITEMS) {
                sessionHistory.removeAt(sessionHistory.lastIndex)
            }
        }
        return sessionHistory.toList()
    }

    fun removeClip(text: String) {
        sessionHistory.remove(text)
    }
}
