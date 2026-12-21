# Platform limits and references

- iOS local network access prompts the user. `NSLocalNetworkUsageDescription` is included. [Apple local network privacy](https://developer.apple.com/documentation/technotes/tn3179-understanding-local-network-privacy).
- iOS background execution is limited to declared modes and system scheduling. This app promises only foreground operation. [Apple background execution](https://developer.apple.com/documentation/uikit/extending-your-app-s-background-execution-time).
- A system-wide iOS packet tunnel needs Network Extension capability, entitlement, and suitable signing. The Phase 1 app does not request it. [Apple packet tunnel provider](https://developer.apple.com/documentation/networkextension/nepackettunnelprovider).
- Android VPN APIs control app traffic, but tethered/hotspot traffic may take a different route; test routing before claiming VPN sharing. [Android VpnService](https://developer.android.com/develop/connectivity/vpn).
- Android notification forwarding requires user-granted notification listener access. [Android NotificationListenerService](https://developer.android.com/reference/android/service/notification/NotificationListenerService).
- Android SMS and call log permissions have distribution restrictions on Google Play. [Google Play SMS/Call Log policy](https://support.google.com/googleplay/android-developer/answer/9047303).
- Home screen iOS web apps have Web Push support, but this is not unrestricted execution or a substitute for Network Extension. [WebKit Web Push](https://webkit.org/blog/13878/web-push-for-web-apps-on-ios-and-ipados/).
