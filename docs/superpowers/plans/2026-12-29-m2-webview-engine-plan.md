# Muse Hub — Milestone 2 Plan (Multi-Profile WebView Core)

**Goal:** Ship real isolated multi-account `muse.ai` browsing with zero-reload chat resume, cold-kill state recovery, accurate auth detection, uploads, real-filename downloads (`http/https`, `blob:`, `data:`), two-phase safe deletion, live Isolation Self-Test, and `DESIGN.md` Workspace + `Warm in RAM` UI.

**Spec:** `docs/superpowers/specs/2026-12-29-muse-hub-design.md`
**Hard Rules:** Strict TDD (Red -> verify fail -> Green -> verify pass -> commit). Guard every `androidx.webkit` call with `WebViewFeature.isFeatureSupported(...)`. Register all `WebMessageListener`s before first `loadUrl()`/`restoreState()` (Chromium #590820323). Never silently fall back to a shared cookie jar or open `DEDICATED_SLOT` accounts inside the main process.

## Tasks

### M2-1: `WebViewCapabilities` & Blocking `MULTI_PROFILE` Gate
- Files: `core/webview-engine/.../WebViewCapabilities.kt`, `app/.../UnsupportedWebViewScreen.kt`, `app/.../MainActivity.kt`
- Probe `MULTI_PROFILE`, `DOCUMENT_START_SCRIPT`, `PROXY_OVERRIDE`, `DELETE_BROWSING_DATA`, `SAVE_STATE`, `ALGORITHMIC_DARKENING`, `WEB_MESSAGE_LISTENER`, and provider package/version.
- If `MULTI_PROFILE` is false, block app entry with an honest Update Android System WebView screen + Open Play Store button (never share a default cookie jar).

### M2-2: `CookieAuthProbe` (TDD)
- Files: `.../CookieAuthProbe.kt`, `test/.../CookieAuthProbeTest.kt`
- Red/Green: `hatch_sess` non-empty/non-deleted => `LOGGED_IN`; secondary-only (`hatch_native_auth_device`, `hatch_gw`, `hatch_vml`) => `UNKNOWN`; missing/cleared => `LOGGED_OUT`.

### M2-3: `DownloadFilenameSanitizer` & `ChunkedDownloadAccumulator` (TDD)
- Files: `.../DownloadFilenameSanitizer.kt`, `.../ChunkedDownloadAccumulator.kt`, `test/.../*Test.kt`
- Red/Green: RFC 5987 `filename*=`, traversal scrub (`../`, `/`, `\`), `download.bin` MIME replacement, collision dedupe (`file (1).pdf`), 64 KB chunked base64 assembly, max size cap (50 MB default), reject out-of-order / duplicate / overflow chunks.

### M2-4: `WebViewPoolPolicy` & `IsolationModeGuard` (TDD)
- Files: `.../WebViewPoolPolicy.kt`, `.../IsolationModeGuard.kt`, `test/.../*Test.kt`
- Red/Green: RAM budget (`LOW=2`, `BALANCED=3`, `MAX=4`), LRU eviction with 3-min TTL protecting visible, pinned Keep-Alive, streaming, voice-call, and downloading tabs.
- `IsolationModeGuard`: In M2 (before M3 `:slotN` IPC lands), refuse to open `DEDICATED_SLOT` accounts inside main-process `ProfileStore` so cookies are never stranded in the wrong Chromium data dir; return an explicit actionable message.

### M2-5: `PopupPolicy` & `GoogleSsoDetector` (TDD)
- Files: `.../PopupPolicy.kt`, `.../GoogleSsoDetector.kt`, `test/.../*Test.kt`
- Red/Green: Classify `muse.ai` & subdomains as internal; `accounts.google.com` + `disallowed_useragent` / OAuth paths as SSO Custom Tabs fallback; external links as safe external preview with Back-to-Muse pill.
- Same-profile `window.open` / `target="_blank"` strictly bound to opener `profileKey`.

### M2-6: `TwoPhaseDeleter` & Live `IsolationSelfTest` in `More`
- Files: `.../TwoPhaseDeleter.kt`, `.../IsolationSelfTest.kt`, `feature/more/.../MoreScreen.kt`, `app/.../MainActivity.kt`
- Drain `PendingDeletionStore` via `ProfileStore.deleteProfile()` on main-process cold start BEFORE creating any WebView.
- Wire `Run isolation self-test` button inside `More` displaying real report (MULTI_PROFILE, DELETE_BROWSING_DATA, distinct names, distinct CookieManagers, zero cookie leak) and deleting temp probe profiles.

### M2-7: `WebViewPool`, Uploads & Real-Filename SAF Downloads
- Files: `.../WebViewPool.kt`, `.../BlobDownloadBridge.kt`, `.../SafDownloadWriter.kt`, `.../WebViewModule.kt`
- `MutableContextWrapper` reparenting with zero reload, `cookieManager.flush()` on page finish/park/`onPause`, atomic capped `WebViewCompat.saveState()` (`<= 512 KB`, `.tmp` -> rename, gated on `SAVE_STATE`), `bg.canvas` pre-attach (zero dark flash), `ALGORITHMIC_DARKENING`, `; wv` strip, `allowFileAccess = false`, `MIXED_CONTENT_NEVER_ALLOW`, strict `handler.cancel()` SSL handling.
- Register `BlobDownloadBridge` `WebMessageListener` BEFORE first `loadUrl()`/`restoreState()` (Chromium #590820323).
- Hook `ComponentCallbacks2.onTrimMemory` into `WebViewPool.trimIfNeeded()`.
- `onShowFileChooser` supporting single/multi `ClipData` + camera temp file cleanup; `DownloadListener` passing profile `CookieManager` cookies + UA to SAF `Downloads/Muse Hub` & `DownloadStatsDao`.

### M2-8: `:feature:workspace` Live Host & `:feature:hub` `Warm in RAM` Strip
- Files: `feature/workspace/.../WorkspaceScreen.kt`, `WorkspaceViewModel.kt`, `QuickControlSheet.kt`, `feature/hub/.../HubScreen.kt`, `HubViewModel.kt`, `app/.../MuseHubAppShell.kt`
- `DESIGN.md` §6.2 slim 52dp top bar (`<-` Back parks warm without reload, Avatar + `Name v` opens Quick Sheet, `Downloads` icon). Quick Sheet shows real warm accounts strip + `Sleep & keep login` (M3/M4 controls labeled honestly without fake toggles).
- External-link banner with `<- Back to Muse`; Google SSO `disallowed_useragent` dialog offering Custom Tabs / email login; `Downloads` modal sheet backed by `DownloadStatsDao`.
- Wire real `Warm in RAM` horizontal strip on `Hub` from `WebViewPool.warmAccountIds()` (`X / Y warm · No reload`).
- Use `WindowInsets.ime` safely so typing bar stays visible (CJK composition safe).

### M2-9: Verification Gate & On-Device Smoke Test
- Run `testDebugUnitTest lintDebug assembleDebug`.
- Smoke-test on Android device: create 2 `SHARED_POOL` accounts, log into separate sessions, verify zero leakage, return Home and resume without refresh, force-stop and reopen to `lastChatUrl`, upload a file, download a PDF/blob image with real filename, delete a test profile and verify cold-start cleanup, run Live Isolation Self-Test.
- Code review & commit M2.
