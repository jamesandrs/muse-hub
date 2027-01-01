<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/banner-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="assets/banner-light.svg" />
    <img alt="Muse Hub" src="assets/banner-light.svg" width="100%" />
  </picture>
</p>

# Muse Hub

Native Android (Kotlin + Jetpack Compose) multi-account hub for Meta Muse (`https://muse.ai`), built with strict profile isolation, coherent region/device spoofing, smart auto-approve, zero-reload chat resume, encrypted backups, and a built-in per-profile Cloudflare WARP / proxy engine.

> **Status:** Early setup / pre-alpha. See [`DESIGN.md`](DESIGN.md) for the approved UI/UX specification and [`AGENTS.md`](AGENTS.md) for engineering invariants and contributor workflow.

---

## Features

- **Isolated Multi-Profile Hub (`L × K` Unified Home)**
  - Separate cookies, `localStorage`, `IndexedDB`, `CacheStorage`, Service Workers, and permissions per account.
  - Quota-ring avatars (custom Muse sync or local gallery image), folder chips (`All`, custom folders, `Review`, `Pinned`, `Sleep`), Keep-Alive pins (up to 4), drag reorder, and launcher shortcuts.
  - Two-phase safe profile deletion (deferred `ProfileStore.deleteProfile()` on next cold start to avoid `kInUse` crashes).
  - Live **Isolation Self-Test** inside `More` confirming zero cross-profile leakage.

- **Zero-Reload Resume & `1×2` Split Monitor**
  - Warm profiles remain alive in a memory-aware `MutableContextWrapper` `WebViewPool` sized from `ActivityManager.MemoryInfo` and `onTrimMemory`.
  - Returning Home keeps your latest opened chat warm — reopening resumes without refreshing (`lastChatUrl` + atomic `WebViewCompat.saveState()` fallback after OS process death).
  - Dedicated `Split view` (`1×2` on phones, `2×1` / `2×2` on foldables/tablets) with a live RAM meter and slot-swapper strip.

- **Smart Auto-Approve & Cross-Account Queue**
  - Per-profile levels (`L0 Off` default · `L1 Watch` · `L2 Trust` · `L3 Auto`).
  - Protocol/data-first detection on `data-testid="hatch-inline-approval-card"` with localized & React-pill fallbacks.
  - Monitors unopened cards and backgrounded chats via Foreground Service + non-runaway heartbeats.
  - **Hard Safety Guard (unbypassable):** Checkout, payment, billing, and permanent-delete requests are never auto-approved and never expose a one-tap `Allow` button.
  - Full local Audit Log with `Trust`, `Undo`, and `Revoke`, plus Agent Radar (`Working / Review / Blocked / Sleeping`).

- **Built-In WARP / VPN & Per-Account Routing**
  - Cloudflare WARP transport ladder (`WireGuard → AmneziaWG → MASQUE HTTP/3 → MASQUE HTTP/2`), verified via `1.1.1.1` / `cdn-cgi/trace` before releasing WebView egress.
  - Per-account encrypted WARP identity with **Reset free WARP ID**, optional masked `WARP+` key, endpoint scanner, and custom WireGuard / AmneziaWG / HTTP / HTTPS / SOCKS5 proxy support.
  - **Fail-Closed Kill Switch:** Pauses page egress (`0 B leaked`) whenever a tunnel drops or the detected exit country mismatches the target region.
  - Editable Muse-supported region registry (`50+` countries/regions).

- **Coherent Device & Region Spoofing**
  - Aligned region bundles: `User-Agent` (stripping `; wv`) + `navigator.userAgentData`, IANA timezone (`Intl` + `Date`), `Accept-Language` / `navigator.languages`, jittered mock Geolocation (blocking real GPS), and WebRTC relay-only leak shield.
  - Opt-in Canvas/Audio noise (**OFF by default** to avoid tampering heuristics).
  - 1-tap `Copy Muse timezone sync prompt` (`"change my timezone to <IANA>"`) + built-in **Live Leak Check**.

- **Full Web Operations, Vault & Extras**
  - Uploads (`onShowFileChooser`, multi-select, camera/files) and real-filename downloads (`http/https`, `blob:`, `data:` chunked bridge to SAF folder `Downloads/Muse Hub`).
  - **Vault & Skills:** Import `.md`, `.txt`, `.json` skills, `/slash` quick insert, secret-free team JSON transfer, cross-account Broadcast with recipient verification, and quota-aware `Continue in another account` handoff.
  - **Local 7-Day Stats** (on-device only, UTC-aware weekly quota resets) and **Task Board**.
  - **Rich Notifications:** Pending approval actions (`Allow` / `Always allow` / `Deny`), replies, VPN drops, and download progress.
  - **Encrypted `.mhbak` Backup & Restore:** AES-256-GCM passphrase encryption, per-app and per-profile scopes, `Merge` vs `Replace`, session cookie export **OFF by default**.
  - Optional biometric app lock + `FLAG_SECURE`, Follow System default theme (`Light` / `Dark` / `Pure OLED`).

---

## Honest Platform Limits

- **Android System WebView spoofing:** Stock WebView cannot rewrite HTTP `Sec-CH-UA-*` request headers or conceal GPU-level Canvas/WebGL reads. Muse Hub discloses this directly inside `Spoof & identity`.
- **Single active `VpnService`:** Android permits only one active `VpnService` app-wide. Simultaneous distinct per-account proxies require isolated OS process slots (`:slot1..:slotN`) paired with local loopback proxy ports (`127.0.0.1:1819+N`).
- **WARP exit countries:** Standard free Cloudflare WARP does not pick arbitrary exit countries; region selection uses temporary-bootstrap handshake, compatible NAT64 exits, or user-configured chain proxies, verified via `cdn-cgi/trace`.
- **WebView requirement:** Requires Android System WebView supporting `WebViewFeature.MULTI_PROFILE`.

---

## Tech Stack & Planned Modules

- **Language & UI:** Kotlin, Coroutines/Flow, Jetpack Compose, Material 3 (custom `MuseHubColors` tokens from `DESIGN.md`)
- **Storage & Security:** Room (exported schemas), DataStore Preferences, Android Keystore (AES-256-GCM), `androidx.biometric`
- **Web & Networking:** `androidx.webkit`, `usque` / `amneziawg-android` / `hev-socks5-tunnel` (license-clean integration planned)
- **SDK Targets:** `targetSdk 36` (Android 16) · JDK `21` · Gradle Wrapper

```text
:app                 # Entry, process routing, Foreground Service, notifications, navigation
:core:common         # Dispatchers, redacted logger, editable Muse-supported region registry
:core:database       # Room DB, exported schemas, DAOs, migrations
:core:security       # Keystore AES-256-GCM, biometric lock, FLAG_SECURE
:core:network-vpn    # WARP/MASQUE/WG/proxy engine, VpnService, fail-closed controller
:core:webview-engine # ProfileStore / slots, WebViewPool, spoofing JS, downloads, two-phase delete
:core:automation     # Approval matcher, Hard Safety Guard, cooldowns, audit log, quota reader
:core:backup         # .mhbak AES-256-GCM export/import (Merge / Replace)
:feature:*           # hub, workspace, queue, network, spoof, vault, more
```

---

## Local Build & Verification

Prerequisites:
- JDK **21** (Temurin recommended)
- Android SDK (API 36) configured via `ANDROID_HOME` or `local.properties`

```bash
# Unit tests
./gradlew testDebugUnitTest

# Android Lint
./gradlew lintDebug

# Debug APK
./gradlew assembleDebug
```

Release build (with R8 full mode and ABI splits):

```bash
./gradlew assembleRelease
```

> **Never commit** `local.properties`, keystores (`*.jks` / `*.keystore`), cookies, proxy credentials, or `.mhbak` backup archives.

---

## CI/CD & Release Signing

GitHub Actions workflows live under `.github/workflows/`:

- **`ci.yml`** — Runs on pushes to `main` and pull requests (`testDebugUnitTest`, `lintDebug`, `assembleDebug`). Uploads test/lint reports even on failure and retains the debug APK artifact. When signing secrets are present (non-fork runs), the debug APK is signed V1+V2+V3 with the shared `cicd` keystore and verified with `apksigner`; fork PRs fall back to the default Android debug key.
- **`release.yml`** — Runs on tags matching `v*.*.*` (or manual `workflow_dispatch`). Verifies tests and lint, builds release APK(s), generates `SHA256SUMS.txt`, and publishes a GitHub Release. Signing secrets are **required** — unsigned release builds fail fast.

Signed CI builds use one shared keystore (`cicd` signing config, V1+V2+V3; V4 not enabled) for both debug and release:

| Secret | Description |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded release `.jks` / `.keystore` file (`base64 -w0 release.jks`) |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Signing key alias |
| `ANDROID_KEY_PASSWORD` | Private key password |

**Status: configured** (4 repository secrets set via `gh secret set`). Back up the local keystore (`~/.android/muse-hub.keystore`) and its password offline — losing both means published installs can never be updated.

---

## Security & Privacy

- Zero external analytics, ads, or crash-reporting SDKs.
- `android:allowBackup="false"` with restrictive `backup_rules.xml` and `data_extraction_rules.xml`.
- `android:usesCleartextTraffic="false"`, `MIXED_CONTENT_NEVER_ALLOW`, and strict SSL error cancellation.
- Secrets (WARP keys, proxy passwords) encrypted in Android Keystore; redacted from logs and excluded from Room history.
- No silent credential/password capture or cross-session autofill.

---

## Inspiration & License Hygiene

Muse Hub is an independent clean-room project inspired by architecture ideas across the community ecosystem (always verify license compatibility before adapting any code):

- **Permissive references (MIT / Apache-2.0):** [`muse-deck`](https://github.com/moccalatte/muse-deck), [`muse-workspace`](https://github.com/ncholis/muse-workspace), [`muse-auto-approve`](https://github.com/homieyangg/muse-auto-approve), [`muse-multi`](https://github.com/peraja/muse-multi), [`muse-launcher`](https://github.com/seekstars306/muse-launcher), [`muse-switcher`](https://github.com/lucaisgrowing/muse-switcher), [`usque-app`](https://github.com/GeorgeXie2333/usque-app), [`usque`](https://github.com/Diniboy1123/usque), [`ByeByeRKN`](https://github.com/alexus282/ByeByeRKN), [`hev-socks5-tunnel`](https://github.com/heiher/hev-socks5-tunnel), [`wgtunnel/android`](https://github.com/wgtunnel/android), [`feather_browser`](https://github.com/aanneion/feather_browser), [`muse-ai-auto-allow`](https://github.com/MdNazmulHV/muse-ai-auto-allow), [`MuseAi-Account-Backup`](https://github.com/Git-FED/MuseAi-Account-Backup).
- **Idea-only / copyleft references (do not copy without matching license):** `CluvexStudio/Aether` (AGPL-3.0), `mhammaddawudi/freeport` (AGPL-3.0), `ZarpVPN/Zarp-Android` (GPL-3.0), `yonschpnks/ruang-muse` (GPL-3.0), `nano-muse/nanoMuse` (GPL-3.0), `bepass-org/oblivion` (verify MIT vs CC BY-NC-SA 4.0).

---

## Disclaimer

Muse Hub is an unofficial client and is not affiliated with, endorsed by, or sponsored by Meta Platforms, Inc. or Cloudflare, Inc.