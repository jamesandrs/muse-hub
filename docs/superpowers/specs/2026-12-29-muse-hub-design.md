# Muse Hub — Architectural Design Spec

**Date:** 2026-12-29  
**Package / Namespace:** `com.bidunnn.musehub`  
**Status:** Proposed — awaiting final sign-off before `superpowers:writing-plans`  
**Companion Docs:** [`DESIGN.md`](../../../DESIGN.md) · [`AGENTS.md`](../../../AGENTS.md) · [`README.md`](../../../README.md)

---

## 1. Locked Decision Summary

| # | Decision | Choice | Key Consequence |
|---|---|---|---|
| 1 | WebView & Proxy Isolation | **1A — Hybrid** | Default single-process `ProfileStore` (`SHARED_POOL`) + on-demand isolated OS processes `:slot1..:slotN` (`DEDICATED_SLOT`) for simultaneous distinct proxies/WARP exits or `1×2` Split View. |
| 2 | VPN / WARP Core & Phasing | **2B — Phased (MIT / Apache-2.0)** | Clean `TunnelEngine` interface. M1 ships local proxy relay (`SOCKS5/HTTP/HTTPS` auth + Clash scan) + `amneziawg-android` (`.conf` WG/AWG) + Fail-Closed guard. M2 drops in Go `usque` MASQUE WARP (`gomobile`) with zero UI rewrites. |
| 3 | Stack & Modules | **3A — Standard Modern** | `minSdk 29`, `compileSdk/targetSdk 36`, JDK `21`, Hilt, Apache-2.0 license, Gradle multi-module + `gradle/libs.versions.toml`. |
| 4 | Background Watch & IPC | **4A — Adaptive Pool + FGS** | RAM-aware warm cap (`Low: 2`, `Balanced: 3`, `Max: 4` pinned Keep-Alive). `specialUse` Foreground Service only when `>= 1` watcher/stream/download/tunnel is active. Bound `Messenger` IPC from `:slotN` to main process. |
| 5 | Exit-Country Mismatch | **5A — Strict Fail-Closed** | Blocks egress (`0 B leaked`) whenever `cdn-cgi/trace` `loc=` ≠ target Muse-supported country. Optional per-profile `"Accept any Muse-supported country"` toggle (**OFF** default). |
| 6 | `.mhbak` Backup Crypto | **6A — Pure-JCA AES-GCM** | `MHBAK` binary container + header bound as GCM AAD + `PBKDF2WithHmacSHA256` (`600,000` iterations, 16 B salt, 12 B IV, AES-256-GCM). Session cookies **OFF** default. Idempotent `Merge` / staged atomic `Replace`. |

---

## 2. Goals & Non-Goals

### Goals
- Unlimited account registry with strict per-account storage isolation (`cookies`, `localStorage`, `IndexedDB`, `CacheStorage`, Service Workers, permissions).
- Instant zero-reload resume into the latest opened chat when returning Home (and state-snapshot recovery after cold kill).
- Unopened-card and background-capable smart auto-approve (`L0–L3`) with an unbypassable Hard Safety Guard blocking payments/billing/permanent-deletes.
- Coherent region/device spoofing aligned to an editable Muse-supported country registry, with honest WebView limit disclosure.
- Fail-closed per-profile proxy/VPN routing (proxy relay + WireGuard/AWG in M1, embedded `usque` WARP MASQUE in M2).
- Encrypted per-app and per-profile `.mhbak` backups, real-filename `blob:/data:/http(s):` downloads, uploads, Vault (Skills/Prompts/Stock), Broadcast/Handoff, Task Board, local 7-day stats, rich notifications, and full `DESIGN.md` Follow-System parity.

### Non-Goals
- No custom Chromium binary fork (accept stock Android System WebView `Sec-CH-UA-*` header and GPU Canvas/WebGL boundaries).
- No silent credential/password capture or cross-session autofill.
- No external telemetry, ads, cloud sync backend, or analytics SDKs.
- No copyleft (AGPL-3.0 / GPL-3.0) code embedded into this Apache-2.0 app.

---

## 3. Gradle Module Topology

```text
:app                      # Application class, Hilt root, process router, FGS, notifications, NavHost
├── :core:common          # Dispatchers, AppResult, redacted logger, editable SupportedRegionRegistry
├── :core:database        # Room DB (exported schemas, migrations), DAOs, entities
├── :core:security        # Keystore AES-256-GCM SecretVault, BiometricGate, FLAG_SECURE, redactor
├── :core:network-vpn     # TunnelEngine SPI, LocalProxyRelay, AmneziaWgEngine, UsqueWarpEngine (M2), TraceVerifier, FailClosedGuard, EndpointScanner
├── :core:webview-engine  # ProfileCoordinator, WebViewPool, SlotProcessHost, TwoPhaseDeleter, SpoofScriptBuilder, CookieAuthProbe, ChunkedDownloadBridge
├── :core:automation      # ApprovalDetector JS, ApprovalPolicyEngine, HardSafetyGuard, CooldownTracker, QuotaReader, WatchHeartbeat
├── :core:backup          # MhbakCodec, BackupExporter, BackupImporter (Merge / staged Replace)
├── :core:ui              # DESIGN.md MuseHubColors, typography, QuotaRingAvatar, InlineApprovalRow, SlimSearchBar, RouteStatusPill, MuseSwitch
├── :feature:hub          # Unified L × K Home (search, split toggle, folders, Warm in RAM, roster, handoff nudge)
├── :feature:workspace    # Live Chat, Quick Account Sheet, Fail-Closed Shield, Split 1×2/2×1 Monitor
├── :feature:queue        # Approvals Pending, Agent Radar, Audit Log, Task Board
├── :feature:network      # WARP/VPN Console, Region Picker, Proxy/WG Import, Per-Account Routes
├── :feature:spoof        # Spoof & Identity Presets, Copy TZ Prompt, Live Leak Check
├── :feature:vault        # Skills (.md/.txt/.json), Prompts, Stock, Broadcast & Handoff
└── :feature:more         # Downloads Manager, 7-Day Local Stats, Notification Preview/Prefs, Backup, Security, Diagnostics, Appearance
```

**Dependency Rule:** `:feature:*` may depend on `:core:*` only (never `:feature:* → :feature:*`). `:core:common` has zero Android UI deps so pure domain tests run on JVM in milliseconds.

---

## 4. Hybrid Isolation & Process Architecture (`1A`)

### 4.1 Why Two Modes Exist
`androidx.webkit.ProxyController` is **process-global**. Therefore:
- **`SHARED_POOL`** (default): Runs inside the main app process (`com.bidunnn.musehub`) using `ProfileStore.getInstance().getOrCreateProfile(profileKey)`. Zero extra OS process RAM overhead; profiles share one active proxy override (safe when all shared profiles use Direct or the same active tunnel).
- **`DEDICATED_SLOT`**: Runs inside a declared isolated process `:slot1` .. `:slot8` (expandable via manifest pool) where `Application.onCreate()` invokes `ProcessGlobalConfig.setDataDirectorySuffix("slotN")` **before** any WebView class is touched. Each slot configures its own `ProxyController` pointing exclusively to its assigned local loopback relay (`127.0.0.1:<port>`), enabling **true simultaneous distinct exits** across accounts and inside `Split 1×2`.

```text
┌────────────────────────────────────────────────────────────────┐
│ Main Process (com.bidunnn.musehub)                             │
│  • UI (Compose)  • Room DB  • SecretVault  • ForegroundService │
│  • Notifications • Approval Queue  • TunnelManager / VpnService│
│  • LocalProxyRelay listeners: 127.0.0.1:18190..18199+          │
│  • ProfileStore (SHARED_POOL accounts)                         │
└──────────────┬────────────────────────────────┬────────────────┘
               │ Bound Messenger IPC            │ Bound Messenger IPC
┌──────────────▼──────────────┐  ┌──────────────▼──────────────┐
│ Process :slot1              │  │ Process :slot2              │
│ dataDirSuffix = "slot1"     │  │ dataDirSuffix = "slot2"     │
│ Proxy -> 127.0.0.1:18191    │  │ Proxy -> 127.0.0.1:18192    │
│ Dedicated WebView (Main/US) │  │ Dedicated WebView (Client/JP│
└─────────────────────────────┘  └─────────────────────────────┘
```

### 4.2 Explicit `isolationMode` Migration Guard
Moving a profile between `SHARED_POOL` and `DEDICATED_SLOT` changes its underlying Chromium data directory.
- `AccountEntity.isolationMode` is **sticky** once created.
- Assigning a distinct proxy/exit or opening in concurrent split view offers an explicit modal:
  - *"Move `<Account>` to a dedicated slot for independent VPN routing."*
  - Actions: **Move & sign in again** (default safe), **Cancel**, or (advanced) **Transfer cookies via `CookieManager`** with clear warning that `localStorage`/`IndexedDB` remain fresh.
- Never silently drop a user into a logged-out directory.

### 4.3 Startup Gate & Two-Phase Profile Deletion
1. On app start (main process, **before** creating any WebView), execute `TwoPhaseDeleter.drainPendingDeletions()` calling `ProfileStore.deleteProfile(key)` for every queued tombstone from the previous session (prevents Chromium `kInUse` `IllegalStateException`).
2. Verify `WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)`. If `false`, show a blocking **"Update Android System WebView"** screen — never fall back to a shared default cookie jar.
3. On user delete: immediately wipe `CookieManager` + `WebStorage` + disk snapshot, delete Room row, enqueue `profileKey` in DataStore `pending_profile_deletions` (or clear slot directory on next cold start for `DEDICATED_SLOT`).

### 4.4 Warm Pool & Zero-Reload Resume
- **`WebViewPool`** stores live WebViews keyed by `accountId`, wrapped in `MutableContextWrapper` so views safely reparent between `Workspace`, `Split View`, and detached background state without reload.
- **Eviction Budget:** Computed from `ActivityManager.MemoryInfo.totalMem` & `availMem` + `ComponentCallbacks2.onTrimMemory()`:
  - `LOW`: max 2 warm · `BALANCED` *(default)*: max 3 warm · `MAX`: max 4 warm.
  - Keep-Alive pinned accounts (max 4), active voice calls, streaming replies, and active downloads are **exempt** from idle eviction (`3 min` default idle timer for unpinned background tabs).
- **Cold-Kill Fallback:** Persist `lastChatUrl` on navigation changes + atomic capped `WebViewCompat.saveState()` (`<= 512 KB`, write-to-`.tmp` then rename) on `onPause()` / park, plus mandatory `cookieManager.flush()`.

---

## 5. Core Data Model (`:core:database` + `:core:security`)

All secrets (proxy passwords, WireGuard private keys, WARP device credentials/keys, `.mhbak` hints) are stored **only** in `SecretVault` (Android Keystore AES-256-GCM encrypted blob file), referenced by `secretRef: String?` in Room.

- **`AccountEntity`:** `id (UUID)`, `displayName`, `folderId?`, `sortOrder`, `avatarUri?`, `avatarStyle`, `profileKey` (immutable Chromium name), `isolationMode` (`SHARED_POOL | DEDICATED_SLOT`), `assignedSlotIndex?`, `isPinnedKeepAlive`, `isSleeping`, `isWatched`, `autoApproveLevel` (`L0..L3`), `lastChatUrl`, `lastSnippet`, `lastActiveAtEpochMs`, `lastAuthState` (`LOGGED_IN | LOGGED_OUT | UNKNOWN`), `quotaWeeklyPercent?`, `quotaBonusText?`, `quotaResetAtUtcMs?`, `quotaFetchedAtMs?`, `regionPresetId`, `spoofConfigJson`, `tunnelConfigId?`, `createdAtMs`.
- **`FolderEntity`:** `id`, `name`, `sortOrder`.
- **`TunnelConfigEntity`:** `id`, `accountId?` (null = shared default), `kind` (`DIRECT | SOCKS5 | HTTP | HTTPS | WIREGUARD | AMNEZIA_WG | WARP_MASQUE`), `targetRegionCode`, `allowAnySupportedRegion` (default `false`), `killSwitchEnabled` (default `true`), `host`, `port`, `bootstrapConfigId?`, `secretRef?`, `warpAccountTag?`, `lastVerifiedLoc?`, `lastVerifiedColo?`, `lastRttMs?`, `lastVerifiedAtMs?`.
- **`ApprovalRuleEntity`:** `id`, `accountId`, `category` (`BROWSE | UPLOAD | ACTION`), `hostPattern`, `includeSubdomains`, `recipientScope?`, `decision` (`ALLOW | DENY`), `createdAtMs`. *(Checkout/billing/delete categories are rejected at schema/validator level.)*
- **`AuditEventEntity`:** `id`, `accountId`, `approvalId` (unique dedupe key), `category`, `host`, `summary`, `source` (`AUTO_L2 | AUTO_L3 | MANUAL | HARD_BLOCKED | UNDONE`), `decision`, `timestampMs`, `canUndo`.
- **`SkillPromptEntity`:** `id`, `kind` (`SKILL | PROMPT | STOCK`), `title`, `slashCommand?`, `format` (`MD | TXT | JSON`), `body`, `assignedAccountIdsJson`, `isPinned`, `updatedAtMs`.
- **`TaskBoardEntity`:** `id`, `accountId`, `title`, `status` (`QUEUED | WORKING | REVIEW | DONE | FAILED`), `linkedChatUrl?`, `updatedAtMs`.
- **`DownloadRecordEntity`:** `id`, `accountId`, `filename`, `mimeType`, `bytesTotal`, `bytesLoaded`, `safUri`, `sourceKind` (`HTTP | BLOB | DATA`), `status` (`RUNNING | COMPLETE | FAILED`), `createdAtMs`.
- **`DailyStatsEntity`:** `dateEpochDay`, `accountId`, `tasksRun`, `autoApproved`, `hardBlocked` (local only; zero external upload).

---

## 6. VPN, Proxy & Fail-Closed Pipeline (`2B`, `5A`)

### 6.1 `TunnelEngine` SPI
```kotlin
interface TunnelEngine {
    val state: StateFlow<TunnelState>
    suspend fun start(config: ResolvedTunnelConfig): AppResult<LocalProxyEndpoint>
    suspend fun stop()
    suspend fun probeExit(): AppResult<ExitTrace> // Parses https://www.cloudflare.com/cdn-cgi/trace
    suspend fun resetIdentity(accountId: String): AppResult<Unit> // M2 WARP re-registration
}
```

### 6.2 Phased Implementations
- **Milestone 1 (No Go/Rust cross-compile blocker):**
  - `LocalProxyRelay`: Non-blocking local loopback SOCKS5/HTTP/HTTPS relay (`127.0.0.1:18190+`) supporting authenticated upstreams, HTTP 407 diagnostics, optional local Clash port scan (`7890/7891/10808`), and shorthand `host:port:user:pass` parsing.
  - `AmneziaWgEngine`: Official `amneziawg-android` backend handling `.conf` WireGuard & AmneziaWG tunnels inside the app's single `VpnService`. Calls `VpnService.protect(socketFd)` on every tunnel/upstream socket — **never** `addDisallowedApplication(packageName)`.
- **Milestone 2 (`usque` Integration — MIT):**
  - `UsqueWarpEngine`: Integrates upstream `Diniboy1123/usque` (Go `gomobile` AAR) delivering MASQUE `HTTP/3` with `HTTP/2` fallback, batched UDP, independent per-account device registration (`POST reg` encrypted in `SecretVault`), **Reset free WARP ID**, optional masked `WARP+` key, and optional **temporary-bootstrap handshake** (connects bootstrap hop during MASQUE setup, then tears it down while keeping WARP exit pinned and verified).

### 6.3 Fail-Closed State Machine
```text
IDLE ──connect──► CONNECTING (egress BLOCKED)
                      │
          start + probe cdn-cgi/trace
                      ▼
                 VERIFYING (egress BLOCKED)
                  ├── loc == target OR (allowAnySupported && loc in SupportedRegions)
                  │       ──► VERIFIED_CONNECTED (egress RELEASED)
                  └── mismatch / timeout / drop
                          ──► FAILED_BLOCKED (egress BLOCKED, Fail-Closed Shield visible)
                                  └── bounded retry (max 3: 1.2s, 3.0s, 6.5s) + stall detector
```
- While in `CONNECTING`, `VERIFYING`, `RECONNECTING`, or `FAILED_BLOCKED`, `shouldInterceptRequest()` returns an empty blocked response for all page/subresource traffic so **0 bytes leak** outside the tunnel.
- `SupportedRegionRegistry` ships seeded JSON (editable & versioned — US, CA, JP, SG, MX, AU, UK, BR, 27 EU nations, CH, KR, TW, NZ, HK, SA, AE, QA, KW, BH, OM, NO, IS, LI, IN, IL) mapping country/city → IANA timezone, locale tags, jitter center coordinates, and recommended presets.

---

## 7. Spoofing & Leak Check Pipeline

Injected via `WebViewCompat.addDocumentStartJavaScript` **before** page scripts run (scoped to `https://muse.ai` + allowed app-frame origins), paired with `WebSettings.userAgentString` (stripping `; wv`) and custom `Accept-Language` header:
1. **User-Agent & Client Hints:** Coherent flagship Android or desktop Chrome preset overriding `navigator.userAgent`, `navigator.platform`, `navigator.vendor`, `navigator.userAgentData` (`brands`, `mobile`, `platform`, `getHighEntropyValues()`).
2. **Timezone:** `Intl.DateTimeFormat.prototype.resolvedOptions`, `Date.prototype.getTimezoneOffset`, `Date.prototype.toString` / `toLocale*String` mapped to target IANA zone (plus 1-tap `Copy Muse timezone sync prompt`).
3. **Locale / Language:** `navigator.language`, `navigator.languages`, `Intl` default locale, `Accept-Language`.
4. **Geolocation:** Override `navigator.geolocation.getCurrentPosition` / `watchPosition` with city-center coordinates + deterministic per-session jitter; deny real Android GPS permission by default.
5. **WebRTC Leak Shield:** Wrap `RTCPeerConnection` to suppress host/srflx ICE candidates (`relay-only` / toggleable per profile if voice call requires loosening, with visible warning).
6. **Hardware Signals & Optional Noise:** `screen.*`, `devicePixelRatio`, `hardwareConcurrency`, `deviceMemory`. Canvas/Audio noise stays **OFF by default**.
7. **Live Leak Check:** In-profile diagnostic fetching IP/country/ASN/trace, verifying `Intl` TZ, `navigator.languages`, `userAgentData`, and WebRTC candidate leaks — displaying *Target* vs *Detected* plus honest WebView `Sec-CH-UA-*` disclosure.

---

## 8. Auto-Approve, Background Service & Notifications (`4A`)

### 8.1 Detection & Policy Pipeline
1. **JS Watcher (`:core:automation`):**
   - Protocol/data-first scan of `[data-testid="hatch-inline-approval-card"]`, extracting `approvalId`, `category`, `host`, `uploadDestination`, `isCheckoutOrPurchase`, and `isPermanentDelete`.
   - Falls back to localized button labels (`en`, `zh-TW`, `zh-CN`, `ja`, `id`, `ko`) and clickable React `div`/`span` pill buttons.
   - Monitors off-screen **Review banner** and **Approvals side-panel** toggle so **unopened** approval cards are expanded and inspected automatically.
   - Uses a `MessageChannel` / Web Worker heartbeat (throttled when idle, zero busy-spin) + optional `document.visibilityState = "visible"` override **only** while `isWatched == true` so backgrounded profiles don't stall on Chromium timer throttling.
2. **Kotlin `ApprovalPolicyEngine`:**
   - **Step 1 — Hard Safety Guard (unbypassable):** If `category in {CHECKOUT, PURCHASE, PAYMENT, BILLING, PERMANENT_DELETE}` OR heuristic flags payment/price/card/delete fields → emit `HARD_BLOCKED`, record in Audit Log, notify user with `Open chat` / `Deny` only. **Never auto-approve.**
   - **Step 2 — Dedupe & Cooldowns:** Ignore duplicate `approvalId`; enforce `5s` card cooldown, `10s` Review banner cooldown, `10m` untrusted snooze.
   - **Step 3 — Tier Matrix:**
     - `L0 Off`: Notify only.
     - `L1 Watch`: Log + push notification (`Allow` / `Always allow` / `Deny`).
     - `L2 Trust`: Auto-approve iff matching explicit `ApprovalRuleEntity` (exact host or opt-in subdomain match).
     - `L3 Auto`: Auto-approve non-blocked categories, preferring `Always allow for this recipient` → `Always allow` → `Allow once`.
   - **Step 4 — Audit & Undo:** Persist every action to `AuditEventEntity`.

### 8.2 Foreground Service & IPC
- **`MuseHubWatchService`:** Android 14–16 compliant `foregroundServiceType="specialUse"` (with required `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` manifest property) + `POST_NOTIFICATIONS` runtime check. Runs **only** while at least one profile is watching, streaming, downloading, or holding an active tunnel; self-stops cleanly when idle.
- **Persistent summary notification:** Compact count (`"Watching 3 accounts · WARP SG 12 ms"`) with `Pause watching` / `Stop` actions.
- **Rich notification channels (per category, per-profile muteable):**
  - `pending_approval` (high priority; inline `Allow` / `Always allow` / `Deny` via `PendingIntent` — omits `Allow`/`Always` on hard-blocked cards!)
  - `new_reply`, `task_done_stall`, `vpn_guard`, `downloads`.
  - Lock-screen privacy mode hides message previews and host details.
- **OEM Battery Helper:** Non-nagging optional prompt guiding users on aggressive OEM killers to grant Unrestricted battery.
- **`:slotN` IPC:** Lightweight `Messenger` bound to `SlotIpcService` carrying typed Bundle messages (`ApprovalDetected`, `ExecuteApprovalDecision`, `QuotaUpdated`, `AuthStateChanged`, `TrimMemoryRequest`, `DownloadEvent`). No raw cookies or secrets cross IPC outside encrypted `SecretVault` references.

---

## 9. `.mhbak` Backup Format & Restore (`6A`)

### 9.1 Binary Envelope
```text
[5B Magic: "MHBAK"]
[1B FormatVersion: 0x01]
[1B Scope: 0x01=APP | 0x02=PROFILE]
[1B Flags: bit0=INCLUDE_COOKIES (default 0)]
[4B KDF_ITERATIONS_BE: 600000]
[16B Random Salt]
[12B Random GCM IV]
[4B PayloadLength_BE]
[NB Ciphertext + 16B GCM Auth Tag]
```
- **AAD:** Bytes `[0 .. 39]` (entire unencrypted header, preventing version/scope/flags downgrade tampering).
- **Key Derivation:** JCA `PBKDF2WithHmacSHA256` (`256-bit` key, `600,000` iterations).
- **Plaintext Payload:** UTF-8 JSON containing schema version, exported entities (accounts, folders, spoof presets, approval rules, tunnel configs, skills/prompts/stock, stats, settings), re-wrapped credentials (never Android Keystore ciphertext!), and optional cookie jar only if `bit0 == 1`.

### 9.2 Restore Safety
- Always verify magic, version, KDF bounds (`>= 100,000`), and full GCM tag **before** mutating live data.
- **`Merge`:** Idempotent upsert keyed by UUID / `(accountId, hostPattern, category)` skipping duplicates.
- **`Replace`:** Deserialize & validate into a staging database file + in-memory check; back up current DB to `.bak`, perform atomic swap, roll back automatically on any I/O error.

---

## 10. Downloads, Uploads & Full Website Parity

- **Downloads (`ChunkedDownloadBridge`):** Intercept `http/https` via `DownloadListener` (passing exact `profile.cookieManager` cookies + UA + Accept-Language) and intercept `blob:` / `data:` URLs via JS chunked base64 stream bridge (`64 KB` chunks to avoid OOM). Sanitize filenames (prevent `../` traversal), preserve real extensions, resolve collisions (`file (1).pdf`), route via SAF (`Pictures/Muse Hub`, `Movies/Muse Hub`, `Downloads/Muse Hub`, or custom folder).
- **Uploads:** `onShowFileChooser` supporting single/multi `ClipData`, gallery/files/camera with temp-cache cleanup.
- **Popups & Auth:** `window.open` creates a scoped child WebView bound to opener's `profileKey`. Google SSO `disallowed_useragent` triggers an explanatory dialog offering Custom Tabs / email-link login.
- **Theme Sync:** `WebSettingsCompat.setAlgorithmicDarkeningAllowed` + matching `bg.canvas` prior to attach (zero dark-mode flash).

---

## 11. Security, Licensing & Testing Strategy

- **Security:** `allowBackup="false"` + restrictive `backup_rules.xml` & `data_extraction_rules.xml`; `usesCleartextTraffic="false"`; `MIXED_CONTENT_NEVER_ALLOW`; strict `handler.cancel()` on SSL errors; zero secrets/cookies/prompts logged; `FLAG_SECURE` toggle + `androidx.biometric` app lock; APK SHA-256 + cert pin verification for optional GitHub Releases update check.
- **License:** Muse Hub licensed under **Apache-2.0**. Only MIT / Apache-2.0 dependencies/references (`usque`, `amneziawg-android`, `hev-socks5-tunnel`, `androidx.*`). Zero AGPL-3.0 / GPL-3.0 code copied.
- **TDD Coverage Targets:**
  - Pure JVM unit tests (`JUnit` + `Turbine` + `kotlinx-coroutines-test`): `SupportedRegionRegistry`, `SpoofScriptBuilder`, `ApprovalPolicyEngine` (exhaustive Hard Safety Guard matrix!), `CooldownTracker`, `ProxyUriParser`, `TraceParser`, `MhbakCodec` (round-trip, wrong passphrase, tampered AAD/ciphertext, Merge idempotency, Replace rollback), `WebViewPoolEvictor`, `TwoPhaseDeleter`, `QuotaParser`.
  - Robolectric tests: Room migrations & DAOs, `AuditEvent` dedupe, DataStore pending deletions.
  - Compose UI tests: `InlineApprovalRow` (verifies `Allow` does not exist for checkout!), Light/Dark/OLED token parity, `1.5×` font scale smoke checks.
  - Verification gate every milestone: `./gradlew testDebugUnitTest lintDebug assembleDebug`.

---

## 12. Milestones (Preview for `superpowers:writing-plans`)

1. **M1 — Foundation & Shell:** Gradle multi-module scaffold, version catalog, `DESIGN.md` Compose theme tokens (`Follow System` + OLED), Room DB + `SecretVault`, Hilt DI, `L × K` Navigation & empty/seeded states.
2. **M2 — Multi-Profile WebView Core:** `MULTI_PROFILE` gate, `ProfileCoordinator`, `TwoPhaseDeleter`, `WebViewPool` zero-reload resume, `cookieManager.flush()`, `hatch_sess` auth check, uploads & chunked real-filename downloads, Live Isolation Self-Test.
3. **M3 — Spoofing & Fail-Closed Proxy/WG (`2B-M1`):** `SupportedRegionRegistry`, `SpoofScriptBuilder` + Live Leak Check, `LocalProxyRelay` + Clash scan, `AmneziaWgEngine` (`VpnService.protect`), `TraceVerifier`, Fail-Closed Shield, `:slot1..:slotN` IPC + `Split 1×2`.
4. **M4 — Auto-Approve, FGS & Notifications (`4A`):** Protocol-first approval detector (incl. unopened Review banner), `ApprovalPolicyEngine` + Hard Safety Guard, `Queue` / Agent Radar / Audit Log, `MuseHubWatchService` (`specialUse`), inline notification actions, quota reader.
5. **M5 — Vault, Broadcast, Stats & `.mhbak` (`6A`):** Skills/Prompts/Stock (`.md/.txt/.json`), `/slash` insert, Broadcast w/ recipient checks, Handoff draft, Task Board, Downloads & 7-day local stats, `.mhbak` export/import, Biometric lock & `FLAG_SECURE`.
6. **M6 — Embedded `usque` WARP (`2B-M2`) & Polish:** Go `gomobile` `usque` AAR, per-account WARP identity reset, masked `WARP+`, bootstrap exit-region handshake, endpoint scanner, R8/ABI splits, Baseline Profiles, release signing verification.