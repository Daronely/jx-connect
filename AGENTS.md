# Working on JX Connect

## Resume from Lite 0.21 and web 0.21.0

Before editing, check the branch, GitHub release and hosted version. For 0.21 read [release channels](docs/RELEASES.md) and [handoff](docs/HANDOFF.md). Use the same signing identity as 0.19. Run python protocol/tests/desktop.py and python protocol/tests/bridge.py on a LAN-capable Chromium runner. Package both Windows binaries with windows/rust/package.ps1. The explicit Send tap confirms SMS with an inline charge warning. Keep the PC credential separate. The Rust setup and companion are under windows/rust. Verify real hardware independently.
Keep [English](README.md), [Persian](README.fa.md) and [Russian](README.ru.md)
in sync. Product UI languages remain Persian and English. Check animated SVG
fallbacks, localized banner typography and synthetic screenshots on narrow screens.

1. Read [history.md](history.md) for the owner's latest device results, then
   [future.md](future.md) for the prioritized backlog and acceptance checks.
   A backlog entry is a plan. Only implement the scope requested in the active task.
2. When asked to resume the next update, start with the Android launcher icon,
   system bar insets and stale permission indicators. The exact unchecked
   permission is ambiguous. Compare Android grants, saved preferences, live
   service state and UI after returning from Settings before choosing a fix.
3. Preserve the working automatic first frame and optional touch switch.
   The owner confirmed both after approving full-screen capture. Improve
   view-only quality and interactive latency separately. Keep projection consent,
   the approved-session gate, gesture tickets and the visible stop control.
4. The proposed Rust Windows companion is separate from the current USB installer.
   Treat bidirectional carrier audio over Windows as a feasibility test.
   A successful VoIP call does not demonstrate access to SIM audio.
5. For each shipped milestone, update [history.md](history.md), [technical handoff](docs/HANDOFF.md)
   and completed items in [future.md](future.md). Keep Persian setup and README
   links current. Record tests, device reports and deployment state separately.
   Documentation-only work should not trigger a new app version or deployment.
6. Preserve [LICENSE](LICENSE) and [third-party notices](THIRD_PARTY.md).
   This is a custom source-available license. Do not label it MIT or Apache-2.0.

## Navigation preference

Swipe right (finger moves from left to right, increasing clientX) to go back in both Persian and English, including messages, calls, gallery, device and notifications. Never reverse this for RTL. Preserve vertical scrolling, sliders, pinch zoom and draft confirmation.

On startup, hide the partially connected dashboard. Allow up to ten seconds
for a saved peer or a scanned link. Keep retry, QR and IP recovery available.
Test a late response after timeout and a folder beyond row 80. The native
scroller owns vertical movement. Animate feedback on a separate layer.

## Start here

Read [project handoff](docs/HANDOFF.md) and [Persian installation guide](docs/SMS-FA.md).
Check `git status -sb`, the latest commits and the current release before editing.
Older docs describe a read-only inbox. Check the running variant and source before
assuming a feature is missing. Explain changes and device steps to the user in Persian.

The priority is reading incoming Android SMS and optionally replying from Safari
or the Home Screen web app on an iPhone 7 with iOS 15.8.8 and no SIM. Android
holds the SIM and hosts the inbox. Preserve setup without an iOS build, jailbreak,
root or VPN. Keep the SwiftUI client in `ios/` and the earlier TCP protocol separate.
Defer VPN, files, gallery and calls unless the user reopens that scope.

## 0.12 owner-approved changes

Consult the historical 0.12 handoff for these gates. Keep the approved browser and signed-resume gates for phone APIs. The owner requested persistent feature choices for that browser. Clear its grants on forget, keep session credentials ephemeral, and check runtime permissions. Lite supports optional recent calls, audio controls and active notifications from selected apps or an explicitly enabled all-apps mode. Never auto-grant listener access. Telegram text mirroring is an explicit exception to the older privacy defaults below, only when separately enabled for the paired personal bot. Keep filtering, confirmation and email privacy intact. Never put real payloads into tests or logs. Run the Lite unit suite and node protocol/tests/relay.mjs too.

## 0.5 changes

Read the 0.5 section of docs/HANDOFF.md before using the older baseline below. Preserve
InboxPairing.kt, LocalDiscovery.java, the per-session permission gates, and web/pairing.js.
Do not store raw QR or bearer values. Test 200-record hosted history separately from
the direct fallback. Run python protocol/tests/hosted.py for Chromium with synthetic data.
Keep sw.js, update.js, version.json and index.html versions synchronized. The owner
reported a successful real SMS send on 0.4. Recheck new versions separately.

## Historical 0.4 baseline

- The user reported a successful connection over the Android 16 phone's hotspot
  after enabling certificate trust on the iPhone. They also received an email alert.
  This does not establish real SMS reply delivery or unattended operation.
- Release [v0.4.0](https://github.com/Daronely/jx-connect/releases/tag/v0.4.0)
  ships `JX-SMS-Inbox-0.4.apk` and `JX-Setup-0.4-Windows.zip`.
  [Android 16 emulator run](https://github.com/Daronely/jx-connect/actions/runs/50892995735)
  covers pairing and inbox access. Check newer runs when working on later versions.
- Preserve the working installation. Clearing Android app data or uninstalling can
  lose the local CA and alert setup. Try a compatible signed update first.

## Code map

| Change | Start here |
| --- | --- |
| Standalone APK, permissions, QR and sharing controls | `android/lite/src/main/java/org/jxconnect/SmsInboxActivity.java` and sibling `HotspotAddress.java` |
| Screen preview and optional gestures | Lite `MirrorService.java`, `ScreenConsent.java`, `RemoteTouch.java`, `web/phone.js` |
| Calls, contact writes and file browsing | Lite `PhoneActions.java`, `CallLines.java`, `ContactBook.java`, `SharedTree.java`, `LocalTools.java` |
| Compose launcher | `android/app/src/main/java/org/jxconnect/InboxActivity.kt` |
| Shared Android HTTPS server and certificate | `android/app/src/main/java/org/jxconnect/InboxHost.kt` and sibling `InboxIdentity.kt` |
| Direct read-only Safari fallback | `android/app/src/main/assets/inbox.html` |
| Hosted client | `web/index.html`, `app.js`, `style.css`, `app.webmanifest`, `sw.js` under `web/` |
| Generic email alerts | Lite `AlertReceiver.java`, `web/alert.php`, `web/mail.html` |
| Windows USB installation | `windows/JX-Update.cmd` and `.github/workflows/windows-installer.yml` |

Both Android launchers share files in `android/app/src/main`. Change the shared
implementation once and build both variants. Check Lite separately for UI changes.

## Pairing and diagnosis

1. Grant READ_SMS and keep the sharing activity alive. For «هات‌اسپات همین گوشی»
   use the **Router** address from iPhone Settings → Wi-Fi → ⓘ, never the iPhone's
   own IP. On a shared router choose «وای‌فای مشترک با مودم». Check LAN routing,
   client isolation and VPN LAN access before changing certificates.
2. Open QR 1 in Safari using the native Camera if web scanning fails. HTTP
   `/check` tests reachability and `/jx.mobileconfig` distributes the public CA.
   If unreachable, check address, port and sharing state first. Compare the CA
   SHA-256 fingerprint with Android before trusting it. Install in General →
   VPN & Device Management, then enable full trust in General → About →
   Certificate Trust Settings. Remove obsolete profiles after replacing the CA.
3. Scan the current QR 2. It carries a private local URL in the fragment of
   `https://jx3.ir/connect/`. The hosted client contacts Android directly over
   HTTPS. Restarting sharing changes session credentials and can change the port.
   Try signed resume from the same saved browser first. Rescan QR 2 only when
   pairing is needed. A new session alone does not require reinstalling the CA.
4. For connection failures test the direct Android inbox. If it works, inspect
   hosted client version, origin, preflight and Safari behavior. Otherwise check
   reachability, full trust and certificate IP SAN. HTTP 403 suggests stale or
   missing authorization. HTTP 503 can indicate SMS provider or permission failure.
   Request only sanitized error codes, never QR images or private URLs.

## Privacy and behavior to preserve

- Keep private keys in Android Keystore and bearer tokens scoped to one sharing
  session. Strip pairing fragments promptly and clear session state on disconnect.
  Keep HTTP limited to public setup. Preserve TLS validation and the exact hosted
  origin `https://jx3.ir` for CORS. Authorization is still required.
- GET `/inbox` serves up to 50 recent messages. Check refresh around five seconds.
  Keep message text, numbers, QR payloads and tokens out of logs, caches, analytics,
  crash reports, Git, screenshots and external services. Use synthetic fixtures
  and render SMS as plain text. Never commit or echo credentials from chat.
- POST `/reply` requires explicit Android session opt-in, SEND_SMS and confirmation
  in the web UI. Verify the original SMS ID and sender on Android. Preserve the
  optional plus and 8–15 digits, 420-character limit, nonce replay check, five-second
  throttle and 100-request session cap. Never retry automatically after a timeout.
  Submission to Android does not prove carrier delivery. Real SMS can cost money.
- Alerts are independent of active inbox sharing. RECEIVE_SMS is optional. Send
  only a bodyless authenticated HTTPS alert to `/connect/alert.php`. Never include
  sender, message or OTP. Keep the token hash and recipient in `jx-alert-private.json`
  outside the web root, two directories above the PHP file. Use the existing
  no-reply@jx3.ir sender. Account for the 60-second limit and no offline retry.
  Do not trigger live SMS or email tests without explicit authorization.
- iOS 15 cannot receive Home Screen Web Push (requires iOS 16.4+). Do not promise
  continuous background polling. Preserve RTL Persian, dark mode, safe areas,
  375 × 667 layout, and installation guidance hidden in standalone mode.
  Keep QR decoding local using the bundled jsQR and retain its license.

## Verification

Use JDK 17, Gradle 8.9, Android SDK 35 and build-tools 34.0.0 as in
`.github/workflows/android.yml`. Run from the repository root.

```sh
node protocol/tests/inbox-web.cjs
node protocol/tests/relay.mjs
python protocol/tests/hosted.py
gradle -p android :lite:testDebugUnitTest :lite:assembleDebug
gradle -p android :app:testDebugUnitTest :app:assembleDebug
git diff --check
```

- The Node test exercises authorized and denied rendering in the direct fallback.
  Test hosted UI separately with synthetic responses, expired sessions, failed
  fetches, cancellation and duplicate submissions. Check Safari 15 compatibility.
- For Android integration see `.github/workflows/install.yml` and
  `protocol/tests/android-lan.py`. Check which APK the workflow downloads before
  claiming coverage. It uses adb, Pillow and zxingcpp to exercise both QR codes,
  CA download, TLS, CORS and authorized inbox access on an emulator.
- Report local commands, CI results and physical-device observations separately.
  On real hardware check hotspot pairing, refresh, disconnect, rejection of the
  old session and reconnect. Identify untested paths and blockers explicitly.

## Publishing and handoff

- A Git push and a live website deployment are separate operations. For authorized
  web releases bump the shell cache version in `web/sw.js`, deploy the contents of
  `web/` including `.htaccess` to `public_html/connect/`, and verify both a fresh
  Safari load and an existing installed PWA after service worker activation.
  Preserve private configuration and unrelated host files.
- For APK releases check Lite versionCode and versionName in the Gradle file and
  manifest. Compare old and new signing certificates with
  `apksigner verify --print-certs`. CI debug keys may differ. Never promise
  in-place upgrades without matching signatures. Keep signing keys outside Git.
- Update release filenames, hashes and URLs in the Windows installer and relevant
  workflows. Package the APK and CRLF command file at ZIP root. Verify downloaded
  asset checksums, installation and upgrade paths. Ask only for a sanitized
  Failure line from JX-result.txt. Remind users to disable USB debugging afterward.
- Before handing off, record the commit, released APK, deployed web version,
  verified behavior and remaining checks. Keep setup docs in sync with behavior.
