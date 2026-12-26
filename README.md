# JX Connect

[0.19 setup in Persian](docs/SMS-FA.md) · [Android and Windows downloads](https://github.com/Daronely/jx-connect/releases/tag/v0.19.0) · [Optional Worker](relay/worker.mjs)

Lite 0.19 adds an Android permissions dashboard, persistent shared storage by opt-in, contact editing, 500 recent calls, foreground text clipboard sync and optional remote touch during full-display projection on Android 14+. See the Persian guide for setup and limitations. Gesture access requires the user to enable Accessibility and approve Android screen sharing. No USB debugging is used at runtime.

Lite 0.18 introduced optional remote call controls (audio stays on Android), contact pictures, video posters and remote trash. For direct trash, opt in on Android and grant special access. Android may still require a system prompt. A separate, session-only action exposes shared storage for read-only browsing with downloads up to 64 MiB. Use the folder picker for narrower access. No root or custom ROM required.

Lite 0.16 introduced SIM selection, a folder browser, shared text autosave and local verification-code copying. It retains confirmed Android calls, screen preview, selected-file download, text exchange and quick controls. Cellular audio stays on Android.

Lite hosts the inbox in a visible foreground service. The paired phone panel offers device status, optional audio controls, recent calls and active notifications. Separate opt-ins can forward SMS and notification text via Cloudflare and Telegram. Bot chats lack end-to-end encryption and filtering can miss sensitive content. See [privacy and setup](docs/TELEGRAM-FA.md). Outgoing Telegram replies require explicit confirmation.

[Install the iPhone web app](https://jx3.ir/connect/) · [Android APK](https://github.com/Daronely/jx-connect/releases/latest) · [Setup in Persian](docs/SMS-FA.md)

The [0.6.0 web interface](docs/SMS-FA.md) works with Android 0.5. It adds a conversation view, contact and keypad sheet, and local connection diagnostics. [Call and Telegram feasibility](docs/CALLS-FA.md) is research only.

Android 0.5 adds an opt-in remembered iPhone, local reconnection, PWA update checks and a contact picker. [Windows update](https://github.com/Daronely/jx-connect/releases/download/v0.5.0/JX-Setup-0.5-Windows.zip) · [Android APK](https://github.com/Daronely/jx-connect/releases/download/v0.5.0/JX-SMS-Inbox-0.5.apk)

## SMS inbox

Use the signed Lite release on the Android phone with a SIM. Keep v0.4 installed during the update. A CI debug APK can have a different signer. Start sharing on the same Wi-Fi or the Android hotspot. Use the iPhone Home Screen app for pairing. Safari and standalone storage can be separate. The hosted app reads the latest 200 received and sent SMS records over the LAN. The direct fallback shows 50 incoming SMS. MMS and RCS are outside this flow. Sending requires a separate Android opt-in and confirmation before each submission. Carrier charges apply.

The first QR serves only the public CA certificate over HTTP. Compare the certificate's SHA-256 fingerprint on the two screens before trusting it, or transfer the exported certificate through a trusted channel. The second QR contains a session credential in the URL fragment. Safari removes the fragment and sends the credential over HTTPS. Stopping the Android host invalidates the link. The CA signing key resides in Android Keystore. Clear app data or reinstallation requires installing a new certificate.

## Build

Open `android/` in Android Studio with JDK 17 and Android SDK 35, or run `gradle -p android :app:assembleDebug` with Gradle 8.9. Windows can build and install this Android app. The Safari inbox does not require Xcode, TestFlight, signing an iOS binary, or a SIM in the iPhone. Android installer policy can restrict the READ_SMS permission.

## Layout

- `android/`: Kotlin, Compose, TCP listener, QR display
- `ios/`: SwiftUI, CryptoKit, QR scanner, TCP client
- `protocol/`: versioned framing and message schema
- `docs/`: implementation plan, platform limits, future modules
- `.github/workflows/`: Android and iOS build jobs

See [protocol](protocol/README.md), [plan](docs/PLAN.md), [iPhone installation](docs/INSTALL-IOS.md), and [platform limits](docs/PLATFORM.md).

## iPhone browser support

The SMS inbox runs as a foreground page served by the Android host. Keep Safari open to see updates. The separate SwiftUI prototype uses the TCP pairing protocol for its own features.
