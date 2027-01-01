# Muse Hub — Design System (`DESIGN.md`)

**Package:** `com.bidunnn.musehub`  
**Platform:** Native Android (Kotlin + Jetpack Compose + Material 3)  
**Approved Direction:** **Unified `L × K` System** — Slim inline search + `Split` view toggle + live `Warm in RAM` peeks + folder chips + quota-ring avatars + calm unified account roster + native 4-tab navigation.  
**Default Theme:** **Follow System** (full Light / Dark parity + optional Pure OLED Black toggle).

---

## 1. Design Principles

1. **Software-First, Zero Gimmicks:** Built like a fast, trustworthy multi-account Android utility — no forced physical metaphors (no wallet cards, flight tickets, or editorial magazine layouts).
2. **Neutral Surfaces, Semantic Color Only:** UI chrome stays calm neutral gray/white (Light) or matte charcoal (Dark). Color appears **only** to communicate real state (verified tunnel, review pending, payment blocked, active secondary slot, low quota).
3. **Calm Density & Instant Scan:** Show only what helps the user act — avatar with quota ring, account name, region/level, 1-line live status, and one focal action. Inline `Allow / Always / Deny` buttons appear **only** when an approval is actually pending.
4. **Honest Safety & System Limits:** Payments/billing/permanent deletes never display a one-tap `Allow` button. Unverified VPN exits never appear connected. Stock WebView spoofing limits are stated plainly in UI copy.
5. **Android-Native Ergonomics:** Respect predictive back gestures (no draggable floating edge pills competing with system back), edge-to-edge system bars, `WindowInsets.ime`, `>= 48dp` touch targets, and dynamic font scaling.

### Anti-Patterns (Strictly Forbidden)
- **No** purple/cyan/pink neon gradients or glowing borders.
- **No** heavy full-screen blur or glassmorphic cards behind dense scrolling lists or live WebViews.
- **No** bulky permanent bottom search bar stealing vertical height.
- **No** traffic-light rainbow card stacks (avoid wrapping consecutive cards in saturated yellow/red/green fills).
- **No** tracked ALL-CAPS micro-eyebrow labels (`AUTO-APPROVE`, `HANDLED TODAY`, `SAFETY GUARD`) or decorative `01 / 02 / 03` numbering.
- **No** rounded-square icon tiles crammed inside every settings row.
- **No** monospace worn as aesthetic decoration — reserve monospace strictly for technical strings (domains, paths, `/slash` commands, coordinates, process slots, `cdn-cgi/trace` keys).
- **No** pure-white flash when launching a WebView in Dark/OLED mode.

---

## 2. Color Tokens (WCAG AA Verified)

**Theme Mode Setting:** `Follow System` *(default)* · `Light` · `Dark` · `Pure OLED` *(switch inside Appearance)*.

| Role Token | Light | Dark | Pure OLED | Usage |
|---|---|---|---|---|
| `bg.canvas` | `#F2F3F5` | `#111214` | `#000000` | Screen background |
| `bg.surface` | `#FFFFFF` | `#1A1C20` | `#0D0E10` | Grouped sheets, cards, bottom bar, popovers |
| `bg.well` | `#F5F6F8` | `#23262C` | `#16181C` | Recessed inputs, chat snippet wells, secondary buttons |
| `border.subtle` | `#E4E6EB` | `#282B32` | `#1F2228` | `1dp` card outlines & inset dividers |
| `border.strong` | `#CFD3DC` | `#393D47` | `#2E323B` | Focused outlines, disabled switch tracks, split handle |
| `text.primary` | `#14161A` | `#F1F2F5` | `#F1F2F5` | Headings, account names, primary body |
| `text.secondary` | `#525763` | `#A5AAB5` | `#A5AAB5` | Subtitles, secondary copy |
| `text.tertiary` | `#636976` | `#838996` | `#838996` | Timestamps, meta labels, inactive icons |
| `cta.container` | `#14161A` | `#F1F2F5` | `#FFFFFF` | Primary buttons (`Allow`, active segmented pill, `+`) |
| `cta.onContainer` | `#FFFFFF` | `#111214` | `#000000` | Text/icons on primary CTA |
| `nav.indicator` | `#E6E9EE` | `#2A2D35` | `#23262C` | Active bottom-nav pill fill |
| `status.ok` | `#147A53` | `#45BC8A` | `#45BC8A` | Verified VPN/WARP, live reply, passed self-test |
| `status.okContainer` | `#E6F4EE` | `#162922` | `#12231C` | Subtle pill wash for verified status |
| `status.review` | `#9E5900` | `#F0AA43` | `#F0AA43` | Pending approval, low quota (`< 20%`), handoff nudge |
| `status.reviewContainer` | `#FEF4E2` | `#292114` | `#231C10` | `Review` chip fill & subtle approval callout |
| `status.reviewBorder` | `#F2D29B` | `#52401E` | `#4A3A1B` | Pending card border highlight |
| `status.danger` | `#B82824` | `#EE6B67` | `#EE6B67` | Payment lock, fail-closed block, `Deny`, destructive actions |
| `status.dangerContainer` | `#FDECEB` | `#2B1817` | `#241413` | Locked host readout well |
| `status.streamAlt` | `#2563EB` | `#6DA7FF` | `#6DA7FF` | Secondary split-pane active indicator (`S2`) only |

### Verified Contrast Benchmarks
- `text.primary` on `bg.surface`: Light `18.11:1` · Dark `15.24:1` · OLED `18.76:1`
- `text.secondary` on `bg.surface`: Light `7.24:1` · Dark `7.33:1`
- `text.tertiary` on `bg.canvas` / `bg.surface`: Light `4.96:1` / `5.51:1` · Dark `5.34:1` / `4.86:1`
- `status.ok` on `bg.surface` / `okContainer`: Light `5.33:1` / `4.71:1` · Dark `7.16:1` / `6.41:1`
- `status.review` on `bg.surface` / `reviewContainer`: Light `5.41:1` / `4.96:1` · Dark `8.56:1` / `7.97:1`
- `status.danger` on `bg.surface` / `dangerContainer`: Light `6.24:1` / `5.46:1` · Dark `5.63:1` / `5.57:1`

### Material 3 Mapping
Map tokens through a custom `MuseHubColors` `CompositionLocal` + `lightColorScheme` / `darkColorScheme` (`dynamicColor` optional OFF by default so semantic states never shift unexpectedly across OEM wallpapers).

---

## 3. Typography

- **UI Sans:** `Plus Jakarta Sans` (or `Roboto Flex` / system sans fallback; static weights `400 Regular`, `500 Medium`, `600 SemiBold`, `700 Bold`). Always enable `fontFeatureSettings = "tnum"` on numeric readouts (`78%`, `12 ms`, reset countdowns, chart bars).
- **Technical Mono:** `JetBrains Mono` (`400`, `500`) — **strictly** for domains (`docs.google.com`, `stripe.com`), filenames (`tokyo_launch_memo.pdf`), `/slash` commands (`/pr`, `/jp`), GPS/IANA strings (`Asia/Tokyo`), slot IDs (`:slot1`), and `cdn-cgi/trace` keys.
- **Casing:** Sentence case everywhere. No tracked uppercase eyebrows.

| Role | Size | Weight | Line Height | Tracking | Usage |
|---|---|---|---|---|---|
| `screenTitle` | `22sp` | `700 Bold` | `28sp` | `-0.02em` | Top-level titles (`Muse Hub`, `Queue`, `Network`, `More`) |
| `kpiValue` | `20sp` | `700 Bold` | `24sp` | `-0.01em` | 7-day stats & Radar counts (`tnum`) |
| `subTitle` | `17sp` | `700 Bold` | `22sp` | `-0.01em` | Pushed screen headers (`Split view`, `Vault & skills`) |
| `sectionHeader` | `13sp` | `600 SemiBold` | `18sp` | `0` | Section labels (`Warm in RAM`, `Accounts`, `Backup & restore`) |
| `rowTitle` | `14sp` | `600 SemiBold` | `20sp` | `0` | Account names, skill titles, primary setting rows |
| `body` | `13sp` | `400 Regular` | `18sp` | `0` | Descriptions, chat previews, helper text |
| `control` | `12sp` | `600 SemiBold` | `16sp` | `0` | Buttons, segmented tabs, chips, nav labels |
| `meta` | `11.5sp` | `400 Regular` | `15sp` | `0` | Timestamps, secondary subtitles, quota reset lines *(hard floor: `11sp` readable text)* |
| `monoData` | `11sp` | `500 Medium` | `15sp` | `0` | Hosts, filenames, `/commands`, `:slotN` |

---

## 4. Layout, Spacing & Elevation

- **Base grid:** `4dp` (`4, 8, 12, 16, 20, 24dp`).
- **Horizontal margin:** `16dp` phones · `24dp` tablets/foldables.
- **Section gap:** `16–20dp` between groups · `8–12dp` between adjacent cards.
- **Minimum row height:**
  - Single-line list/settings row: `48dp`
  - Two-line list/settings row (`Backup & restore`, `Skills`, `Downloads`): **`56dp` minimum** (`10–12dp` vertical padding so subtitles never crowd dividers).
- **Minimum touch target:** `48 × 48dp` for every tappable icon, chip, button, and nav destination (visual glyph/pill may be smaller inside padded bounds).
- **Corner radii (concentric rule: `outer = inner + padding`):**
  - Grouped cards / primary containers: `18dp`
  - Live peek cards / split panes: `16dp`
  - Standard sub-cards / notification preview: `14–16dp`
  - Inline search pill: `18dp` (`36dp` height, slim compact — never `52dp+` bloated)
  - Primary / secondary buttons: `10dp` (`40dp` visual inside `48dp` hit box)
  - Folder chips / status pill / toggle: `Full (999dp)`
  - Bottom sheets: `26dp` top corners
- **Elevation:** Flat tonal separation + `1dp` `border.subtle` hairlines. No heavy drop shadows on Dark/OLED surfaces; subtle `2dp` elevation shadow only on bottom modal sheets.
- **Edge-to-Edge & Insets:** Full `enableEdgeToEdge()`, padding top content by `statusBars`, bottom bar by `navigationBars`, and chat/composer views by `ime` + `navigationBars` cleanly.

---

## 5. Adaptive Navigation & Form Factors

### Compact Width (`< 600dp` — Phones)
- **4-destination fixed opaque bottom bar** (`height = 68dp + navBarInset`, `bg.surface`, `1dp` top `border.subtle`):
  1. `Hub` — Grid icon
  2. `Queue` — Inbox icon *(amber numeric badge only when `pendingCount > 0`)*
  3. `Network` — Shield icon *(renders in `status.ok` when verified tunnel is active; `status.danger` when dropped/blocked)*
  4. `More` — Overflow/dots icon *(Vault & Skills, Broadcast & Tasks, Downloads & Stats, Backup, Security, Settings)*
- Active destination uses a `48 × 28dp` pill in `nav.indicator` with `text.primary` icon/label.

### Medium / Expanded Width (`>= 600dp` — Foldables & Tablets)
- Replace bottom bar with a left `NavigationRail` (`80dp`).
- `Hub` expands into master-detail (Account roster on left `340dp`, Live Chat or `Queue` on right).
- `Split View` automatically upgrades from stacked `1×2` to side-by-side `2×1` (or `2×2` on `>= 840dp` tablets).

---

## 6. Screen Specifications

### 6.1 Hub (`L × K` Unified Home)
Vertical order from top to bottom:
1. **Compact Header (`48dp`):** `Muse Hub` title (left) · Tappable `WARP` route status pill (`● SG · 12ms`) · Circular `+` Add account button (`40dp` visual / `48dp` target).
2. **Utility Row:** Slim `36dp` inline search pill (`Search chats, accounts, /skills`) + adjacent `36 × 36dp` `Split` view icon button. Collapses smoothly on deep scroll; tapping search focuses inline filtering across accounts, chats, and `/skills`.
3. **Folder / Filter Chips (horizontal scroll):** `All`, `Work` (custom folders), `Review N` *(amber-tinted only when `N > 0`)*, `Pinned`, `Sleep`.
4. **`Warm in RAM` Strip:** Header shows `X / Y · Z watching · No reload`. Horizontally scrollable live mini-preview cards (`~164dp` wide) featuring:
   - Quota-ring avatar + name + `CC %`
   - Subtle recessed 2-line live chat snippet (`bg.well`)
   - Bottom status dot (`Review` amber / `Live` green) + `Resume` action
   - Single tap opens immediately with **zero page reload**.
5. **`Accounts` Unified Roster:** One grouped `bg.surface` container (`18dp` radius) with inset hairline dividers aligned under text (`start = 64dp`):
   - **Pending approval row (inline expand):** Shows quota-ring avatar, name, `CC · L2 · %`, amber mono host line (`Upload: docs.google.com (2 files)`), and compact `Allow` (primary) · `Always` (`bg.well`) · `Deny` (`status.danger` text).
   - **Standard active row:** Quota-ring avatar, name (+ subtle pin icon if Keep-Alive), subtitle (`JP · L2 · Streaming reply`), right-aligned `%` quota.
   - **Payment-locked row:** Crimson lock icon with **`8dp` explicit horizontal gap** before `Open` (never one-tap `Allow`).
   - **Sleeping row:** Dimmed avatar (`alpha 0.45`), `0 MB RAM`, right-aligned `Wake` button (`bg.well`).
   - **Long-press menu:** Resume Latest Chat · Open in Split · Network & Region · Spoof Identity · Auto-Approve (`L0–L3`) · Pin Keep-Alive (max 4) · Sleep / Wake · Export Profile `.mhbak` · Delete (two-phase confirmation).
6. **Smart Quota Handoff Nudge *(contextual only when an active account `< 20%`)*:** Single slim row (`Research 17% → Move chat to Writing (91%)  ›`).

### 6.2 Workspace (Live `muse.ai` Chat)
- **Zero-Flash Launch:** Set WebView background color to `bg.canvas` before attaching.
- **Slim Honest Top Bar (`52dp`):** `←` Back (returns Home **keeping profile warm**!) · Avatar + Account Name `▾` (opens Quick Control Sheet) + 1-line subtitle (`JP · 34 ms · L2 Trust`) · `Split` icon · `Downloads` icon. No side-edge floating pill.
- **Live Chat Viewport:** Full remaining height, proper `ime` inset handling (CJK composition safe), native `window.open` popups isolated to opener profile.
- **Contextual Overlays:**
  - **Download Saved Toast:** Real filename (`tokyo_launch_memo.pdf`), size, SAF destination, `Open` action.
  - **Quick `/Prompts` & Skills Strip:** Compact horizontal chips right above composer when focused or toggled (`/Summarize`, `/TZ sync`, `/Skill: PR`).
- **Quick Account & Control Sheet (Bottom Sheet on `Name ▾`):**
  1. `Warm accounts (no reload)` horizontal avatar switcher (active ring).
  2. `Auto-approve level` 4-way segmented selector (`L0 Off | L1 Watch | L2 Trust | L3 Auto`) with red lock note `Payments blocked`.
  3. Clean `52dp` action rows: `Region & device spoof`, `Copy timezone sync prompt`, `Downloads & uploads`, `Sleep & keep login` (destructive red text).
- **Fail-Closed Shield Interstitial:** Whenever tunnel drops, reconnects, or `cdn-cgi/trace` country ≠ target region, replace WebView viewport with a calm matte `bg.canvas` screen showing a `border` `status.danger` summary (`Expected` vs `Detected` exit, `0 B leaked`), primary `Retry tunnel`, secondary `Switch endpoint / region`, and text link `Sleep profile`.

### 6.3 Queue (Cross-Account Approvals, Radar & Audit)
- Segmented tabs: `Pending N` | `Activity` | `Tasks`.
- **`Pending`:**
  - Standard approval card (`bg.surface`, `status.reviewBorder` outline): avatar, account, relative time + `Unopened card in bg`, category chip (`Upload`, `Browse`, `Action`), mono host well, `Allow` · `Always allow` · `Deny`.
  - Hard-blocked payment/checkout/delete card (`status.danger` border): padlock icon, `Hard Safety Guard · Manual only`, `status.dangerContainer` host well (`stripe.com · $49.00`), **`Review in <Account>`** · **`Deny`** *(never `Allow`)*.
- **`Agent radar` KPI Card:** 4 equal columns divided by vertical hairlines — `Working` · `Review` · `Blocked` · `Sleeping` (`tnum`).
- **`Recent audit log`:** Chronological rows showing account + `toolAction` + timestamp (`HH:mm:ss`, `tnum`); safe target (`repository · branch · path`) with ellipsis; decision pill (`ALLOW`, `ALWAYS_ALLOW`, `DENY`, `SKIP`, `BLOCKED`, `FAILED`) + trigger badge (`bg`, `serial`, `stack n/m`, `toggle`); `Revoke trust` only when a trust rule was created; expandable diagnostics with `Copy diagnostic JSON (redacted)`; filters `All / Allowed / Skipped / Blocked / Failed` and `Copy recent log (redacted)`. Hard-blocked cards log `BLOCKED` and safe cards continue.

### 6.4 Split View (`1×2` / `2×1` Live Monitor)
- Header (`48dp`): `← Split view` · layout toggle (`1×2` / `2×1` / `2×2` tablet) · live `RAM` usage bar (`2.1 / 4.0 GB`).
- Two isolated live slots with thin `32dp` slot chrome (status dot, `S1 · Main`, route & `%`, maximize `⤢` button), inline approval strip if pending, and slim `:slotN` composer footer.
- Centered draggable divider handle (`44 × 4dp` pill, `24dp` hit area).
- Bottom horizontal slot-swap strip (`S1`–`S5+`, tap to load into focused pane).
- Caption notes process isolation when separate proxies are active.

### 6.5 Network (Built-In WARP & Per-Account VPN)
- Header: `Network` + transport subtitle (`WARP · MASQUE`).
- **Hero Status Card:** Live status dot + explicit state text (`Verified · SG (SIN)`, `Disconnected`, `Connecting...`, `Blocked / Error`), **clearly separated `Connect` and `Disconnect` buttons** (replacing the static combined toggle), `tnum` RTT/protocol/ID line (`12 ms · HTTP/3 · Free WARP ID #A4`), **Muse-supported exit selector pills** (`SG`, `US`, `JP`, `UK`, `DE`, `+45`), and honest verification note (`Exit verified via cdn-cgi/trace before page loads`). Blocked state adds an inline `Retry tunnel` action.
- **3-Up Quick Actions:** `Scan nodes` · `Reset WARP` · `Proxy / WG` (expands the `.conf` import + proxy relay panel).
- **Tunnel Settings Card:** `Fail-closed kill switch` toggle (`MuseSwitch`) · `Transport fallback` (`WG → AWG → H3 → H2`) · `WARP+ license key` (masked, never logged) · `Bootstrap handshake` (for country exit selection).
- **`Routes by account` Table:** Account · Exit & RTT · Status (`Verified` / `Blocked` / `Reconnecting` / `Disconnected`). Accounts sharing a `.conf` show a `Shared · N profiles` pill (`bg.well`, `text.secondary`, `999dp` radius, `Meta` style) under the account name; row min height `64dp` when shared. Bottom-nav Network shield reflects live tunnel state (`status.ok` when verified, `status.danger` when dropped/blocked).
- **`Tunnel Conflict Sheet`:** `bg.surface`, `26dp` top radius, `MuseHubColors` tokens only. Title `Tunnel conflict`, body naming active and requested profiles/exits, three two-line option rows (`Switch tunnel to <B>` primary `cta.container`/`cta.on-container`; `Share <A>'s active exit`; `Keep <A> active` secondary `bg.well`/`text.primary`), text `Cancel`. Rows `>= 48dp` touch target, `heightIn(min = 56.dp)`, no fixed heights so 1.5x font scale never clips; TalkBack announces title, affected names, and each option subtitle.
- **`SharedConfigActionSheet`:** same tokens/radius/targets; title per operation (`Disconnect/Edit/Change region/Reset WARP ID/Delete shared config?`), body `Profiles share this VPN config: <names>.`, options `Apply to all` and `Clone / assign separate config` plus `Cancel`.
- **`Auto-switch on open` preference row:** `MuseSwitch` in the Tunnel Settings card (default OFF); subtitle `When another profile opens, switch tunnel and fail-close the old one`.

### 6.6 Spoof & Identity (Per-Profile)
- Header: `← Spoof & identity` + account/bundle subtitle.
- `Region preset (Muse-supported)` horizontal selector (aligned to editable 50+ country registry).
- Coherent signal toggle rows (`56dp` min): `User agent & CH`, `Timezone (IANA)`, `Language / Locale`, `Mock GPS coords`, `WebRTC leak shield`, `Canvas / Audio noise` *(OFF default — labeled `avoids tampering`)*.
- 1-tap `Copy Muse timezone sync prompt` row (`"change my timezone to <IANA>"`).
- **Live Leak Check Card:** `IP country`, `DNS leak`, `WebRTC IP`, `Clock match` with `Re-test` button.
- **Honest Limits Banner (`bg.well`):** States clearly that stock Android WebView cannot rewrite HTTP `Sec-CH-UA-*` request headers or GPU-level Canvas/WebGL reads.
- Full-width primary `Save & reload <Account>` button pinned above nav inset.

### 6.7 Vault & Skills
- Header: `← Vault & skills` + `+` Add.
- Slim search bar + 3-way segmented tabs (`Skills N | Prompts N | Stock`).
- 2-up action row: `Import .md / .txt / .json` · `Send pack to account`.
- Spacious `64dp` skill rows: title + mono `/command` pill + file extension (`.md`/`.txt`/`.json`) + usage description (`3 accounts · Checks diffs & tests`).
- `Team skills transfer (.json)` secret-free export/merge row.
- Link CTA to `Broadcast & Cross-Account Handoff`.

### 6.8 Broadcast, Handoff & Tasks
- Segmented tabs: `Broadcast | Handoff | Tasks`.
- **Broadcast:** Composer well, attachment chip + `+ Attach / /Skill`, **explicit recipient verification pills** with checkmarks and amber low-quota warning, honest `Send to <Selected>` CTA.
- **Handoff:** `Continue in another account` draft card (`Research 17% → Writing 91%`) previewing trimmed context before sending.
- **Tasks:** Cross-account queue (`Done`, `Review`, `Queued`).

### 6.9 Downloads & 7-Day Local Stats
- `Downloads / Muse Hub` SAF folder selector row (`Real filenames · blob:/data:/http(s)`).
- Spacious `64dp` file rows: mono filename, size/account/status, `Open` / `Share` action, slim horizontal progress bar during active downloads.
- `7-day local stats` *(on-device only)*: 3-column KPI strip (`Tasks run`, `Auto-ok`, `Blocked`) + clean 7-bar monochrome chart (`M–S`, highlighting peak day in `status.ok`).
- `Weekly resets (UTC-aware)` table per account.

### 6.10 More (Alerts, Backup, Security & System)
- **Notification Preview Card:** Illustrates live lock-screen/shade push (`Muse Hub · Main · now · Approval needed: upload docs.google.com · Allow · Always allow · Deny`).
- **Background Service Card:** Live watcher count + battery optimization status + toggle.
- **Backup & Restore (`56dp` rows minimum):**
  - `Export all accounts (.mhbak)` — `AES-256-GCM passphrase`
  - `Export single profile` — `Clone or migrate 1 account`
  - `Restore mode` — `Merge or Replace`
  - `Include session cookies` — toggle **OFF by default**
- **Vault, Security & App Group (`48dp` rows):** `Skills, prompts & stock`, `Downloads & 7-day stats`, `Biometric lock & privacy` (`FLAG_SECURE`), `Isolation self-test` (`Passed`), `Appearance & OLED` (`Follow system`), `Supported regions list` (`50+ editable`), `Updates` (`SHA-256 verified`).

---

## 7. Reusable Components

- **`QuotaRingAvatar(size, bitmap/initials, quotaPercent, ringColor, isSleeping, isAwaitingResetSync)`:** `2.2dp` circular arc track (`border.subtle`) filled clockwise from `-90°`; `status.ok` (`>= 20%`), `status.review` (`1–19%`), `status.danger` (`0%` exceeded — full crisp `2.2dp` outline ring paired with icon/text elsewhere), `border.strong` (sleeping or `null`/`—` unavailable). Always includes TalkBack `contentDescription`: `"<Name>, <percent>% weekly quota remaining"` (appending `", reset sync pending"` when overdue) or `"<Name>, weekly quota unavailable"` when `null`.
- **`StatusDot(state)`:** Colorblind-safe pairing — color **always** paired with explicit text label or distinct icon (`lock` = payment blocked, `pin` = keep-alive, `triangle` = error/fail-closed, hollow ring = sleeping).
- **`InlineApprovalRow(category, host, isHardBlocked)`:** Enforces Hard Safety Guard structurally — when `isHardBlocked == true`, the composable API **does not accept an `onAllow` lambda**.
- **`SlimSearchBar`:** `36dp` height, `18dp` radius, single-line placeholder, clear button when non-empty.
- **`RouteStatusPill`:** Compact capsule showing `● <CC> · <RTT>ms` (`status.okContainer`) or `▲ Blocked` (`status.dangerContainer`).
- **`MuseSwitch`:** Material 3 switch styled with `status.ok` active track, `#FFFFFF` thumb, `border.strong` inactive track.

---

## 8. Motion, Haptics & Accessibility

- **Springs & Easing:** Snappy, non-bouncy transitions: `spring(dampingRatio = 0.88f, stiffness = 420f)` for sheets/pills; `tween(200, FastOutSlowInEasing)` for tab/state crossfades.
- **Reduced Motion:** Honor `ANIMATOR_DURATION_SCALE == 0f` (instant state switches, no continuous pulses).
- **Haptics (`HapticFeedbackType`):** Subtle `TextHandleMove` on slot swap & drag reorder; `LongPress` on account context menu; `Confirm` on approval allow/deny & VPN verified; `Reject` on Fail-Closed block.
- **Accessibility:** TalkBack semantics on all quota rings, status indicators, and icon-only buttons; supports up to `1.5×` font scale without clipped text or overlapping buttons; full RTL layout mirroring (`Start`/`End`, never hardcoded `Left`/`Right`).

---

## 9. Brand Mark & Adaptive Icon

- **Mark:** Minimal rounded geometric `"M"` formed from two slightly overlapping rounded panes (representing isolated multi-account workspaces), solid monochrome (`#14161A` on `#F2F3F5` light · `#F1F2F5` on `#111214` dark).
- **Adaptive Icon:** Clean `108 × 108dp` foreground + background + **Android 13–16 monochrome themed icon** layer.
- **Notification Small Icon:** Crisp `24 × 24dp` pure white single-path silhouette (zero gradients or thin strokes below `1.5dp`).