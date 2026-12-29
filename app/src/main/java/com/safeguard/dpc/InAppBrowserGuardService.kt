package com.safeguard.dpc

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Guard layer for:
 * 1. In-app browsers (Custom Tabs / WebView activities) in social & chat apps.
 * 2. Incognito UI surfaces (including Chrome incognito tabs if opened without Device Owner).
 * 3. Settings anti-tamper protection: backs out of Private DNS, SafeGuard DPC app info,
 *    SafeGuard Accessibility toggle, and Chrome Secure DNS settings once enabled.
 *
 * NOTE: Because AccessibilityService only runs after it is enabled, it will not block you
 * from enabling SafeGuard In-App Browser Guard the first time.
 */
class InAppBrowserGuardService : AccessibilityService() {

    private var lastBackTimestampMs = 0L

    private val blockedActivityKeywords = listOf(
        "webview",
        "inappbrowser",
        "customtab",
        "browseractivity",
        "incognito"
    )

    // Packages allowed to render normal web content (Chrome still checked for incognito/DoH UI)
    private val monitoredAppPackages = setOf(
        "com.instagram.android",
        "com.reddit.frontpage",
        "com.zhiliaoapp.musically",
        "com.twitter.android",
        "org.telegram.messenger",
        "com.facebook.katana",
        "com.discord",
        "com.snapchat.android"
    )

    // Settings packages across AOSP, Pixel, and Samsung One UI
    private val settingsPackages = setOf(
        "com.android.settings",
        "com.samsung.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller"
    )

    private val privateDnsKeywords = listOf(
        "private dns",
        "family.cloudflare-dns.com",
        "dns privé",
        "dns privato"
    )

    private val tamperActionKeywords = listOf(
        "uninstall",
        "force stop",
        "turn off",
        "deactivate",
        "disable",
        "use safeguard",
        "shortcut"
    )

    private val safeGuardIdentifiers = listOf(
        "safeguard dpc",
        "safeguard in-app browser guard",
        "com.safeguard.dpc"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        val className = event.className?.toString()?.lowercase() ?: ""

        // 1. Block embedded in-app browsers inside monitored social/chat apps
        if (pkg in monitoredAppPackages && blockedActivityKeywords.any { className.contains(it) }) {
            triggerBack()
            return
        }

        // 2. Block any visible incognito tab/window across apps (including Chrome)
        if (className.contains("incognito")) {
            triggerBack()
            return
        }

        // 3. Guard Chrome's Secure DNS setting so DNS-over-HTTPS cannot bypass Private DNS
        if (pkg == "com.android.chrome" || pkg == "com.chrome.beta" || pkg == "com.chrome.dev") {
            val root = safeRootWindow() ?: return
            if (containsAnyText(root, listOf("use secure dns", "choose another provider", "incognito tab"), maxNodes = 80)) {
                triggerBack()
            }
            return
        }

        // 4. Settings anti-tamper guard (Private DNS + SafeGuard uninstall/disable screens)
        if (pkg in settingsPackages) {
            val root = safeRootWindow() ?: return

            // Immediately close Private DNS configuration screen
            if (containsAnyText(root, privateDnsKeywords, maxNodes = 120)) {
                triggerBack()
                return
            }

            // Close SafeGuard DPC App Info / Accessibility / Uninstall confirmation screens
            val mentionsSafeGuard = containsAnyText(root, safeGuardIdentifiers, maxNodes = 120)
            if (mentionsSafeGuard && containsAnyText(root, tamperActionKeywords, maxNodes = 120)) {
                triggerBack()
                return
            }
        }
    }

    override fun onInterrupt() {
        // No-op
    }

    private fun triggerBack() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBackTimestampMs < 600L) return
        lastBackTimestampMs = now
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private fun safeRootWindow(): AccessibilityNodeInfo? {
        return try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        }
    }

    private fun containsAnyText(
        root: AccessibilityNodeInfo,
        keywords: List<String>,
        maxNodes: Int = 100
    ): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0

        while (queue.isNotEmpty() && visited < maxNodes) {
            val node = queue.removeFirst()
            visited++

            val text = node.text?.toString()?.lowercase()
            val desc = node.contentDescription?.toString()?.lowercase()

            for (kw in keywords) {
                if ((text != null && text.contains(kw)) || (desc != null && desc.contains(kw))) {
                    return true
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                val child = try {
                    node.getChild(i)
                } catch (_: Exception) {
                    null
                }
                if (child != null) {
                    queue.add(child)
                }
            }
        }
        return false
    }
}
