# Muse Hub — Milestone 6 Plan (usque WARP, Split 1x2, Leak Check & Release Hardening)

**Goal:** Complete the final production milestone: WARP/MASQUE (`usque v4.2.1`, MIT) engine adapter & Go/NDK CI AAR workflow, live `Split 1x2` / `2x1` monitor, Live Leak Check, editable Muse-supported regions UI, profile-picker & live cookie `.mhbak` opt-in completion, R8 keep rules, 16 KB alignment check, and CI `android-37.0` sync.

**Spec:** `docs/superpowers/specs/2026-12-29-muse-hub-design.md` (Decisions 1A, 2B-M2, 5A)
**Termux Note:** Build `usque` Go/NDK AARs and shrunk `assembleRelease` APKs on GitHub Actions (`ubuntu-26.04`), NOT in Termux.

## Tasks

### M6-1: `WarpIdentityStore`, `WarpKeyValidator` & `WarpEndpointScanner` (TDD — `:core:network-vpn`)
- Pure JVM logic: `WarpPlusKeyValidator` (masked display `••••-••••-49F2`, never logs raw keys), `WarpEndpointCatalog` & RTT/country sorter, `UsqueWarpConfig` serializer, `BootstrapHandshakeState` helper.
- `WarpIdentityManager`: per-account isolated identity refs in `SecretVault` (`warp_id_<accountId>`); resetting one profile never touches another.
- `UsqueWarpEngine`: clean `TunnelEngine` adapter calling `usque` AAR when bundled (`isNativeEnginePresent` gate — NEVER fakes Connected when AAR is absent!).

### M6-2: Go `gomobile` `usque v4.2.1` CI Workflow (`.github/workflows/build-usque-aar.yml`)
- Uses `actions/checkout@v7`, `actions/setup-go@v7` (`go-version: "1.27.4"`), NDK setup, pins `Diniboy1123/usque@v4.2.1`, builds `usque.aar` (16 KB aligned, `arm64-v8a` / `armeabi-v7a` / `x86_64`), uploads SHA-256 artifact for dropping into `core/network-vpn/libs/`.
- Documents optional `amneziawg-android v3.1.20260814` (Apache-2.0) submodule integration.

### M6-3: M5 Backup Carryovers (Profile Picker + Opt-In Live Cookie Export)
- Add explicit account-picker dialog for single-profile `.mhbak` export in `MoreScreen`.
- Wire live `ProfileStore.cookieManager.getCookie("https://muse.ai")` export/restore into `BackupService` ONLY when user enables `Include session cookies` (still OFF default with explicit warning!).

### M6-4: Live `Split 1x2` / `2x1` Monitor, Live Leak Check & Editable Regions UI
- `SplitMonitorScreen`: real two-pane live `WebViewPool` view (`1x2` on phones, `2x1` on `>= 600dp`), draggable split ratio divider, live RAM budget meter (`ActivityManager.MemoryInfo`), slot swapper strip.
- `LiveLeakCheckSheet` inside `:feature:spoof`: fetches `cdn-cgi/trace` + evaluates JS `Intl`/`navigator.languages`/`userAgentData`/`RTCPeerConnection` comparing Target vs Detected side-by-side.
- `SupportedRegionsEditor` inside `:feature:more`: view 50+ bundled regions and add/remove custom entries backed by `SupportedRegionRegistry`.
- Explicit `isolationMode` migration dialog before moving an account between `SHARED_POOL` and `DEDICATED_SLOT`.

### M6-5: R8 Keep Rules, CI `android-37.0` Sync & 16 KB Release Gate
- Populate `app/proguard-rules.pro` with minimal keep rules (`kotlinx.serialization`, `WireGuard GoBackend` JNI, `WebMessageListener`, `Room`, `usque` bridge).
- Update `.github/workflows/{ci,release}.yml`: add `android-actions/setup-android@v4` + `platforms;android-37.0` + `build-tools;37.0.0`, and run `zipalign -c -P 16 -v 4` on every release APK inside `release.yml`.

### M6-6: M6 Verification Gate & Release Checklist
- Local Termux: `testDebugUnitTest lintDebug assembleDebug`.
- GitHub Actions: push branch/tag to verify `ci.yml` + `release.yml` + `build-usque-aar.yml`.
- Hardware checklist: 2-account isolation, zero-reload resume, unopened background approval, payment hard-block, Fail-Closed Shield on mismatch, `.mhbak` round-trip, Biometric unlock, 2-proxy `Split 1x2`.
