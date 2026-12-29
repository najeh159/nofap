package com.safeguard.dpc

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import androidx.appcompat.app.AppCompatActivity
import com.safeguard.dpc.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnApplyPolicies.setOnClickListener {
            val report = PolicyEnforcer.applyAllPolicies(this)
            binding.tvLog.text = if (report.isDeviceOwner) {
                buildString {
                    appendLine("Policies applied:")
                    appendLine("- Private DNS: ${report.privateDnsResult}")
                    appendLine("- Chrome Incognito disabled & DoH off: ${report.chromePolicyApplied}")
                    appendLine("- Uninstall & DNS lock: ${report.uninstallBlocked}")
                    appendLine("- Alternative browsers hidden: ${report.hiddenBrowsersCount}")
                }.trim()
            } else {
                "Not set as Device Owner yet. Run the adb command from README.md first."
            }
            refreshStatus()
        }

        binding.btnOpenAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        binding.btnTestFilter.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://nudity.testcategory.com/"))
            startActivity(intent)
        }

        binding.btnRefresh.setOnClickListener {
            refreshStatus()
        }

        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val isOwner = PolicyEnforcer.isDeviceOwner(this)
        binding.tvOwnerStatus.text = getString(
            if (isOwner) R.string.status_owner_active else R.string.status_owner_inactive
        )

        val dnsHost = PolicyEnforcer.getCurrentPrivateDnsHost(this)
        binding.tvDnsStatus.text = "Private DNS: $dnsHost"

        val incognitoDisabled = PolicyEnforcer.isChromeIncognitoDisabled(this)
        binding.tvChromeStatus.text = if (incognitoDisabled) {
            "Chrome Incognito Policy: DISABLED (locked)"
        } else {
            "Chrome Incognito Policy: NOT APPLIED"
        }

        val guardEnabled = isAccessibilityServiceEnabled()
        binding.tvGuardStatus.text = getString(
            if (guardEnabled) R.string.status_guard_active else R.string.status_guard_inactive
        )
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = "${packageName}/${InAppBrowserGuardService::class.java.canonicalName}"
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) {
                return true
            }
        }
        return false
    }
}
