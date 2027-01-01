# AGENTS.md — Muse Hub (`com.bidunnn.musehub`)

Authoritative engineering contract for AI coding agents working in this repository.  
Pair with **`DESIGN.md`** (source of truth for all UI/UX tokens, screens, and components).

---

## 1. Project Overview

- **App Name:** Muse Hub
- **Package / Namespace:** `com.bidunnn.musehub`
- **Platform:** Native Android — Kotlin, Coroutines/Flow, Jetpack Compose (Material 3), Room, DataStore Preferences, Android Keystore, `androidx.webkit`, optional Rust/Go native VPN bridge (`usque` + `hev-socks5-tunnel` + `amneziawg-android`).
- **Target Web App:** Meta Muse (`https://muse.ai`)
- **Theme Default:** **Follow System** (Light / Dark / optional Pure OLED).
- **Telemetry Policy:** Zero external analytics, ads, crash-reporting trackers, or silent network calls.

---

## 2. Mandatory Superpowers Workflow

Follow `obra/superpowers` discipline strictly — **do not skip gates**:

1. **`brainstorming`** — Inspect repo state first; resolve open architecture decisions (isolation topology, SDK targets, DI choice, WARP core licensing) in concise chunks before writing scaffolding.
2. **`writing-plans`** — Break approved design into small, file-level, independently testable milestones.
3. **`test-driven-development`** — Write failing unit tests *before* implementing pure Kotlin domain logic (region presets, spoofing JS builders, approval card matcher/cooldown/dedupe engine, proxy URI parser, `.mhbak` crypto/merge, LRU pool eviction, two-phase delete queue).
4. **`subagent-driven-development`** — Only parallelize independent modules without shared mutable files.
5. **`verification-before-completion`** — Never claim code "should work" or "looks good." Run and paste real output from `./gradlew testDebugUnitTest`, `./gradlew lintDebug`, and `./gradlew assembleDebug` (plus instrumentation/device checks when applicable) before marking any task complete.

Keep changes minimal, DRY, and YAGNI. Never commit fake/stubbed VPN "Connected" states, placeholder quota numbers, or dead buttons.

---

## 3. Target Module Structure

Prefer a clean, modular layout (keep lean during early milestones; split only when boundaries earn it):

- `:app` — Application entry, process routing, DI graph, Foreground Service, notifications, navigation
- `:core:common` — Dispatchers, Result types, safe redacted logger, constants, editable Muse-supported region registry
- `:core:database` — Room DB (exported schemas + tested migrations), DAOs, entities
- `:core:security` — Android Keystore AES-256-GCM wrapper, biometric app lock, `FLAG_SECURE`, secret redaction
- `:core:network-vpn` — WARP/MASQUE/WireGuard/AmneziaWG engine wrapper, `VpnService`, local loopback proxy relay, endpoint scanner, `cdn-cgi/trace` verifier, fail-closed controller
- `:core:webview-engine` — `ProfileStore` / process-slot manager, `MutableContextWrapper` `WebViewPool`, two-phase delete queue, spoofing `DOCUMENT_START_SCRIPT` injector, cookie/session flush, chunked `blob:/data:/http(s):` download bridge, upload chooser, `hatch_sess` auth check
- `:core:automation` — Protocol/data-first approval parser (`data-testid="hatch-inline-approval-card"`), Hard Safety Guard, cooldown/dedupe tracker, background watch heartbeat, quota parser, audit log
- `:core:backup` — `.mhbak` AES-256-GCM export/import (per-app & per-profile, Merge vs Replace, cookies OFF default)
- `:feature:hub` — Unified `L × K` Home (`Warm in RAM`, folders, roster, inline decisions, handoff nudge)
- `:feature:workspace` — Live Chat, Quick Account Sheet, Fail-Closed Shield, `Split 1×2` Monitor
- `:feature:queue` — Approvals Inbox, Agent Radar, Audit Log, Task Board
- `:feature:network` — WARP Console, Region Picker, Proxy/WG Import, Per-Account Routes
- `:feature:spoof` — Spoof & Identity Presets, `Copy TZ prompt`, Live Leak Check
- `:feature:vault` — Skills (`.md/.txt/.json`), Prompts, Content Stock, Broadcast & Handoff
- `:feature:more` — Downloads, 7-Day Local Stats, Notification Preview/Settings, Backup, Security, Diagnostics, Appearance

---

## 4. Hard Engineering Invariants (DO NOT VIOLATE)

### 4.1 WebView Isolation & Process Model
- Check `WebViewFeature.MULTI_PROFILE` at startup. If unsupported, show an honest **"Update Android System WebView"** gate — **never** silently share a single cookie jar across accounts.
- **`ProxyController` is process-global!** Do **not** assume multiple `ProfileStore` profiles inside one OS process can run distinct proxies/WARP exits simultaneously. Simultaneous per-account routing **requires** isolated OS processes (`:slot1..:slotN` via `ProcessGlobalConfig.setDataDirectorySuffix()`) bound to distinct local loopback proxy ports (e.g., `127.0.0.1:1819+N`), *or* explicit serialized proxy hot-swapping when in single-process mode.
- **Two-phase profile deletion:** Never call `ProfileStore.deleteProfile(name)` while an `AwBrowserContext` is active (throws `kInUse` `IllegalStateException`). Wipe cookies/storage immediately, remove from Room, enqueue `profileName` in persistent `pending_profile_deletions`, and execute `deleteProfile()` on the next cold start **before** any WebView initializes.
- **Cookie persistence:** Call `cookieManager.flush()` on page finish, backgrounding, park, and `onPause()`. Verify logged-in status via `hatch_sess` (never false-positive on logged-out pages; also recognize `hatch_native_auth_device`, `hatch_gw`, `hatch_vml`).
- **Avatar cache:** Persist validated Muse avatar bytes to app-private `noBackupFilesDir/avatars/<accountId>.img` (`avatarLocalPath`), never overwrite `CUSTOM` avatars, enforce 24h TTL + exponential failure backoff, and refresh only via explicit manual "Re-sync avatar". Keep legacy `avatarUri` readable for pre-v5 rows.
- **Quota tracking:** Read Muse subscription usage through the Next.js server-action RSC probe (`fetchSubscriptionAction`, `text/x-component`), storing remaining % (`100 - usedPercent`); never null-wipe prior valid quota on partial reads; normalize epoch seconds to ms; show `—` and redacted `QUOTA_PROBE` diagnostics when unavailable.
- **Resume without reload:** Keep warm non-slept WebViews inside a memory-aware `MutableContextWrapper` `WebViewPool` sized from `ActivityManager.MemoryInfo` and responding to `onTrimMemory`. Persist `lastChatUrl` + atomic `WebViewCompat.saveState()` snapshots for cold-kill recovery. Exempt active voice calls, streaming replies, and downloads from idle eviction.
- **Popups & external links:** Bind `window.open` / `target="_blank"` strictly to the opener's `profileName`. Use Custom Tabs fallback for Google Sign-In `disallowed_useragent`.

### 4.2 VPN, WARP & Fail-Closed Networking
- Android permits **only one active `VpnService`** at a time.
- **Tunnel socket protection:** Exclude tunnel's own outbound sockets using `VpnService.protect(fd)` — do **not** call `addDisallowedApplication(packageName)` on our own app, or the embedded WebView bypasses the VPN.
- **Honest WARP exit-region reality:** Stock free Cloudflare WARP does **not** select arbitrary exit countries. Support region selection honestly via temporary-bootstrap handshake (e.g., `usque-app` pattern, dropping bootstrap after setup), licensed compatible NAT64 exit, or user-configured WireGuard / AmneziaWG / SOCKS5 / HTTP chain exit.
- **Never fake "Connected":** Verify actual data transfer (`1.1.1.1` / `cdn-cgi/trace`) and confirm `loc=` matches the target Muse-supported country before releasing WebView egress.
- **Fail-closed Kill Switch:** While connecting, reconnecting, switching regions, or on exit mismatch, **block profile page egress** and display the Fail-Closed Shield (`Expected` vs `Detected`, `0 B leaked`). Bound auto-retries (max 3 with backoff + stall detector).
- **Per-account WARP identity:** Store device credentials encrypted in Android Keystore. "Reset free WARP ID" must regenerate keys for the target profile only without disrupting other profiles. Never log WARP+ license keys or proxy passwords.
- **Muse-supported regions:** Store in an editable, versioned registry (never scattered hardcoded `when` blocks), since Meta's availability changes rapidly.
- **Shared `.conf` ref-counting:** Identical `.conf` content saved for multiple profiles shares one `configId` (`TunnelConfigIdentity` fingerprint) and shows `Shared · N profiles`. Connecting a second profile to the same shared config reuses the active tunnel without restart or duplicate WireGuard start. Shared-config mutations (disconnect, edit `.conf`, change region, reset WARP ID, delete `.conf`) require `SharedConfigActionSheet` confirmation with `Apply to all`, `Clone / assign separate config`, or `Cancel`; cloning gives the acting profile a new `configId` and leaves others unchanged. Disconnecting removes only that subscriber; the engine stops only when the last subscriber leaves.
- **Single-`VpnService` conflicts:** When a profile with a distinct config opens while another tunnel is active, `VpnTunnelCoordinator` returns a conflict and the shell shows `TunnelConflictSheet` above all routes: `Switch tunnel to <B>` (fail-closes old subscribers with `FailedBlocked`, 0 B leaked), `Share <A>'s active exit` (attaches subscriber without restart), or `Keep <A> active` (requested profile stays on Fail-Closed Shield). Per-profile `Ask on conflict` is the default; `Auto-switch on open` opts into automatic switching with the same fail-closed old-subscriber handling.
- **Slot loopback mapping:** `SlotAllocator.portForSlot(slotIndex)` maps `:slotN` to `127.0.0.1:18190+N` and is preserved for future slot-mode; do not claim simultaneous distinct exits in the current single-process mode.

### 4.3 Smart Auto-Approve & Hard Safety Guard
- **Default OFF (`L0`)** for newly created profiles.
- **Protocol/data-first detection:** Match inside `data-testid="hatch-inline-approval-card"` using approval IDs for dedupe, permission types, upload destinations, and host fields before falling back to modal KV dialogs (`modal_kv_dialog`), localized text (`localized_label`), or React clickable `div`/`span` pills (`react_pill_fallback`). Modal `Content` bodies are never read, stored, or logged.
- **Approval identity:** Prefer an explicit approval ID when present; otherwise derive a deterministic content fingerprint (`fp_<hash>` from salted action/repo/branch/path/category/button kinds, no DOM-instance nonce) so React redraws keep the same `approvalId`. The same `approvalId` dedupes and never re-executes after resolution.
- **Unopened & background handling:** Monitor off-screen Review banner / Approvals side-panel state so pending approvals trigger even when a card/chat is unopened or backgrounded. Background watch runs from the app-scoped `MuseHubWatchService` heartbeat loop calling the runtime `__mhSetWatched` / `__mhHeartbeat` APIs, and records real `appState` / `visibilityState`. Use `MessageChannel` / Worker heartbeats (no runaway busy-polling) and Android 14–16 compliant Foreground Service (`specialUse` / `dataSync` as appropriate, `POST_NOTIFICATIONS`, clear Pause/Stop notification actions).
- **Unbypassable Hard Safety Guard:** Checkout, purchase, payment, billing, and irreversible permanent-delete cards must **never** be auto-approved at any tier (`L0–L3`), and UI composables must not expose a one-tap `Allow` action for them. `Delete a GitHub file` is a reversible git action (normal `ACTION`, not `PERMANENT_DELETE`). Blocked cards log `BLOCKED` and never stall safe cards in the same batch.
- Enforce cooldowns (`5s` per card, `10s` Review banner, `10m` untrusted snooze) and write every decision to the local Audit Log. `Revoke trust` appears only when a trust rule was created (`createdTrustRule == true`) and removes the persisted rule; there is no `Undo` for one-shot `ALLOW` / `DENY`. **NEVER** implement silent cross-session credential/password capture or autofill.

### 4.4 Device & Region Spoofing
- Inject coherent region bundles (`User-Agent` stripping `; wv`, `navigator.userAgentData` + `getHighEntropyValues()`, IANA timezone `Intl` + `Date` offset, `Accept-Language` + `navigator.languages`, jittered mock Geolocation blocking real GPS, WebRTC ICE relay/leak protection) via `WebViewCompat.addDocumentStartJavaScript`.
- Keep Canvas/Audio noise **OFF by default** (can trigger tampering heuristics).
- Honestly disclose in UI & docs that stock Android System WebView cannot rewrite HTTP `Sec-CH-UA-*` request headers or hide GPU-level Canvas/WebGL reads.

### 4.5 Security, Storage & Backup
- `android:allowBackup="false"` with explicit restrictive `backup_rules.xml` & `data_extraction_rules.xml`.
- `android:usesCleartextTraffic="false"`, `WebSettings.MIXED_CONTENT_NEVER_ALLOW`, strictly cancel SSL errors (`handler.cancel()`).
- Encrypt all secrets (proxy credentials, WARP identities/keys) with Android Keystore AES-256-GCM. Never write cookies, passwords, license keys, tokens, or chat prompts to Logcat or Room history.
- `.mhbak` backup archive: AES-256-GCM encrypted with passphrase-derived KDF (Argon2id or high-iteration PBKDF2-HMAC-SHA256 + unique salt/IV). Supports **Per-App** and **Per-Profile** scopes, **Merge** (idempotent) vs **Replace** (atomic swap with rollback). **Session cookie export MUST default to `OFF`** with explicit warning.
- Real-filename downloads (`http/https`, `blob:`, `data:` chunked bridge using profile's `CookieManager`) with path-traversal sanitization and collision-safe naming.
- Zero invented quota data: display `—` or stale timestamp if passive quota read fails.
- In-app updater (if implemented): verify SHA-256 checksum + APK signing certificate before launching installer.

---

## 5. License Hygiene (Reference Repositories)

Before adapting **any** code (ideas/architecture are fine; copying code triggers license obligations):

- **Permissive (MIT / Apache-2.0):** `moccalatte/muse-deck`, `ncholis/muse-workspace`, `homieyangg/muse-auto-approve`, `peraja/muse-multi`, `seekstars306/muse-launcher`, `lucaisgrowing/muse-switcher`, `GeorgeXie2333/usque-app`, `Diniboy1123/usque`, `alexus282/ByeByeRKN`, `heiher/hev-socks5-tunnel`, `wgtunnel/android`, `aanneion/feather_browser`, `MdNazmulHV/muse-ai-auto-allow`, `Git-FED/MuseAi-Account-Backup`, `Kyant0/AndroidLiquidGlass`.
- **Copyleft (AGPL-3.0 / GPL-3.0 — DO NOT copy into a non-matching license project!):** `CluvexStudio/Aether`, `mhammaddawudi/freeport`, `ZarpVPN/Zarp-Android`, `yonschpnks/ruang-muse`, `nano-muse/nanoMuse`.
- **Ambiguous / Verify First:** `bepass-org/oblivion` (GitHub tag MIT vs README CC BY-NC-SA 4.0).
- **Security Exclusion:** `waw666waw666/MuseAutoApprove` — never adopt its silent credential capture/autofill behavior.

### Reference-First Rule (DO NOT ACCESS LIVE `muse.ai`)
- **NEVER** browse, open, curl, scrape, or fetch `https://muse.ai` (or authenticated Meta/GitHub user pages) to "verify DOM structure" or test changes.
- Before writing or debugging any `muse.ai` integration (auto-approve, modal/dialog detection, Review banner, auth cookies, or WebView injection), read **`prompt.md` §2** and inspect the local permissive reference clones under `/tmp/muse-refs/` (if absent, ask the user before running network commands):
  - **Auto-approve (MIT):** `homieyangg/muse-auto-approve` — `data-testid="hatch-inline-approval-card"`, in-page approval ID/metadata reader, combined-card redraw wait, Review banner & Approvals side-panel expansion, cooldowns (`5s` card / `10s` Review / `10m` untrusted), fallback ignoring unrelated dialogs
  - **Auto-approve (MIT):** `MdNazmulHV/muse-ai-auto-allow` — `content.js` / `background.js`, `More allow options` expander, `Needs review` banner auto-opener, instant background execution, `25`/min circuit breaker, local Activity Log
- If live `muse.ai` DOM behavior is genuinely missing from those references and the user's screenshots/recordings, **STOP and report the exact unknown** in the Plan proposal instead of attempting to open `muse.ai`.

---

## 6. UI Compliance Checklist

Before finishing any UI PR/task, verify against **`DESIGN.md`**:
- [ ] Uses `MuseHubColors` tokens only (zero hardcoded ad-hoc colors; full Light / Dark / OLED parity, `Follow System` default).
- [ ] Contrast `>= 4.5:1` for text (`>= 4.7:1` on semantic tinted chips).
- [ ] No purple/cyan neon, no glassmorphism behind lists, no bulky bottom search bar, no rainbow card stacks, no tracked-uppercase eyebrows.
- [ ] Monospace used **only** for domains, filenames, `/commands`, coords/TZ, `:slotN`, trace keys.
- [ ] Touch targets `>= 48dp`, two-line rows `>= 56dp`, icon-to-label gaps `>= 8dp` (verify payment lock icon before `Open`).
- [ ] Payment/billing/delete cards structurally disallow one-tap `Allow`.
- [ ] WebView background matches `bg.canvas` prior to attach (zero dark-mode white flash).
- [ ] Predictive back & `WindowInsets.ime` tested cleanly (no edge pills fighting system gestures).

---

## 7. Build, Test & Verification Commands

Run these commands and include actual summary output before claiming completion:

```bash
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

Optional release verification (with ABI splits & R8 full mode):
```bash
./gradlew assembleRelease
```

### Commit & PR Discipline
- Keep commits small, focused, and conventional (`feat:`, `fix:`, `test:`, `refactor:`, `docs:`).
- Update `DESIGN.md` or `AGENTS.md` in the same PR if an architectural invariant or UI token intentionally changes.
- Never force-push `main`, never commit keystores (`*.jks`), `local.properties`, secrets, cookies, or `.mhbak` archives.