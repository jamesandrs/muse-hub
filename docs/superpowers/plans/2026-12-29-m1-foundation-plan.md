# Muse Hub — Milestone 1 Implementation Plan (Foundation & Shell)

> **For agentic workers:** Use `superpowers:subagent-driven-development` (independent tasks) or `superpowers:executing-plans` (sequential). Follow strict TDD (`test → fail → implement → pass → commit`). Always consult `DESIGN.md` and `AGENTS.md`.

**Goal:** Scaffold the compile-clean, tested, lint-clean Apache-2.0 multi-module Android project (`com.bidunnn.musehub`) with `DESIGN.md` Follow-System tokens, Room schema v1, Keystore `SecretVault`, editable Muse-supported region registry, Hilt DI, `ProcessGlobalConfig` slot bootstrapper, and working 4-tab `Hub / Queue / Network / More` shell.

**Spec:** `docs/superpowers/specs/2026-12-29-muse-hub-design.md`  
**Toolchain:** Gradle `9.6.0` · AGP `9.3.1` (Built-in Kotlin) · Kotlin `2.5.0` · KSP `2.3.16` · JDK `21` · `minSdk 29` · `compileSdk/targetSdk 36`

---

### Task 1: Root Project, Wrapper, License & Security Baseline
**Files:** `LICENSE` (Apache-2.0), `.gitignore`, `settings.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`, `build.gradle.kts`, `app/src/main/res/xml/backup_rules.xml`, `app/src/main/res/xml/data_extraction_rules.xml`.
1. Generate Gradle wrapper pinned to `9.6.0` (`gradle wrapper --gradle-version 9.6.0`).
2. Add Apache-2.0 `LICENSE` and `.gitignore` blocking `local.properties`, `*.jks`, `*.keystore`, `*.mhbak`, `.env`, `build/`.
3. Add restrictive `backup_rules.xml` & `data_extraction_rules.xml` excluding all app data from cloud/D2D auto-backup.
4. Commit: `chore: scaffold AGP 9 multi-module project and version catalog`.

### Task 2: `:core:common` — Domain Models, Region Registry & Redacted Logger (TDD)
**Files:**
- `core/common/build.gradle.kts` (`kotlin("jvm")`)
- `.../common/AppResult.kt`, `.../common/SecretRedactor.kt`, `.../common/SupportedRegion.kt`, `.../common/SupportedRegionRegistry.kt`
- `core/common/src/main/resources/muse_regions_v1.json` *(seeded 50+ Muse-supported regions with IANA TZ, locale tags, jitter city coords)*
- Tests: `SecretRedactorTest.kt`, `SupportedRegionRegistryTest.kt`
1. **Red:** Test redaction of `hatch_sess=...`, `WARP+` keys, `user:pass@host`, and bearer tokens; test lookup, custom region override, merge preserving user edits, and rejecting unknown region codes.
2. **Green:** Implement `SecretRedactor` and `SupportedRegionRegistry` using `kotlinx.serialization.json`.
3. Verify: `./gradlew :core:common:test`.
4. Commit: `feat(core-common): add redacted logger and editable Muse region registry`.

### Task 3: `:core:security` — Keystore `SecretVault` & Privacy Helpers
**Files:**
- `core/security/build.gradle.kts`
- `.../security/SecretVault.kt` *(interface)*, `.../security/KeystoreSecretVault.kt` *(AES-256-GCM master key in AndroidKeyStore, atomic `.tmp` rename)*, `.../security/InMemorySecretVault.kt` *(for unit tests)*
- `.../security/PrivacyWindowHelper.kt` *(`FLAG_SECURE` toggle)*
- Tests: `SecretVaultContractTest.kt` *(using `InMemorySecretVault` + serialization round-trip)*
1. **Red/Green:** Write contract tests covering store, read, rotate/delete, missing ref returns null, zero plaintext logged.
2. Implement `KeystoreSecretVault` + Hilt `@Binds` module.
3. Verify: `./gradlew :core:security:testDebugUnitTest`.
4. Commit: `feat(core-security): add Keystore AES-256-GCM SecretVault`.

### Task 4: `:core:database` — Room Schema v1, DAOs & Pending Deletion Store (TDD)
**Files:**
- `core/database/build.gradle.kts` *(KSP Room schema export to `schemas/`)*
- Entities: `AccountEntity`, `FolderEntity`, `TunnelConfigEntity`, `ApprovalRuleEntity`, `AuditEventEntity`, `SkillPromptEntity`, `TaskBoardEntity`, `DownloadRecordEntity`, `DailyStatsEntity`
- DAOs: `AccountDao`, `ApprovalDao`, `TunnelDao`, `VaultDao`, `DownloadStatsDao`
- `MuseHubDatabase.kt`, `DatabaseModule.kt`, `PendingDeletionStore.kt` *(DataStore Preferences)*
- Validator: `ApprovalRuleValidator.kt` *(rejects `CHECKOUT`, `PURCHASE`, `PAYMENT`, `BILLING`, `PERMANENT_DELETE`)*
- Tests: `ApprovalRuleValidatorTest.kt`, `AccountDaoTest.kt` *(Robolectric)*, `AuditDedupeTest.kt` *(Robolectric)*
1. **Red:** Test validator throws on every blocked category; test `AuditEvent` ignores duplicate `approvalId`; test `PendingDeletionStore` enqueues & drains atomically; test `AccountDao` ordering + pin/sleep flags.
2. **Green:** Implement entities, DAOs, DB, DataStore queue, and Hilt bindings.
3. Verify: `./gradlew :core:database:testDebugUnitTest` and confirm `core/database/schemas/.../1.json` generated.
4. Commit: `feat(core-database): add Room v1 schema, DAOs, and safety validator`.

### Task 5: `:core:ui` — `DESIGN.md` Design System Tokens & Core Components
**Files:**
- `core/ui/build.gradle.kts`
- `.../ui/theme/MuseHubColors.kt` *(exact WCAG AA Light, Dark, Pure OLED tokens)*
- `.../ui/theme/MuseHubTypography.kt` *(sans + `tnum` helper + mono restricted styles)*
- `.../ui/theme/MuseHubTheme.kt` *(Follow System default + Pure OLED switch)*
- Components: `QuotaRingAvatar.kt`, `RouteStatusPill.kt`, `SlimSearchBar.kt`, `MuseSwitch.kt`, `InlineApprovalRow.kt` *(structurally omits `onAllow` when `isHardBlocked == true`!)*, `BrandMark.kt`
- Tests: `InlineApprovalRowTest.kt` *(Compose UI test confirming checkout card renders zero `Allow` button + `1.5×` font scale check)*
1. **Red/Green:** Write `InlineApprovalRowTest` asserting `Allow` & `Always` nodes do **not** exist when `isHardBlocked = true`, and verify Light/Dark/OLED token contrast invariants in a JVM test (`MuseHubContrastTest.kt`).
2. Commit: `feat(core-ui): implement DESIGN.md theme tokens and reusable primitives`.

### Task 6: `:feature:*` Skeletons + `:feature:hub` (`L × K` Shell)
**Files:**
- Create minimal feature modules (`hub`, `workspace`, `queue`, `network`, `spoof`, `vault`, `more`) each exposing a clean Compose entry screen using `DESIGN.md` tokens (`Follow System`).
- Build `:feature:hub` real reactive `HubViewModel` reading `AccountDao` + `FolderDao` + `ApprovalDao` (`Warm in RAM` placeholder banner shows empty state honestly — zero fake accounts or fake quota numbers!).
- Add `HubScreen` implementing slim `36dp` inline search + `Split` icon, scrollable folder chips, `Warm in RAM` strip, unified `Accounts` roster, and `"Add account"` dialog (name, avatar preset, `SHARED_POOL` vs `DEDICATED_SLOT`, region preset).
- Tests: `HubViewModelTest.kt` *(Turbine: filter chips, search query filtering, account creation, two-phase deletion queue)*.
1. **Red/Green:** Verify filtering, empty state, and `Add account` persistence via `HubViewModelTest`.
2. Commit: `feat(feature-hub): add L x K Home shell and account creation`.

### Task 7: `:app` — Entry Point, Process Guard, Navigation & Manifest
**Files:**
- `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml` *(declares `allowBackup="false"`, `usesCleartextTraffic="false"`, `:slot1..:slot4` service stubs prepared for M3, `POST_NOTIFICATIONS`, adaptive icon)*
- `MuseHubApplication.kt` *(runs `ProcessGlobalConfig.setDataDirectorySuffix("slotN")` inside `:slotN` processes **before** any WebView loads; drains `PendingDeletionStore` placeholder hook on main process)*
- `MainActivity.kt` *(`enableEdgeToEdge()`, ThemeMode from DataStore defaulting to `Follow System`, `FLAG_SECURE` hook)*
- `MuseHubNav.kt` *(4-tab fixed opaque bottom bar on `< 600dp` + `NavigationRail` on `>= 600dp`; routes for `Hub`, `Queue`, `Network`, `More`, `Workspace`, `Split`, `Spoof`, `Vault`, `Broadcast`, `Downloads`)*
- Adaptive icon vector XMLs (`ic_launcher_foreground.xml`, `ic_launcher_background.xml`, `ic_launcher_monochrome.xml`) + `ic_stat_muse.xml` (`24dp` notification silhouette).
1. Commit: `feat(app): wire Hilt root, process guard, and adaptive navigation`.

### Task 8: M1 Full Verification Gate
1. Run: `./gradlew testDebugUnitTest lintDebug assembleDebug`
2. Inspect output for zero errors, zero lint fatal issues, and verified APK output under `app/build/outputs/apk/debug/`.
3. Push to GitHub and verify `.github/workflows/ci.yml` passes green on `ubuntu-26.04`.

---

## Follow-On Milestones (Queued After M1 Green)
- **M2 — Multi-Profile WebView Core:** `MULTI_PROFILE` gate, `ProfileCoordinator`, `TwoPhaseDeleter`, `WebViewPool` zero-reload resume, `cookieManager.flush()`, `hatch_sess` auth check, uploads & chunked `blob:/data:/http(s):` real-filename downloads, Live Isolation Self-Test.
- **M3 — Spoofing & Fail-Closed Proxy/WG (`2B-M1`):** `SpoofScriptBuilder`, `LiveLeakCheck`, `LocalProxyRelay` + Clash scan, `AmneziaWgEngine` (`VpnService.protect`), `TraceVerifier`, Fail-Closed Shield, `:slot1..:slotN` IPC + `Split 1×2`.
- **M4 — Auto-Approve, FGS & Notifications (`4A`):** Protocol-first approval detector (unopened Review banner + React pill fallback), `ApprovalPolicyEngine` + Hard Safety Guard, `Queue` / Agent Radar / Audit Log, `MuseHubWatchService` (`specialUse`), inline notification actions, quota reader.
- **M5 — Vault, Broadcast, Stats & `.mhbak` (`6A`):** Skills (`.md/.txt/.json`), `/slash` insert, Broadcast w/ recipient verification, Handoff draft, Task Board, Downloads & 7-day local stats, `.mhbak` AES-256-GCM export/import (`Merge` / staged `Replace`), Biometric lock (`biometric-compose:1.4.0`) & `FLAG_SECURE`.
- **M6 — Embedded `usque` WARP (`2B-M2`) & Polish:** Go `gomobile` `usque` AAR, per-account WARP identity reset, masked `WARP+`, bootstrap handshake region exits, endpoint scanner, R8/ABI splits, Baseline Profiles, release signing verification.