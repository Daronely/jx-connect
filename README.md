# JX Connect

[Install the iPhone web app](https://jx3.ir/connect/) · [Android APK](https://github.com/Daronely/jx-connect/releases/latest) · [Setup in Persian](docs/SMS-FA.md)

Version 0.2 adds a hosted Persian web app, local QR pairing, conversation search and opt-in generic email alerts in the lite Android app. See [the handoff](docs/HANDOFF.md) for deployment.

**Android SMS inbox for iPhone Safari** is now the Android launcher. See the [Persian setup guide](docs/SMS-FA.md). The older native pairing prototype is described below.

Local, encrypted Android–iPhone companion prototype. Phase 1 uses an Android listener and an iOS QR scanner on the same Wi-Fi network. No account, server, SIM, jailbreak, or root is needed.

## SMS inbox

Install [**JX-SMS-Inbox.apk**](../../releases/latest) on Android. The standalone Android module is `android/lite`. The **JX-SMS-Inbox** workflow artifact contains its Gradle debug build. Open the app on the phone with the SIM, grant SMS read access, and start sharing on Wi-Fi. On the iPhone, install the Android host's public certificate once, then scan the private inbox QR in Camera. Safari displays the 50 newest incoming SMS messages and refreshes every five seconds while open. The app reads the SMS provider, including notifications-disabled messages. MMS, RCS and sent messages are outside this inbox.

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
