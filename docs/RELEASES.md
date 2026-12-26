# JX Connect release guide

[English](../README.md) · [فارسی](../README.fa.md) · [Русский](../README.ru.md) · [GitHub Releases](https://github.com/Daronely/jx-connect/releases)

## Choose a download

| Channel | Current version | Installation |
| --- | --- | --- |
| [Android Lite](https://github.com/Daronely/jx-connect/releases/download/v0.19.0/JX-SMS-Inbox-0.19.apk) | [0.19](https://github.com/Daronely/jx-connect/releases/tag/v0.19.0) | Install the signed APK on the phone with the SIM. Update in place from 0.18. |
| [iPhone web app](https://jx3.ir/connect/) | [0.19.2](https://jx3.ir/connect/version.json) | Check for updates and relaunch from the same Home Screen icon. No new Android package is required for this web update. |
| [Windows USB setup](https://github.com/Daronely/jx-connect/releases/download/v0.19.0/JX-Setup-0.19-Windows.zip) | 0.19 | Install Lite from a trusted Windows computer over USB. Turn off USB debugging afterwards. |

The Windows companion is [planned](../future.md). The SwiftUI and Compose projects are development prototypes. Use the signed Android release for everyday use. Debug builds from Actions can have a different signing certificate.

## Verify 0.19 downloads

Compare the SHA-256 output for your downloaded file with its entry below. On Windows run `Get-FileHash .\JX-Setup-0.19-Windows.zip -Algorithm SHA256`. On macOS run `shasum -a 256 JX-SMS-Inbox-0.19.apk`. On Linux use `sha256sum JX-SMS-Inbox-0.19.apk`. Stop if the value differs.

```text
a418057bcaa27d41c9a2c4b564e1c6dfb6bbc6f3d803076f727e1d3de9af8e3c  JX-SMS-Inbox-0.19.apk
623108c3bac7349e4ab3577de9003faa926b923f60c88153de3e4d69c889739d  JX-Setup-0.19-Windows.zip
```

## Changes by channel

**Web 0.19.2** blends the connection cubes with the current wallpaper, removes the Wi-Fi badge background and refreshes the keyboard and dial pad icons. Small indicators appear inside sections when a request takes longer than 220 ms.

**Web 0.19.1** adds a dedicated connection animation, a ten-second retry and QR screen, a responsive top-edge highlight, clearer connection status, stable folder navigation and recognition of additional audio formats. The existing web settings control animation and transparency.

**Android 0.19** adds touch control after explicit screen-sharing approval, contact management and a permission dashboard. [Read the device report](../history.md) for known issues with permission indicators, system bars and dual-SIM dialing.

**Earlier versions** are available under [0.18](https://github.com/Daronely/jx-connect/releases/tag/v0.18.0), [0.16](https://github.com/Daronely/jx-connect/releases/tag/v0.16.0) and the [full timeline](../history.md). Web releases can ship between Android tags.
