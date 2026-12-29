# Muse Hub — Milestone 2 Implementation Plan (Multi-Profile WebView Core)

> **Status:** Draft awaiting approval before starting M2 TDD execution.
> **Spec:** docs/superpowers/specs/2026-12-29-muse-hub-design.md
> **Toolchain:** Gradle 9.9.4 · AGP 9.5.3 · Kotlin 2.5.0 · KSP 2.3.16 · compileSdk 37 · targetSdk 36 · minSdk 29

## Goal
Deliver a strictly isolated, zero-reload multi-profile WebView engine backed by androidx.webkit ProfileStore, two-phase safe deletion, cold-kill state snapshots, hatch_sess auth detection, real-filename chunked blob/data/http(s) downloads, multi-select uploads, and a live Isolation Self-Test inside More.

## Tasks (Strict TDD: Red -> Green -> Verify -> Commit)
1. **M2-1 WebViewCapabilities & MULTI_PROFILE Gate:** Probe WebViewFeature flags + provider version; show blocking Update Android System WebView screen if MULTI_PROFILE is unavailable (never fall back to shared cookie jar).
2. **M2-2 CookieAuthProbe (TDD):** Parse Cookie header for hatch_sess (+ secondary hatch_native_auth_device, hatch_gw, hatch_vml); distinguish LOGGED_IN, LOGGED_OUT, UNKNOWN.
3. **M2-3 DownloadFilenameSanitizer (TDD):** RFC 5987 Content-Disposition parsing, traversal scrubbing, download.bin replacement from MIME, collision-safe deduplication.
4. **M2-4 WebViewPoolPolicy (TDD):** Memory-aware budget (LOW=2, BALANCED=3, MAX=4) + LRU eviction protecting visible, pinned Keep-Alive, streaming, voice-call, and downloading tabs.
5. **M2-5 TwoPhaseDeleter & IsolationSelfTest:** Drain pending_profile_deletions on cold start BEFORE any WebView initializes; expose Live Isolation Self-Test report in More.
6. **M2-6 WebViewPool & :feature:workspace Live Host:** MutableContextWrapper reparenting without reload, cookieManager.flush(), atomic capped saveState (<=512 KB), strict SSL handler.cancel(), zero dark-mode flash, ; wv stripping, onShowFileChooser uploads, chunked blob:/data:/http(s): SAF downloads, same-profile window.open scoping.
7. **M2-7 Verification Gate & Device Smoke Test:** Run testDebugUnitTest lintDebug assembleDebug + verify two accounts stay logged into separate sessions with zero leakage and resume without refresh.
