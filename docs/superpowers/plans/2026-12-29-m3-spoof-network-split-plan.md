# Muse Hub — Milestone 3 Plan (Spoofing, Fail-Closed Proxy/WG & Split 1x2)

**Goal:** Ship coherent per-profile region/device spoofing + Live Leak Check, fail-closed authenticated local proxy relay + WireGuard `.conf` tunnel (`com.wireguard.android:tunnel`, Apache-2.0), isolated `:slot1..:slot8` processes with bound `Messenger` IPC, `Split 1x2` live monitor, and the `DESIGN.md` Fail-Closed Shield.

**Spec:** `docs/superpowers/specs/2026-12-29-muse-hub-design.md` (Decisions 1A, 2B-M1, 5A)
**Note:** `amneziawg-android` has no Maven Central artifact (requires Go/NDK); AmneziaWG obfuscation joins `usque` MASQUE WARP in M6 CI.

## Tasks (Strict TDD: Red -> Green -> Verify -> Commit)

### M3-1: `ProxyUriParser` & `ClashPortScanner` (TDD)
- Module: `:core:network-vpn`
- Parse `socks5://`, `http://`, `https://` URIs AND shorthand `host:port:user:pass` / `host:port` paste format; reject invalid ports, blank hosts, and control characters; never log passwords.
- Optional local Clash port probe helper (`127.0.0.1:7890`, `7891`, `10808`).

### M3-2: `TraceVerifier` & `FailClosedGuard` (TDD)
- Parse Cloudflare `cdn-cgi/trace` key/value text (`loc`, `colo`, `ip`, `warp`, `http`).
- Strict 5A mismatch policy: `loc == target` OR (`allowAnySupportedRegion && registry.isSupportedCountry(loc)`); otherwise `FAILED_BLOCKED` (`0 B leaked`).
- State machine: `IDLE -> CONNECTING -> VERIFYING -> VERIFIED_CONNECTED | FAILED_BLOCKED` with bounded retries (max 3: `1.2s`, `3.0s`, `6.5s`).

### M3-3: `SpoofConfig`, `SpoofScriptBuilder` & TZ Prompt Helper (TDD)
- Module: `:core:webview-engine`
- Coherent presets (Android flagship + Desktop Chrome) mapped to `SupportedRegionRegistry`.
- Generates deterministic `DOCUMENT_START_SCRIPT` overriding `navigator.userAgent`, `platform`, `vendor`, `userAgentData` (+ `getHighEntropyValues`), `Intl.DateTimeFormat`, `Date.prototype.getTimezoneOffset`, `navigator.languages`, jittered `geolocation` (blocks real GPS), `RTCPeerConnection` relay-only shield, `screen`/`hardwareConcurrency`/`deviceMemory`, and opt-in Canvas noise (OFF default).
- Helper: `copyTimezonePrompt(ianaTz)` -> `"change my timezone to <IANA>"`.

### M3-4: `TunnelEngine` SPI, `LocalProxyRelay` & `WireGuardEngine`
- Non-blocking loopback relay (`127.0.0.1:18190..18199`) forwarding SOCKS5/HTTP/HTTPS with upstream auth + HTTP `407` diagnostics.
- Official `com.wireguard.android:tunnel` (`GoBackend`, Apache-2.0) running `.conf` tunnels inside single `VpnService` with `protect()` self-bypass (never `addDisallowedApplication(packageName)`).
- Secrets stored only in `SecretVault` via `secretRef`.

### M3-5: `:slot1..:slot8` Isolated Processes, Lowest-Unused Slot Allocator & `Split 1x2`
- Manifest declarations for `:slot1..:slot8` `SlotProcessService` bound via `Messenger` IPC.
- Per-slot `ProxyController.setProxyOverride(...)` pinned exclusively to assigned `127.0.0.1:<port>`.
- Fix `HubViewModel.createAccount` to pick lowest unused slot `1..8`.
- Explicit `isolationMode` migration dialog (never silently drop user into logged-out data dir).

### M3-6: `:feature:network`, `:feature:spoof`, Fail-Closed Shield & `onPause()` Flush
- `:feature:network`: Tunnel Console (proxy/WG `.conf` import, kill switch, `cdn-cgi/trace` verification, `Routes by account` table).
- `:feature:spoof`: Region preset selector, toggles, `Copy TZ prompt`, **Live Leak Check**, honest WebView `Sec-CH-UA-*` limit banner.
- `:feature:workspace`: `FailClosedShield` (`Expected` vs `Detected`, `0 B leaked`, `Retry` / `Switch` / `Sleep`), wire `Activity.onPause()` flush/snapshot across warm WebViews, and real `Split 1x2` screen.

### M3-7: M3 Verification Gate & Leak Smoke Test
- Run `testDebugUnitTest lintDebug assembleDebug`.
- On-device check: confirm 2 distinct proxy exits inside `Split 1x2`, verify `cdn-cgi/trace` mismatch triggers Fail-Closed Shield (`0 B` leaked), confirm Live Leak Check matches spoofed TZ/locale/GPS/WebRTC.
