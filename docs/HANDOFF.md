# Project handoff

## Web 0.21.1 • mobile stability

Keep Lite 0.21 and existing credentials. Normal mobile startup skips the bridge before registering timers or handlers. The bridge regression test explicitly selects laptop mode. Keep Windows work paused. Preserve immediate rejection on 403, bounded read retries, single-shot camera commands and Android consent. On physical hardware test folder pagination during loss, notification refresh, camera approval and one saved photo. Avoid reinstalling either app.

Deployed 0.21.1 and compared 15 live files. Tested synthetic Chromium/WebKit, Chromium worker upgrade from 0.21.0, offline reload, production WebKit online reopen, desktop regression, mocked Node relay and inbox, and offline Gradle debug tests/builds. No native release.

## 0.21 • installer, paired devices and LAN session

The user reported the generic Android-only failure on 0.20.1. The cause on that PC is unconfirmed. Use windows/rust/package.ps1 with the verified signed APK in an x64 MSVC build environment. A plain cargo build lacks bundled files. Update the version assertion and digest for the next release. The Rust binary uses compiled-in payloads and phase errors. Do not assume the USB fixture tests physical drivers. Test the USB-only retry and CurrentUser trust dialog with one real phone. The exported provider requires DUMP and checks shell UID, a saved phone and a valid invitation or saved PC. It exports public CA and IP only. Keep the comparison, native trust prompt and independent signed PC identity.

The Windows desktop app discovers Android HTTPS services with mDNS. Manual IP remains available. web/bridge.js posts ephemeral SDP to /screen-link on the existing Android TLS server. Only the approved PC offers and only the approved phone answers. Phone and PC must share a host. Connect via WebRTC with no STUN/TURN or relay. A restricted browser with no ICE candidates shows a network error. Test via protocol/tests/bridge.py on a runner allowing local WebRTC. Neither Android nor a remote server receives the screen frames. Display capture starts from the Windows picker. Media controls are a small allowlist with a second native approval. No general input injection.

The [Windows notification listener](https://learn.microsoft.com/windows/apps/develop/notifications/app-notifications/notification-listener) needs a declared capability. windows/msix/build.ps1 validates a package and optionally signs with an existing developer certificate. It never creates a trusted root. The ordinary installer has no MSIX identity. RequestAccess and an opt-in snapshot of 30 toasts are experimental. Do not claim continuous forwarding, replies or notification permission on an unpackaged PC.

[Microsoft HFP documentation](https://learn.microsoft.com/windows-hardware/drivers/bluetooth/bluetooth-classic-audio) and [PhoneCall](https://learn.microsoft.com/uwp/api/windows.applicationmodel.calls.phonecall) describe audio profiles and routing. A selected endpoint alone does not provide both carrier audio directions to an app. Test real HFP downlink and return mic independently before designing any relay. No physical HFP result yet.

## Historical backlog after distribution 0.20.1

Start with the [owner report](../history.md) and [ordered acceptance checks](../future.md#next-windows). The Android-only setup path opens but returns the generic failure. No root cause is established. Trace the phase across `windows/rust/setup.html`, `src/bin/JX-Setup.rs` under the same directory and `install.ps1`. Return sanitized stage codes. Verify a real cable upgrade and compare with the accepted ZIP/CMD fallback. Opening the UI in CI does not exercise USB installation.

Keep client installation independent from Android setup. Plan USB-assisted certificate enrollment and LAN discovery, then a desktop-specific Android client and a separately permissioned Windows host. iPhone needs a single two-device header and device-specific controls. Carrier audio depends on proving bidirectional HFP access first. This entry records plans only.

## Lite 20, web 0.20.0, Rust desktop preview

Use the **v0.20.1 distribution**. The installer from [run 51941032741](https://github.com/Daronely/jx-connect/actions/runs/51941032741) supersedes the first installer, whose navigation guard could block NavigateToString. The Windows runner launches the actual installer and checks the embedded button before packaging. Keep the 0.20.0 client and APK unchanged. Emulator 51940482538 passed on the release APK including PC enrollment and revocation and screen-off HTTP over TLS. Production site 0.20.0 matched 14 local files, fresh Chromium and cached offline load passed, WebKit online restart passed.

The signed APK has the same certificate as 19. The two Rust MSVC builds are from e6e93c8, Actions run 51939410566. Run cargo build --release --locked in windows/rust on Windows. The GNU cross build needs WebView2Loader.dll and is excluded from releases. Use the MSVC artifacts. The companion loads the hosted PWA with its own WebView2 profile and no native script interface. Setup only accepts fixed install modes. Keep the GitHub asset names stable and require SHA-256 metadata.

Invite a PC for 120 seconds after the phone is saved. /pc-offer, /pc-challenge and /pc-resume use independent SPKI storage, challenges and a session bearer. Both share feature grants and server-side browsing state. Concurrent navigation may invalidate a previous selection. Test revocation and two active clients. The foreground camera requires tapping the Android notification. Stopping and screen locking should close it. Never synthesize projection consent. Check device-specific TelecomManager behavior with both SIMs. An explicit Send tap with the inline tariff notice now confirms SMS. Do not add send-on-enter or automatic retries.

Local tests include protocol/tests/desktop.py, hosted.py on Chromium and WebKit, both Gradle variants, direct inbox and relay. Verify real phone audio, camera rotation, screen interaction, Windows USB and WebView2 LAN permission separately. No cellular audio relay is implemented. First verify real HFP downlink and uplink are available to a third-party app before attempting a WebRTC bridge.

## Web 0.19.2 · local loading states

The link animation uses the app wallpaper. Wi-Fi remains a standalone glyph in both connection states. Each local indicator waits 220 ms, respects reduced motion and releases only its own pending state. Calls coalesce overlapping polls per panel visit. The hosted suite delays two history requests, leaves and reopens Calls, then releases the older response first. Verify on a paired iPhone with slow Wi-Fi. The signed Android host stays at 0.19.

## Web 0.19.1 with the signed Lite 0.19 host

This web-only patch targets [the hosted PWA](https://jx3.ir/connect/). Check the [live version](https://jx3.ir/connect/version.json) independently of GitHub. The [download guide](RELEASES.md) identifies the existing APK and installer.

The first link attempt has a single ten-second deadline across retries. Timeout invalidates the active request, preserves pairing and offers retry, address repair or QR. Explicit revocation takes precedence. Fresh installs keep their setup flow. A service worker update waits for an active paired session to finish before automatically reloading. A manual repair still observes the draft and pairing guards.

The top-edge reflection is passive, and the backdrop filter belongs to the overlay. File navigation serializes Android directory changes and restores the visible parent page before replacing the list. Lite 0.19 normally supplies a filename. The client also accepts audio MIME metadata if supplied. Playback depends on the device codec.

Chromium and Playwright WebKit passed the synthetic hosted suite, including late responses, offline status, successful clipboard writes, disabled audio rows, parent scroll after the first 80 rows and signed resume. The Node fallback and relay checks passed. Recheck on iOS 15.8.8 with a paired Android phone, including edge drags, real audio files, long-message holds, keyboard and hardware connectivity. No new APK, carrier-audio bridge or desktop client ships in this update.

## Post-0.19 field report and next work

No runtime changes in this documentation update. [History](../history.md)
records successful automatic preview after Android consent and successful
touch after enabling the iPhone switch. The Android checkmark mismatch needs
diagnosis. [Next work](../future.md) covers Android polish first, then screen
modes, the camera shutter, calls, contacts, files, clipboard and the proposed
Rust Windows client. Treat Windows carrier audio as unverified. The owner
confirmed folder browsing and gallery trash on 0.18. The signed 0.18 → 0.19
upgrade passed [Android 16 CI](https://github.com/Daronely/jx-connect/actions/runs/51916787576).

## Lite 0.19 (19) and hosted 0.19.0

Base b645990. Owner confirmed folder browsing and gallery trash on 0.18. The 0.19 APK uses the same signer. Verify upgrade, QR and signed resume via Android 16 CI. Never infer physical gesture, projection, clipboard, contact mutation or call behavior from mock tests.

- The top Android batch action requests normal runtime grants. Notification listener, special file access, contact writing and accessibility are distinct. RemoteTouch only dispatches a gesture with a recent frame ticket, an approved session, a matching full-display capture size (API 34+) and unlocked screen. No window content retrieval. Lock, idle timeout and Stop end capture. Keep projection consent. See https://developer.android.com/media/grow/media-projection and https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#dispatchGesture(android.accessibilityservice.GestureDescription,android.accessibilityservice.AccessibilityService.GestureResultCallback,android.os.Handler) .
- ContactBook pages 60 contacts per directory query. Session keys bind single raw contacts and a version assertion protects writes. Test synced and read-only providers with disposable fixtures. Portrait uploads use 320px JPEG. Only approved tools requests allow up to 96 KiB. Other request limits stay unchanged.
- SharedTree resumes primary shared storage by opt-in with fresh IDs. Only indexed files can be trashed. No permanent deletion fallback. SAF remains read-only. Clipboard sampling requires focus, a connected approved phone, opt-in and text under the limit. No background clipboard capture.
- Verify device controls on a physical iPhone 7. Test screen prompt → first frame, portrait and landscape touch alignment, settings sliders, home edge flings, cold launcher, nested folders, long filenames and cancel/stop paths. Carrier audio stays on Android. No native Swift or Worker change.

## Lite 0.18 (18) and hosted 0.18.0

Based on c9e84cd. Use the 0.16 signing identity. Upgrade without clearing storage. The signed web session is still required for phone tools. No credentials or personal test data belong in this repo.

- GET /gallery?offset=0&details=1 returns id/video/trash records. Older clients keep string IDs. The web viewer reuses the grid blob as a poster, loads the full original to play, and releases URLs on close. No transcoding. Contact photo thumbnails via /portrait require approved contact access. The app keeps photo blobs out of persistent storage.
- POST /tools trash takes one issued media ID. A separate Android remoteTrash preference allows an IS_TRASHED update with broad storage or media management access. MANAGE_MEDIA alone does not imply write access. Fallback uses MediaStore.createTrashRequest via an activity or notification, with a 90-second request ID for polling. Never hard-delete. Check physical OEM behavior. See https://developer.android.com/training/data-storage/shared/media and https://developer.android.com/training/data-storage/manage-all-files .
- All-files permission is broad and persists in Android. It does not enable remote browsing by itself. SharedTree requires explicit session sharing, restricts paths to primary shared storage, excludes Android/data and obb, and retains page IDs until navigation. SAF remains available. File size limit 64 MiB. Clipboard lists selected files and uses browser sharing when available.
- GET /call reports off, idle, ringing or active (off-hook includes dialing). A token only appears with callControl enabled and permission. POST /tools callControl checks state and rotates the token. Android TelecomManager answer/end APIs are deprecated and device-dependent. Test on a single non-emergency call. No support promised for concurrent calls, call waiting, audio relay or background iOS polling.
- Run both hosted browser suites, Android LAN CI and the tests listed in AGENTS.md. Verify on-device dark cold launch, contact photos, reachability, gallery trash/restore with disposable media, videos, file permission revocation and calls separately. Release outcomes are tracked in the private handoff.

## Hosted 0.17.3 with Lite 0.16

Keep root scrolling locked in the inbox and scroll within native panels. Ignore bounce offsets, never rewrite the message position for a viewport scroll, and guard outward edge drags on older Safari. Check tall bubbles, both boundaries, glass sliders and the SIM sheet after keyboard dismissal on a real iPhone.

## Hosted 0.17.2 with Lite 0.16

Chat follows visual viewport resizing and panning together. Keep the compact composer, reading position and draft when the keyboard opens. Hosted tests simulate iOS viewport offsets and keyboard heights. Verify the native keyboard on an iPhone separately.

## Hosted 0.17.1 with Lite 0.16 (16)

Based on 6ef4a27. This is a hosted UI patch. No Android install, signing, pairing or protocol changes. Keep the six specification icons physically left of their labels in both locales. Sound modes use a checkmark and color. Mode and volume feedback must reflect the Android response. The transparent native ranges support keyboard and accessibility. The surrounding track handles a horizontal drag and allows vertical panning. A failed write restores the last confirmed reading until the next poll. Leaving the panel invalidates outstanding audio work and clears errors.

Keep the wide layout wallpaper fixed to the viewport to avoid RTL horizontal overflow. The hosted Chromium and WebKit suite includes mode changes, denied permissions, failed and stale requests, range keyboard focus and small screen layout. Verify real device volume policies, haptics, VoiceOver and Safari 15 touch behavior on hardware.

## Hosted 0.17.0 with Lite 0.16 (16)

Web changes on top of 200eef1. Keep Lite 0.16 and the existing pairing, permissions, limits, call tickets and confirmation flow. The SVG download button is shared by folder entries and individual files. The success mark means a complete response was handed to the browser. iOS controls the final save. The gallery samples the decoded image locally for a soft backdrop while it is open.

Keep vertical pans native when a gesture starts on a shortcut or dial key. Swipe right to go back in either language. Horizontal dragging inside the call tabs changes the selection. A touch button can lose implicit pointer capture when its parent takes over a drag. Ignore that child event. The shared keypad tone toggle affects calls and messages. Tone playback also depends on the iPhone volume and mute settings.

Run python protocol/tests/hosted.py with Chromium and JX_BROWSER=webkit. The synthetic phone exercises long press and vertical touch pans in Chromium, tab dragging, volume controls, file cancellation, size mismatch, download in Chromium, gallery, pairing and update recovery. Check scrolling, sound and Safari download behavior separately on the target iPhone.

## Lite 0.16 (16) and hosted 0.16.0

Built on 4fe1d0a. CallLines maps random per-session IDs to call-capable SIM PhoneAccountHandles. A dial ticket binds the requested number and line. Revalidate before placeCall and reject a vanished line. Android can still prompt. Call history uses the web contact directory, aliases and permitted PhoneLookup when a cached name is absent. Test dual SIM and OEM behavior on a real device.

LocalTools adds lines, browse and screen operations. SharedTree uses a session-scoped Android picker tree, opaque child IDs, 80-item pages and the existing download size limit. ScreenConsent is a non-exported activity launched from a user-tapped notification. Android MediaProjection approval is still mandatory. No ADB server, accessibility control or clipboard background access. The PWA sends only edits to its shared field. Preserve rightward swipe and vertical scrolling.

Telegram previews use separate opt-ins. The optional login notice is generic with a fixed public URL. Keep code copying in the local conversation. Worker unchanged. Do not log real payloads. Test status when notifications are denied and in Telegram's isolated browser. Hardware behavior requires user testing.

## Lite 0.15 (15) and hosted 0.15.0

Based on b02302b. Preserve the 0.14 bilingual UI. SMS mirroring and notice mirroring are separate owner opt-ins. Never infer consent from the generic alert switch. Unknown SMS is preview-only, irrespective of legacy unknown or manual alias settings. TelegramBridge rechecks Android contacts before submission. No Worker API changes from 0.12. See docs/TELEGRAM-FA.md.

New /tools POST and /shared-file GET require authorized hosted origin, known host and approved or resumed session. LocalTools issues single-use 45s dial tickets for ordinary numbers. UI confirmation, Android opt-in and CALL_PHONE are required. No retries. Android Telecom controls audio and SIM. Android 16 uses settings notifications for Bluetooth and Wi-Fi. Test OEM restrictions, silent mode/DND, torch and locked phone behavior on hardware. No HFP or cellular audio capture.

Sharing is opt-in. MirrorService is a foreground MediaProjection with per-start consent, one JPEG in memory, stop on lock, service shutdown or idle. No touch injection or audio. A local picker grants individual files with opaque IDs. Text is session-only and manually copied. Test Android file providers, iOS downloads, rotation, privacy blocks and stopping projection. Don't infer hardware success from browser fixtures.

## Hosted 0.14.0 with Lite 0.12 (12)

Web-only release based on 4cb5f9a. The shell caches the day and night artwork. Keep glass blur, highlights, button feedback, panel transitions and indicator motion independent. Respect reduced motion and migrate the old glass-motion preference. The model name fits the actual space after fonts load. The chat profile previews initials while editing. Swipe right remains back. Volume uses pointer capture and commits once on release. Do not treat volume drags as back gestures or overwrite in-progress edits with polls.

Chromium and WebKit hosted tests passed with synthetic data, including all three sliders, appearance controls, profile edits, narrow screens and gallery scrolling. Chromium also passed touch cancellation, offline migration from 0.13.0 and legacy motion settings. Check real Android audio response, iOS 15 keyboard, motion performance and standalone mode on hardware. No Android installer or signing changes.

## Hosted 0.13.0 with Lite 0.12 (12)

Web-only release based on 609dd5f. Keep settings at top left and swipe right for back in either language (see AGENTS.md). language.js loads before the UI scripts. Refresh and device details are separate controls. Model, history and active notices use existing permissions. Notification badges use app initials because Lite 0.12 supplies no pictures. Retry contact retrieval after failures and refresh names periodically. Check keypad volume, touch gestures and motion on real iOS hardware. No Android signing or installation changes.

## Lite 0.12 (12) and hosted 0.12.0

Based on d0a4c9d. Install over 0.9 with the same signer. Keep the 0.11 web features. GET /device, /audio, /history, /notices and POST /audio, /notice-action use the hosted HTTPS origin, known host, bearer and approved or resumed browser. Lite wires PhoneActions into SharingService. Contacts, gallery and SMS send selections persist alongside the approved browser, cleared on forgetting. Device-level network preferences (audio, call log, all/selected notification sources) survive browser replacement. Review before approving another device. Android permission revocation still applies. Never persist session bearers.

NotificationListenerService needs a manual system grant. The list is the latest 60 eligible active notifications, not a history. App actions depend on RemoteInput and semantic mark-read support. No reactions. Recent calls use up to 50 CallLog records when authorized. Test installer restrictions, DND, vibrate, alarm stop, screen-off, reboot and iOS 15 Safari on hardware. CPU temperature is often unavailable.

Owner requested optional external text mirroring. Email remains generic. Both Telegram text switches default off. Bot messages traverse Worker and Telegram, not end-to-end encrypted. SafePreview is heuristic. Keep synthetic tests, no real numbers, notification contents or keys. Worker only increases sendMessage request capacity for UTF-8. Manual user deployment required. Verify real deliveries separately, including contact routing, old alerts after restart and expired notification replies.

## Hosted 0.11.0
Contacts are loaded only with Android permission. Display names do not authorize SMS. Edited names are browser-local overrides keyed by a digest of device name and normalized sender. Hold a message for copy or session-only hiding. Swipe left to return. Theme and resized wallpaper are local preferences. Check iOS 15 keyboard, clipboard, and gestures on hardware.

## Hosted 0.10.1

Glass message list, thread, contacts, pairing and call panels. Main screens suppress page zoom. Pinch and double tap inside the photo viewer still use its own transform. Chromium mobile touch simulation passed for page scale and photo zoom. Verify on physical iOS 15 Safari and standalone.

## Hosted 0.10.0 with Android v0.9.0

The control center, launcher icon, device refresh, message preferences, glass preview and gallery are web changes. The device card reads the existing inbox. The Android package and signing identity are unchanged. Keep device keys in IndexedDB and store only UI preferences in localStorage. The last 30 observed ringing transitions are in memory until a disconnect or reload. Android 0.9 only returns ringing/idle/off, without a call log or caller details.

`web/gallery.js` pages 48 IDs at a time. Only visible rows have buttons and thumbnail URLs, with at most three thumbnail requests in progress per viewport. Leaving, hiding or opening a file disposes of the thumbnails. Full-size files still use a blob. Zoom affects only the view. Rotation and mirror export a local static PNG (up to 2048 pixels on the longest edge). The source is never modified. Service worker activation defers reloading an open viewer.

Run `python protocol/tests/hosted.py` for Chromium and `JX_BROWSER=webkit python protocol/tests/hosted.py` with Playwright WebKit installed. Both passed on synthetic data at 375×667, including a 144-item gallery, zoom, copy dimensions, separate preferences, signed reconnect, draft protection and a 200-conversation list. Local Chromium migration from 0.9.1 and offline shell startup passed. Still check a paired iPhone 7 (iOS 15.8.8) for home icon refresh, pinch gestures, keyboard, downloads and memory pressure with real media. See docs/SMS-FA.md.

## 0.9

Read the first sections of SMS-FA, TELEGRAM-FA and CALLS-FA. Lite 9 uses the same package and signing certificate. A single trusted browser can be removed in Settings. Access switches for media, contacts and replies apply to the current or next sharing session. The media picker has been replaced by Android MediaStore paging. On Android 14+ account for [partial media permissions](https://developer.android.com/about/versions/14/changes/partial-photo-video-access). GET /call is local, authenticated and gated. No carrier audio is handled. Unknown-sender Telegram replies require separate opt-in and explicit confirmation. No SIM change should silently reroute a pending Telegram reply. Test on a real dual SIM handset and iOS 15 before relying on alerts.

## 0.8 change map

The hosted client at https://jx3.ir/connect/ uses shell 0.8.0. Lite 8 retains the signing identity. Replacing a browser runs on the service network executor, revokes the old key and restarts the HTTPS host. A linked Telegram owner receives one diagnostic message when a bridge starts. The diagnostic checks Telegram API acceptance. Local sharing stays usable independently.

Gallery selection uses the Android system picker with local-only selection. No library-wide permission. The HTTPS server holds opaque item IDs only for this session. GET /gallery and GET /media?id=… (optional thumb=1) require the exact web origin, host and session bearer. The browser loads thumbnails sequentially, downloads a full blob when opened and revokes URLs on exit. Test actual picker providers, iOS 15 codecs and memory limits on devices. Replacing the list does not recall received files.

## Previous release and verification

Android v0.7.0 and hosted web 0.7.0 are from e2d5c5c. [Android 16 CI](https://github.com/Daronely/jx-connect/actions/runs/51045219805) passed the signed v0.5.0 upgrade and authenticated local request after Home and 12 seconds of screen sleep. This is a short in-emulator check, not a physical hotspot or deep Doze test. [Windows diagnostics](https://github.com/Daronely/jx-connect/actions/runs/51045219736) passed with simulated adb. The 0.6.0 cache migration, live shell and offline startup passed on desktop Chromium. The release tag predates the Worker redirect compatibility fix. Use relay/worker.mjs from main. Test it with Miniflare 4 available in Node's module path via node protocol/tests/worker.cjs. No real Telegram account, SMS or call was used.

## 0.7 supersedes the older lifecycle and Telegram notes

SharingService owns LAN, discovery and the partial wake lock. Stop via the visible notification or disconnect. Test Android 16 via install.yml including a short screen-off probe. TelegramSettings encrypts configuration with Android Keystore. TelegramBridge uses direct or optional Worker long polling and an owner-bound private chat. Only generic events and opted-in aliases leave the phone. Do not send incoming bodies or phone numbers. ReplyApproval validates one-use prompts. See [setup](TELEGRAM-FA.md). Run node protocol/tests/relay.mjs and :lite:testDebugUnitTest in addition to the hosted UI and Android tests. Never log bot URLs or authorization headers. Hardware power management and end-to-end bot delivery require owner checks.

The Android phone with the SIM hosts the SMS inbox. The receiver is an iPhone 7 running iOS 15.8.8 without a SIM. The user prioritized a simple way to view incoming SMS in Safari over a signed iOS app. No cloud backend is part of this flow.

## Hosted 0.6.0 with Android v0.5.0

The owner confirmed that remembered iPhone pairing works on the previous release. This
web-only change retains the origin, IndexedDB device, session authorization and Android
permission gates. The title gear opens connection controls and credential-free HTTPS
ping checks for the last IP and local hostname. The pencil opens a modal. Its keypad
filters authorized contacts and received numbers. It never grants arbitrary sending.
The UI merges Iranian mobile variants for display only. Preserve the actual authorized
recipient and ID for submission. History covers the latest 200 records across all chats.
Verify on a real iPhone with the keyboard open, after VPN changes and after a PWA update.
See [calls and alerts](CALLS-FA.md) for feasibility only. No Telegram integration is enabled.

## Release checkpoint

- Android v0.5.0 is commit 29edc31. [Android 16 installation](https://github.com/Daronely/jx-connect/actions/runs/51027001043) passed the signed 0.4 upgrade, ping, QR, TLS, contact denial, persistent reconnect after force-stop, expired session and replay checks. [Windows diagnostics](https://github.com/Daronely/jx-connect/actions/runs/51027000824) used simulated adb responses.
- Hosted web 0.5.1 is a subsequent web-only patch. Version requests run independently of worker installation. Live files were compared after deployment. Desktop Chromium passed live version detection and offline shell startup. A local migration test used the previous da78148 client and forced a worker update before reopening. Safari 15 hardware, multicast on hotspot, VPN routing, real SMS and email on the new build remain unverified.

## 0.5 operational notes

- The owner reported a working SMS send on 0.4. Real iOS checks for 0.5 remain separate from emulator and Chromium tests.
- Lite listens on the selected LAN IP at TCP 43871. The private root remains in Android Keystore. The short-lived leaf covers both IP and random local name. Lite advertises via JmDNS while sharing. The bootstrap check probes HTTPS /ping. Local multicast and VPN routing vary by network.
- The hosted PWA asks for up to 200 incoming and sent messages using X-JX-History. The fallback stays read-only. READ_CONTACTS plus per-session approval unlocks /contacts (up to 2000 numbers). SEND_SMS is independent. A new recipient must match a shared contact or a verified incoming record.
- See InboxPairing.kt and web/pairing.js. One approved browser keeps a non-exportable RSA signing key in IndexedDB. Enrollment requires the QR session and an Android comparison of the public-key digest. Resume signs a single-use, host-bound 30-second challenge. A new session bearer stays in memory. Revocation stops sharing. No relay or persistent bearer. The hosting origin must remain trusted.
- Keep web/version.json, update.js, sw.js and index.html versions synchronized. Deploy the worker last. Test with python protocol/tests/hosted.py using Playwright, Chromium and cryptography. Verify Android 16 via install.yml. The APK signer SHA-256 is 8ddfaf7442151fb00804fbcf21973ebe0bc1f74b62200996b9dc3c853ef78813. Ask the owner for access to encrypted recovery material separately.
- The release APK and Windows installer are linked in README.md. Production web deployment and GitHub publishing are independent.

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

## Hosted PWA and optional alerts (v0.2)

The current iPhone entry is https://jx3.ir/connect/ . Deploy web/ including .htaccess under public_html/connect over HTTPS. The default Safari page explains installation. Home Screen launches skip it. The standalone app decodes the second Android QR locally with jsQR 1.4.0 (Apache 2.0, vendored from npm). Pairing requires a trusted local certificate. The client accepts RFC1918 IPv4 addresses only, sends its ephemeral credential directly to the Android HTTPS endpoint and stores messages in memory. Bump the service worker cache name with shell changes. The worker caches a fixed list of UI files only. The whole jx3.ir origin is trusted for CORS. Protect access to that origin and its scripts.

Use the lite APK for optional email alerts. The user manually enables them with a private 40-character lowercase hex activation key and grants RECEIVE_SMS. The system SMS broadcast triggers a bodyless HTTPS request. The receiver checks the broadcast action without parsing SMS contents. Email alerts continue independently of LAN sharing until the user disables them. The receiver sends once with no offline retry. Android installation policy and power management can affect delivery. The host limits delivery to one email per minute.

Keep jx-alert-private.json two directories above web/alert.php, outside public_html. Fields are recipient and hash (SHA-256 hex of a high-entropy activation key). Keep the key and recipient out of the repo. PHP mail uses the existing no-reply mailbox and sends a multipart plain text and HTML message. HTTP 202 indicates mail handoff only. Test denial without credentials and with an invalid key. Test actual receipt on a paired phone before claiming end-to-end support. iOS 15 does not implement Web Push. The PWA displays a foreground banner, with the optional email handled by the phone's mail app.

## 0.3 setup and replies

The lite APK serves an iOS configuration profile containing only its public CA at /jx.mobileconfig. The first QR is opened with the system camera. Compare the SHA-256 fingerprint with the Android display before trusting the CA. The inbox QR now points to the hosted PWA with the private LAN link in the fragment. Treat both the private link and any QR photos as sensitive. The client strips the fragment and also supports local photo decoding and live camera scanning.

Replies are off at session start. An explicit switch in the Android lite launcher and SEND_SMS permission enable POST /reply. The host checks origin, session credential, current incoming SMS ID and exact numeric sender, request size, nonce and rate. A submitted result means handoff to Android SmsManager only. Test a real carrier separately. Confirm outgoing costs and default SIM with the owner before sending. Emails and native TCP pairing use independent paths.

## Hotspot addressing (lite 0.4)

Use the iPhone's IPv4 Router value when connected to Android tethering. Suggestions are hints only. The Android app binds both HTTP and HTTPS to the selected private IP, which also becomes the leaf IP SAN. Wi-Fi client mode excludes VPN transports. QR one opens an HTTP reachability page with a profile link. QR two still opens the web app. If browser fetch fails, direct navigation opens the Android read-only fallback. A 503 indicates a provider problem. Test physical tethering separately from CI installation.
