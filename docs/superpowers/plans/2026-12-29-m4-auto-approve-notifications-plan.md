# Muse Hub — Milestone 4 Plan (Auto-Approve Engine, FGS & Notifications)

**Goal:** Ship protocol-first unopened & background auto-approve (`L0-L3`) with an unbypassable Hard Safety Guard, cooldown/dedupe engine, passive quota parser, `Queue` / Agent Radar / Audit Log UI (`DESIGN.md` §6.3), Android 14-16+ `specialUse` Foreground Service, rich inline notification actions (`Allow` / `Always allow` / `Deny`), and fix M3 live `RouteStatusPill` + `killSwitch`/`allowAnySupported` persistence.

**Spec:** `docs/superpowers/specs/2026-12-29-muse-hub-design.md` (Decision 4A)
**Hard Rules:** Strict TDD (Red -> verify fail -> Green -> verify pass -> commit). Default `L0_OFF` for new profiles. NEVER auto-approve checkout/purchase/payment/billing/permanent-delete (nor expose one-tap Allow in notifications or UI). Register all `WebMessageListener`s strictly BEFORE first `loadUrl()`/`restoreState()` (Chromium #590820323). Never start `specialUse` FGS from `BOOT_COMPLETED` or `Application.onCreate()`. Zero silent credential capture.

## Tasks

### M4-1: `HardSafetyGuard` & `ApprovalPolicyEngine` (TDD — `:core:automation`)
- Files: `ApprovalModels.kt`, `HardSafetyGuard.kt`, `ApprovalPolicyEngine.kt`, `test/.../ApprovalPolicyEngineTest.kt`
- Exhaustive matrix: all 5 hard-blocked categories + heuristic checkout/price/card/delete detection (e.g., `stripe.com`, `$49.00`, `Link by Stripe`, `permanently delete`) ALWAYS return `DecisionOutcome.HardBlocked` even on `L3_AUTO`.
- Tier behavior: `L0_OFF` -> NotifyOnly; `L1_WATCH` -> NotifyWithActions; `L2_TRUST` -> AutoApprove iff exact/subdomain rule match; `L3_AUTO` -> AutoApprove non-blocked preferring `ALWAYS_RECIPIENT -> ALWAYS_ALLOW -> ALLOW_ONCE`.

### M4-2: `CooldownTracker` & `QuotaParser` (TDD — `:core:automation`)
- Files: `CooldownTracker.kt`, `QuotaParser.kt`, `test/.../CooldownAndQuotaTest.kt`
- Dedupe duplicate `approvalId`; enforce `5s` card cooldown, `10s` Review banner cooldown, `10m` untrusted snooze.
- Passive quota parser extracting weekly `%` (0..100), optional bonus/additional text, and UTC reset timestamp; returns null on unknown/ambiguous text (never invents numbers!).

### M4-3: `ApprovalWatcherScript` & `ApprovalBridge` (Chromium #590820323 safe)
- Files: `ApprovalWatcherScript.kt`, `ApprovalBridge.kt`, `test/.../ApprovalWatcherScriptTest.kt`
- Protocol/data-first DOM observer targeting `[data-testid="hatch-inline-approval-card"]` + `[data-hatch-approval-primary-action]` + React fiber/props fallback + localized labels (`en`, `zh-TW`, `zh-CN`, `ja`, `id`, `ko` incl. `"Don't send"` / deny variants) + React pill `div`/`span` fallback.
- Off-screen Review banner & Approvals side-panel discovery so unopened cards surface automatically.
- `MessageChannel` / Worker heartbeat (throttled when idle, zero busy-spin) + conditional `visibilityState = "visible"` override ONLY when `isWatched == true`.
- Wire `ApprovalBridge.attachBeforeFirstLoad(...)` inside `WebViewPool` strictly BEFORE `loadUrl()`/`restoreState()`.

### M4-4: `PendingApprovalStore`, `WatchHeartbeat` & `MuseHubWatchService` (`specialUse`)
- In-memory `StateFlow<List<PendingApproval>>` + Room `AuditEventEntity` deduped persistence.
- `MuseHubWatchService` with `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE`, `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`, compact persistent notification (`Pause watching` / `Stop`), self-stops cleanly when 0 profiles watch/stream/download/tunnel.
- Defensively catch `ForegroundServiceStartNotAllowedException`; only start from user-initiated foreground action.

### M4-5: Rich Notification Channels & Inline Action Receiver
- Channels: `pending_approval` (high priority), `new_reply`, `task_done_stall`, `vpn_guard`, `downloads`.
- `ApprovalNotificationPublisher`: `FLAG_IMMUTABLE` `PendingIntent`s; inline `Allow` / `Always allow` / `Deny` for standard cards; **ONLY `Open chat` / `Deny` for hard-blocked cards**; lock-screen privacy toggle hides host/snippet.
- `ApprovalActionReceiver` executing pending action back through `ApprovalBridge` + updating `AuditEventEntity`.

### M4-6: `:feature:queue` UI (`Pending`, `Activity`, `Agent Radar`), M3 Follow-ups & `Hub` Wiring
- `:feature:queue`: `DESIGN.md` §6.3 segmented tabs (`Pending N | Activity | Tasks`), `InlineApprovalRow` (compile-time no-`Allow` on hard-blocked!), 4-col Agent Radar KPI strip (`Working | Review | Blocked | Sleeping`), Audit Log with 1-tap `Undo` / `Revoke`.
- `:feature:hub`: Live `Queue` amber badge count, live `RouteStatusPill` bound to `TunnelManager.states`, inline approval expansion on pending account rows, `L0-L3` toggle in Quick Control Sheet & long-press menu.
- `:feature:network`: Persist `killSwitch` and `allowAnySupported` to `TunnelConfigEntity` across restarts.

### M4-7: M4 Verification Gate & Runtime Review
- Run `testDebugUnitTest lintDebug assembleDebug`.
- Verify zero `MissingForegroundServiceType` or `PendingIntent` lint errors; confirm `ic_stat_muse.xml` is now actively used.
