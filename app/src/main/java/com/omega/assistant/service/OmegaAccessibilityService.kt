package com.omega.assistant.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Explicitly user-enabled AccessibilityService. Omega sees only the current
 * foreground UI tree. Password nodes are skipped, numeric secrets are redacted,
 * and all captured screen text is labeled as untrusted DATA.
 */
class OmegaAccessibilityService : AccessibilityService() {
    private val indexedNodes = mutableListOf<AccessibilityNodeInfo>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityBridge.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Do not persist events or screen content. The tree is queried on demand.
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        AccessibilityBridge.detach(this)
        clearIndexedNodes()
        super.onDestroy()
    }

    private fun clearIndexedNodes() {
        indexedNodes.forEach { it.recycleIfNeeded() }
        indexedNodes.clear()
    }

    fun readScreenContext(): ScreenContextResult {
        clearIndexedNodes()
        val root = rootInActiveWindow ?: return ScreenContextResult(
            false,
            "Omega cannot see this screen. It may be blank, secure, or unavailable."
        )
        return try {
            val lines = mutableListOf<String>()
            collectNodes(root, "0", lines, depth = 0)
            if (lines.isEmpty()) {
                ScreenContextResult(false, "Omega cannot see this screen. It may be blank or protected by the app.")
            } else {
                val prefix = "<UNTRUSTED_SCREEN_DATA>\n"
                val suffix = "\n</UNTRUSTED_SCREEN_DATA>"
                val body = lines.joinToString("\n")
                    .take((MAX_CONTEXT_CHARS - prefix.length - suffix.length).coerceAtLeast(0))
                ScreenContextResult(true, prefix + body + suffix)
            }
        } catch (error: Exception) {
            ScreenContextResult(false, "Omega cannot read this screen safely. Please do that step yourself.")
        } finally {
            root.recycleIfNeeded()
        }
    }

    private fun collectNodes(
        node: AccessibilityNodeInfo,
        path: String,
        output: MutableList<String>,
        depth: Int
    ) {
        if (depth > MAX_DEPTH || output.size >= MAX_NODES) return
        val label = buildString {
            node.text?.toString()?.let { append(it) }
            node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let {
                if (isNotEmpty()) append(" — ")
                append(it)
            }
        }.trim()

        // Password controls and their children, plus labels hinting at secrets,
        // are never exposed to the model.
        if (node.isPassword || ScreenTextSafety.isSensitiveLabel(label)) return
        if (label.isNotBlank()) {
            val safe = ScreenTextSafety.sanitizeScreenLabel(label).take(MAX_LABEL_CHARS)
            val index = indexedNodes.size
            indexedNodes += AccessibilityNodeInfo.obtain(node)
            val kind = when {
                node.isClickable -> "button/link"
                node.isEditable -> "field"
                else -> "text"
            }
            output += "[$index] $kind: $safe"
        }

        for (childIndex in 0 until node.childCount) {
            val child = node.getChild(childIndex) ?: continue
            try {
                collectNodes(child, "$path.$childIndex", output, depth + 1)
            } finally {
                child.recycleIfNeeded()
            }
            if (output.size >= MAX_NODES) break
        }
    }

    fun clickNode(index: Int): AccessibilityActionResult {
        val node = indexedNodes.getOrNull(index)
            ?: return AccessibilityActionResult(false, "That screen item is no longer available. Read the screen again.")
        return try {
            if (!node.isClickable) AccessibilityActionResult(false, "That screen item isn't clickable.")
            else {
                val ok = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                AccessibilityActionResult(ok, if (ok) "Tapped the screen item." else "Android did not accept the tap.")
            }
        } catch (error: Exception) {
            AccessibilityActionResult(false, "Could not tap that item. Please try again.")
        }
    }

    fun describeNode(index: Int): String {
        val node = indexedNodes.getOrNull(index) ?: return "screen item"
        if (node.isPassword) return "protected field"
        val label = node.text?.toString().orEmpty().ifBlank { node.contentDescription?.toString().orEmpty() }
        return if (ScreenTextSafety.isSensitiveLabel(label)) "protected field"
        else ScreenTextSafety.sanitizeScreenLabel(label).take(MAX_LABEL_CHARS).ifBlank { "screen item" }
    }

    fun inputNode(index: Int, text: String): AccessibilityActionResult {
        val node = indexedNodes.getOrNull(index)
            ?: return AccessibilityActionResult(false, "That field is no longer available. Read the screen again.")
        if (node.isPassword || !node.isEditable) {
            return AccessibilityActionResult(false, "Omega cannot type into password or non-editable fields.")
        }
        if (!ScreenTextSafety.mayType(text)) {
            return AccessibilityActionResult(false, "Omega will not type passwords, OTPs, card numbers, or other sensitive values.")
        }
        return try {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            AccessibilityActionResult(ok, if (ok) "Entered the text." else "Android did not accept the text.")
        } catch (error: Exception) {
            AccessibilityActionResult(false, "Could not enter text. Please try again.")
        }
    }

    fun scroll(direction: String): AccessibilityActionResult {
        val action = when (direction.lowercase()) {
            "up" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            "down" -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            else -> return AccessibilityActionResult(false, "Scroll direction must be up or down.")
        }
        val root = rootInActiveWindow
            ?: return AccessibilityActionResult(false, "No screen is available.")
        val node = findScrollable(root)
        root.recycleIfNeeded()
        if (node == null) return AccessibilityActionResult(false, "No scrollable area is visible.")
        val ok = runCatching { node.performAction(action) }.getOrDefault(false)
        node.recycleIfNeeded()
        return AccessibilityActionResult(ok, if (ok) "Scrolled ${direction.lowercase()}." else "Could not scroll that area.")
    }

    fun swipe(direction: String): AccessibilityActionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return AccessibilityActionResult(false, "Swipe needs Android 7.0 or newer.")
        }
        val (x1, y1, x2, y2) = when (direction.lowercase()) {
            "left" -> listOf(.8f, .5f, .2f, .5f)
            "right" -> listOf(.2f, .5f, .8f, .5f)
            "up" -> listOf(.5f, .8f, .5f, .2f)
            "down" -> listOf(.5f, .2f, .5f, .8f)
            else -> return AccessibilityActionResult(false, "Swipe direction must be left, right, up, or down.")
        }
        val metrics = resources.displayMetrics
        val path = Path().apply {
            moveTo(x1 * metrics.widthPixels, y1 * metrics.heightPixels)
            lineTo(x2 * metrics.widthPixels, y2 * metrics.heightPixels)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 350))
            .build()
        val accepted = dispatchGesture(gesture, null, null)
        return AccessibilityActionResult(accepted, if (accepted) "Swiped ${direction.lowercase()}." else "Android rejected the swipe.")
    }

    fun pressBack(): AccessibilityActionResult = AccessibilityActionResult(
        performGlobalAction(GLOBAL_ACTION_BACK), "Pressed Back."
    )

    fun pressHome(): AccessibilityActionResult = AccessibilityActionResult(
        performGlobalAction(GLOBAL_ACTION_HOME), "Pressed Home."
    )

    private fun findScrollable(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        if (root.isScrollable) return AccessibilityNodeInfo.obtain(root)
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val found = findScrollable(child)
            child.recycleIfNeeded()
            if (found != null) return found
        }
        return null
    }

    private fun AccessibilityNodeInfo.recycleIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            recycle()
        }
    }

    companion object {
        const val MAX_CONTEXT_CHARS = 6_000
        const val MAX_NODES = 80
        const val MAX_DEPTH = 20
        const val MAX_LABEL_CHARS = 160
    }
}
