# Third-party notices

The [JX Connect License](LICENSE) covers the original project code to the extent the contributors hold the rights. It does not replace any license below.

## Bundled with the web app

| Component | Purpose | License text |
| --- | --- | --- |
| [jsQR](https://github.com/cozmo/jsQR) | Decode QR codes on the device | [Apache 2.0](web/LICENSE-jsQR.txt) |
| [Vazirmatn](https://github.com/rastikerdar/vazirmatn) | Persian typeface | [SIL Open Font License 1.1](web/LICENSE-Vazirmatn.txt) |

Keep the original notices with these files when redistributing the web app.

## Android dependencies

| Component | Role | Upstream license information |
| --- | --- | --- |
| ZXing Core | QR generation | [Apache 2.0](https://github.com/zxing/zxing/blob/master/LICENSE) |
| NanoHTTPD | Local HTTP and HTTPS server | [BSD 3-Clause](https://github.com/NanoHttpd/nanohttpd/blob/master/LICENSE.md) |
| JmDNS | LAN service discovery | [Apache 2.0](https://github.com/jmdns/jmdns/blob/main/LICENSE) |
| Bouncy Castle Java | Certificates and cryptography | [Bouncy Castle license](https://www.bouncycastle.org/about/license/) |
| Kotlin and AndroidX | Android runtime and Compose UI | [Kotlin](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt) · [AndroidX](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt) |

Check [Lite](android/lite/build.gradle.kts) and [Compose](android/app/build.gradle.kts) for pinned dependencies. This is a guide to direct dependencies. Before redistributing a build, review the resolved dependency tree and include applicable transitive licenses and notices.

## Documentation artwork

The localized banners and roadmap illustration in [docs/images](docs/images/) use generated product imagery. Android, Apple, iPhone and Windows names and marks identify the relevant platforms. Their owners retain their respective rights. JX Connect is an independent project.

The interface screenshots use synthetic records. The transfer diagram illustrates the data flow and the cube animation previews the web interface. These documentation assets add no third-party scripts to the web app.

## Windows client and setup

The Windows builds use [wry](https://github.com/tauri-apps/wry) and [tao](https://github.com/tauri-apps/tao) (Apache-2.0 OR MIT) and their [locked dependencies](windows/rust/Cargo.lock). Microsoft Edge WebView2 uses the [WebView2 SDK license](https://www.nuget.org/packages/Microsoft.Web.WebView2/License). The runtime is provided by Windows or Microsoft. The USB installer downloads [Google SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools) directly from Google. Their terms apply separately.

The 0.21 desktop client also uses [mdns-sd](https://crates.io/crates/mdns-sd), [serde_json](https://crates.io/crates/serde_json) and [windows](https://crates.io/crates/windows). See their package metadata for individual licenses.
