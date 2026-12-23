package com.ahmety.uygulama.feature.gestures.wacevirmen

import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

object WhatsAppNodeHelper {

    private val TIMESTAMP_REGEX = Regex("^\\d{1,2}:\\d{2}(\\s?(AM|PM|ÖÖ|ÖS))?$", RegexOption.IGNORE_CASE)
    private val DATE_DIVIDER_REGEX = Regex("^(bugün|dün|today|yesterday|heute|gestern|\\d{1,2}\\s+[a-zçğıöşü]+\\s+\\d{4})$", RegexOption.IGNORE_CASE)
    private val SYSTEM_BANNER_REGEX = Regex("(uçtan uca şifrel|end-to-end encrypted|okunmamış mesaj|unread message)", RegexOption.IGNORE_CASE)
    private val SELECTION_COUNT_REGEX = Regex("^\\d{1,3}$")

    /** Boş kutunun gri yazısı; bazı sürümler onu yazılmış metin gibi bildiriyor. */
    private val INPUT_HINTS = setOf("mesaj", "message")

    fun findComposeInput(root: AccessibilityNodeInfo?, screenHeight: Int, screenWidth: Int): AccessibilityNodeInfo? {
        if (root == null) return null

        val directIds = listOf("com.whatsapp:id/entry", "com.whatsapp.w4b:id/entry")
        for (id in directIds) {
            val found = root.findAccessibilityNodeInfosByViewId(id)
            if (!found.isNullOrEmpty()) {
                return found.firstOrNull { it.isEditable } ?: found.firstOrNull()
            }
        }

        val candidates = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, 1200) { node ->
            if (node.isEditable && node.className?.toString()?.contains("EditText") == true) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.bottom > (screenHeight * 0.45).toInt() && rect.width() > (screenWidth * 0.28).toInt()) {
                    candidates.add(node)
                }
            }
        }
        return candidates.maxByOrNull {
            val r = Rect()
            it.getBoundsInScreen(r)
            r.bottom
        }
    }

    fun isInChatScreen(root: AccessibilityNodeInfo?, screenHeight: Int, screenWidth: Int): Boolean {
        if (root == null) return false
        if (findComposeInput(root, screenHeight, screenWidth) != null) return true

        val chatIndicators = listOf(
            "com.whatsapp:id/conversation_contact_name",
            "com.whatsapp.w4b:id/conversation_contact_name",
            "com.whatsapp:id/voice_note_btn",
            "com.whatsapp.w4b:id/voice_note_btn",
            "com.whatsapp:id/input_attach_button",
            "com.whatsapp.w4b:id/input_attach_button"
        )
        return chatIndicators.any { id ->
            !root.findAccessibilityNodeInfosByViewId(id).isNullOrEmpty()
        }
    }

    private fun getMessageAreaBounds(root: AccessibilityNodeInfo?, screenHeight: Int, screenWidth: Int): Pair<Int, Int> {
        val headerBottom = (screenHeight * 0.10).toInt()
        val composeNode = findComposeInput(root, screenHeight, screenWidth)
        val composeTop = if (composeNode != null) {
            val r = Rect()
            composeNode.getBoundsInScreen(r)
            (r.top - 8).coerceAtLeast((screenHeight * 0.30).toInt())
        } else {
            (screenHeight * 0.92).toInt()
        }
        return headerBottom to composeTop
    }

    fun extractCustomerName(root: AccessibilityNodeInfo?, screenHeight: Int): String {
        if (root == null) return ""
        val ids = listOf(
            "com.whatsapp:id/conversation_contact_name",
            "com.whatsapp.w4b:id/conversation_contact_name"
        )
        for (id in ids) {
            val found = root.findAccessibilityNodeInfosByViewId(id)
            val txt = found?.firstOrNull()?.text?.toString()?.trim()
            if (!txt.isNullOrEmpty()) return txt
        }

        val topLimit = (screenHeight * 0.14).toInt()
        val headerTexts = mutableListOf<String>()
        collectNodes(root, 220) { node ->
            if (node.className?.toString()?.contains("TextView") == true) {
                val txt = node.text?.toString()?.trim().orEmpty()
                if (txt.isNotEmpty() && !TIMESTAMP_REGEX.matches(txt) && !SELECTION_COUNT_REGEX.matches(txt)) {
                    val rect = Rect()
                    node.getBoundsInScreen(rect)
                    if (rect.top in 20..topLimit && rect.height() > 10) {
                        headerTexts.add(txt)
                    }
                }
            }
        }
        return headerTexts.firstOrNull().orEmpty()
    }

    fun isOutgoingBounds(left: Int, right: Int, screenWidth: Int): Boolean {
        if (screenWidth <= 0) return false
        val centerX = (left + right) / 2.0
        return (left > (screenWidth * 0.14).toInt() && right > (screenWidth * 0.80).toInt()) ||
            (left > (screenWidth * 0.25).toInt() && centerX > screenWidth * 0.52)
    }

    private fun isOutgoingNode(
        node: AccessibilityNodeInfo,
        textRect: Rect,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 4) {
            val cls = cur.className?.toString().orEmpty()
            if (cls.contains("RecyclerView") || cls.contains("ListView")) break
            val curRect = Rect()
            cur.getBoundsInScreen(curRect)
            if (curRect.height() > (screenHeight * 0.55).toInt()) break

            val hasStatus = !cur.findAccessibilityNodeInfosByViewId("com.whatsapp:id/status").isNullOrEmpty() ||
                !cur.findAccessibilityNodeInfosByViewId("com.whatsapp.w4b:id/status").isNullOrEmpty()
            if (hasStatus) return true

            if (curRect.width() > 0 && curRect.width() < (screenWidth * 0.92).toInt()) {
                if (isOutgoingBounds(curRect.left, curRect.right, screenWidth)) return true
            }
            cur = cur.parent
            depth++
        }
        return isOutgoingBounds(textRect.left, textRect.right, screenWidth)
    }

    fun scrapeVisibleChatContext(
        root: AccessibilityNodeInfo?,
        screenHeight: Int,
        screenWidth: Int,
        limit: Int = 6
    ): List<ChatTurn> {
        if (root == null) return emptyList()
        val (minTop, maxBottom) = getMessageAreaBounds(root, screenHeight, screenWidth)
        class Item(val node: AccessibilityNodeInfo, val rect: Rect, val text: String)
        val items = mutableListOf<Item>()

        collectNodes(root, 1200) { node ->
            if (node.className?.toString()?.contains("TextView") == true && !isNonMessageViewId(node.viewIdResourceName)) {
                val cleaned = cleanMessageCandidate(node.text?.toString())
                if (cleaned != null) {
                    val rect = Rect()
                    node.getBoundsInScreen(rect)
                    if (rect.bottom >= minTop && rect.top <= maxBottom && rect.height() > 6) {
                        items.add(Item(node, rect, cleaned.take(500)))
                    }
                }
            }
        }

        // Kimin yazdığını bulmak düğüm başına birkaç sistem çağrısı; yalnız kullanılacak son
        // mesajlar için soruluyor. İki katı alınıyor: tekrarlar çıkınca yine yetsin.
        return items
            .sortedBy { it.rect.top }
            .takeLast(limit * 2)
            .map { ChatTurn(senderMe = isOutgoingNode(it.node, it.rect, screenWidth, screenHeight), text = it.text) }
            .distinct()
            .takeLast(limit)
    }

    fun insertReplyIntoWhatsAppInput(
        root: AccessibilityNodeInfo?,
        replyText: String,
        lastInserted: String,
        screenHeight: Int,
        screenWidth: Int
    ): Boolean {
        val inputNode = findComposeInput(root, screenHeight, screenWidth) ?: return false
        val current = inputNode.text?.toString().orEmpty()
        val hint = inputNode.isShowingHintText || current == inputNode.hintText?.toString() ||
            current.trim().lowercase() in INPUT_HINTS
        val text = ReplyBox.merge(if (hint) "" else current, lastInserted, replyText)
        inputNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun isNonMessageViewId(viewId: String?): Boolean {
        if (viewId.isNullOrEmpty()) return false
        val id = viewId.lowercase()
        return id.endsWith(":id/date") ||
            id.endsWith(":id/status") ||
            id.endsWith(":id/quoted_title") ||
            id.endsWith(":id/quoted_name") ||
            id.endsWith(":id/quoted_text") ||
            id.endsWith(":id/quoted_message_holder") ||
            id.endsWith(":id/name_in_group_tv") ||
            id.endsWith(":id/conversation_contact_name") ||
            id.endsWith(":id/conversation_contact_status") ||
            id.endsWith(":id/action_bar_title") ||
            id.endsWith(":id/entry")
    }

    private fun cleanMessageCandidate(raw: String?): String? {
        val t = raw?.trim().orEmpty()
        if (t.length < 2) return null
        if (TIMESTAMP_REGEX.matches(t)) return null
        if (DATE_DIVIDER_REGEX.matches(t)) return null
        if (SYSTEM_BANNER_REGEX.containsMatchIn(t)) return null
        return t
    }

    private fun collectNodes(root: AccessibilityNodeInfo, maxNodes: Int, visitor: (AccessibilityNodeInfo) -> Unit) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < maxNodes) {
            val cur = queue.removeFirst()
            visited++
            visitor(cur)
            for (i in 0 until cur.childCount) {
                cur.getChild(i)?.let { queue.add(it) }
            }
        }
    }
}

/** Taslağın mesaj kutusuna nasıl yerleşeceği; Android'siz sınanıyor. */
internal object ReplyBox {
    /**
     * [current] kutudaki metin, [last] bizim daha önce yazdığımız taslak. Kullanıcının kendi
     * yazdığı yarım mesaj silinmiyor, taslak altına ekleniyor; eski taslağın yerine yenisi geçiyor.
     */
    fun merge(current: String, last: String, reply: String): String = when {
        current.isBlank() -> reply
        last.isNotBlank() && last in current -> current.replaceFirst(last, reply)
        // Elle biraz değiştirilmiş eski taslak: iki cevap üst üste yazılmasın. Kutudaki metnin de
        // yarısı aynı olmalı; kısa bir taslakla aynı başlayan kendi mesajı silinmesin.
        current.commonPrefixWith(last).length * 2 > maxOf(current.length, last.length) -> reply
        else -> current.trimEnd() + "\n" + reply
    }
}
