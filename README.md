# SafeGuard DPC (Android)

Android Device Policy Controller (Kotlin, `minSdk 29` / Android 10+) that blocks Chrome Incognito mode, filters adult domains across Chrome and all apps via locked OS Private DNS, closes embedded in-app browsers inside social/messaging apps, and prevents uninstall/bypass using Android **Device Owner** mode.

## Important Reality Check: Persistence After Uninstall

No normal Android app can run code after it is uninstalled. SafeGuard DPC solves this with two real OS-level layers:

1. **Blocks uninstallation & bypass**: As Device Owner, it calls `setUninstallBlocked(...)` and sets user restrictions (`DISALLOW_UNINSTALL_APPS`, `DISALLOW_CONFIG_PRIVATE_DNS`, `DISALLOW_CONFIG_VPN`, `DISALLOW_SAFE_BOOT`, `DISALLOW_FACTORY_RESET`, `DISALLOW_ADD_USER`).
2. **External policy enforcement**: Chrome's managed policy (`IncognitoModeAvailability = 1`) and Android's global Private DNS (`family.cloudflare-dns.com`) live in the OS configuration layer—not inside the app UI.

## What Each Component Enforces

- **Chrome Incognito & SafeSearch** (`PolicyEnforcer.kt`): Sets Chrome managed restrictions via [`DevicePolicyManager.setApplicationRestrictions`](https://developer.android.com/sdk/api_diff/29/changes/android.app.admin.DevicePolicyManager):
  - `IncognitoModeAvailability = 1` (disables Incognito per [Chrome Enterprise policies](https://chromeenterprise.google/intl/en_au/policies/incognito-mode-availability/)).
  - `DnsOverHttpsMode = "off"` (prevents Chrome from bypassing system Private DNS).
  - `ForceGoogleSafeSearch = true` and `ForceYouTubeSafetyMode = true`.
- **Samsung Internet Incognito**: Sets `IncognitoModeAvailability = 1` on `com.sec.android.app.sbrowser` per [Samsung Browser policies](https://developer.samsung.com/browser/policy/incognito-mode-availability.html).
- **System-wide adult-site blocking**: Uses `setGlobalPrivateDnsModeSpecifiedHost` (API 29+) to lock Private DNS to `family.cloudflare-dns.com` ([Cloudflare 1.1.1.1 for Families](https://developers.cloudflare.com/1.1.1.1/setup/)).
- **In-app browsers** (`InAppBrowserGuardService.kt`): Accessibility service that detects and closes embedded WebViews / Custom Tabs inside monitored apps (`Instagram`, `Reddit`, `TikTok`, `X/Twitter`, `Telegram`, `Facebook`, `Discord`, `Snapchat`) while DNS filtering blocks adult domains in every other app.
- **Alternative browser blocking**: Hides common unmanaged browsers (Firefox, Brave, Opera, DuckDuckGo, Edge, Tor, Kiwi, UC, Yandex) if installed.
- **Reboot persistence** (`BootReceiver.kt`): Re-applies all policies automatically after device boot.

## Setup & Provisioning Steps


### 0. Build the APK Without Android Studio (Free Cloud Build)
If you don't have Android Studio or disk space, this project includes `.github/workflows/build-apk.yml`:
1. Create a new repository on [GitHub](https://github.com/new).
2. Upload the contents of this `SafeGuardDPC` folder (including the hidden `.github/workflows/build-apk.yml` file).
3. Open the **Actions** tab, select **Build Android APK**, and click **Run workflow**.
4. When it finishes (~2 minutes), download **SafeGuardDPC-debug-apk** (`app-debug.apk`) directly to your phone.

### 1. Build & Install in Android Studio
1. Extract this archive and open the `SafeGuardDPC` folder in Android Studio (JDK 17, Android SDK 35).
2. Let Gradle sync, then build and install the APK onto the target Android 10+ device (or run `./gradlew assembleDebug` and `adb install app/build/outputs/apk/debug/app-debug.apk`).

### 2. Provision as Device Owner (Required for Full Lock)
Android only allows `set-device-owner` on a device with **no Google/OEM accounts signed in yet** (typically right after a factory reset, before adding accounts):

```bash
adb shell dpm set-device-owner com.safeguard.dpc/.SafeGuardAdminReceiver
```

After this succeeds, you can sign in to accounts normally.

### 3. Apply Locks & Verify
1. Open **SafeGuard DPC** and tap **Apply All Lock Policies**.
2. Tap **Enable In-App Browser Guard** and turn on **SafeGuard In-App Browser Guard** in Android Accessibility settings.
3. Tap **Test Adult Filter (Cloudflare)**—it opens Cloudflare's harmless test domain `https://nudity.testcategory.com/` (from [Cloudflare 1.1.1.1 docs](https://developers.cloudflare.com/1.1.1.1/setup/)). It should fail to load/resolve.
4. Open Chrome and check that **New Incognito tab** is missing/disabled and `chrome://policy` lists `IncognitoModeAvailability = 1`.

## Optional Extra Layer (Router / Network)
For home Wi-Fi protection even on devices without Device Owner, configure your router DNS to Cloudflare Family:
- IPv4: `1.1.1.3` and `1.0.0.3`
- IPv6: `2606:4700:4700::1113` and `2606:4700:4700::1003`

## Notes & Limitations
- Some OEMs customize or ignore specific `UserManager` restrictions or prevent hiding pre-installed browsers. Test on the exact target phone model before relying on it.
- To fully remove a Device Owner app, you must either build an explicit admin-authenticated unlock/release flow (`clearDeviceOwnerApp`) or factory reset the device via recovery mode.
- The `InAppBrowserGuardService` uses class-name matching; if an app updates its internal WebView activity names, add those package/activity strings to `monitoredAppPackages` or `blockedActivityKeywords`.
