package com.hinata.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class HinataAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: HinataAccessibilityService? = null

        @Volatile
        var lastExternalScreenText: String = ""

        fun readCurrentScreenNow(): String {
            val svc = instance ?: return lastExternalScreenText
            val root = svc.rootInActiveWindow ?: return lastExternalScreenText
            val sb = StringBuilder()
            svc.collectText(root, sb)
            val result = sb.toString().trim()
            if (result.length > 5) {
                lastExternalScreenText = result.take(3000)
            }
            return lastExternalScreenText
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName || pkg.contains("systemui")) return

        val root = rootInActiveWindow ?: return
        val sb = StringBuilder()
        collectText(root, sb)
        val result = sb.toString().trim()
        if (result.length > 10) {
            lastExternalScreenText = result.take(3000)
        }
    }

    fun collectText(node: AccessibilityNodeInfo?, sb: StringBuilder) {
        if (node == null || sb.length > 3000) return
        val txt = node.text?.toString()?.trim()
        val desc = node.contentDescription?.toString()?.trim()
        if (!txt.isNullOrEmpty()) {
            sb.append(txt).append("\n")
        } else if (!desc.isNullOrEmpty()) {
            sb.append(desc).append("\n")
        }
        for (i in 0 until node.childCount) {
            collectText(node.getChild(i), sb)
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }
}
