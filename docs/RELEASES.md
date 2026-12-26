# JX Connect release guide

[English](../README.md) · [فارسی](../README.fa.md) · [Русский](../README.ru.md) · [GitHub Releases](https://github.com/Daronely/jx-connect/releases)

## Choose a download

| Channel | Current version | Installation |
| --- | --- | --- |
| [Android Lite](https://github.com/Daronely/jx-connect/releases/download/v0.20.1/JX-SMS-Inbox-0.20.apk) | [0.20](https://github.com/Daronely/jx-connect/releases/tag/v0.20.1) | Install the signed APK on the phone with the SIM. Update in place from 0.19. |
| [iPhone web app](https://jx3.ir/connect/) | [0.20.0](https://jx3.ir/connect/version.json) | Check for updates and relaunch from the same Home Screen icon. Update Android for the new controls. |
| [Windows USB setup](https://github.com/Daronely/jx-connect/releases/download/v0.20.1/JX-Setup-0.20-Windows.zip) | 0.20 | Install Lite from a trusted Windows computer over USB. Turn off USB debugging afterwards. |
| [JX-Setup.exe](https://github.com/Daronely/jx-connect/releases/download/v0.20.1/JX-Setup.exe) | 0.20 | Install or update Windows, Android over USB, or both. |
| [JX-Connect.exe](https://github.com/Daronely/jx-connect/releases/download/v0.20.1/JX-Connect.exe) | 0.20 | Standalone desktop companion. |

Windows x64 needs WebView2. Both executables are unsigned previews. The SwiftUI and Compose projects are development prototypes. Use the signed Android release for everyday use. Debug builds from Actions can have a different signing certificate.

## Verify 0.20 downloads

Compare the SHA-256 output for your downloaded file with its entry below. On Windows run `Get-FileHash .\JX-Setup-0.20-Windows.zip -Algorithm SHA256`. On macOS run `shasum -a 256 JX-SMS-Inbox-0.20.apk`. On Linux use `sha256sum JX-SMS-Inbox-0.20.apk`. Stop if the value differs.

```text
da12998b1584d00080d1f1875cad360b44c2194468c47ee331d7702b0b99ce9e  JX-SMS-Inbox-0.20.apk
ec7053dc222cf127f5756059014189505e8c96a3e88191149f68e654cb17d9dc  JX-Setup-0.20-Windows.zip
e0561a3aa90dd04116a56282de8f59b1f7d839eac4ad6ece7fd46132194e6d5a  JX-Connect.exe
b8b70a8357eb16f33f7f774bc603f3d4769a7e9b0e11b0f14c3dd52a294cfce2  JX-Setup.exe
```

## Windows pairing

Close the client before updating. Setup checks release digests, installs to the current user's LocalAppData, and downloads Google platform tools for Android. Connect one authorized USB phone. Disable USB debugging afterwards. To run without USB, choose Windows only.

Save the iPhone first. In Android sharing tap **اتصال ویندوز**. Download the .cer shown. Compare its SHA-256 with the Android display using Get-FileHash before importing it into Current User → Trusted Root Certification Authorities. Trust only your device. Remove that root when retiring the pairing. Enter the private IP in the companion. If two minutes have elapsed reopen the invitation. Confirm matching codes on Android, then finish on the PC. Both clients use the same enabled Android features. Revoke the PC separately in Android. Forgetting the phone also removes the PC.

## Changes by channel

**Distribution 0.20.1** fixes an empty Windows setup window. Use the new installer even if you already have Lite 0.20. The standalone companion, web shell and Android package are unchanged.

**0.20** adds independent desktop enrollment, selected phone accounts, current call volume, optional camera preview and two clipboard views. Tapping Send confirms SMS charges without a second prompt.


**Web 0.19.2** blends the connection cubes with the current wallpaper, removes the Wi-Fi badge background and refreshes the keyboard and dial pad icons. Small indicators appear inside sections when a request takes longer than 220 ms.

**Web 0.19.1** adds a dedicated connection animation, a ten-second retry and QR screen, a responsive top-edge highlight, clearer connection status, stable folder navigation and recognition of additional audio formats. The existing web settings control animation and transparency.

**Android 0.19** adds touch control after explicit screen-sharing approval, contact management and a permission dashboard. [Read the device report](../history.md) for known issues with permission indicators, system bars and dual-SIM dialing.

**Earlier versions** are available under [0.18](https://github.com/Daronely/jx-connect/releases/tag/v0.18.0), [0.16](https://github.com/Daronely/jx-connect/releases/tag/v0.16.0) and the [full timeline](../history.md). Web releases can ship between Android tags.
