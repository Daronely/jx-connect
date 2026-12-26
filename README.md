<p align="center"><strong>English</strong>　·　<a href="README.fa.md">فارسی</a>　·　<a href="README.ru.md">Русский</a></p>

![JX Connect — Android and iPhone on one local network](docs/images/banner-en.webp)

<p align="center"><a href="https://github.com/Daronely/jx-connect/releases/download/v0.21.0/JX-SMS-Inbox-0.21.apk"><strong>Download Android Lite</strong></a>　·　<a href="https://jx3.ir/connect/"><strong>Open on iPhone</strong></a>　·　<a href="docs/RELEASES.md">Releases</a>　·　<a href="https://github.com/Daronely/jx-connect/issues/new?template=idea.yml">Suggest an idea</a></p>

# JX Connect

Leave the SIM in your Android phone. When a text arrives, open JX Connect on your iPhone, read the conversation and reply through that same SIM. Both phones can use your home Wi-Fi or the Android hotspot. You can also pick a photo, copy a link or check a missed call without switching phones.

The Android phone runs a local HTTPS server. The iPhone uses an installable web app in Safari. No root, jailbreak, iPhone SIM or Apple developer account is required. The interface supports English and Persian.

![Local transfer animation — a message and photo reach iPhone, a reply returns to Android](docs/images/transfer.svg)

## Connect your phones

| Get the software | Where it runs |
| --- | --- |
| [Android Lite 0.21](https://github.com/Daronely/jx-connect/releases/download/v0.21.0/JX-SMS-Inbox-0.21.apk) | Signed APK for the phone with the SIM. [Check the SHA-256 digest](docs/RELEASES.md). |
| [iPhone web app 0.21.0](https://jx3.ir/connect/) | Open in Safari. Add to the Home Screen for a separate app window. |
| [Windows USB installer](https://github.com/Daronely/jx-connect/releases/download/v0.21.0/JX-Setup-0.21-Windows.zip) | Optional utility for installing the APK from a PC. Disable USB debugging afterwards. |
| [JX-Setup.exe](https://github.com/Daronely/jx-connect/releases/download/v0.21.0/JX-Setup.exe) | Windows x64 · Android + Windows |
| [JX-Connect.exe](https://github.com/Daronely/jx-connect/releases/download/v0.21.0/JX-Connect.exe) | Rust · WebView2 · [Setup](docs/RELEASES.md) |

1. **Start sharing.** Install Lite on Android, grant SMS read access and start sharing. Connect both phones to one network. For a hotspot, enter the **Router** address shown in the iPhone’s Wi-Fi details.
2. **Verify your Android phone.** Scan **QR 1** with the iPhone Camera. The initial setup page uses HTTP. Compare the certificate fingerprint with the value displayed on Android. Stop if they differ. Install the matching profile under Settings → General → VPN & Device Management. Enable trust under General → About → Certificate Trust Settings.
3. **Pair privately.** Open [JX Connect](https://jx3.ir/connect/) in Safari. Choose Share → Add to Home Screen. Launch it from that icon and scan **QR 2** inside the app. Keep this QR private. To remember this iPhone, compare the pairing code on both devices and approve on Android.
4. **Try Messages.** Open an existing conversation. To reply, enable SMS sending separately on Android, select a SIM if prompted and confirm the message. Carrier charges can apply to messages and calls.

> Install Lite 0.21 over 0.20, then check for updates in the existing iPhone app. Keep app data and the certificate. Setup bundles Lite and the Windows client. Start sharing on Android, select Connect Windows, then use USB pairing. Open Laptop on both devices to send text or share a screen over a local WebRTC connection.

## A look inside

![Web app with sample data — Control Center, device status and shared files](docs/images/screens.webp)

| On your iPhone | What you can do with permission |
| --- | --- |
| Messages | Search the latest 200 sent and received SMS records. Hold a bubble to copy it or hide it in this view. MMS and RCS are outside this inbox. |
| Calls and contacts | Browse up to 500 calls, dial and edit supported contacts. Answer, decline and hang-up depend on Android support. **Call audio stays on Android.** |
| Screen sharing | Approve a session on Android. For taps and swipes, use Android 14+, full-display capture, Accessibility permission and the Touch control switch. Stop from the Android notification. |
| Photos and files | Browse visible thumbnails, zoom, preview compatible videos, identify FLAC tracks and download shared files up to 64 MiB each. Playback depends on the browser. Moving eligible media to trash requires separate permission. |
| Clipboard | Share text and selected files. Android can read the latest eligible copied text when JX regains focus. |
| Device and alerts | Check battery and storage, find the phone, adjust supported sound controls and view notifications from selected apps. |

<details>
<summary><b>Preview the connection animation and troubleshoot pairing</b></summary>

<p align="center"><img src="docs/images/connection.gif" width="300" alt="Four blue glass cubes settling into place while connecting"></p>

A saved connection gets up to ten seconds before the app offers retry and a new QR scan. Confirm that sharing is on and the phones can reach each other. Guest Wi-Fi isolation and VPN settings can block local access. If the Android address changed, try the new private IP. Recheck certificate trust if Safari shows a warning. The direct Android inbox provides a fallback with 50 incoming texts.

Safari and the Home Screen app can hold different pairing records. Use the same icon each time. Remove obsolete certificate profiles when replacing a phone.

</details>

## Privacy and practical limits

The hosted site delivers the interface and its updates. The interface connects directly to the paired Android phone over HTTPS. Keep pairing codes secret. Session tokens stay in memory. A remembered browser signs a fresh challenge to reconnect. Review permissions on Android and revoke old pairings there.

Optional email alerts omit the sender and message text. [Telegram forwarding](docs/TELEGRAM-FA.md) sends selected content through Cloudflare and Telegram. Bot chats lack end-to-end encryption and filters can miss sensitive information.

On iOS 15, keep JX open for live updates. Screen sharing ends on lock or after a minute without frame requests. A target device is the iPhone 7 running iOS 15.8.8. See [device reports](history.md) for tested features. The screenshots above use synthetic data.

## Next up · Windows, Android and iPhone

![Concept art for a planned Windows companion between Android and iPhone](docs/images/vision.webp)

The Rust client opens the responsive Android dashboard in WebView2 with its own pairing key. The illustration shows future laptop sharing. Carrier audio stays on Android.

- **From iPhone** — choose between Android and a shared PC window. Explore consent-based PC control, camera preview and a remote Android shutter.
- **From Windows** — bring across Android messages, photos, files and notifications. Exchange clipboard text with the active iPhone web app within iOS permissions.
- **Call audio research** — first test both sides of a real cellular call via Bluetooth HFP on Windows. A local WebRTC bridge to iPhone depends on that hardware test. There is no release date.

[Full roadmap](future.md) · [Call research](docs/CALLS-FA.md) · [Share a workflow you’d like to see](https://github.com/Daronely/jx-connect/issues/new?template=idea.yml)

## Build and contribute

Start with [Android Lite](android/lite/), the [HTTPS host](android/app/src/main/java/org/jxconnect/InboxHost.kt) or the [web client](web/). The [SwiftUI client](ios/), [Compose client](android/app/) and [TCP protocol](protocol/README.md) are separate prototypes.

Use JDK 17, Gradle 8.9, Android SDK 35 and build-tools 34.0.0. The browser suite needs Python, Playwright, cryptography and Chromium on PATH. From the repository root run

```sh
node protocol/tests/inbox-web.cjs
node protocol/tests/relay.mjs
python protocol/tests/hosted.py
gradle -p android :lite:testDebugUnitTest :lite:assembleDebug :app:testDebugUnitTest :app:assembleDebug
```

[Report a bug](https://github.com/Daronely/jx-connect/issues/new?template=bug.yml) · [Contributing](CONTRIBUTING.md) · [Development notes](AGENTS.md) · [Handoff](docs/HANDOFF.md) · [Platform limits](docs/PLATFORM.md)

The [JX Connect License 1.0](LICENSE) permits use, modification, collaboration and redistribution with attribution. It prohibits passing off the same or superficially modified app under a new brand. This is a custom source-available license. [Third-party notices](THIRD_PARTY.md) apply separately.
