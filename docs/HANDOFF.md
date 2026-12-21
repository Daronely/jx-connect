# Project handoff

The Android phone with the SIM hosts a read-only inbox. The receiver is an iPhone 7 running iOS 15.8.8 without a SIM. The user prioritized a simple way to view incoming SMS in Safari over a signed iOS app. No cloud backend is part of this flow.

## Main entry points

| File | Role |
| --- | --- |
| `android/lite/src/main/java/org/jxconnect/SmsInboxActivity.java` | Standalone Android app. Requests SMS permission and shows the certificate and inbox QR codes. |
| `android/app/src/main/java/org/jxconnect/InboxActivity.kt` | Compose launcher for the Android app variant. |
| `android/app/src/main/java/org/jxconnect/InboxHost.kt` | Hosts the certificate download and HTTPS inbox on Wi-Fi. Reads the 50 newest incoming records from Android's SMS provider. |
| `android/app/src/main/java/org/jxconnect/InboxIdentity.kt` | Keeps the signing key in Android Keystore and issues a TLS leaf for the current local IP. |
| `android/app/src/main/assets/inbox.html` | Safari UI. Refreshes every five seconds and renders message contents as text. |
| `ios/JXConnect/`, `protocol/` | Earlier native pairing prototype and protocol, independent of the web inbox. |

First trust the public certificate on iOS after verifying its fingerprint or transferring it over a trusted channel. The certificate download listener serves the public certificate only. The second QR contains a session credential in a URL fragment. The page removes the fragment and sends the credential in the Authorization header over HTTPS. Stopping sharing stops both listeners and invalidates that inbox link.

## Build and verification

Use JDK 17, Android SDK 35, and Gradle 8.9 from the repository root.

```sh
node protocol/tests/inbox-web.cjs
gradle -p android :lite:assembleDebug
gradle -p android :app:testDebugUnitTest :app:assembleDebug
```

The uploaded standalone APK was assembled with Android SDK command line tools. Its APK signature (v2 and v3) and ZIP integrity were verified. The Node test passed for authorized text rendering and rejected access. The full Gradle build and end-to-end testing on a physical Android and the target iPhone were not verified before this handoff. Keep the difference between the uploaded locally signed APK and CI debug signing in mind when upgrading an existing installation.

## Next device test

1. Install the APK and grant Android SMS read access. Installer or OS policy can restrict this permission.
2. Connect both phones to the same Wi-Fi and follow [the Persian setup guide](SMS-FA.md). Verify that iOS accepts the certificate and opens the HTTPS inbox.
3. Confirm an existing incoming SMS appears and a new SMS appears within the refresh interval with Safari open.
4. Stop the Android session and verify the inbox cannot read SMS. Start a new session and verify the old QR does not grant access.
5. Check certificate reuse across sessions and after an IP change.

Current scope is incoming SMS only. Calls, SMS replies, MMS, RCS, internet access from outside the LAN, and notifications while the iPhone is locked are outside this build.
