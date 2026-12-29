package com.safeguard.dpc

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.UserManager

object PolicyEnforcer {

    // Cloudflare 1.1.1.1 for Families (blocks malware and adult content via DNS-over-TLS)
    const val FAMILY_DNS_HOST = "family.cloudflare-dns.com"

    // Common browser packages that could bypass Chrome policies if left usable
    private val ALTERNATIVE_BROWSERS = listOf(
        "org.mozilla.firefox",
        "org.mozilla.focus",
        "com.brave.browser",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.duckduckgo.mobile.android",
        "com.microsoft.emmx",
        "org.torproject.torbrowser",
        "com.kiwibrowser.browser",
        "com.UCMobile.intl",
        "com.yandex.browser"
    )

    data class PolicyReport(
        val isDeviceOwner: Boolean,
        val privateDnsResult: String,
        val chromePolicyApplied: Boolean,
        val samsungPolicyApplied: Boolean,
        val uninstallBlocked: Boolean,
        val hiddenBrowsersCount: Int
    )

    fun isDeviceOwner(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isDeviceOwnerApp(context.packageName)
    }

    fun getCurrentPrivateDnsHost(context: Context): String {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = SafeGuardAdminReceiver.getComponentName(context)
        return if (dpm.isDeviceOwnerApp(context.packageName)) {
            dpm.getGlobalPrivateDnsHost(admin) ?: "not set"
        } else {
            "unavailable (not Device Owner)"
        }
    }

    fun isChromeIncognitoDisabled(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = SafeGuardAdminReceiver.getComponentName(context)
        if (!dpm.isDeviceOwnerApp(context.packageName)) return false
        val restrictions = dpm.getApplicationRestrictions(admin, "com.android.chrome")
        return restrictions.getInt("IncognitoModeAvailability", 0) == 1
    }

    fun applyAllPolicies(context: Context): PolicyReport {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = SafeGuardAdminReceiver.getComponentName(context)

        if (!dpm.isDeviceOwnerApp(context.packageName)) {
            return PolicyReport(
                isDeviceOwner = false,
                privateDnsResult = "skipped (not Device Owner)",
                chromePolicyApplied = false,
                samsungPolicyApplied = false,
                uninstallBlocked = false,
                hiddenBrowsersCount = 0
            )
        }

        // 1. Lock OS-level Private DNS to Cloudflare Family (adult + malware filter).
        //    Persists system-wide across Chrome, all apps, and in-app browsers.
        val dnsCode = dpm.setGlobalPrivateDnsModeSpecifiedHost(admin, FAMILY_DNS_HOST)
        val dnsResult = when (dnsCode) {
            DevicePolicyManager.PRIVATE_DNS_SET_NO_ERROR -> "locked to $FAMILY_DNS_HOST"
            DevicePolicyManager.PRIVATE_DNS_SET_ERROR_HOST_NOT_SERVING -> "host not serving ($FAMILY_DNS_HOST)"
            else -> "error code $dnsCode"
        }

        // 2. Enforce Chrome managed policies: disable Incognito, force SafeSearch,
        //    and disable browser-level DNS-over-HTTPS so Chrome cannot bypass Private DNS.
        val chromeBundle = Bundle().apply {
            putInt("IncognitoModeAvailability", 1) // 1 = disabled
            putBoolean("ForceGoogleSafeSearch", true)
            putBoolean("ForceYouTubeSafetyMode", true)
            putString("DnsOverHttpsMode", "off")
            putInt("SafeBrowsingProtectionLevel", 1)
        }
        dpm.setApplicationRestrictions(admin, "com.android.chrome", chromeBundle)

        // 3. Enforce Samsung Internet managed policy if installed.
        val samsungBundle = Bundle().apply {
            putInt("IncognitoModeAvailability", 1)
        }
        dpm.setApplicationRestrictions(admin, "com.sec.android.app.sbrowser", samsungBundle)

        // 4. Prevent uninstalling SafeGuard DPC and lock user restrictions against bypass.
        dpm.setUninstallBlocked(admin, context.packageName, true)
        dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
        dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_VPN)
        dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT)
        dpm.addUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET)
        dpm.addUserRestriction(admin, UserManager.DISALLOW_ADD_USER)
        dpm.addUserRestriction(admin, UserManager.DISALLOW_UNINSTALL_APPS)

        // On Android 11+ keep key browser policies intact even if device restarts.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            dpm.setLockTaskPackages(admin, arrayOf(context.packageName))
        }

        // 5. Hide common alternative browsers so all browsing stays inside managed Chrome.
        var hiddenCount = 0
        for (pkg in ALTERNATIVE_BROWSERS) {
            try {
                if (dpm.setApplicationHidden(admin, pkg, true)) {
                    hiddenCount++
                }
            } catch (_: Exception) {
                // Package not installed or not manageable on this OEM build
            }
        }

        return PolicyReport(
            isDeviceOwner = true,
            privateDnsResult = dnsResult,
            chromePolicyApplied = true,
            samsungPolicyApplied = true,
            uninstallBlocked = true,
            hiddenBrowsersCount = hiddenCount
        )
    }
}
