package com.safeguard.dpc

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Secondary guard layer for in-app browsers (Custom Tabs / WebView activities)
 * and incognito UI surfaces inside third-party apps.
 *
 * Primary adult-domain blocking is enforced system-wide at the OS Private DNS layer
 * (family.cloudflare-dns.com). This service blocks embedded browser UI from opening
 * inside social/messaging apps where users commonly bypass external browser limits.
 */
class InAppBrowserGuardService : AccessibilityService() {

    private val blockedActivityKeywords = listOf(
        "webview",
        "inappbrowser",
        "customtab",
        "browseractivity",
        "incognito"
    )

    // Allow Chrome itself (managed via enterprise policies), block embedded WebViews elsewhere
    private val allowedBrowserPackages = setOf(
        "com.android.chrome",
        "com.safeguard.dpc"
    )

    // Apps where in-app browsers are frequently used to open unrestricted links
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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in allowedBrowserPackages) return

        val className = event.className?.toString()?.lowercase() ?: return

        // Close embedded in-app browsers inside monitored social/chat apps
        if (pkg in monitoredAppPackages && blockedActivityKeywords.any { className.contains(it) }) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            return
        }

        // Catch any visible incognito tab/window across non-Chrome packages
        if (className.contains("incognito")) {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    override fun onInterrupt() {
        // No-op
    }
}
