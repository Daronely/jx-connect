# Working on JX Connect

Start with the [project handoff](docs/HANDOFF.md) and [Persian installation guide](docs/SMS-FA.md). The current priority is viewing incoming Android SMS on an iPhone 7 with iOS 15.8.8 through Safari on the same Wi-Fi. Keep the installation flow usable without an iOS build or a SIM in the iPhone.

- Edit the shared Android inbox host, certificate code, or HTML in `android/app/src/main` when changing the SMS flow. Both Android launchers use these files.
- Keep SMS text out of logs, fixtures containing real messages, and external services. Keep the certificate private key in Android Keystore and the inbox authorization token scoped to one sharing session.
- Run the web test and Android build commands in the handoff. Report device checks separately from desktop tests.
- The SwiftUI client and TCP protocol are an earlier prototype. Keep them separate from the Safari inbox when changing transport.
