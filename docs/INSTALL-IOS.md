# Installing on iPhone 7 (iOS 15)

The native app cannot be installed by opening the source folder or an unsigned IPA on the iPhone. Apple requires a signed build. This repository does not contain signing keys.

## Easiest ongoing installation: TestFlight

A developer with an Apple Developer Program membership builds and uploads the app from macOS/Xcode, invites the iPhone's Apple ID to TestFlight, and the user installs it from the TestFlight app. TestFlight builds expire after 90 days and must be replaced. Public App Store distribution is the later path for long-term one-tap installation, after App Review. Neither route requires a jailbreak.

## Personal development installation

On a Mac, install Xcode and XcodeGen, run `cd ios && xcodegen generate`, open `JXConnect.xcodeproj`, change the bundle identifier if needed, select your Apple ID development team, connect the iPhone by cable, trust the Mac, and run the app on the phone. Free personal signing has provisioning limits and may require reinstalling later. Xcode is required for this route; Windows alone cannot sign or install this native iOS project.

## What the installed app can do now

With both apps open on the same Wi-Fi, scan the Android QR, compare the code, and approve on both. Grant notification access to the Android app. Incoming call and SMS notifications that Android exposes as `call` or `message` notifications appear in the JX Connect iPhone app during the active session. This does not turn the iPhone into a cellular phone or populate Apple's Messages or Phone apps. It does not keep a local socket alive indefinitely after iOS suspends the app.

Reliable alerts on a locked iPhone would need APNs and a provider reachable by the Android phone, plus an Apple push entitlement. That is a separate architecture and is not included in the local-only prototype.
