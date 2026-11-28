# Phase 2: Embedded Wireless ADB Core (Shizuku-style)

## Context

- Goal: Embed Shizuku's Wireless Debugging pairing and local ADB-over-TLS shell execution directly inside `MagicKit` without requiring the external Shizuku app or a PC.
- Library: `com.github.MuntashirAkon:libadb-android:3.1.1` + `org.conscrypt:conscrypt-android:2.5.3` (implements Android 11+ SPAKE2 pairing + TLS 1.3 ADB client).

## Requirements

- **RSA Key Persistence (`AdbKeyManager.kt`):** Generate and persist a 2048-bit RSA keypair + X.509 certificate in `context.filesDir` (reused across app restarts so pairing persists until revoked by user).
- **mDNS Discovery (`AdbMdnsMonitor.kt`):** Use Android `NsdManager` to discover `_adb-tls-pairing._tcp` (for pairing port) and `_adb-tls-connect._tcp` (for active daemon port on localhost/LAN IP).
- **Shizuku-style Notification Pairing (`WirelessPairingService.kt`):**
  - Foreground service (`dataSync` / `connectedDevice` compatible on Android 14–17) that starts scanning `_adb-tls-pairing._tcp`.
  - Posts a notification with `RemoteInput` ("Nhập mã ghép nối 6 số") as soon as the pairing port is discovered, so the user can enter the code right from the notification shade while staying in **Developer options → Wireless debugging → Pair device with pairing code** (no split-screen needed).
  - Also supports manual `host:port + 6-digit code` fallback input directly inside the app UI in case mDNS is blocked.
- **Local ADB Shell Executor (`LocalAdbManager.kt`):**
  - Wraps `AbsAdbConnectionManager` from `libadb-android` with Conscrypt TLS provider.
  - Exposes `StateFlow<AdbConnectionState>` (`Disconnected`, `Discovering`, `Pairing`, `Connecting`, `Connected(port)`, `Error(message)`).
  - Provides `suspend fun exec(command: String): AdbShellResult(exitCode, stdout, stderr)` with timeout and automatic reconnect on broken pipe.
- **Extension trace (variant boundary):** The `ShellExecutor` interface (`suspend fun exec(command: String): AdbShellResult`) cleanly separates command callers (`HonorAssistantController`) from transport. If a future variant adds USB/root or external Shizuku transport, only a new `ShellExecutor` implementation is needed; all controller logic stays unchanged.

## Files to Create

- `app/src/main/java/labs/hongducdev/magickit/core/adb/ShellExecutor.kt`
- `app/src/main/java/labs/hongducdev/magickit/core/adb/AdbKeyManager.kt`
- `app/src/main/java/labs/hongducdev/magickit/core/adb/AdbMdnsMonitor.kt`
- `app/src/main/java/labs/hongducdev/magickit/core/adb/LocalAdbManager.kt`
- `app/src/main/java/labs/hongducdev/magickit/core/adb/WirelessPairingService.kt`
- `app/src/test/java/labs/hongducdev/magickit/core/adb/ShellCommandParsingTest.kt`

## Todo Checklist

- [ ] Implement `AdbKeyManager` (RSA key + self-signed cert generation and storage in app-private files).
- [ ] Implement `AdbMdnsMonitor` using `NsdManager` for pairing and connect service types.
- [ ] Implement `LocalAdbManager` extending `AbsAdbConnectionManager` with `exec()` and `StateFlow` state reporting.
- [ ] Implement `WirelessPairingService` with notification `RemoteInput` for 6-digit code entry + manual fallback.
- [ ] Register service & foregroundServiceType in `AndroidManifest.xml`.
- [ ] Add unit tests for command output/exit-code parsing and state transitions.
- [ ] Test live on `PTP-AN10` (Android 17): pair via Wireless Debugging notification, auto-connect to `127.0.0.1:<port>`, and run `id` (verify `uid=2000(shell)`).

## Success Criteria

- User can pair `MagicKit` on-device via Wireless Debugging notification (zero PC involvement) and `LocalAdbManager.exec("id")` returns `uid=2000(shell)`.
- After closing and reopening `MagicKit` (while Wireless Debugging stays on), it auto-discovers and reconnects without re-pairing.

## Risks & Mitigations

- **Android 17 foreground service restrictions or mDNS quirks on MagicOS:** Declare explicit `foregroundServiceType` and provide manual port + code input fallback in the pairing sheet so pairing never dead-ends if `NsdManager` stalls.
- **Conscrypt / TLS 1.3 handshake on Android 17:** Verify `libadb-android:3.1.1` handshake directly on `PTP-AN10` in this phase before building higher layers.
