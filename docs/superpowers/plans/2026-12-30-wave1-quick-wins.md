# Wave 1 — Quick Wins Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix top-bar stray `v`, remove MWB import completely, and accept `session=ses_…` / `{"session":"ses_…"}` session imports.

**Architecture:** BUG-1 is a one-line Compose text fix + a shared chevron-down icon in `core:ui`. FEAT-1 deletes `MwbImporter`, its `BackupService`/`MoreViewModel`/`MoreScreen` wiring, its test, and the MWB-only Bouncy Castle dependency. FEAT-3 extends `SessionCookieImportParser` (existing import entry point used by `WorkspaceViewModel`) with a strict two-format session-ID extractor; all existing Cookie-Editor JSON formats stay intact.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), kotlinx.serialization, JUnit 4, Gradle.

**Spec:** Wave 1 tickets BUG-1 / FEAT-1 / FEAT-3 (user message, 2026-12-30). No fuller spec doc exists for this wave.

## Global Constraints

- Branch `wave1-quick-wins` in `.worktrees/wave1-quick-wins`; never commit on `main`.
- Touch only files these three tickets require. Keep all other import/export formats (`.mhbak`, Cookie-Editor JSON array / `{cookies:[…]}` / flat cookie map) intact.
- FEAT-3 ruling (autonomous default per ticket): strictly the two named formats — bare `ses_…` alone is rejected with an actionable message. Rationale: ticket default; avoids silently accepting pasted fragments. Cost if wrong: user re-pastes with `session=` prefix (error message says exactly that).
- FEAT-3 mapping ruling: the extracted `ses_…` value is imported as the `hatch_sess` cookie (HttpOnly, `.muse.ai`), because `CookieAuthProbe` authenticates only `hatch_sess`; a literal cookie named `session` would never log the profile in. Cost if wrong: a server expecting a literal `session` cookie ignores it — but no such expectation exists in this codebase.
- Errors never echo the pasted secret value. Parse failure = no cookie import call (no partial state).
- MuseHubColors/text styles only; no hardcoded new colors. Touch targets stay ≥48dp (top-bar row already is).
- Verification before completion: `./gradlew testDebugUnitTest lintDebug assembleDebug` green, plus zero-reference greps for MWB and the stray-`v` string.

## Review Focus

- Pasted `session=ses_…` with surrounding whitespace/newlines → accepted (trim).
- Bare `ses_…`, `session=`, `{"session":""}`, `{"session":"abc"}`, `{"session":123}`, garbage → rejected, actionable message, nothing imported.
- Value containing `;`, whitespace, or a second line (injection/truncation) → rejected, not scrub-truncated into a plausible token.
- Existing formats (`hatch_sess` flat map with non-`ses_` values, arrays) → unchanged behavior.
- MWB removal leaves `.mhbak` export/import working; no dangling `BackupOp`, launcher, ViewModel, or service references (compile + grep prove it).

---

### Task 1: BUG-1 — stray `v` in workspace top bar

**Files:**
- Modify: `feature/workspace/src/main/kotlin/com/bidunnn/musehub/feature/workspace/WorkspaceScreen.kt:160` — `"${account.displayName} v"` → `account.displayName`; the row already opens the Quick Account Sheet, so add a dropdown chevron affordance.
- Modify: `core/ui/src/main/kotlin/com/bidunnn/musehub/core/ui/components/MuseIcons.kt` — add `MuseChevronDownIcon` mirroring `MuseChevronRightIcon` (Canvas path, same stroke), used after the name at 16dp, `colors.textSecondary`.

**Interfaces:**
- Consumes: nothing.
- Produces: `MuseChevronDownIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 16.dp)`.

- [ ] **Step 1: RED** — grep proof of the bug: `grep -rn 'displayName} v' feature/workspace/src` matches once. (No Compose UI-test harness exists in `:feature:workspace`; the string is a literal in source, so source grep + compile + lint is the checkable test. Do not add a UI-test stack for one literal.)
- [ ] **Step 2: Fix** — remove ` v`; add chevron icon next to the name inside the clickable row (dropdown behavior unchanged).
- [ ] **Step 3: GREEN** — same grep: zero matches; `./gradlew :feature:workspace:compileDebugKotlin` passes.

### Task 2: FEAT-3 — flexible session import parser (do before FEAT-1: independent, test-first)

**Files:**
- Modify: `core/webview-engine/src/main/kotlin/com/bidunnn/musehub/core/webviewengine/SessionCookieImportParser.kt`
- Test: `core/webview-engine/src/test/kotlin/com/bidunnn/musehub/core/webviewengine/SessionCookieImportParserTest.kt`
- Modify: `feature/workspace/.../WorkspaceScreen.kt` import dialog helper text (mention both new formats; title `Import session`).

**Interfaces:**
- Produces: `SessionCookieImportParser.parseSessionId(raw: String): AppResult<String>` — trims; accepts `session=ses_…` (optional spaces around `=`) and JSON object whose `session` string value is the ID; validates `^ses_[A-Za-z0-9._-]+$`; bare `ses_…` rejected. `parse()` routes both formats to a single `ImportedCookie(name="hatch_sess", httpOnly=true, domain=".muse.ai", path="/", secure=true)`. Existing JSON shapes unchanged. Failure messages actionable and secret-free, e.g. `Invalid session. Paste session=ses_… or {"session":"ses_…"}.`

- [ ] **Step 1: Write failing tests** — plain `session=ses_abc123` → success, value `ses_abc123`, name `hatch_sess`; JSON `{"session":"ses_abc123"}` → same; `"\n  session=ses_abc123 \n"` and multiline-wrapped JSON → success; failures: `""`, `"  \n "`, `"ses_abc123"` (bare), `"session="`, `"session=abc123"`, `"session=ses_abc123; Evil=1"`, `"session=ses_abc def"`, `{"session":""}`, `{"session":"abc"}`, `{"session":123}`, `{"session":"ses_abc\ndef"}`; existing tests still pass untouched.
- [ ] **Step 2: Run** `./gradlew :core:webview-engine:testDebugUnitTest --tests "*SessionCookieImportParserTest*"` → RED (new failures; old tests pass).
- [ ] **Step 3: Implement** `parseSessionId` + routing in `parse()` (only when input is plain `session=…` or a JSON object containing key `session`; everything else takes the existing path). No changes to `WorkspaceViewModel` (it already surfaces `parsed.error.message` and imports only on success).
- [ ] **Step 4: Run** same command → GREEN.
- [ ] **Step 5: UI copy** — update dialog helper text in `WorkspaceScreen.kt`.

### Task 3: FEAT-1 — remove MWB import completely

**Files:**
- Delete: `core/backup/src/main/kotlin/com/bidunnn/musehub/core/backup/MwbImporter.kt`
- Delete: `core/backup/src/test/kotlin/com/bidunnn/musehub/core/backup/MwbImporterTest.kt`
- Modify: `core/backup/.../BackupService.kt` — delete `importMwbFromUri` + `MwbImportSummary` (and now-unused imports).
- Modify: `feature/more/.../MoreViewModel.kt` — delete `importMwb`.
- Modify: `feature/more/.../MoreScreen.kt` — delete `IMPORT_MWB` op, launcher, nav row, dialog branch; dialog helper text → `.mhbak` only.
- Modify: `core/backup/build.gradle.kts` — remove `implementation(libs.bcprov)`.
- Modify: `gradle/libs.versions.toml` — remove `bcprov` version + library (only if no other module uses it; grep first).
- Modify: `app/proguard-rules.pro` — remove Bouncy Castle dontwarn block.

**Interfaces:**
- Consumes: nothing. Produces: nothing (removal). `.mhbak` paths in `BackupService`/`MoreScreen` unchanged.

- [ ] **Step 1: RED** — `./gradlew :core:backup:testDebugUnitTest` green at baseline proves MWB tests exist; deletion is verified by grep + compile (removal ticket; no new behavior to test).
- [ ] **Step 2: Delete/edit** exactly the files above. Grep `bcprov` across all `build.gradle.kts` before touching the catalog.
- [ ] **Step 3: GREEN** — `grep -rniE 'mwb|muse-workspace|bcprov|bouncycastle'` over `app core feature gradle` (excluding `docs/`) → zero matches in code; `:core:backup:testDebugUnitTest :feature:more:compileDebugKotlin` pass.

### Task 4: Full verification

- [ ] `./gradlew testDebugUnitTest lintDebug assembleDebug` — paste summary.
- [ ] Zero-reference greps: MWB (above), `displayName} v`, `importMwb`.
- [ ] `git status` shows only ticket-scoped files (+ this plan + ledger under `.superpowers/`, git-ignored).
