# Muse Hub — Milestone 5 Plan (Vault, Broadcast, Stats, .mhbak Backup & Biometric Lock)

**Goal:** Ship AES-256-GCM `.mhbak` backup/restore (per-app & per-profile, Merge / validated Replace, cookies OFF default), Vault & Skills (`.md/.txt/.json` import, `/slash` quick insert, secret-free team JSON transfer), Broadcast w/ recipient verification, cross-account Handoff & Task Board, Downloads & 7-day local stats (`DESIGN.md` §6.9), Biometric App Lock (`biometric-compose:1.4.0`), Notification Lock-Screen Privacy toggle, and Hub `< 20%` quota handoff nudge.

**Spec:** `docs/superpowers/specs/2026-12-29-muse-hub-design.md` (Decision 6A, §9)
**Hard Rules:** Strict TDD (Red -> verify fail -> Green -> verify pass -> commit). Never export Keystore ciphertext. Session cookie export MUST default OFF. Never auto-approve or auto-send broadcasts without explicit recipient verification. Zero secrets/passphrases logged.

## Tasks

### M5-1: `MhbakCodec` & `BackupPayload` (TDD — `:core:backup`)
- Binary envelope: `MHBAK` (5B) + version `0x01` (1B) + scope (1B: APP/PROFILE) + flags (1B: bit0=INCLUDE_COOKIES) + iterations BE (4B, default 600_000, bounded 100k..2M) + salt (16B) + IV (12B) + payloadLen BE (4B) + AES-256-GCM ciphertext+tag.
- Bind full header `[0..43]` as GCM AAD; wipe `CharArray` passphrase after key derivation.
- Tests: round-trip (app & profile), wrong passphrase, tampered header/scope/flags/ciphertext, rejected KDF DoS bounds, empty passphrase rejection.

### M5-2: `BackupMergePlanner` & `BackupService` (TDD — `:core:backup`)
- Pure JVM `BackupMergePlanner`: idempotent `Merge` matching by UUID + `(accountId, category, hostPattern)` while keeping hard-blocked rules rejected; `Replace` validates full graph before replacing tables inside a Room transaction (automatic rollback on failure).
- `BackupService`: collects Room entities + re-wrapped `SecretVault` plaintext secrets (never Keystore blobs) + optional cookies only when opted in; writes/reads via SAF `Uri` on `Dispatchers.Default`/`IO`.

### M5-3: `SkillImportParser` & `HandoffAdvisor` (TDD — `:feature:vault`)
- Pure JVM `SkillImportParser`: parses `.md`, `.txt`, and `.json` skills/team packs (strips any secret-like fields on team transfer, normalizes `/slash` command slug).
- Pure JVM `HandoffAdvisor`: suggests best target account (`>= 50%` quota, non-sleeping) when any active account drops `< 20%`; builds trimmed context handoff draft.

### M5-4: `:feature:vault` UI (`Vault & skills` + `Broadcast, Handoff & Tasks`)
- `VaultRoute` (`DESIGN.md` §6.7): slim search, `Skills N | Prompts N | Stock` tabs, `.md/.txt/.json` SAF import, spacious `64dp` rows w/ mono `/command`, secret-free team JSON export.
- `BroadcastRoute` (`DESIGN.md` §6.8): `Broadcast | Handoff | Tasks` tabs, explicit destination checkboxes w/ low-quota amber warning, `Continue in another account` draft review, and real `TaskDao` board.
- Wire quick `/prompts` chip bar into `WorkspaceScreen` & `< 20%` handoff nudge into `HubScreen`.

### M5-5: `Downloads & 7-Day Local Stats`, Backup UI, Privacy Toggle & `BiometricLock` (`:feature:more` + `:app`)
- `DownloadsStatsScreen` (`DESIGN.md` §6.9): `Downloads/Muse Hub` SAF folder banner, `64dp` file rows (`Open`/`Share`), 3-col KPI (`Tasks run | Auto-ok | Blocked`), 7-bar monochrome chart, UTC-aware weekly reset table.
- `MoreScreen` (`DESIGN.md` §6.10): `.mhbak` Export App / Export Profile / Import (Merge or Replace) + passphrase dialog + `Include session cookies` (OFF default w/ warning); **Hide notification previews** toggle wired into `MainActivity.wireAutomationBridge()`; **Biometric App Lock** using `androidx.biometric:biometric-compose:1.4.0` inside `ComponentActivity` (zero `FragmentActivity`!); link rows to `Vault & skills`, `Broadcast & tasks`, and `Downloads & stats`.

### M5-6: M5 Verification Gate & Review
- Run `testDebugUnitTest lintDebug assembleDebug`.
- Review backup crypto, cookie OFF default, zero secret logging, and `DESIGN.md` compliance.
