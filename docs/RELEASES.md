# JX Connect release guide

[English](../README.md) · [فارسی](../README.fa.md) · [Русский](../README.ru.md) · [GitHub Releases](https://github.com/Daronely/jx-connect/releases)

## Choose a download

| Channel | Current version | Installation |
| --- | --- | --- |
| [Android Lite](https://github.com/Daronely/jx-connect/releases/download/v0.21.0/JX-SMS-Inbox-0.21.apk) | [0.21](https://github.com/Daronely/jx-connect/releases/tag/v0.21.0) | Install the signed APK on the phone with the SIM. Update in place from 0.20. |
| [iPhone web app](https://jx3.ir/connect/) | [0.21.1](https://jx3.ir/connect/version.json) | Check for updates and relaunch from the same Home Screen icon. Keep Lite 0.21. Normal phone sessions skip desktop discovery. |
| [Windows USB setup](https://github.com/Daronely/jx-connect/releases/download/v0.21.0/JX-Setup-0.21-Windows.zip) | 0.21 | Install Lite from a trusted Windows computer over USB. Turn off USB debugging afterwards. |
| [JX-Setup.exe](https://github.com/Daronely/jx-connect/releases/download/v0.21.0/JX-Setup.exe) | 0.21 | Install or update Windows, Android over USB, or both. |
| [JX-Connect.exe](https://github.com/Daronely/jx-connect/releases/download/v0.21.0/JX-Connect.exe) | 0.21 | Standalone desktop companion. |

Windows x64 needs WebView2. Both executables are unsigned previews. The SwiftUI and Compose projects are development prototypes. Use the signed Android release for everyday use. Debug builds from Actions can have a different signing certificate.

## Verify 0.21 downloads

Compare the SHA-256 output for your downloaded file with its entry below. On Windows run `Get-FileHash .\JX-Setup-0.21-Windows.zip -Algorithm SHA256`. On macOS run `shasum -a 256 JX-SMS-Inbox-0.21.apk`. On Linux use `sha256sum JX-SMS-Inbox-0.21.apk`. Stop if the value differs.

```text
9362ea5fdf822244facf55be9c86e211d34c79f69285a07d595b456aeabf8890  JX-SMS-Inbox-0.21.apk
172b45e1cc44ed05abf11464a7a08f9ad7f2095b091da2a13deaec6da7cb7208  JX-Setup-0.21-Windows.zip
65790f5a6861801ac45c52b298b04320004a2b58356e15d5464f2e9a030e67ea  JX-Connect.exe
8bff4cb9540221b143f198c27b8543213ef9dac129a066472dd4ea1ecb06c205  JX-Setup.exe
```

## Windows pairing

Use the latest JX-Setup.exe to install or update. Both application binaries are embedded. The first Android install needs Google platform tools over HTTPS. Choose Android only to leave the PC untouched, or use the ZIP with JX-Update.cmd. The Windows app still loads its dashboard from jx3.ir. Close it before updating. Removing it through Windows Settings retains the user profile, tools and certificate.

1. Save the iPhone on Android. Use one authorized USB phone, with the computer on its local network. Select both devices in Setup, or USB pairing if both are installed.
2. Start Android sharing and tap **اتصال ویندوز**. Within 95 seconds Setup reads the public CA and private IP over USB. Compare the displayed SHA-256 with Android. Approve only a match. The import affects all applications using your Windows account’s trusted root store. Remove that specific root through certmgr.msc when retiring the device.
3. Compare and approve the independent PC code on Android. Disable USB debugging. For manual setup import the matching public CA into Current User → Trusted Root Certification Authorities and pick the advertised phone or enter its private IP. Discovery requires multicast support.
4. Open Laptop on Windows and invite the iPhone. On iPhone select Laptop and connect within two minutes. Both signed clients need the same active Android host. Text and optional screen media travel directly over WebRTC. No cloud relay. Use Stop or Disconnect to end the session.

## Changes by channel

**0.21** includes an embedded installer, USB certificate transfer, device discovery, independent views and a local screen and text session. Native media control requires PC approval and expires after two minutes. Windows notifications require package identity and permission. The ordinary EXE may lack this capability. SIM audio and system-wide mouse control remain unavailable.


**Distribution 0.20.1** fixes an empty Windows setup window. Use the new installer even if you already have Lite 0.20. The standalone companion, web shell and Android package are unchanged.

**0.20** adds independent desktop enrollment, selected phone accounts, current call volume, optional camera preview and two clipboard views. Tapping Send confirms SMS charges without a second prompt.


**Web 0.19.2** blends the connection cubes with the current wallpaper, removes the Wi-Fi badge background and refreshes the keyboard and dial pad icons. Small indicators appear inside sections when a request takes longer than 220 ms.

**Web 0.19.1** adds a dedicated connection animation, a ten-second retry and QR screen, a responsive top-edge highlight, clearer connection status, stable folder navigation and recognition of additional audio formats. The existing web settings control animation and transparency.

**Android 0.19** adds touch control after explicit screen-sharing approval, contact management and a permission dashboard. [Read the device report](../history.md) for known issues with permission indicators, system bars and dual-SIM dialing.

**Earlier versions** are available under [0.18](https://github.com/Daronely/jx-connect/releases/tag/v0.18.0), [0.16](https://github.com/Daronely/jx-connect/releases/tag/v0.16.0) and the [full timeline](../history.md). Web releases can ship between Android tags.
