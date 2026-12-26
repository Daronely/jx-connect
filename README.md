<p align="center">
  <img src="docs/banner.svg" width="100%" alt="JX Connect — Android and iPhone on one local network">
</p>

<p align="center">
  <a href="https://github.com/Daronely/jx-connect/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Daronely/jx-connect?label=Lite&amp;color=176fbd"></a>
  <a href="https://github.com/Daronely/jx-connect/actions/workflows/android.yml"><img alt="Android build" src="https://github.com/Daronely/jx-connect/actions/workflows/android.yml/badge.svg"></a>
  <a href="https://github.com/Daronely/jx-connect/actions/workflows/install.yml"><img alt="Android 16 installation" src="https://github.com/Daronely/jx-connect/actions/workflows/install.yml/badge.svg"></a>
  <a href="LICENSE"><img alt="JX Connect License 1.0" src="https://img.shields.io/badge/license-JX%20Connect%201.0-4846aa"></a>
</p>

# JX Connect

[Android](android/lite/) · [iPhone PWA](https://jx3.ir/connect/) · [Local Wi-Fi](docs/SMS-FA.md) · [Releases](https://github.com/Daronely/jx-connect/releases) · [Contribute](CONTRIBUTING.md)

**Read and reply to Android SMS from an iPhone, even when the iPhone has no SIM.** Android hosts the inbox. Safari connects to it over local Wi-Fi or the Android hotspot. You can install the web app from Safari without Xcode, a jailbreak or root.

<div dir="rtl">

**پیامک‌های اندروید را روی آیفون ببین و با همان سیم‌کارت جواب بده.** هر دو گوشی را به یک وای‌فای وصل کن یا با آیفون به هات‌اسپات اندروید وصل شو. برای نصب روی آیفون، سایت را در Safari باز کن و از منوی اشتراک‌گذاری «افزودن به صفحهٔ اصلی» را بزن.

[راهنمای نصب فارسی](docs/SMS-FA.md) · [تغییرات نسخه‌ها](history.md) · [برنامهٔ نسخهٔ بعد](future.md)

</div>

| Get started | What you get |
| --- | --- |
| [**Android APK · 0.19**](https://github.com/Daronely/jx-connect/releases/download/v0.19.0/JX-SMS-Inbox-0.19.apk) | Signed Lite host for the phone with the SIM |
| [**Open on iPhone**](https://jx3.ir/connect/) | Installable web app in Persian and English |
| [Windows USB installer · 0.19](https://github.com/Daronely/jx-connect/releases/download/v0.19.0/JX-Setup-0.19-Windows.zip) | Optional way to install the Android APK from a PC |
| [Release notes and checksums](https://github.com/Daronely/jx-connect/releases/tag/v0.19.0) | Verify your download before installation |

## Pair once

1. Install Lite on Android. Allow SMS reading and start sharing. Choose the shared router or Android hotspot. For a hotspot, enter the **Router** address from the iPhone’s Wi-Fi details.
2. On the iPhone, scan **QR 1** with Camera. Check the certificate fingerprint against Android before installing the profile under Settings → General → VPN & Device Management. Enable full trust under General → About → Certificate Trust Settings.
3. Open the [web app](https://jx3.ir/connect/) in Safari and choose Share → Add to Home Screen. Launch it from the icon and scan **QR 2** inside the app. Keep this code private.
4. To remember this iPhone, compare the pairing code and approve it on Android. Open Messages to check the latest conversation. Enable sending separately if you want to reply. Each send requires confirmation and carrier charges can apply.

**Upgrading from 0.18?** Install the signed APK over the existing app and check for updates in the iPhone settings panel. Removing the Android app can erase its local certificate. Safari and the Home Screen app can keep different pairing records.

## What works today

| On the iPhone | What happens on Android |
| --- | --- |
| Messages | Read the latest 200 sent and received SMS records, search conversations and submit replies. MMS and RCS are outside this flow. |
| Calls and contacts | Browse up to 500 calls, dial, edit supported contacts and request answer, decline or hang-up. Cellular audio stays on Android. |
| Live screen | Approve screen sharing, then enable **Touch control** to tap or swipe. Optional gestures need Android 14+, full-display capture and Accessibility access. |
| Gallery and files | Browse media, preview compatible videos, play supported music and download shared files up to 64 MiB each. Trash support depends on Android permissions and the media index. |
| Clipboard | Share text and selected files. Android can read the last eligible text when JX regains focus. |
| Device and notifications | Check battery status, find the phone, adjust supported sound controls and view notifications from authorized apps. |

The [roadmap](future.md) tracks the proposed Rust desktop app, remote camera and Windows call-audio experiment. The [release history](history.md) separates shipped features from reports on real devices.

## Where the data goes

- The hosted site supplies the interface and updates. The trusted interface talks directly to Android over HTTPS. Session credentials stay in memory. Android keeps the local signing key in its Keystore.
- The first setup page uses HTTP for reachability and certificate distribution. Only trust a matching certificate from your own device. Remove obsolete profiles after replacing it.
- The optional email alert carries no SMS text or sender. [Personal Telegram forwarding](docs/TELEGRAM-FA.md) can send enabled content through Cloudflare and Telegram. Bot chats lack end-to-end encryption. Filters can miss sensitive information.
- Keep the web app open for live updates on iOS 15. Screen capture ends on lock or after a minute without frame requests. You can stop it from the Android notification.

<details>
<summary><strong>Connection troubleshooting</strong></summary>

- If QR 1 is unreachable, check the router address, hotspot, client isolation, sharing state and VPN access to the LAN.
- If QR 1 works but HTTPS fails, verify the full-trust switch and current Android address. Try the direct Android fallback, which shows 50 incoming SMS records.
- If a saved phone stops reconnecting, reopen the same Home Screen installation, check for updates and retry with Android sharing active. Use a fresh pairing QR if the saved identity is gone.
- Report only sanitized error codes. Leave phone numbers, QR images, private URLs, tokens and message content out of issues.

</details>

## Develop and contribute

Use JDK 17, Gradle 8.9, Android SDK 35 and build-tools 34.0.0. Open [android](android/) in Android Studio on Windows, Linux or macOS. From the repository root run the following checks.

```sh
node protocol/tests/inbox-web.cjs
node protocol/tests/relay.mjs
gradle -p android :lite:testDebugUnitTest :lite:assembleDebug :app:testDebugUnitTest :app:assembleDebug
```

For the [hosted UI suite](protocol/tests/hosted.py), install Python, Playwright, cryptography and Chromium on PATH. Run `python protocol/tests/hosted.py`. The suite uses synthetic data. Keep debug builds separate from signed installations.

| Area | Start here |
| --- | --- |
| Shipping Android host | [Lite](android/lite/) · [Shared HTTPS server](android/app/src/main/java/org/jxconnect/InboxHost.kt) |
| iPhone web app | [Web client](web/) · [Local pairing](web/pairing.js) · [Phone tools](web/phone.js) |
| Separate native prototypes | [Compose](android/app/) · [SwiftUI](ios/) · [TCP protocol](protocol/README.md) · [iOS signing](docs/INSTALL-IOS.md) |
| Research and maintenance | [Platform limits](docs/PLATFORM.md) · [Call research](docs/CALLS-FA.md) · [Original plan](docs/PLAN.md) · [Handoff](docs/HANDOFF.md) |

Read the [contribution guide](CONTRIBUTING.md), pick an item from [future.md](future.md), review [AGENTS.md](AGENTS.md), and open a focused pull request with reproduction steps and test results. Identify what you checked on real devices separately from simulated behavior.

## License

The [JX Connect License 1.0](LICENSE) permits use, modification, collaboration and redistribution with attribution. It prohibits publishing the same or superficially changed app under another brand as your own product. This is a custom source-available license. [Third-party components](THIRD_PARTY.md) keep their own licenses.
