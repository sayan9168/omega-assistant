package com.omega.assistant.service

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import java.lang.ref.WeakReference

/** Process-local bridge used by tools; holds only a weak reference to the service. */
object AccessibilityBridge {
    private var serviceRef: WeakReference<OmegaAccessibilityService>? = null

    @Synchronized internal fun attach(service: OmegaAccessibilityService) {
        serviceRef = WeakReference(service)
    }

    @Synchronized internal fun detach(service: OmegaAccessibilityService) {
        if (serviceRef?.get() === service) serviceRef = null
    }

    fun isConnected(): Boolean = serviceRef?.get() != null

    fun screenContext(): ScreenContextResult = serviceRef?.get()?.readScreenContext()
        ?: ScreenContextResult(false, "Accessibility is not enabled. Open Omega's Accessibility setup.")

    fun click(nodeIndex: Int): AccessibilityActionResult = serviceRef?.get()?.clickNode(nodeIndex)
        ?: AccessibilityActionResult(false, "Accessibility is not enabled.")

    fun input(nodeIndex: Int, text: String): AccessibilityActionResult =
        serviceRef?.get()?.inputNode(nodeIndex, text)
            ?: AccessibilityActionResult(false, "Accessibility is not enabled.")

    fun describeNode(nodeIndex: Int): String = serviceRef?.get()?.describeNode(nodeIndex)
        ?: "screen item"

    fun scroll(direction: String): AccessibilityActionResult =
        serviceRef?.get()?.scroll(direction)
            ?: AccessibilityActionResult(false, "Accessibility is not enabled.")

    fun swipe(direction: String): AccessibilityActionResult =
        serviceRef?.get()?.swipe(direction)
            ?: AccessibilityActionResult(false, "Accessibility is not enabled.")

    fun pressBack(): AccessibilityActionResult = serviceRef?.get()?.pressBack()
        ?: AccessibilityActionResult(false, "Accessibility is not enabled.")

    fun pressHome(): AccessibilityActionResult = serviceRef?.get()?.pressHome()
        ?: AccessibilityActionResult(false, "Accessibility is not enabled.")
}

data class ScreenContextResult(val visible: Boolean, val text: String)
data class AccessibilityActionResult(val success: Boolean, val message: String)
