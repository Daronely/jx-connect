# Implementation plan

1. Define a versioned, bounded wire format and pairing confirmation flow.
2. Implement an Android foreground listener and iOS QR client using platform cryptography.
3. Exchange encrypted ping and text messages, expose actual transport state, and document build steps.
4. Validate framing and crypto with unit tests and CI; then test on both devices on the same Wi-Fi.

## Future modules

Each feature should have its own protocol capability, permission gate, UI, and tests. Do not add a capability to the Phase 1 handshake until implemented.

| Module | Prerequisite |
| --- | --- |
| Android internet sharing | Explicit tethering setup, routing tests, VPN interaction tests |
| iOS system VPN | Network Extension entitlement, compatible signing, packet tunnel design |
| Android notifications | Notification listener permission and per-app filtering |
| SMS sync | Android SMS permissions and Play policy review; iOS SMS access is restricted |
| Incoming calls | Android call role or telecom permissions; iOS call state API limitations |
| Call audio | Feasibility research on both OSes before design |
| Files and clipboard | Per-action consent, size bounds, encrypted transfer |

The Android phone can have a SIM while the iPhone 7 has none. Local pairing needs only a shared Wi-Fi network.
