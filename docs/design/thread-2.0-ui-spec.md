# Thread 2.0 — Presentation System Specification

Status: **design contract, v1.0** (2026-12-03)
Owner: Synthesis Designer F
Audience: implementation agents and reviewers. This document is the only design input needed to
build the Thread 2.0 UI; if something is not specified here, it is out of scope for v2.0, not a
judgement call.
Inputs: `docs/reference/thread-ui-audit.md` (current-state evidence), `cfluxdo-inventory.md`,
`lightdao-inventory.md`, `tiebalite-inventory.md` (interaction/design sections),
`docs/architecture/target-presentation.md`, `docs/architecture/refactor-status.md`.
`docs/reference/feature-matrix.md` **does not exist** at the time of writing; capability coverage is
therefore derived from `core-domain/.../model/SourceCapabilities.kt` and the three inventories, and
§8 lists the gaps that a feature matrix must later confirm.

---

## 0. What this replaces, and what it does not

Thread 2.0 is a **rewrite of the presentation layer only**. `core-domain`, `core-data`,
`core-network`, the SQLDelight schema, the source adapters, the pure reducers and the state holders
survive. Every composable, token, scaffold, and page shell is replaced.

Ground truth for the current state (from `thread-ui-audit.md`, commit `a6a787ca`, `0.56.0`):

| Symptom | Evidence |
| --- | --- |
| Two token stacks | `core-ui/.../foundation/*` vs `core-ui/.../theme/Dimens.kt` (125 `Dimens.` refs) |
| Card soup | `surface`/`background` differ 1.06:1 light, 1.07:1 dark; 21 hand-rolled `BorderStroke`; 25 distinct `alpha = 0.x f` |
| KPI heroes | `ContextHero` + 4 KPI cards on Inbox `InboxPage.kt:143-183`, Activity `ActivityCenterPage.kt:145-182`, Feed `UnifiedFeedPage.kt:157-198` |
| Duplicate action bars | `TopicPage.kt:220-265` (top bar) vs `:269-379` (bottom bar), same 5 commands |
| Hash strings | 529 of 908 keys are `s_[0-9a-f]{10}`; `Destination.kt:120` still maps labels to `s_523e40a074` etc. |
| Hero on every root | ~230–420dp of chrome before the first row on 6 of 10 destinations |
| Internal IDs in copy | `TopicDetailScreen.kt:135`, `UserPage.kt:77`, `ForumDetailPage.kt:101` |

**Non-goals of this document:** protocol work, feature parity decisions, i18n mechanics, pricing, or
any change to domain models except the additive capability fields listed in §8.4.

**Reported counts (authoritative; §5 and §6 enumerate them):**

| Unit | Count |
| --- | --- |
| Design tokens | **119** (44 color, 12 type, 12 space, 5 radius, 3 border, 4 elevation, 10 motion, 3 density, 15 layout, 4 icon, 7 z-layer) |
| Components | **72** (24 primitives, 48 composites) |
| Page templates | **11** covering **22 routes** |
| Implementation slices | 7 (S0–S6); first three detailed in §9.5 |

---

## 1. Design thesis

### 1.1 The five principles

1. **Content is the interface.** Chrome is a frame, never a feature. No destination may spend more
   than **96dp** above its first content row (header 56 + filter 40). Hierarchy comes from
   typography, whitespace and one hairline — not from boxes, borders, gradients or hero cards.
2. **One system, three geometries.** The same components render at every width. Width changes
   *pane count, row height and how much metadata is revealed* — never the vocabulary. A "topic" looks
   like a topic on a phone and on a 1680px desktop; it just gets a second pane and a hover action bar.
3. **Reading is the primary verb.** Thread is a reader that happens to have forums inside it. Reading
   measure, scroll anchoring, keyboard traversal and selection quality are first-class features with
   tests, not settings.
4. **Source dialects, one grammar.** Tieba floors, NMB `No.` refs and Discourse streams are three
   *dialects* of one post grammar. A `SourceDialect` derived from `SourceCapabilities` fills named
   slots (identity, ordering, nesting, reactions, composer tools). No page branches on source type;
   no source-specific pixel is allowed outside the dialect table (§8).
5. **Quiet motion, instant feedback.** Every input gets a visual acknowledgement within 90ms.
   Animation only explains spatial change (pane, sheet, route, reorder). Nothing decorates, nothing
   loops except the skeleton shimmer, and everything respects reduced motion.

### 1.2 What we delete (and why)

| Delete | Where it lives today | Reason |
| --- | --- | --- |
| `ContextHero` and all KPI card rows | `core-ui/.../widgets/ModernLayout.kt`; used on Inbox, Activity, Feed, Reader, Search, Topic | Restates the title, costs 150–300dp, and makes every page look like a dashboard |
| Card-per-item lists | `ForumThreadCard.kt:127-147` (card inside card), `ListThreadPage.kt:102` | Cards inside cards inside lists; three radii visible at once; kills scan speed |
| Duplicate action bars | `TopicPage.kt:220-265` + `:269-379`; `TopicDetailScreen.kt:137-198` | The same 5 commands twice; no primary action is actually primary |
| Two headers (`ThreadScreenScaffold`, `DetailScaffold`) | `patterns/ThreadScreenScaffold.kt:55`, `widgets/DetailScaffold.kt:47` | Two header grammars for the same job; one is a 68dp detail bar used as a root |
| Eyebrow that repeats the title | 5 pages, e.g. `InboxPage.kt:126-127` (收件箱 / 通知收件箱) | ~16dp per page for zero information |
| Hash-named string keys in new UI | 529 `s_xxxxxxxxxx` keys | Copy cannot be designed, reviewed or translated |
| Mixed token stacks | `theme/Dimens.kt`, `theme/Color.kt` alphas, `ThreadSemanticColors`, `ThreadTextStyles` | 667 raw `NN.dp`, 25 alphas, two spacing providers, two radius idioms |
| Internal IDs as subtitles | `TopicDetailScreen.kt:135`, `UserPage.kt:77`, `ForumDetailPage.kt:101` | Leaks `sourceId`/`threadId`/`channelId` into reading copy |
| Always-on cache banner | `CacheStatusBanner.kt:60-67`, rendered on Forum/Feed/Reader | Permanent 56dp saying "nothing is wrong" |
| Separate Search destination | `GlobalSearchPage` + `SearchPage` | Two search surfaces, neither explains itself; search is a command, not a place |
| Three "activity" destinations | `INBOX`, `ACTIVITY`, `OPERATIONS` | Same retry/repair affordances, three rail entries |
| Five error presentations, five skeletons | `ReliabilityStates.kt`, `ThreadStateHost.kt`, `Shimmer.kt` | One state machine, one skeleton grammar |

### 1.3 What Thread 2.0 is not

Not a Material 3 showcase (no dynamic color from wallpaper; source accents are curated).
Not glassmorphism (§2.9 defines the three legal blur sites).
Not a dashboard (no KPI tiles, no charts).
Not "desktop app with a phone build" — phone is a first-class geometry with native gestures.
Not a generic social app: the Tieba/NMB/Discourse dialects are the product.

---

## 2. Visual language

### 2.1 Palette — Light ("Paper")

Neutral warm-paper canvas, pure-white raised surfaces, one signal indigo, semantic statuses. No
second accent except per-source identity dots and the reading surface.

| Token | Hex | Use |
| --- | --- | --- |
| `canvas` | `#F2F2ED` | App background, list background |
| `surface` | `#FFFFFF` | Reading pane, popovers, inputs |
| `surfaceSunken` | `#E9E9E2` | Inset wells, code blocks, quote blocks, image letterbox |
| `surfaceRaised` | `#FFFFFF` | Sheet/dialog/palette body |
| `surfaceOverlay` | `#FFFFFF` | Menu/popover (always + E1 shadow) |
| `readingSurface` | `#FDFDFA` | Long-form reading pane only |
| `hairline` | `#E1E1D9` | Row separators, table rules (decorative) |
| `lineStrong` | `#CFCFC5` | Section rules, pane splitter |
| `controlLine` | `#7C7F87` | Input/checkbox/segmented outline (4.01:1 — load-bearing) |
| `ink` | `#17181B` | Primary text |
| `inkSecondary` | `#45474D` | Body secondary, quoted text |
| `inkMuted` | `#686B72` | Metadata, timestamps (4.93:1 on canvas) |
| `inkDisabled` | `#A2A5AB` | Disabled labels only (never sole information) |
| `accent` | `#2B4ED8` | Primary action, links, selection, focus |
| `accentHover` | `#2342BC` | Hover/pressed on accent |
| `accentPressed` | `#1C369B` | Pressed |
| `onAccent` | `#FFFFFF` | Text on accent (6.6:1) |
| `accentSoft` | `#E8ECFB` | Selected row tint, active nav pill |
| `onAccentSoft` | `#1B2B6B` | Text on `accentSoft` |
| `selection` | `#D8E0FA` | Text selection background |
| `focusRing` | `#2B4ED8` | 2dp focus ring (offset 2) |
| `ok` / `okSoft` | `#1C7A4C` / `#E2F3EA` | Healthy source, success toast |
| `warn` / `warnSoft` | `#8F5B00` / `#F8EEDA` | Stale cache, degraded network |
| `danger` / `dangerSoft` | `#BE2F27` / `#FBE6E3` | Errors, destructive |
| `info` / `infoSoft` | `#1B5BB8` / `#E6EEFA` | Neutral notices |
| `unread` | `#2B4ED8` | Unread dot / count |
| `scrim` | `rgba(20,20,18,0.42)` | Modal scrim |
| `skeletonBase` | `#E7E7DF` | Skeleton fill |
| `skeletonSheen` | `#F4F4EE` | Shimmer highlight |
| `shadow` | `rgba(24,24,20,0.10)` | Ambient shadow color |

### 2.2 Palette — Dark ("Graphite")

| Token | Hex | Note |
| --- | --- | --- |
| `canvas` | `#0D0F12` | |
| `surface` | `#15181D` | |
| `surfaceSunken` | `#0A0C0F` | |
| `surfaceRaised` | `#1B1F25` | |
| `surfaceOverlay` | `#1B1F25` | |
| `readingSurface` | `#12161B` | Slightly lifted from canvas for long reads |
| `hairline` | `#242A31` | |
| `lineStrong` | `#333B45` | |
| `controlLine` | `#7A808A` | 4.48:1 on surface |
| `ink` | `#E8EAED` | |
| `inkSecondary` | `#B3B8C0` | |
| `inkMuted` | `#8B9099` | 5.98:1 on canvas |
| `inkDisabled` | `#5C626B` | |
| `accent` | `#93A7FF` | Text-safe on dark (8.42:1) |
| `accentHover` | `#AEBDFF` | |
| `accentPressed` | `#C6D1FF` | |
| `onAccent` | `#0B1020` | 8.31:1 |
| `accentSoft` | `#1B2340` | |
| `onAccentSoft` | `#C9D4FF` | |
| `selection` | `#2A3556` | |
| `focusRing` | `#AEBDFF` | |
| `ok`/`okSoft` | `#5BD39A` / `#12291F` | |
| `warn`/`warnSoft` | `#E9B44C` / `#2A2113` | |
| `danger`/`dangerSoft` | `#FF8A80` / `#2E1715` | |
| `info`/`infoSoft` | `#8AB4F8` / `#131E2E` | |
| `unread` | `#93A7FF` | |
| `scrim` | `rgba(0,0,0,0.62)` | |
| `skeletonBase` | `#1D222A` | |
| `skeletonSheen` | `#262D37` | |
| `shadow` | `rgba(0,0,0,0.55)` | |

### 2.3 Palette — AMOLED

Pure black canvas; hierarchy from hairlines only (no shadows, no blur, no tonal steps).

| Token | Hex |
| --- | --- |
| `canvas` | `#000000` |
| `surface` | `#07080A` |
| `surfaceSunken` | `#000000` (use `hairline` inset instead of fill) |
| `surfaceRaised` | `#0C0E11` |
| `surfaceOverlay` | `#0E1013` |
| `readingSurface` | `#050607` |
| `hairline` | `#1B1F24` |
| `lineStrong` | `#2A3038` |
| `controlLine` | `#6E7480` |
| `ink` | `#E6E8EB` |
| `inkSecondary` | `#ADB2BA` |
| `inkMuted` | `#889098` |
| `inkDisabled` | `#4E545C` |
| `accent` | `#9DB0FF` |
| `accentSoft` | `#141A2E` |
| `ok`/`warn`/`danger`/`info` | same as Dark |
| `skeletonBase` | `#101418` |
| `skeletonSheen` | `#181D23` |
| `shadow` | transparent (forbidden) |

Rules: **AMOLED disables shadows, blur and shimmer gradients** (banding + burn-in + battery);
skeletons pulse opacity 0.6→1.0 at 900ms instead.

### 2.4 Measured contrast (computed, not estimated)

| Pair | Ratio | Verdict |
| --- | --- | --- |
| light `ink` / `canvas` | 16.4:1 | AAA |
| light `inkMuted` / `canvas` | 4.93:1 | AA (this is why muted replaces today's `outline` at 3.00:1) |
| light `accent` / `canvas` | 6.09:1 | AA text + link |
| light `onAccent` / `accent` | 6.60:1 | AA |
| light `controlLine` / `surface` | 4.01:1 | passes 1.4.11 (3:1) with margin |
| light `hairline` / `canvas` | 1.17:1 | decorative only — never the only boundary |
| light `surface` / `canvas` | 1.12:1 | intentional: hierarchy is not tonal |
| dark `inkMuted` / `canvas` | 5.98:1 | AA |
| dark `controlLine` / `surface` | 4.48:1 | passes 1.4.11 |
| dark `hairline` / `canvas` | 1.34:1 | decorative only |
| dark `accent` / `canvas` | 8.42:1 | AAA |
| AMOLED `inkMuted` / `#000` | 8.9:1 | AAA |

**The rule that replaces "raise every surface contrast":** fills are *not* how Thread signals
hierarchy. Since §1.2 deletes cards, adjacent fills may stay within 1.08–1.13:1. Anything that must
be *identified as a control* (input, checkbox, segmented control, focus) uses `controlLine`/`focusRing`
at ≥3:1. Anything that must be *seen as content* uses `ink`/`inkSecondary` at ≥4.5:1. Borders that
are merely decorative are allowed to be 1.2:1 because nothing depends on them.

### 2.5 Source accents (identity, never chrome)

Used only for: 8dp source dot, unread count badge tint, source chip in breadcrumb, per-source chart
in Settings→Sources. Never for buttons, headers or selected rows.

| Source | Light | Light soft | Dark | Dark soft |
| --- | --- | --- | --- | --- |
| Tieba | `#2C5AC8` (5.49:1) | `#E7ECFA` | `#8FA8FF` | `#171D33` |
| NMBXD | `#A8462F` (5.22:1) | `#F8E8E3` | `#E8967F` | `#2A1915` |
| Discourse / Linux.do | `#2A7460` (4.97:1) | `#E3F2EC` | `#77C7AE` | `#12231E` |
| Feed / RSS | `#8A5F0E` (5.02:1) | `#F7EEDC` | `#DCB264` | `#261E10` |
| Social | `#6344CE` (5.76:1) | `#EDE8FB` | `#B6A2FF` | `#1D1830` |

### 2.6 Typography

One UI family, one reading family, one mono. No display face, no decorative serif, no letter-spacing
on CJK (`thread-ui-audit.md` §2.3: `bodyMedium` 14sp with `0.1.sp` tracking makes Chinese lists look
broken).

| Role | Size/Line | Weight | Family | Use |
| --- | --- | --- | --- | --- |
| `title.page` | 26/32 | 600 | UI | Destination root title (desktop list header, phone large title) |
| `title.section` | 20/28 | 600 | UI | Section headers, settings groups, sheet titles |
| `title.thread` | 24/32 | 600 | UI | Thread H1 in reading pane (phone: 20/28) |
| `title.row` | 15/22 | 550 | UI | Topic row title, notification title (desktop 16/24) |
| `body.post` | 15/24 | 400 | UI Read | Post bodies, comments |
| `body.article` | 17/28 | 400 | Serif Read (optional) | Reader/RSS long-form only |
| `body.ui` | 14/20 | 400 | UI | Descriptions, settings summaries, form help |
| `label` | 13/18 | 500 | UI | Buttons, chips, tabs, nav items |
| `meta` | 12.5/16 | 400 | UI | Author, time, counts, floor |
| `micro` | 11/14 | 500 | UI | Badges, `PO`/`楼主`/`SAGE`, kbd hints |
| `code` | 13/20 | 400 | Mono | Code blocks, diagnostics, cookie debug |
| `numeric` | 13/18 | 500 tabular | UI | Counts, pagination, timers (prevents jitter) |

Font stacks (declared once in `:ui-tokens`; runtime resolves, falls back silently):

- **UI**: `Inter, "SF Pro Text", -apple-system, "Segoe UI", "Noto Sans SC", "PingFang SC",
  "Source Han Sans SC", "Microsoft YaHei", system-ui, sans-serif`
- **UI Read** (post bodies): same as UI but with `font-feature-settings: "palt" 1` for CJK
  punctuation compression at ≥14sp.
- **Serif Read** (opt-in, Reader only): `"Source Serif 4", "Noto Serif SC", "Songti SC", Georgia,
  serif`
- **Mono**: `"JetBrains Mono", ui-monospace, SFMono-Regular, Menlo, Consolas, monospace`

Type rules: no uppercase transform in CJK; Latin small-caps only for `micro` badges with
`letter-spacing: 0.04em`; numerals tabular wherever counts update live; max 3 type roles in one row.

### 2.7 Spacing, radius, border, elevation

**Space scale (dp):** `0, 2, 4, 8, 12, 16, 20, 24, 32, 40, 56, 72` (`s0…s11`). Anything not on the
scale is a lint error. Semantic aliases: `gutter.page=24` (desktop) / `16` (phone),
`gutter.pane=20`, `gap.row=12`, `gap.section=32`, `inset.card=16`.

**Radius (5):** `4` (badges, kbd), `8` (inputs, buttons, media thumbs), `12` (popovers, cards that
survive — see §5.3 FeaturedTopicCard only), `16` (sheets/dialogs), `999` (pills, avatars).
No 18/20/24/28. Nothing uses `RoundedCornerShape(50)`.

**Border (3):** `hairline 1dp` (separators), `strong 1dp` (`lineStrong`, pane splitters, section
rules), `focus 2dp` (ring, offset 2, radius+2). No 0.5dp (invisible at 1x), no alpha borders.

**Elevation (4):**

| Level | Shadow | Where |
| --- | --- | --- |
| `e0` | none, hairline or nothing | rows, lists, post stream, rail |
| `e1` | `0 2px 8px shadow` + 1dp `lineStrong` | popover, menu, tooltip-turned-popover |
| `e2` | `0 12px 32px shadow` | sheet, dialog, command palette |
| `e3` | scrim only | media viewer, full-screen composer on phone |

AMOLED: `e1`/`e2` replace shadow with `1dp #2A3038` outline + darker fill. Never shadow on canvas.

### 2.8 Motion

| Token | Value | Use |
| --- | --- | --- |
| `dur.press` | 90ms | button/press tint, ripple |
| `dur.fade` | 120ms | hover, tooltip, toast in/out |
| `dur.pop` | 160ms | popover/menu open, chip toggle |
| `dur.pane` | 220ms | sheet, pane resize commit, rail expand |
| `dur.route` | 280ms | push/pop (shared-axis X on desktop, Y on phone for modals) |
| `dur.skeleton` | 1200ms linear loop | shimmer only |
| `ease.standard` | `cubic-bezier(0.2, 0, 0, 1)` | default |
| `ease.decelerate` | `cubic-bezier(0, 0, 0, 1)` | entering surfaces |
| `ease.accelerate` | `cubic-bezier(0.3, 0, 1, 1)` | exiting surfaces |
| `ease.spring` | stiffness 900, damping 0.9 | drag settle (sheet, swipe, reorder) |

Rules: never animate layout size on list rows (`animateContentSize` is banned — it shifts scroll
while images load, `thread-ui-audit.md` §2.8.12). Animate opacity+translate only. Reduced motion:
all durations ≤120ms crossfade, shimmer → static fill, pane slide → fade, drag settle → no spring.

### 2.9 Blur policy (exactly three sites)

Blur is allowed **only** where content scrolls beneath a control that must stay legible over unknown
pixels:

1. `MediaViewer` HUD (top bar + bottom pill) — `backdrop 24px`, scrim 30%.
2. `CommandPalette` backdrop on desktop — optional user setting, `backdrop 12px`, scrim 42%.
3. `Sheet` presented over `MediaViewer` — `backdrop 16px`.

Forbidden: navigation rail, list/reading headers, cards, toasts, tab bars, "glass" buttons, any
surface on AMOLED. No tinted translucent headers — headers are opaque `canvas` with a 1dp hairline
that appears only after 8dp of scroll.

### 2.10 Density and reading measure

Density is **one** setting that moves row heights, paddings and media sizes together; type scale is a
separate `typeScale` (0.9 / 1.0 / 1.15). Row min-heights are `max(densityToken, textHeight + 2*8dp)`
so "compact + 1.15 type" cannot clip.

| Density | Topic row | Post row | Gap | Media thumb |
| --- | --- | --- | --- | --- |
| Compact | 56dp (1-line title, inline meta) | 12dp vertical padding | 8dp | 88dp |
| Comfortable (default) | 72dp (2-line title) | 16dp | 12dp | 112dp |
| Spacious | 88dp (2-line + 1-line excerpt) | 24dp | 20dp | 132dp |

Reading measure: `max-width: 42em` for posts (≈630px at 15px → 34–42 CJK chars/line), `36em` for
articles (≈66 Latin ch), `max-width: 88ch` for code. Reading pane content is centered with
`gutter.page=32` minimum; below 560dp pane width the gutter collapses to 16 and measure becomes
100%.

---

## 3. Adaptive layout

### 3.1 Breakpoints (width, min-width semantics)

| Class | Range | Panes | Nav | Sheets |
| --- | --- | --- | --- | --- |
| `phone` | 0–839 | 1 (list **or** detail) | bottom bar 56+safe, 5 items | bottom sheet, max 92vh |
| `tablet` | 840–1279 | 2 (list 320–420 + detail) | rail 68 icon-only | centered dialog 560 or right panel 420 |
| `desktop` | 1280–1679 | 3 (rail 236 + list 380 + reading) | rail 236 labeled | dialog 640 / right panel 440 |
| `studio` | ≥1680 | 4 (rail + sources 260 + list 380 + reading ≤804) | rail 236 + source column | same as desktop |

Height classes: `short` < 560dp (phone landscape, split-screen) — hides list filter bar, collapses
large titles, sheets go full-height. `tall` ≥ 560dp — normal.

Classification is done **above theme installation** (fixes `AdaptiveLayout.kt:130-139`, where
`ThreadAdaptiveWindow` re-provides spacing after `ThreadTheme` already computed it with the default
`Expanded/800dp`). One `LocalWindowGeometry` provided once, read by tokens.

### 3.2 Pane geometry (exact)

| Pane | Min | Default | Max | Resizable |
| --- | --- | --- | --- | --- |
| Rail (collapsed) | 68 | 68 | 68 | no |
| Rail (expanded) | 236 | 236 | 236 | no (toggle only) |
| Source column (studio) | 220 | 260 | 300 | yes |
| List pane | 320 | 380 desktop / 340 tablet | 520 | yes, drag splitter, double-click resets |
| Reading pane | 440 | flex | none (content capped at 804) | takes the remainder |
| Reading content | 0 | 42em | 720 | no |
| Composer dock | — | 64 collapsed / 220 expanded | 60vh | yes (drag handle) |
| Outline/floor rail | 0 | 64 | 200 (expanded) | no |

Splitter: 1dp `lineStrong` + 8dp transparent hit area, cursor `col-resize`, keyboard
`Alt+←/→` when focused, persists per window width class (not globally).

Layout invariants:
- Min total for 3 panes = 236 + 320 + 440 = 996 < 1280, so desktop always fits with slack.
- At tablet 840: 68 + 320 + 440 = 828 ≤ 840, so 2 panes fit at the smallest tablet width.
- The reading pane never goes below 440; if it would, the list collapses to an overlay pane
  (tablet only, `Esc`/back returns).
- Pane scroll positions are independent and persisted per pane key.

### 3.3 What collapses where

| Element | phone | tablet | desktop | studio |
| --- | --- | --- | --- | --- |
| Rail labels | bottom bar labels (11px) | hidden (icons + tooltip) | shown | shown |
| Source switcher | full-width sheet header chip | rail top icon + popover | rail top chip with name | rail top chip + source column |
| List header title | large 26 (collapses on scroll) | 20 inline | 20 inline | 20 inline |
| Filter bar | 1 row horizontal scroll + "Filters" button | 1 row wrap | 1 row wrap | 1 row wrap |
| Topic row | 72dp, avatar 20, 2-line title | 72dp, avatar 24 | 72dp + inline hover actions | 72dp + hover actions + unread column |
| Post action bar | always visible (icon+count) | hover/focus reveals, counts persist | hover reveals labels | hover reveals labels + shortcuts |
| Reading header actions | 2 icons + overflow sheet | 2 icons + overflow | 4 icons + overflow menu | 5 + overflow |
| Floor rail | hidden (chip in header) | collapsed 8dp ticks | 64px ticks | 64px ticks + hover label |
| Breadcrumb | title only | source › title | source › channel › title | full with source column state |
| Composer | full-screen route | docked 220 | docked 220 (drag to 60vh) | docked + side preview |
| Secondary panes (settings) | push route | 2-pane | 2-pane | 2-pane + section list |

### 3.4 Phone layout contract

Single column with a **persistent bottom bar** and a **collapsing top bar** that becomes a 52dp
inline title after 24dp scroll. Content is edge-to-edge vertically (no card gutters); horizontal
gutter 16dp. Detail views push a route; back is a system gesture + a back chevron in the top bar
(never a hamburger on a pushed route). No drawer anywhere: sources are a sheet, settings is a route.
The bottom bar hides on scroll down and returns on scroll up (1:1 finger follow, settle at 0/1 —
adopted from `lightdao/ui/widget/scroll_hide_bar.dart`), except in the composer and reader where it
is replaced by the composer dock / progress pill.

---

## 4. Shell and navigation

### 4.1 Anatomy

```
┌────────┬─────────────────────┬────────────────────────────────────────┐
│ rail   │ list header   56    │ reading header  56                     │
│ 236    ├─────────────────────┼────────────────────────────────────────┤
│ ◉ src  │ filter bar    40    │  source › channel › thread   (crumb)   │
│ ────── │                     │                                        │
│ Home   │  topic row    72    │  title.thread                          │
│ Chans  │  ───────────────    │  post header / body / actions          │
│ Feed   │  topic row    72    │  ────────────────────────────          │
│ Libr.  │  ───────────────    │  post ...                              │
│ Inbox  │  ...                │                                        │
│        │                     ├────────────────────────────────────────┤
│ ────── │                     │ composer dock 64 (reply…)              │
│ ● net  │                     │                                        │
│ ◯ acct │                     │                                        │
└────────┴─────────────────────┴────────────────────────────────────────┘
```

Rail (top→bottom): source switcher (32dp avatar/emoji + name), 5 destinations, `Chat` **only when a
source supports it**, spacer, network/status pill, account menu (28dp avatar). Rail background
`canvas`, right edge 1dp `lineStrong`; active item = `accentSoft` pill (radius 8, 40dp tall) with
`onAccentSoft` label and a 2dp `accent` bar on the left edge; hover = `surfaceSunken`.

List pane: `surface` is **not** used — list sits on `canvas`; separators are `hairline` inset 64dp on
the left (aligned past the avatar) so the text column reads as one continuous margin.

Reading pane: `readingSurface`, separated from the list by 1dp `lineStrong` (no shadow).

### 4.2 Destinations (5 primary + conditional chat)

| # | id | Purpose | Absorbs |
| --- | --- | --- | --- |
| 1 | `home` | Workbench: continue reading, unread by source, today's activity, quick compose | new |
| 2 | `channels` | Tieba 吧 / NMB 版块 / Discourse 分类 — the forum tree | `FORUM` |
| 3 | `feed` | Unified timeline (forum posts + articles + social), filter by source/kind | `FEED` + `READER` |
| 4 | `library` | Saved / History / Drafts, one selection model | `BOOKMARKS` + `HISTORY` |
| 5 | `inbox` | Messages (`Notice`), Tasks (local jobs), Source health | `INBOX` + `ACTIVITY` + `OPERATIONS` |
| 6 | `chat` | Discourse chat / PM — only if `supportsChat` | new |
| — | `settings` | Footer item, not a numbered destination | `SETTINGS` |

Search is not a destination. It is the `/` overlay and the list-header search affordance.

### 4.3 Command bar and palette

- **ListHeader search affordance**: a 36dp pill on the right of the list header showing `/` on
  desktop, a magnifier on phone. Tapping opens the **SearchOverlay** scoped to the current
  destination; `Ctrl+K`/`⌘K` opens the **CommandPalette** globally.
- **SearchOverlay**: replaces the list pane content (desktop) or pushes a full-screen route (phone).
  Sections: `This source` → `All sources` → `Recent`. Autofocus, Enter submits, Esc clears query then
  closes (§7.7 ladder). Remote search is an explicit row ("Search in <source>…") that shows when
  `supportsSearch`.
- **CommandPalette**: 640×min(560, 70vh), top offset 15vh. Sections: `Go to` (destinations, channels,
  recent threads), `Actions` (compose, refresh, mark all read, toggle theme/density, open settings),
  `Sources` (switch, add). Fuzzy match on label + keywords; arrow keys + Enter; `Tab` cycles sections;
  shows platform-correct modifier glyphs (`Ctrl` on Windows/Linux, `⌘` on macOS — fixes
  `CommandPalette.kt:146-155`). Recent commands first, max 6.

### 4.4 Breadcrumb, status, account

- **Breadcrumb** (reading header, ≥tablet): `◉ Source › Channel › Thread title` — the source dot uses
  the source accent; middle segments truncate first, title never truncates below 12 chars. Click =
  navigate up that level (which also selects the corresponding row in the list pane).
- **Status pill** (rail footer): 8dp dot + optional 11px label on hover/desktop. States: `ok` (green,
  no label), `stale` (amber, "缓存 12m"), `offline` (grey, "离线"), `degraded` (red, "网络降级"),
  `syncing` (accent, spinner ring). Click opens the Status popover: network strategy (Direct/DoH/proxy),
  cache freshness per source, sync queue count, last error with "Details" → Diagnostics, and
  "Refresh all". On phone the pill becomes a 2dp strip under the top bar **only when not ok**, plus a
  dot on the Inbox tab.
- **Account menu**: avatar → popover with current account (source, nickname, uid hidden behind
  "Details"), switch account (list, max 8), add account, manage accounts, settings, sign out
  (confirmed). Sign-out and account removal are destructive-confirmed (fixes `AccountManagePage`
  no-confirm).

### 4.5 Navigation state model

Non-negotiable: **per-destination stacks**. `replaceAll` is deleted from `ShellNavigator.kt:50-52`.

```
NavState {
  destination: DestinationId
  stacks: Map<DestinationId, List<RouteKey>>   // each destination owns its stack
  scroll: Map<RouteKey, ScrollAnchor>          // route -> (itemKey, offset)
  selection: Map<DestinationId, ItemKey?>      // list selection per destination
  panes: PaneState                             // splitter ratios, rail expanded, source column
}
```

Rules: switching destination restores that destination's top route and its scroll; `openRoot` never
clears a stack; a deep link pushes onto the target destination's stack (creating it if absent);
"back" from a destination root on phone returns to `home` (Tab convention), on desktop it is a no-op
and the rail stays. `Esc` never pops a destination root.

### 4.6 Keyboard shortcuts (complete table)

Scope column: `G` global, `L` list, `T` thread/post, `C` composer, `M` media, `P` palette.

| Keys | Scope | Action |
| --- | --- | --- |
| `Ctrl/⌘ K` | G | Command palette |
| `/` | G | Search overlay (current scope) |
| `?` | G | Shortcut help sheet (grouped, searchable) |
| `Esc` | G | Back ladder (§7.7) |
| `Ctrl/⌘ ,` | G | Settings |
| `Ctrl/⌘ 1…5` | G | Destinations Home/Channels/Feed/Library/Inbox |
| `Alt+←` / `⌘ [` | G | Back |
| `Alt+→` | G | Forward (history within stack) |
| `F5` / `Ctrl/⌘ R` | G | Refresh current surface |
| `Ctrl/⌘ Shift N` | G | Inbox quick panel |
| `Ctrl/⌘ \` | G | Toggle rail expanded/collapsed |
| `Ctrl/⌘ Shift \` | G | Toggle source column (studio) |
| `F6` / `Shift+F6` | G | Focus next/previous pane |
| `Ctrl/⌘ B` | G (not in composer) | Toggle reading pane / list-only on tablet |
| `J` / `K` | L, T | Next / previous row or post |
| `↑` / `↓` | L, T | Same as J/K when list is focused |
| `Enter` | L | Open selected |
| `Space` | L | Peek preview (popover) |
| `Enter` | T | Focus/expand selected post |
| `Space` | T | Scroll one viewport |
| `Home` / `End` | L, T | First / last |
| `X` | L | Toggle selection on row (enters selection mode) |
| `Shift+click`, `Shift+J` | L | Range select |
| `Ctrl/⌘ A` | L | Select all loaded |
| `S` | L, T | Save (bookmark) |
| `Shift+S` | L, T | Share (sheet: link / image / markdown) |
| `M` | L | Toggle read |
| `R` | T | Reply to selected post |
| `Q` | T | Quote selected post into composer |
| `L` | T | Like / agree (optimistic) |
| `B` | T | Boost / repost (only if `supportsBoost`) |
| `E` | T | Edit own post (only if allowed) |
| `D` | T | Delete own post (confirmed) |
| `G` | T | Jump to floor/page dialog |
| `Shift+L` | T | Jump to last read |
| `[` / `]` | T | Previous / next page (or stream window) |
| `T` | T | Toggle outline / floor rail |
| `Ctrl/⌘ Enter` | C | Send |
| `Enter` | C | Newline (never send) |
| `Ctrl/⌘ B/I/K` | C | Bold / italic / link |
| `Ctrl/⌘ Shift X` | C | Strikethrough |
| `Ctrl/⌘ Shift 7/8/9` | C | Numbered list / bullet list / quote (Markdown sources only) |
| `Ctrl/⌘ Z`, `Shift+Ctrl/⌘ Z` | C | Undo / redo |
| `←` / `→` | M | Previous / next image |
| `+` / `-` / `0` | M | Zoom in / out / reset |
| `,` / `.` | M | Previous / next frame (video) |
| `F` | M | Fullscreen |
| `Tab` / `Shift+Tab` | G | Focus traversal (always visible ring) |
| `Alt+↑/↓` | L (reorder mode) | Move item, then `Enter` to commit |

Shortcut help is generated from the same table (single source of truth) so it can never advertise a
binding that does not exist (fixes `WorkspaceNavigation.kt:396` claiming a History shortcut).

### 4.7 Deep links

| Link | Resolves to |
| --- | --- |
| `thread://t/{source}/{threadId}?floor={n}` | Thread detail, scroll to floor, highlight |
| `thread://c/{source}/{channelId}` | Channel list |
| `thread://feed?filter={kind}` | Feed with filter |
| `thread://search?q={query}&scope={source}` | Search overlay |
| `thread://library?tab=saved\|history\|drafts` | Library |
| `thread://inbox?tab=messages\|tasks\|health` | Inbox |
| `thread://chat/{channelId}` | Chat |
| `thread://settings/{section}` | Settings section (scroll + highlight) |
| `thread://compose?reply={threadId}&post={postId}` | Composer dock/full |
| `thread://add?url={url}` | Add-source sheet prefilled |
| `https://tieba.baidu.com/p/{tid}` | `thread://t/tieba/{tid}` |
| `https://linux.do/t/{slug}/{id}` | `thread://t/discourse/{id}` |
| `https://www.nmbxd.com/t/{id}` | `thread://t/nmb/{id}` |
| Clipboard match on resume | One-time "Open link?" toast with Open / Dismiss (dedup per URL per session) |

Desktop registers the `thread://` protocol; Android/iOS register the scheme + the https hosts above.

### 4.8 Overlay ladder (single implementation)

`OverlayHost` owns exactly one stack. Esc/back pops the top entry; the palette and media viewer are
entries, not pages. Order precedence: `Toast < Popover < Tooltip < Sheet < Dialog < Palette <
MediaViewer < FullScreenComposer`. Two toasts max; two stacked sheets never (the second replaces the
first if it is the same type).

---

## 5. Component inventory

### 5.1 Token families (119 tokens)

| Family | Count | Tokens |
| --- | --- | --- |
| Color | 44 | 34 core roles (§2.1–2.3) + 10 source accents (§2.5) |
| Type | 12 | `title.page`, `title.section`, `title.thread`, `title.row`, `body.post`, `body.article`, `body.ui`, `label`, `meta`, `micro`, `code`, `numeric` |
| Space | 12 | `s0…s11` + semantic aliases `gutter.page`, `gutter.pane`, `gap.row`, `gap.section`, `inset.card` (aliases resolve to scale values; not extra steps) |
| Radius | 5 | `r.xs 4`, `r.sm 8`, `r.md 12`, `r.lg 16`, `r.full` |
| Border | 3 | `hairline 1`, `strong 1`, `focus 2` |
| Elevation | 4 | `e0…e3` |
| Motion | 10 | 6 durations + 4 easings |
| Density | 3 | compact / comfortable / spacious (each carries 3 row heights + gaps + thumb size) |
| Layout | 15 | 4 width classes, 2 height classes, 6 pane dims, 3 header heights |
| Icon | 4 | 16 / 20 / 24 / 32 |
| Z-layer | 7 | base 0, sticky 10, rail 20, popover 30, sheet 40, palette 50, media 70 |

Token rules: tokens live in `:ui-tokens` and are exposed as `ThreadTokens` (immutable data class)
through a single `CompositionLocal`; `MaterialTheme` is used **only** for ripple/interop, never read
for product color/type. No feature file may construct `Color(0x…)`, `NN.dp` (except `0.dp`), or
`TextStyle(...)` directly — lint-enforced (§9.6).

### 5.2 Primitives (24)

Every primitive: `modifier`, `enabled`, `contentDescription` or a11y contract, and a `state`
(default/hover/focus/pressed/selected/disabled/loading). Hit area minimum **44×44dp** on touch
(48×48 for the primary nav and composer send), 40×32 visual on desktop with 44 hit padding. Focus
ring: 2dp `focusRing`, offset 2, radius+2, visible only for keyboard (`:focus-visible` semantics),
never removed by `indication = null`.

| # | Primitive | Anatomy | States | Sizes / notes |
| --- | --- | --- | --- | --- |
| P01 | `Surface` | fill + optional radius + optional 1dp line + optional e1/e2 shadow | — | Never nests more than one elevated surface |
| P02 | `Divider` | 1dp `hairline` or `strong`; inset variants (16/64/full) | — | No 0.5dp, no alpha |
| P03 | `Pressable` | interaction wrapper: hover tint `surfaceSunken`, press `accentSoft`, focus ring, `Role.Button`/`Row` | hover/ focus/ press/ selected/ disabled | Ripple disabled by default (tint instead) |
| P04 | `IconButton` | icon 20/24, optional label, 3 emphases (ghost/soft/solid), 3 sizes (28/36/44 visual) | + loading spinner replaces icon | `contentDescription` mandatory; tooltip on hover shows label + shortcut |
| P05 | `Button` | 5 variants (`solid`=accent, `soft`=accentSoft, `outline`=controlLine, `ghost`, `danger`) × 3 sizes (28/36/44) | + loading (label stays, spinner left) + disabled | Radius 8; label `label` role; icon-leading optional; min width 64 |
| P06 | `SplitButton` | primary action + 28dp chevron segment | + open | Used for Refresh (refresh / refresh all sources) |
| P07 | `TextField` | label (floating-free, static above), input, helper/error, counter | default/ focus/ error/ disabled/ readonly/ loading(suggestions) | 4 appearances: `inline` (bare, list search), `boxed` (form), `search` (pill), `composer` (no border) |
| P08 | `TextArea` | auto-grow 2–12 lines, counter, markdown hint row | + over-limit error | Never auto-sends on Enter |
| P09 | `Checkbox` | 18dp box + label row | + indeterminate | Row is the target (≥44) |
| P10 | `Radio` | 18dp + label | — | 8dp gap |
| P11 | `Switch` | 32×20 track, 16 thumb | + disabled + loading (locked while saving) | Saving state must not flip visually until confirmed (or optimistically with rollback) |
| P12 | `Slider` | track 4dp, thumb 16dp, optional value bubble | + dragging + disabled | Commit on release only (fixes per-tick writes, `SyncSettingsAppearanceSection.kt:107-140`) |
| P13 | `Chip` | label + optional leading icon + optional count + optional dismiss × | default/ hover/ selected (`accentSoft` + `onAccentSoft` + 1dp accent)/ disabled | 28dp tall, radius 999, `label`; hit 44 |
| P14 | `Badge` | text `micro` or dot 6dp; tones: neutral/accent/ok/warn/danger/source | — | Max 3 chars then `99+`; `PO`/`楼主` are badges, not chips |
| P15 | `Avatar` | image or initial fallback; optional presence dot; optional source ring | + loading (initial) + error (initial) | 20/24/32/40/56; ring 1.5dp in source accent for author-of-thread |
| P16 | `SegmentedControl` | 2–4 equal segments, sliding `accentSoft` pill | + selected | 32dp tall; used for Inbox tabs, Settings sub-sections, media filter |
| P17 | `Tabs` | underline variant (2dp accent underline animating width+offset) and pill variant | + selected + badge | Underline for content tabs, pill for filters |
| P18 | `Tooltip` | 1 line `micro`, 600ms hover delay, 4dp offset | — | Never contains actions |
| P19 | `Kbd` | 11px mono in 4dp-radius `surfaceSunken` box, 1dp line | — | Shows `Ctrl` vs `⌘` per platform |
| P20 | `Progress` | linear 2dp (determinate/indeterminate), circular 16/20 for inline | — | Indeterminate only for <2s waits; otherwise skeleton |
| P21 | `Skeleton` | line (60/80/100% width), block, avatar, row composite | shimmer (disabled on AMOLED/reduced motion) | Radius 4 (line) / 8 (block); never mimics final text exactly |
| P22 | `ScrollEdge` | 8dp gradient from `canvas` at top/bottom, appears after 4dp scroll | — | Gradient only, no blur |
| P23 | `FocusRing` | 2dp ring + 2 offset | — | Owned by Pressable; also usable standalone for custom focusables |
| P24 | `Pane` / `Splitter` | pane container + 8dp drag hit area + 1dp line | hover (line becomes `accent` 2dp) / dragging | Keyboard resize `Alt+←/→`; double-click reset; ARIA separator semantics |

### 5.3 Composites (48)

Composites are built only from primitives + tokens; they may read `SourceDialect` but never
`SourceType`. Detailed specs for the 16 highest-risk composites follow the table.

| # | Composite | Composed of | Notes |
| --- | --- | --- | --- |
| C01 | `AppRail` | P03 P04 P13 P15 | 236/68; source switcher, 5–6 destinations, status, account |
| C02 | `SourceSwitcher` | P05 P13 P15 P15 C43 | chip → popover/sheet: grouped sources, unread, health dot, add/manage |
| C03 | `CommandPalette` | P07 P19 C43 | 640 wide; sections, recents, platform-correct glyphs |
| C04 | `SearchOverlay` | P07 P13 C16 C17 C10 C12 | scoped → all sources; recent queries; remote-search row |
| C05 | `ListHeader` | P04 P05 P13 C03 | 56dp: title, count, search pill, refresh split, overflow |
| C06 | `ReadingHeader` | P04 C07 P13 C43 | 56dp: back (phone), breadcrumb, actions (≤4 + overflow) |
| C07 | `Breadcrumb` | P03 P14 | source dot + segments, truncation policy |
| C08 | `StatusPill` | P14 C43 | dot/label states + diagnostics popover |
| C09 | `AccountMenu` | P03 P15 C43 | accounts, switch, add, settings, sign out (confirm) |
| C10 | `TopicListRow` | P03 P15 P13 P14 P19 | 56/72/88; title, meta line, unread dot, tags, hover actions |
| C11 | `FeaturedTopicCard` | P01 P15 P33 P14 | Only on Home; 1 per page max; radius 12 |
| C12 | `FeedRow` | P03 P15 P14 P33 | one grammar for post/article/social: source dot, title, 1-line excerpt, time |
| C13 | `SectionHeader` | text + optional action | `title.section` + count + "See all" ghost |
| C14 | `FilterChipBar` | P13 P04 | 1 row, horizontal scroll on phone, wrap on desktop; "Clear" always visible (fixes off-screen clear) |
| C15 | `SortControl` | P03 C43 | label + chevron; menu of options with checkmark |
| C16 | `EmptyState` | icon 24, title, 1-line body, 1 primary + 1 ghost | Reasons: `no-content`, `filtered-empty`, `no-permission`, `signed-out`, `offline-cache-empty` |
| C17 | `ErrorState` | icon, title, body, Retry, Details | Full-pane; `Details` opens diagnostics dialog with copy |
| C18 | `InlineErrorBanner` | 1 row, `warnSoft`/`dangerSoft`, retry | Above list, keeps cached content (best existing pattern, `UnifiedFeedPage.kt:225-234`) |
| C19 | `Toast` | text + optional action, max 2 | 4s, bottom-center phone / bottom-left desktop, `e2` |
| C20 | `SkeletonList` / `SkeletonPost` | P21 | One grammar: 6 rows / 3 posts; no per-page variants |
| C21 | `SelectionBar` | count, actions, close | Replaces list header in selection mode; `Esc` exits |
| C22 | `SwipeActionRow` | P03 + swipe | Phone: leading=read, trailing=save/delete; desktop: mirrored in context menu |
| C23 | `PullRefresh` | P20 | 72dp pull, 0.75 threshold; desktop `F5` triggers same indicator |
| C24 | `PostStream` | C25 C28 C29 C30 | Owns anchors, virtualized list, last-read restore, floor jump |
| C25 | `PostItem` | P15 C26 C31 C33 P14 | Header (author/identity/time/edited), body (rich text), attachments, action bar |
| C26 | `PostActionBar` | P03 P04 C27 | Reply, quote, like (+count), save, share, more; hover reveals labels on desktop |
| C27 | `ReactionPicker` | popover grid | Long-press like (200ms) or hover 300ms; source palette; keyboard 1–9 |
| C28 | `FloorRail` | ticks + hover label | 8dp ticks, current accent, click jumps; hidden on phone |
| C29 | `JumpToFloor` | P07 + C15 | Input `#` or page number, validated; shows `current/total` |
| C30 | `NestedReplyRow` | P15 C31 | Tieba 楼中楼 / Discourse nested; indent 16dp max depth 3 then "continue thread" |
| C31 | `QuoteBlock` | 2dp accent left rule, `surfaceSunken`, author line | Collapsed 3 lines + "expand"; ref chips for NMB `>>No.x` |
| C32 | `PollBlock` | options + bars + vote button + meta | Read-only when voted/closed; `role=radiogroup` |
| C33 | `MediaGrid` | 1/2/3/4+ layouts, `+N` overlay | Aspect-aware; radius 8; lazy + blurhash |
| C34 | `MediaViewer` | pager, zoom, HUD, thumbnails | Double-tap zoom, swipe-down dismiss, arrows, save/copy |
| C35 | `VideoSurface` | poster + controls overlay + gesture layer | Double-tap sides seek, drag seek, long-press 2× |
| C36 | `ComposerDock` | P07 C38 C39 + send | 64 collapsed / 220 expanded; send always visible above IME |
| C37 | `ComposerFull` | header + title + C38 + preview + C39 | New thread / long reply; two-column on desktop |
| C38 | `ComposerToolbar` | P04 C13 | Dialect-driven tools; max 7 visible + "More" grid |
| C39 | `AttachmentStrip` | thumbs 64, progress ring, remove, retry | Max 9 (Tieba) / 10 (Discourse) from capability |
| C40 | `EmojiPicker` | tabs (recent/emoji/stickers/phrases) + search | Inserts at caret; Tieba `#(name)` tokens |
| C41 | `MentionPicker` | `@` trigger, avatar + name, keyboard nav | Discourse + NMB (no-op when unsupported) |
| C42 | `Sheet` | handle, title, body, actions | Phone bottom (max 92vh, radius 16 top), desktop centered dialog (max 560/80vh) or right panel 420 |
| C43 | `PopoverMenu` | items (icon, label, shortcut, danger), separators, max height 60vh | Anchored, flips, 8dp gap, keyboard loop, type-ahead |
| C44 | `NotificationRow` | actor avatar, action text, target title, time, unread dot | Type icon per `NoticeKind`; swipe mark-read |
| C45 | `ChatBubble` | avatar, name, text, time, reactions, reply ref | Grouped within 5 min; own messages right-aligned on phone only |
| C46 | `SettingsRow` | label, summary, control (chevron/switch/value), 1dp divider | 56dp; group headers; searchable in Settings |
| C47 | `ProfileHeader` | avatar 56, name, badges, stats (3 max), actions | Tabs below: Topics / Replies / Saved |
| C48 | `TagEditor` | chips + inline input + suggestions | Discourse tags; max from capability |

### 5.4 Detailed composite specs (15 specs, 16 components — the ones that decide whether 2.0 feels modern)

**C10 `TopicListRow`** — the single most repeated object in the product.

```
[16] [avatar 20/24] [title.row, max 2 lines]                    [unread dot 6] [time meta]
                    [meta: author · replies · last activity · tags(max 2) · source dot]
```
- Height: min 56/72/88 by density; padding 16 horizontal, 12 vertical (comfortable).
- Title `title.row` `ink`; visited = `inkSecondary`; unread = `ink` + 600 weight.
- Meta `meta` `inkMuted`, single line, truncating tags before time.
- Hover (desktop): background `surfaceSunken`, reveal 3 ghost icon buttons (save, mark read, more) at
  the right; time fades to 40% but stays in layout (no reflow).
- Focused (keyboard): 2dp `focusRing` inset ring around the row + left 2dp accent bar.
- Selected (multi-select): `accentSoft` background + 18dp checkbox replaces avatar.
- Pinned/locked/Poll/Solved: `micro` badges before the title, max 2.
- Never: card, shadow, border, thumbnail on the right (except FeedRow media), excerpt (except
  spacious density or Feed).
- a11y: `Role.Row`, `selected`, contentDescription = title + unread + author + time.

**C25 `PostItem`** — the reading atom.

```
[avatar 32] [name  label] [badges: PO 楼主 LV7 吧务 SAGE]        [floor #12 · 2h · edited]
            [body.post or body.article, measure 42em, selectable]
            [media grid / quote block / poll]
            [action bar: Reply  Quote  Like 12  Save  ⋯]   ← counts always visible
```
- Vertical padding 16 (24 in spacious/reading), separator `hairline` full-width with 16 inset.
- Author identity is dialect-driven: Tieba `name + LV + 楼主/吧务`; NMB `userHash + (PO) + 红名/SAGE`;
  Discourse `username + name + trust + flair + solved`.
- Body: `RichText` (kept, internals replaced) with `SelectionContainer` enabled in the reading pane
  (today only the article page is selectable — `ArticleDetailPage.kt:321`). Links styled `accent`,
  visited not tracked inside posts.
- Images: `MediaGrid`, radius 8, max width 620, never taller than 1.4× viewport.
- Action bar: 44dp tall, ghost icon+count buttons; `Like` uses the source's word (赞/Agree/♥); on
  hover the icon reveals the label; `⋯` opens the full menu (report, copy link, copy text, block user,
  translate, delete/edit when own).
- Long-press (touch) opens the same menu anchored at the press point; selection of text must not be
  hijacked (long-press on text selects text; long-press on the header/action bar opens the menu).
- Collapsed long posts: 12-line clamp with a 24dp gradient + "展开全文" button; state persisted per
  post for the session.

**C26 `PostActionBar`** — one bar, one order, everywhere:
`Reply · Quote · Like(count) · Save · Share · ⋯` — Reply is the only accented one on the selected
post; Quote appears only if quoting is supported; Like becomes `♥ n` with optimistic fill + 120ms
scale 0.94→1; Save toggles a filled bookmark and fires a toast with Undo.

**C36 `ComposerDock`** — the fix for "send is at the opposite end of the screen from the IME"
(`thread-ui-audit.md` §2.8.13).

```
┌──────────────────────────────────────────────────────────────┐
│ [avatar] [ Reply to @name…                            ] [➤]  │  64dp collapsed
├──────────────────────────────────────────────────────────────┤
│ [B] [I] [🔗] [🖼] [😀] [⋯]                    0/2000  [Send] │  44dp toolbar
└──────────────────────────────────────────────────────────────┘
```
- Collapsed: single-line input + 36dp send circle; tapping expands to 220dp with toolbar, attachment
  strip and draft status ("已保存 · 12s ago"). Drag the top handle to resize up to 60vh.
- Send is **always** visible, bottom-right, 48dp target, inside the IME-safe area (`WindowInsets.ime`
  padding on the dock, not the page).
- Enter inserts a newline; `Ctrl/⌘+Enter` sends; phone IME shows a "send" action only in chat.
- Empty send is disabled (not hidden); over-limit shows counter in `danger` and disables send with a
  tooltip explaining the limit. Signed-out send shows "Sign in to reply" inline action.
- Draft: debounce 500ms, "Saved · just now" indicator, restore banner after crash (`DraftRecovery`),
  discard requires confirm only when text > 20 chars.

**C33 `MediaGrid`** — deterministic layouts, no magic numbers:

| Count | Layout |
| --- | --- |
| 1 | full width, aspect from metadata clamped to 16:9…4:5, max height 420 (list) / 620 (thread) |
| 2 | 2 columns 1:1, gap 4 |
| 3 | 1 large (2:1 area) + 2 stacked right |
| 4 | 2×2 |
| 5–9 | 3 columns, square, `+N` on the 9th if more |
| >9 | 3 columns, first 8 + `+N` tile |

Radius 8; tap opens C34 at index with shared-element transition (phone: fade-through 220ms).

**C34 `MediaViewer`** — full-screen `e3`, black canvas in all themes (`#000` even in light).
HUD: top bar (close, `n / m`, save, share, more) with 24px backdrop blur over a 30% scrim; bottom pill
with zoom % and fit toggle. Gestures: pinch, double-tap at point (1×↔2.5×), pan clamped, swipe down
to dismiss when scale=1 (threshold 0.2, background fades with offset), swipe left/right pages only at
scale=1, `Esc` closes, `←/→` pages, `+/-/0` zoom. Caption row (source + author + "open post") appears
below the image on desktop only.

**C42 `Sheet`** — decision rule (single, replaces per-page choices): *content that is a subtask and
keeps context* → sheet; *content that replaces the page* → route; *confirmation* → dialog 400 wide;
*destructive* → dialog with `danger` button on the right, safe button on the left. Phone sheet max
92vh with 16 radius top and a 32×4 handle; desktop: dialog if content < 320dp tall, right panel if
it is a list/detail (settings sub-page, filters, notifications).

**C43 `PopoverMenu`** — 320 max width, 8dp radius, `e1`, items 40dp with 16 padding, icon 20,
shortcut right-aligned in `meta`/`inkMuted`, separators before destructive groups, danger item in
`danger`. Opens in 160ms with 4dp translate; keyboard: ↑↓, Home/End, Enter, Esc, type-ahead. On
touch it becomes a sheet if > 6 items.

**C16 `EmptyState` / C17 `ErrorState`** — one component each, with a `reason` enum so copy is
generated, not invented per page:

| Reason | Title | Body | Actions |
| --- | --- | --- | --- |
| `no-content` | "还没有内容" | "这个来源目前没有可显示的条目。" | Refresh |
| `filtered-empty` | "没有符合筛选的条目" | "已隐藏 N 条 · 筛选：<chips>" | Clear filters |
| `signed-out` | "需要登录" | "<source> 需要账号才能查看。" | Sign in |
| `no-permission` | "无权访问" | "账号没有该版块的权限。" | Switch account |
| `offline` | "离线" | "显示上次缓存的内容。" | Retry |
| `error` | "加载失败" | "<message>" | Retry · Details |

**C19 `Toast`** — 4s, single line + optional action (`Undo`, `Open`, `Retry`), max 2 stacked, never
covers the composer send button, `polite` live region, swipe to dismiss.

**C20 `Skeleton`** — exactly one grammar: rows = avatar circle 24 + 2 lines (80%/50%); posts =
avatar 32 + 1 line 30% + 3 lines 100/96/72%; never a shimmering copy of real content, never layout
shift when content lands (reserve final heights).

**C27 `ReactionPicker`** — long-press Like (200ms) opens a 6–8 reaction row above the button; drag to
highlight; release selects; no selection = cancel; desktop hover 300ms then click; keyboard `1–8`.
Only rendered if `supportsReactions`; Tieba renders just Like.

**C05 `ListHeader`** — 56dp, `canvas`, no shadow: title 20/600 + count `meta` in parentheses, search
pill (36dp, `surfaceSunken`, 200 max width, shows `/`), refresh `SplitButton`, overflow. On scroll
> 8dp a 1dp hairline appears at the bottom (no blur). On phone it collapses to 52dp inline title
after 24dp and the search pill becomes an icon.

**C44 `NotificationRow`** — 64dp: type icon 20 (colour by kind: mention=accent, reply=ok,
like=warn, system=info) + actor avatar 24 stacked left, text `body.ui` with the target in `ink` 600,
`meta` time, unread dot right. Swipe left = mark read; swipe right = save target.

**C45 `ChatBubble`** — max width 70% (desktop 62ch), radius 12 with 4 on the tail corner, grouped
messages within 5 min drop the repeated avatar/name. Reactions render as a 24dp chip strip under the
bubble. Failed send: red 1dp outline + "Retry". Own messages: `accentSoft` on phone right, plain on
desktop left (desktop keeps a single column for readability).

### 5.5 Selection, hover and focus contracts

| State | Visual | Applies to |
| --- | --- | --- |
| Hover | fill `surfaceSunken` (rows) / `accentSoft` 40% (buttons) | pointer only, never touch |
| Focus | 2dp `focusRing` offset 2, always visible for keyboard | all interactive |
| Pressed | fill `accentSoft`, scale 0.985 for 90ms on buttons/cards only | all |
| Selected (list) | `accentSoft` fill + 2dp left accent bar + `selected` semantics | rows, nav, tabs |
| Selected (multi) | checkbox replaces leading avatar, count in `SelectionBar` | rows |
| Disabled | `inkDisabled` text, no fill change, `disabled` semantics, tooltip why | all |
| Loading | spinner replaces leading icon, label stays, width locked | buttons, rows, settings |
| Error | 1dp `danger` outline + inline message below, icon `danger` | inputs, rows with async action |

Hover is **never** the only path to an action: every hover action is duplicated in the `⋯` menu and in
the keyboard table (fixes `TopicReplyItem.kt:85-92`, where long-press is the only route to copy/report).

### 5.6 Accessibility contract

Non-negotiable, tested per component in the gallery:

| Requirement | Rule |
| --- | --- |
| Touch target | ≥44×44dp for every interactive node; ≥48 for nav items, send, and media HUD |
| Contrast | body ≥4.5:1, large text ≥3:1, control boundary/focus/icon ≥3:1 (verified in §2.4) |
| Focus | 2dp ring, 2dp offset, never hidden, only for keyboard; logical order = visual order |
| Semantics | rows `Role.Row` + `selected`; buttons have labels; headings marked for section titles |
| Icon-only actions | `contentDescription` mandatory and equal to the visible tooltip label |
| Live regions | toasts `polite`; errors announced once; loading announced only after 1s |
| Images | decorative → no description; content images → caption or "图片 n/m" |
| Color independence | unread = dot **and** weight; error = color **and** icon **and** text; selected = fill **and** bar |
| Motion | respects reduced motion; no parallax; no autoplay; no flashing >3Hz |
| Text scaling | 200% type scale must not clip rows (row min-height grows, see §2.10) |
| Keyboard-only | every action reachable; no drag-only operation; reorder has `Alt+↑/↓` |
| Screen reader | post reads author → identity → time → body → actions; counts read as "12 条回复" |
| RTL | layout uses start/end; not exercised in v2.0 but no `left/right` in new code |


---

## 6. Page templates

### 6.0 Route map (22 routes, 11 templates)

| # | Route | Template | Presentation |
| --- | --- | --- | --- |
| 1 | `home` | T1 Home | destination root |
| 2 | `feed` | T2 Feed | destination root |
| 3 | `channels` | T3 Channels | destination root |
| 4 | `channel/{source}/{id}` | T3 Channels | list pane / phone push |
| 5 | `thread/{source}/{id}` | T4 Thread | reading pane / phone push |
| 6 | `article/{source}/{id}` | T4 Thread (article variant) | reading pane / phone push |
| 7 | `social/{source}/{id}` | T4 Thread (social variant) | reading pane / phone push |
| 8 | `media/{threadId}/{index}` | T4 (overlay child) | overlay route (`e3`) |
| 9 | `compose/new?channel=` | T5 Composer | reading pane / phone push |
| 10 | `compose/edit/{postId}` | T5 Composer | reading pane / phone push |
| 11 | `search?q=&scope=` | T6 Search | list pane overlay / phone push |
| 12 | `inbox?tab=` | T7 Inbox | destination root |
| 13 | `library?tab=` | T8 Library | destination root |
| 14 | `profile/{source}/{userId}` | T9 Profile | reading pane / phone push |
| 15 | `settings` | T10 Settings | reading pane |
| 16 | `settings/{section}` | T10 Settings | reading pane |
| 17 | `settings/network` | T10 Settings (network variant) | reading pane |
| 18 | `settings/accounts` | T10 Settings (accounts variant) | reading pane |
| 19 | `sources/add?url=` | T10 Settings (add-source sheet) | sheet / dialog |
| 20 | `diagnostics` | T10 Settings (diagnostics) | reading pane |
| 21 | `auth/{source}` | T10 (auth flow sheet) | sheet (phone: full-height) |
| 22 | `chat/{channelId}` | T11 Chat | reading pane / phone push |

Every template obeys the same contract: `Screen(state: UiState)` + `onEvent(Event)`, no data access,
no derived business logic (per `docs/architecture/target-presentation.md`).

---

### 6.1 T1 — Home / Workbench (`home`)

The only page allowed to have more than one section. It answers "what should I read now?" and
"what needs my attention?" — not "here are metrics".

**Layout tree (desktop, 3 panes)**

```
rail 236 │ list 380                        │ reading pane (last opened thread, or empty)
         │ ┌ Continue reading (max 3) ────┐│
         │ │ row 88 · progress 2dp       ││
         │ ├ Unread by source ───────────┤│
         │ │ source row 56 × N (≤6)      ││
         │ ├ Needs attention ────────────┤│
         │ │ 1–3 InlineErrorBanner/rows  ││
         │ ├ Recent activity ────────────┤│
         │ │ 5 rows                      ││
         │ └─────────────────────────────┘│
```

**First viewport (1280×800):** rail + "Continue reading" with 3 cards (88dp each) + 4 source rows +
"Needs attention" — i.e. the user sees what to resume without scrolling. No greeting, no date, no
"good morning", no KPI row.

**Actions:** primary `Compose` (SplitButton: new thread / reply to last), `Refresh all` in header
overflow, per-row `⋯` (save, mark read, dismiss).

**States:** empty (first run) = 3-step setup: "Add a source" → "Sign in (optional)" → "Pick channels",
rendered as a single card with progress; partial (some sources failed) = `InlineErrorBanner` per
source group; loading = `SkeletonList` of 3 sections.

**Phone:** single column, large title 26 collapses at 24dp; sections become 3 collapsible groups;
"Continue reading" is horizontal cards 260×120 (one gesture to resume). Bottom bar item 1.

**Interaction:** `J/K` walks all rows across sections; `Enter` resumes; long-press a continue-card to
remove it from the list; `Ctrl/⌘+R` refreshes all sources in parallel and shows one aggregate toast
("已刷新 4 个来源 · 1 个失败").

---

### 6.2 T2 — Feed / Timeline (`feed`)

One row grammar for forum posts, articles and social posts. Not a card wall.

**Layout tree**

```
list header 56  [Feed] (324)            [search] [filter ▾] [refresh] [⋯]
filter bar 40   [All sources ▾] [Posts] [Articles] [Social] [Saved]   ← chips, counts in label
────────────────────────────────────────────────────────────────────
FeedRow 76      ◉ source · channel                   2h   [thumb 96]
                Title (2 lines max, 15/22)
                1-line excerpt (14/20, inkMuted)
────────────────────────────────────────────────────────────────────
```

**First viewport (1280×800):** 56 + 40 + 9 rows (76dp) = 9 items. No hero, no cache banner; freshness
lives in the status pill.

**Actions:** row → open; `⋯` → save, mark read, hide source for 24h ("why am I seeing this"), copy
link; header `filter ▾` opens C42 with source/kind/date/unread; filter state is mirrored as chips in
the filter bar (never hidden in a drawer — fixes `UnifiedFeedPage` drawer-only filters).

**States:** loading = 6 skeleton rows; empty = `no-content` or `filtered-empty` with the active chips
inline and "Clear filters"; error = `InlineErrorBanner` above cached rows; offline = rows + status
`offline`.

**Phone:** rows 72dp with thumbnail 64 on the right; filter bar scrolls horizontally with a pinned
"Filters (2)" chip at the start; pull-to-refresh; bottom bar item 3.

**Interaction:** `J/K/Enter`; `S` saves; `M` marks read; `Shift+S` share; infinite scroll with a
500ms dwell and a `Loading more` footer 40dp; "N new items" pill appears at top when a refresh adds
items (tap = merge and scroll to top).

---

### 6.3 T3 — Channels / Forum (`channels`, `channel/{id}`)

Two-level: source → channel tree, then one channel's topic list. The channel header is **in the list
pane**, not a hero and not a separate scaffold.

**Layout tree (channel selected)**

```
list pane                                  reading pane
┌ header 56 ────────────────────────────┐  (last thread, or empty state)
│ ‹ Channels   Tieba · 吧名              │
├ channel header 96 ─────────────────────┤
│ [avatar 40] 吧名  ·  12.4万关注        │
│ 简介 1 line · 签到 ✓ 3天 · 吧规 ›      │
├ filter 40 ─────────────────────────────┤
│ [最新▾] [精华] [只看楼主] [搜索本吧]   │
├ rows (72dp) ───────────────────────────┤
```

**First viewport (1280×800):** 9 rows after a 96dp channel header. If the channel is not followed,
the header shows one `Follow` button; if signed out, `Sign in to follow`. Sign-in (签到) is a
single button with state (`签到` → `已签 3天`) and is **not duplicated** in a bottom bar.

**Actions:** follow/unfollow (confirmed), sign, rules (sheet), search-in-channel (scopes the search
overlay), sort menu (latest/reply-time/top), sub-channel chips when `supportsChannelCatalog`,
overflow: refresh, mark all read, mute notifications, channel info.

**States:** loading = header skeleton + 5 row skeletons; empty = `no-content` with "发第一帖" if
`supportsTopicCreation`; no-permission = `no-permission` + switch-account action; error = `ErrorState`
in the pane (header stays).

**Phone:** channel header 84dp, sticky filter bar, rows 72; the "Channels" root is a two-level list
(sources as section headers, channels as 56dp rows with follow state); tapping pushes the channel.

**Interaction:** pull-to-refresh; `R` refresh; `J/K`; long-press a row → menu (save, mark read, hide,
copy link); swipe right on a row = mark read (phone); tab title double-click = rename? no — nothing.

---

### 6.4 T4 — Thread detail (`thread/{id}`, `article/{id}`, `social/{id}`, `media/...`)

The product's most important screen. Reading pane only; the list stays visible on desktop.

**Layout tree (desktop)**

```
reading header 56   ‹  ◉ Tieba › 吧名 › 标题 truncated            [☆] [↻] [⋯]
──────────────────────────────────────────────────────────────────────────────
scroll area (readingSurface, max 720 centered, gutter 32)
  title.thread 24/32 (2 lines max)
  meta row: author · 12 回复 · 3.2k 浏览 · 最后回复 2h        [关注] [只看楼主]
  ────────────────────────────────────────────────────────────
  PostItem #1 (OP, no floor badge, author ring)
    body.post 15/24, images, quote blocks, poll
    actions: Reply  Quote  Like 12  Save  Share  ⋯
  ── 全部回复 12 ─────────────────────────────────────────────
  PostItem #2 … (FloorRail ticks on the right when pane ≥ 900)
  …
──────────────────────────────────────────────────────────────────────────────
composer dock 64   [avatar] Reply to thread…                      [➤]
```

**First viewport (1280×800):** header 56 + title block ~120 + OP ~240 = the OP body and its first
image are fully visible; first two replies begin at the fold.

**Article variant:** serif optional, measure 36em, no action bar per paragraph, top bar keeps
save/share/theme-size; reading progress 2dp at the very top.
**Social variant:** single post + parent chain above (collapsed to "in reply to …") + replies as
`PostItem` list; boost/repost in the action bar when `supportsBoost`.

**Actions:** reply (dock), quote (prefills dock), like, save, share, subscribe/follow thread, more
(copy link, open in browser, report, translate, select text mode, delete/edit if own). Exactly one
action bar per post, and the header never repeats post actions.

**States:** metadata error keeps replies if cached; per-page reply error renders `InlineErrorBanner`
inside the stream at the failed page; empty replies = "还没有回复 · 来抢沙发" with the dock focused;
locked = banner "本帖已锁定" and disabled dock; deleted OP = greyed body + "原帖已删除" badge.

**Phone:** header 52 with back, title collapses to 1 line, action row becomes 3 icons + sheet.
Post padding 16, body 15/24, floor chip `#12` in the post header (`meta`), not in a right rail.
Composer dock is pinned above the IME. Reading progress: 2dp accent line under the top bar.

**Interaction:** auto-scroll to last read with a 600ms highlight fade on the target post; `J/K` moves
a focus ring between posts; `G` jump-to-floor; `[`/`]` page; `Shift+L` last read; `T` outline rail;
double-click a post header = select post; long-press = menu; text is selectable (partial quote →
"Quote selection" chip appears near the dock).

---

### 6.5 T5 — Composer (`compose/new`, `compose/edit`)

Full composer for new threads and long edits; replies never use it (they use C36 dock).

**Layout tree (desktop)**

```
reading header 56  ‹  New thread in 吧名            [Draft saved]  [Preview] [Publish]
──────────────────────────────────────────────────────────────────────────────
[Title field 20/28, borderless, placeholder 标题]                    0/120
[toolbar: B I 🔗 ⊞ 🖼 😀 @ # ⋯]                                       (sticky)
[body TextArea, flex, min 320]                                       0/20000
[attachment strip 72]
[inline preview toggle → rendered markdown/BBCode, split 50/50 on desktop]
```

**First viewport:** title + toolbar + 8 lines of body; publish always visible top-right (desktop) and
bottom-right above IME (phone).

**Actions:** publish (SplitButton: publish / schedule? no — publish / save draft), preview, discard
(confirmed when dirty), attach, emoji, mention, poll (if supported), tags (Discourse), board + cookie
pickers (NMB), watermark toggle (NMB), original-image toggle (Tieba/NMB).

**States:** draft restored banner; upload progress per file with retry; publish loading locks the
button but keeps the text; publish error keeps everything and shows `InlineErrorBanner` with the
server message; offline → queue as draft with "will publish when online" (only if the connector
supports idempotent retry, else plain error).

**Phone:** full-screen route, title 20, toolbar scrolls horizontally with the 5 most used tools
pinned, body grows to fill, publish = 48dp FAB above IME with a 60% opacity until valid.

**Interaction:** `Ctrl/⌘+Enter` publish; Enter newline; `@` opens mention picker; `:` opens emoji in
Discourse; markdown shortcuts only where the source is markdown; paste of an image URL creates an
inline image after confirm; paste of >3 images offers "add all".

---

### 6.6 T6 — Search (`search`)

One search surface. Local-first, with an explicit escape hatch to remote.

**Layout tree**

```
┌ search header 56 ─────────────────────────────────────────────┐
│ ‹ [🔍 query                                     ] [Cancel]    │
├ scope row 40 ──────────────────────────────────────────────────┤
│ [This source: 吧名] [All sources] [Users] [Tags]              │
├ results ───────────────────────────────────────────────────────┤
│ This source · 12 results                                       │
│ result row 64: title (query highlighted) + 2-line excerpt      │
│ …                                                              │
│ Search “query” in 吧名 remotely →                              │
└────────────────────────────────────────────────────────────────┘
```

**First viewport (phone 390×844):** query + scope + 6 results. Autofocus on open, keyboard up,
results appear after 250ms debounce; min query length 2 with helper text ("输入至少 2 个字符").

**Actions:** submit (IME search + Enter work — fixes `GlobalSearchPage.kt:193-198`), clear, change
scope, open result, save result, copy link. Recent queries as 32dp chips with long-press delete.

**States:** idle = recent queries + 4 suggested channels; loading = 3 skeleton rows; empty = "没有找到
“query”" + remote search action; error = inline with retry; offline = local results + "仅本地结果" badge.

**Phone:** full-screen route; back clears query first, then closes (§7.7). **Desktop:** replaces the
list pane, reading pane keeps the current thread; `Esc` closes and restores the list.

**Interaction:** `↑/↓` walks results, `Enter` opens (Shift+Enter opens in reading pane without
leaving search), `Ctrl/⌘+Enter` runs remote search, `/` from anywhere reopens with the last query.

---

### 6.7 T7 — Inbox / Notifications (`inbox`)

Absorbs the old INBOX + ACTIVITY + OPERATIONS. Four segmented tabs, one list, one retry model.

```
list header 56  [Inbox] (12 unread)                 [Mark all read] [⋯]
segmented 40    [ Messages ] [ Tasks ] [ Health ] [ Chat ]
filter 40       [All] [Mentions] [Replies] [Likes] [System]
────────────────────────────────────────────────────────────────
NotificationRow 64 × N
```

**First viewport (1280×800):** 56+40+40 + 9 rows. Unread rows carry a 6dp accent dot and `ink` 600
text; read rows are `inkSecondary`.

**Actions:** mark all read (confirmed if >20), per-row mark read/unread, mute source, save target,
delete (swipe on phone, `⋯` on desktop); Tasks tab: retry/cancel per job + "Clear completed";
Health tab: per-source card 96dp (status dot, last sync, error, "Test", "Refresh"), plus "Run
diagnostics" → `diagnostics`.

**States:** loading (Tasks tab is never loading — it is a snapshot), empty per tab with distinct
copy, partial failure = `InlineErrorBanner` above the list, signed-out = Messages tab shows
`signed-out` empty state with Sign in.

**Phone:** segmented control sticks under the top bar; rows 72; swipe left = mark read, swipe right =
save; bottom bar item 5 with unread badge (max `99+`).

**Interaction:** `J/K/Enter`; `M` toggles read; `Ctrl/⌘+Shift+N` opens the panel from anywhere (desktop:
right overlay 380, phone: sheet); clicking a notification routes by type and marks read on open.

---

### 6.8 T8 — Library (`library`)

Bookmarks + History + Drafts with one selection model, one row grammar, and undo on every delete.

```
list header 56  [Library] (128)                          [Select] [⋯]
segmented 40    [ Saved ] [ History ] [ Drafts ]
filter 40       [All sources ▾] [Posts] [Articles]  [Clear history]
────────────────────────────────────────────────────────────────────
rows 72 (saved: shows note/reminder chip; history: shows progress %; drafts: shows saved-at)
```

**First viewport:** 10 rows. History is grouped by day with **sticky** date headers (fixes
`HistoryPage` separators that scroll away).

**Actions:** open (history resumes at saved scroll), save/unsave, add note (saved), set reminder if
`supportsBookmarkReminder`, delete row (swipe or `⋯`), clear history (confirmed, offers Undo toast
for 5s), multi-select → delete/move/tag.

**States:** empty per tab; `filtered-empty` when a source filter hides everything; loading = skeleton
rows; deleted-item rows show "已删除" badge but stay openable (cached copy).

**Phone:** segmented + rows, swipe-left = delete with undo, `Select` in header enters
`SelectionBar`.

**Interaction:** `X` selection, `Shift+J` range, `Ctrl/⌘+A` all, `Esc` exits selection, `S` unsave,
`Delete` deletes selected (confirmed), drag to reorder is **not** supported (order is by recency).

---

### 6.9 T9 — Profile (`profile/{source}/{userId}`)

**Layout tree (desktop reading pane)**

```
header 56  ‹  ◉ Source › @name                       [Follow] [Message] [⋯]
────────────────────────────────────────────────────────────────────────
[avatar 56]  Display name  @handle
             badges: LV 7 · 吧龄 4.2y · 信任等级 3
             bio (2 lines, expandable)
             stats: 128 主题 · 1.2k 回复 · 34 关注     ← numeric, not KPI cards
segmented 40 [ Topics ] [ Replies ] [ Saved(own) ]
rows 72 …
```

**Actions:** follow/unfollow (optimistic, rollback on error), message (if `supportsChat` or PM),
block/mute (menu, confirmed), copy ID, edit profile (own, if `supportsProfileEdit`), share profile.
When the source supports none of follow/message, the header shows **no** primary button rather than a
disabled one (fixes `UserDetailPage.kt:139-151` rendering with no action at all).

**States:** loading header skeleton; error header with retry; private profile = locked body + reason;
empty tab = "还没有主题".

**Phone:** header 56 + 120 profile block; stats inline; tabs sticky; `Follow` becomes a 36dp button in
the header; no two-pane.

**Interaction:** avatar long-press = user actions menu (mention, copy name, block); `F` follow;
`Esc` back; tapping a badge opens the badge sheet (Discourse) or level explanation (Tieba).

---

### 6.10 T10 — Settings / Network (`settings`, `settings/{section}`, `settings/network`, `settings/accounts`, `sources/add`, `diagnostics`, `auth/{source}`)

Two-pane on ≥tablet: section list 260 + detail. Searchable (search field at the top of the section
list). This is the app's **only** settings surface, including account management (fixes
`SyncSettingsPage` lacking accounts and `UserPage` being the real settings).

**Sections:** Account · Appearance (theme, AMOLED, density, type scale, reading font, reduced motion) ·
Reading (measure, line height, auto-mark-read, open links) · Sources (per source: enabled, channels,
login, health) · Notifications (per kind, quiet hours) · Storage & Sync (cache size, WebDAV, export) ·
Network (DoH, CF/proxy, timeouts, diagnostics) · About (version, licenses, source code).

**Layout tree**

```
[running header 56: Settings]
[search field 36]
Account                    ← group label
  ◉ name  source           ← row 56, value + chevron
  Accounts & sign-in
Appearance
  Theme         System ▾
  Density       Comfortable ▾
  …
```

**Actions:** every row is a single control; changes save immediately with a 120ms "Saved" inline
check (no page-level save button, no spinner at the bottom of the page — fixes
`SyncSettingsPage.kt:174-178`). Destructive rows (clear cache, sign out, delete account) are
`danger` and confirmed.

**States:** loading only for async values (cache size, network probe); error inline per row; network
probe has explicit `Testing… 1.2s` and a result line with latency + protocol.

**Phone:** two-level push (section list → section), sticky section title, rows 56, no search field
(instead a search icon in the top bar).

**Interaction:** `Ctrl/⌘+,` opens; `/` filters settings; `Esc` back; toggling theme/density applies
instantly at 120ms crossfade; every setting must state its effect in one summary line.

---

### 6.11 T11 — Chat / PM (`chat/{channelId}`)

Only reachable when any source has `supportsChat`. Otherwise the Inbox `Chat` tab and the rail item
do not exist (no disabled entry).

```
reading header 56  ‹  #channel · 12 members · typing…        [search] [⋯]
────────────────────────────────────────────────────────────────────────
messages (max width 62ch, grouped by 5min)
  [avatar] Name  10:24
           text text text
           👍3  ❤️1
  …                                    [new messages divider]
────────────────────────────────────────────────────────────────────────
composer dock 56  [+ attach] [ Message…                    ] [Send]
```

**Actions:** send (Enter sends, Shift+Enter newline — **opposite** of the forum composer, by design:
chat is synchronous), attach, emoji, reply (quote strip above composer), edit/delete own, react,
pin, mute channel, members sheet.

**States:** connecting = 2dp indeterminate line under the header; failed send = bubble with retry;
offline = banner + queued messages count; empty = "还没有消息".

**Phone:** single column, own messages right (max 78%), keyboard-safe composer, back returns to the
Inbox Chat tab. **Desktop:** same column, own messages still left (readability), 62ch max.

**Interaction:** long-press/right-click bubble = menu (reply, copy, react, edit, delete, pin, report);
swipe right to reply (phone); `↑` on empty composer edits the last message (Discourse behaviour);
`Esc` clears reply target before closing.

### 6.12 Component usage matrix (which composite appears where)

`●` primary, `○` secondary/optional, `–` absent.

| Composite | Home | Feed | Channels | Thread | Composer | Search | Inbox | Library | Profile | Settings | Chat |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| C01 AppRail | ● | ● | ● | ● | ● | ● | ● | ● | ● | ● | ● |
| C02 SourceSwitcher | ● | ○ | ● | – | ○ | ○ | ○ | ○ | – | ○ | – |
| C03 CommandPalette | ● | ● | ● | ● | ● | ● | ● | ● | ● | ● | ● |
| C05 ListHeader | ○ | ● | ● | – | – | ● | ● | ● | – | ● | ● |
| C06 ReadingHeader | – | – | – | ● | ● | – | – | – | ● | ● | ● |
| C07 Breadcrumb | – | – | ○ | ● | ○ | – | – | – | ● | ● | ● |
| C08 StatusPill | ● | ● | ● | ● | ● | ● | ● | ● | ● | ● | ● |
| C10 TopicListRow | ○ | – | ● | – | – | ○ | – | ● | ○ | – | – |
| C11 FeaturedTopicCard | ● | – | – | – | – | – | – | – | – | – | – |
| C12 FeedRow | ○ | ● | – | – | – | ○ | – | ○ | ○ | – | – |
| C16 EmptyState | ● | ● | ● | ● | – | ● | ● | ● | ● | – | ● |
| C17 ErrorState | ○ | ○ | ● | ○ | – | ○ | ● | ○ | ● | ○ | ○ |
| C24 PostStream | – | – | – | ● | – | – | – | – | – | – | – |
| C25 PostItem | – | – | – | ● | – | – | – | – | – | – | – |
| C26 PostActionBar | – | – | – | ● | – | – | – | – | – | – | – |
| C30 NestedReplyRow | – | – | – | ● | – | – | – | – | – | – | – |
| C32 PollBlock | – | – | – | ● | ○ | – | – | – | – | – | – |
| C33 MediaGrid | – | ○ | – | ● | ● | ○ | – | – | – | – | ● |
| C34 MediaViewer | ○ | ○ | ○ | ● | ○ | ○ | – | – | ○ | – | ● |
| C36 ComposerDock | ○ | ○ | – | ● | – | – | – | – | – | – | ● |
| C37 ComposerFull | – | – | – | ○ | ● | – | – | – | – | – | – |
| C42 Sheet | ○ | ○ | ○ | ○ | ○ | ○ | ○ | ○ | ○ | ○ | ○ |
| C43 PopoverMenu | ● | ● | ● | ● | ● | ● | ● | ● | ● | ● | ● |
| C44 NotificationRow | ○ | – | – | – | – | – | ● | – | – | – | – |
| C45 ChatBubble | – | – | – | – | – | – | – | – | – | – | ● |
| C46 SettingsRow | – | – | – | – | – | – | – | – | – | ● | – |
| C47 ProfileHeader | ○ | – | – | – | – | – | – | – | ● | – | – |
| C48 TagEditor | – | ○ | – | – | ● | ○ | – | – | – | – | – |


---

## 7. Gesture and interaction specification

### 7.1 Gesture matrix (touch)

| Gesture | Surface | Behaviour | Threshold / detail |
| --- | --- | --- | --- |
| Tap | row, post header, media, chip, notification | Primary action | 44dp target; ripple replaced by 40% `accentSoft` tint |
| Tap (selected tab) | bottom bar, segmented | Scroll to top; second tap within 300ms refreshes | Gives the gesture a reason, no accidental refresh |
| Long-press 400ms | row, post header, avatar, image, chat bubble | Context menu at press point (phone: sheet if >6 items) | Haptic `light` on open; **never the only path** to an action |
| Long-press 200ms | like button | Reaction picker (C27); drag to select, release commits, dead zone cancels | Only if `supportsReactions` |
| Long-press 500ms | image thumbnail | Peek overlay: image animates from its slot to 80% width with 20px blur backdrop; release springs back | Haptic; disabled when reduced motion (use tap→viewer) |
| Double-tap | image in viewer | Zoom 1×↔2.5× at point, 220ms ease | Second double-tap resets |
| Double-tap | video | Play/pause | No side-zone seek on double-tap (single-tap shows controls) |
| Swipe ← (row) | notification, library row | Mark read / archive | 25% width; undo toast 5s; mirrored in `⋯` menu |
| Swipe → (row) | feed/channel row | Save | 25% width; icon 20 + label after 40% |
| Swipe ↓ | media viewer | Dismiss when scale = 1; background opacity follows offset | Threshold 0.2 of height; spring settle |
| Swipe ←/→ | media viewer | Previous/next image, only at scale = 1 | Multi-pointer disables paging (as `lightdao/xdao_image_viewer.dart`) |
| Swipe ← from edge | any pushed route | Back (predictive back on Android) | 20dp edge zone; disabled inside horizontal scrollers/media |
| Swipe ←/→ | thread pager (Tieba/NMB pages) | Previous/next page when at scroll edge | Only when `hasJumpPage` and user pref enabled (default off on desktop) |
| Pull ↓ (72dp, 0.75) | list, feed, inbox, library, channel | Refresh; indicator follows finger 1:1 then settles | Same indicator on `F5` |
| Drag up | sheet handle | Expand sheet to full height | Velocity >125dp/s or 30% distance |
| Drag ↓ | sheet, composer dock | Dismiss / collapse (composer keeps draft) | Confirm only if draft > 20 chars |
| Drag | splitter | Resize panes | 8dp hit area; double-tap resets |
| Drag (reorder mode) | source list, bottom nav (settings), phrases | Reorder with 8dp lift, other rows shift 120ms | Keyboard alternative `Alt+↑/↓` |
| Two-finger pinch | media viewer | Zoom 1–4× | Below 1× → dismiss hint |

### 7.2 Pointer and desktop

| Input | Behaviour |
| --- | --- |
| Hover 150ms | Row/button tint; after 300ms on post action bar, show labels; after 600ms a tooltip with the shortcut |
| Right-click | Same menu as long-press at pointer; on a link: open / open in pane / copy link |
| Middle-click | Open in reading pane without changing list selection (or new tab on phone? no) |
| Ctrl/⌘+click | Open in reading pane and keep list focus |
| Mouse wheel | Vertical scroll; `Shift+wheel` horizontal in chip bars; `Ctrl+wheel` = type scale (only in Settings preview) |
| Mouse button 4 | Back |
| Drag text | Native selection; selection inside posts is enabled |
| Drag image | Export/drag-out to OS (desktop, if platform supports) |
| Resize window | Reclassify geometry, preserve per-pane scroll and splitter ratios, 0 layout animations during drag |

### 7.3 Keyboard and IME

- **Enter vs Shift+Enter:** forum/thread composer → `Enter` = newline, `Ctrl/⌘+Enter` = send.
  Chat composer → `Enter` = send, `Shift+Enter` = newline. Single-line fields (search, jump-to-floor,
  settings text) → `Enter` = submit. This is the only place where Enter semantics differ, and it is
  enforced per component (C36 vs C45), not per page.
- **IME composition is sacred:** never submit while `composition != null`; never re-layout on
  composition change; the dock is padded by `WindowInsets.ime`, the page is not.
- **Focus:** after any navigation, focus the primary region (list pane on destination switch, composer
  on reply, search field on `/`). `Tab` order = visual order; `F6` cycles panes; no focus traps except
  dialogs (which trap deliberately and restore focus on close).
- **Focus visibility:** ring is always drawn for keyboard focus, never for mouse focus.
- **Type-ahead:** popover menus and the source switcher accept first-letter navigation.
- **Escape:** see §7.7; Esc never closes the app or pops a destination root.

### 7.4 Image peek and viewer

1. Tap thumbnail → viewer opens with shared-element transform (phone 220ms fade-through, desktop
   180ms scale from thumbnail rect).
2. Long-press thumbnail → peek (no navigation); release → return. Peek shows the **original** image if
   the compressed one is still loading (`lightdao` behaviour).
3. Viewer: pinch/double-tap zoom, pan clamped to bounds + 24dp slack, swipe paging only at 1×,
   swipe-down dismiss with background fade, HUD tap toggle, `Esc`/back closes, arrow keys page,
   `+/-/0` zoom, `S` save, `C` copy image, `Shift+C` copy link.
4. Loading: thumbnail scaled up + 8% blur placeholder; progress ring only after 600ms.
5. Errors: "图片加载失败 · 重试" centered, `danger` icon; long-press offers "open in browser".
6. Caption row (desktop): `#3 / 9 · by @author · 2h · open post`.

### 7.5 Video

| Gesture | Behaviour |
| --- | --- |
| Tap | Toggle controls (auto-hide 4s) |
| Double-tap left 40% | −10s with a "−10s" HUD ripple |
| Double-tap right 60% | +10s |
| Double-tap centre | Play/pause |
| Horizontal drag | Scrub (pause while dragging, seek 200ms after release, resume if was playing) |
| Vertical drag (left) | Brightness |
| Vertical drag (right) | Volume |
| Long-press | 2× speed while held ("2×" chip) |
| Wheel (desktop) | Volume |
| `Space` / `K` | Play/pause; `←/→` ±5s, `J/L` ±10s; `F` fullscreen; `M` mute |

Autoplay is off by default; inline videos show a poster + duration. Only one video plays at a time.

### 7.6 Multi-select

Entered by `X`, long-press → "Select", or a checkbox in the row. Exits on `Esc`, `Cancel`, or when the
selection empties. Header is replaced by `SelectionBar` (count + actions + close); the destination
title is preserved in the accessibility label. Range select with `Shift+click` / `Shift+J`.
Actions: save, mark read/unread, delete (confirmed when >1), move to collection (library), share
(only one item). Phone: bottom bar becomes the action bar (48dp) with max 4 actions + overflow.

### 7.7 Back semantics (single ladder, all platforms)

1. Open popover/menu/tooltip → close it.
2. Search with a query → clear query (keep overlay).
3. Selection mode → exit selection.
4. Sheet/dialog → dismiss (composer: confirm if draft > 20 chars).
5. Media viewer / palette → close.
6. Tablet: reading pane open in overlay mode → return to list.
7. Phone: pop the current destination stack.
8. Phone: destination root ≠ `home` → go to `home`.
9. `home` root → toast "再按一次退出" (Android) / no-op (desktop).

Desktop `Alt+←` follows the same ladder for 1–7, then walks browser-like history within the
destination stack. Android predictive back animates the pane/route it will dismiss.

### 7.8 Scroll behaviour

- Lists: virtualized, keyed, `cacheExtent` 2 screens; prefetch at 70dp from the end with a 500ms dwell
  to avoid accidental loads.
- Anchor preservation: when prepending (load previous page / new items), keep the visible item's key
  and offset (reuse `KeyedLazyListState`).
- Sticky: channel header collapses at 96→56; filter bar sticks; date headers in Library stick.
- Scroll-to-top on tab re-tap (300ms ease); on refresh, only if already at top (fixes "refresh
  sometimes scrolls", `TopicPage.kt:355-369`).
- Bottom bar hides on scroll down (1:1 finger follow), returns on scroll up or at 0.
- No `animateContentSize` on rows; images reserve their final aspect box to prevent shifts.

### 7.9 Source-adaptive gesture differences

| Gesture | Tieba | NMBXD | Discourse |
| --- | --- | --- | --- |
| Swipe horizontal in thread | Page prev/next (optional) | Page prev/next | Next/prev stream window |
| Long-press post | Reply/copy/report/delete | Reply/quote/copy/report/delete | Reply/quote/copy/link/report |
| Long-press image | Peek + save | Peek + save + original toggle | Peek + save |
| Long-press floor number | Jump to floor | Jump to `No.` | Copy post link |
| Pull-to-refresh in thread | Yes | Yes (reference lacks it — we add it) | Yes |
| Double-tap post body | Like (optional) | — | — |
| Swipe right on row | Mark read | Mark read | Dismiss new |
| Pinch in list | — | — | — (no card zoom anywhere) |

---

## 8. Source-adaptive rules

### 8.1 The dialect contract

Every feature module receives one immutable `SourceDialect` (built in `:ui-content` from
`SourceCapabilities` + the additive fields in §8.4). Pages and components read **slots**, never
`SourceType`:

```
SourceDialect(
  identity:      PostIdentity,          // FLOOR | POST_NUMBER | THREAD_NO
  nesting:       ReplyNesting,          // NONE | ONE_LEVEL | TREE
  ordering:      OrderControl,          // options + default + "only OP"
  badges:        List<BadgeSpec>,       // PO, 楼主, LV, 吧务, SAGE, 红名, 已解决, 置顶
  reactions:     ReactionSet?,          // null = no reactions
  composer:      ComposerProfile,       // tools, limits, pickers, markup flavour
  media:         MediaProfile,          // max attachments, original toggle, watermark
  network:       NetworkProfile,        // DoH/CF/proxy surfaces, CDN switch
  notifications: NoticeMapping,
  session:       SessionProfile,        // cookie/webview/manual, capabilities
)
```

Hard rules:
- A capability that is `false` **removes** the affordance; it never renders disabled. No "coming
  soon", no greyed buttons, no empty tab.
- No feature file may `when (source) { TIeba -> … }`. The dialect table is the only branch point, and
  it is data, not code.
- Capability-driven empty/error copy comes from the reason enum (§5.4), parameterised with the source
  display name, never hard-coded per source.

### 8.2 Shared vs dialect-owned

| Surface | Shared (one implementation) | Dialect-owned slot |
| --- | --- | --- |
| List row | anatomy, density, selection, hover | badges, unread semantics, "pinned/solved" markers |
| Thread header | title block, meta, actions container | ordering control, follow/subscribe label, sign-in affordance |
| Post header | avatar, name, time, edited | identity chip set (floor vs `No.` vs post number), role badges |
| Post body | rich text renderer, quote, spoiler, code, emoji | token grammar (`#(name)`, `>>No.x`, markdown), link handling |
| Action bar | order, hit targets, hover, optimistic model | which actions exist (like/agree/upvote/downvote/boost/solution) |
| Reply model | list, paging, scroll anchor | nesting depth + "continue thread" affordance |
| Composer | shell, dock, send, drafts, uploads | toolbar set, pickers (board/cookie/watermark), markup flavour, limits |
| Media | grid, viewer, gestures | original-image toggle, CDN host, watermark |
| Search | overlay, scopes, row grammar | remote search availability + filters (tags/categories/users) |
| Notifications | list, read model, routing | type mapping (45 Discourse types → 12 `NoticeKind`) |
| Network UI | Settings→Network shell, status pill | DoH/ECH, CF challenge, proxy, CDN race (Discourse/NMB only) |
| Auth | one `AuthFlow` (webview → cookie scrape → verify → persist) | start URL, cookie names, verification predicate |

### 8.3 Per-source specification

**Tieba** (`postIdentity = FLOOR`, `nesting = ONE_LEVEL`)

- Post header: `name/nameShow · LV badge · 楼主 · 吧务 · IP属地(meta) · floor #n`.
- Thread controls: `全部 / 只看楼主` (segmented), `倒序` toggle, page control `1…N` with `G` jump,
  "load previous page" row at the top (inserts above without jumping).
- Actions: Reply, Quote (楼中楼 reply), Agree (up only), Save (floor bookmark with `markPid` — the
  saved floor updates on back with a dialog), Share, Report, Delete (own).
- Sub-posts: one level, inline preview of 2 + "查看全部 N 条回复" sheet; in-place reply dialog.
- Composer: emoticon picker (`#(name)`), ≤9 images, 原图 toggle, title+name fields visible (never
  hidden behind "+"), board fixed to the channel.
- Channel header: follow, sign (`签到` → `已签 N 天`), rules, forum info, sub-forum chips.
- Degradations: no `supportsPoll` → no poll tool; no `supportsTopicCreation` → compose hidden.

**NMBXD** (`postIdentity = THREAD_NO`, `nesting = TREE` via refs)

- Post header: `userHash · (PO) · 红名(admin) · SAGE · No.{id} · 相对时间`.
- Thread controls: `只看PO`, `原图模式`, page prev/next (19 replies/page), "查看原图" per image.
- Quote model: `>>No.x` renders as `RefChip`; expand inline up to depth 2, then "弹出引用" page
  (configurable depth 1–10; default 2). Long-press ref → copy id / copy content / collapse.
- Spoiler: `[h]…[/h]` → `MaskedContainer` (tap to reveal, one-way per session).
- Composer: board picker (when posting from a timeline, defaults to 「综合版1」), cookie picker,
  watermark toggle, dice `[a,b]`, phrase library with caret insertion + long-press reorder,
  drawing board, ≤9 images.
- No login: identity is the cookie (`userhash`), so "Sign in" = "Add cookie" (QR / paste / scan);
  Settings→Accounts lists cookies with selection + note + delete.
- Network: CDN host presets + custom host + speed test, consent-gated; surfaced in Settings→Network.
- Degradations: reactions absent (like not shown), notifications absent (Inbox hides Messages tab and
  shows Tasks/Health only), search = local + external CSE with a "leaves the app" warning.

**Discourse / Linux.do** (`postIdentity = POST_NUMBER`, `nesting = TREE` when the nested plugin exists)

- Post header: `username · name · trust level · flair · 已解决 · edited · post_number`.
- Thread: stream windows (not pages), `best/of` sort where available, "jump to last read", TOC rail
  when the first post has headings, presence ("X 正在输入…") when live updates exist.
- Actions: Reply, Quote, Like/reaction palette, Save (with name + reminder), Share, Boost (if
  `discourse-boosts`), Solution accept (if `discourse-solved`), Flag, Edit (own, with revision view).
- Polls: `PollBlock` with single/multiple, voters sheet, close state.
- Composer: Markdown with 1:1 cook preview, toolbar (bold/italic/link/quote/code/list/heading/
  spoiler/details/poll/upload), tags, category, multi-upload with progress + S3 multipart, drafts
  (local + server merge), min-length/reply-cost rules surfaced as inline validation.
- Chat: rail item + Inbox tab when `supportsChat`; channels, DMs, threads, reactions, typing.
- Network: DoH/ECH + CF clearance + proxy are **Discourse-host concerns**; they live in
  Settings→Network under "Advanced (this source)" and are never global silent behaviour.

### 8.4 Capability additions (additive to `SourceCapabilities`)

Existing flags stay. Add (all default `false`/null so nothing breaks):

| Field | Type | Why |
| --- | --- | --- |
| `postIdentity` | `FLOOR \| POST_NUMBER \| THREAD_NO` | Header chip + `G` jump semantics |
| `replyNesting` | `NONE \| ONE_LEVEL \| TREE` | Sub-reply rendering and max depth |
| `supportsReactions` | `Boolean` | Reaction picker vs single like |
| `reactionSet` | `List<ReactionId>?` | Palette contents, server-validated |
| `supportsSolution` | `Boolean` | Accept/solved banner |
| `supportsPollVoting` | `Boolean` | `PollBlock` vs read-only poll |
| `supportsBookmarkReminder` | `Boolean` | Reminder row in bookmark sheet |
| `supportsNestedThread` | `Boolean` | Discourse `/n/` tree beyond one level |
| `supportsLiveUpdates` | `Boolean` | Presence/typing/new-post pill |
| `supportsNotifications` | `Boolean` | Inbox Messages tab |
| `supportsDrafts` | `Boolean` | Server draft sync vs local-only |
| `supportsChat` | `Boolean` | Chat destination |
| `supportsTags` | `Boolean` | Tag editor + tag filters |
| `supportsEmoticonTokens` | `Boolean` | `#(name)` rendering + picker |
| `supportsFloorBookmark` | `Boolean` | Save-at-floor semantics |
| `supportsOriginalImage` | `Boolean` | 原图 toggle |
| `supportsComposerExtras` | `Set<ComposerExtra>` | BOARD, COOKIE, WATERMARK, DICE, DRAW |
| `supportsMarkupPreview` | `Boolean` | Split preview in composer |
| `maxAttachments` | `Int` (default 0) | 9 Tieba/NMB, 10+ Discourse |
| `defaultOrder` / `orderOptions` | enum list | Sort control contents |
| `editWindowMinutes` | `Int?` | Show/hide Edit after the window |

These are **presentation inputs**; the connectors must return them truthfully or the UI misleads. A
connector that cannot answer must return the conservative value (false/null), which removes UI rather
than faking it.

### 8.5 Cross-source consistency rules

1. The same concept has the same word everywhere the user sees it: "Save" (收藏), "Like" (赞/Agree),
   "Reply" (回复), "Share" (分享). Source-specific vocabulary is allowed only where the source's own
   users expect it, and must be mapped in the dialect table (one place).
2. Ordering controls never change position: always the right side of the thread header.
3. Identity chips never exceed 3 in a post header; overflow goes into a `⋯` badge popover.
4. A feature that exists on one source but not another must not leave a gap the user notices: the
   action bar collapses, it does not leave an empty slot.
5. Cross-source search results always show the source dot and never mix ranking silently: group by
   source, then rank within the group.

---

## 9. Migration and deletion plan

### 9.1 Target module graph

```
:ui-tokens        tokens only (Color/Dp/TextStyle/motion). Depends on Compose UI, NOT Material.
:ui-kit           P01–P24 + domain-free composites C13–C23, C42–C43 (no domain, no source knowledge).
:ui-content       C10–C12, C24–C41, C44–C48, rich text, media, dialect table.
                  Depends :ui-kit, :core-domain.
:ui-shell         C01–C09 (rail, source switcher, palette, search overlay, headers, status, account),
                  panes, NavState, OverlayHost, shortcut table. Depends :ui-kit, :ui-content.
:feature-*        pages (state + onEvent only), contracts/reducers/holders/viewmodels.
                  Depends :ui-shell, :ui-content, :ui-kit, :core-domain.
:composeApp       DI, entry points, platform, wiring. Depends everything.
:core-ui          DELETED at S6 (legacy theme/widgets/patterns/state/layout).
```

Package layout (target):

```
:ui-tokens   ai.saniou.ui.tokens/   Tokens.kt ColorTokens.kt TypeTokens.kt SpaceTokens.kt
                                    RadiusTokens.kt MotionTokens.kt Density.kt Theme.kt palettes/
:ui-kit      ai.saniou.ui.kit/      primitives/(P01–P24) composites/(generic) icons/ gallery/
:ui-content  ai.saniou.ui.content/  dialect/ post/ composer/ media/ richtext/ state/
:ui-shell    ai.saniou.ui.shell/    rail/ panes/ nav/ palette/ overlay/ shortcuts/ status/
:feature-*   ai.saniou.feature.<x>/ <x>Contract.kt <x>Reducer.kt <x>StateHolder.kt <x>Page.kt
```

Dependency rules (CI-enforced): `:ui-tokens` ← `:ui-kit` ← `:ui-content` ← `:ui-shell` ← features;
no feature→feature dependency; no `MaterialTheme.colorScheme` outside `:ui-tokens` interop;
`androidx.compose.material3` allowed only in `:ui-kit` primitives.

### 9.2 Delete (hard)

| Path / symbol | Reason |
| --- | --- |
| `core-ui/src/commonMain/kotlin/ai/saniou/coreui/theme/Dimens.kt` | Legacy scale (125 refs) |
| `core-ui/.../theme/Theme.kt:108-175` `ThreadSemanticColors` | Deprecated duplicate |
| `core-ui/.../theme/Color.kt` | Replaced by `:ui-tokens` palettes |
| `core-ui/.../foundation/ThreadTextStyles.kt` | Replaced by the 12-role ramp |
| `core-ui/.../widgets/SaniouButton.kt`, `SaniouTextButton` | Second button (29 call sites) |
| `core-ui/.../widgets/ModernLayout.kt` (`ContextHero`, `ModernEmptyState`, `PageHeader`, `SectionLabel`, `SidebarHeader`) | Hero/card vocabulary |
| `core-ui/.../widgets/DetailScaffold.kt` | Second header |
| `core-ui/.../patterns/ThreadScreenScaffold.kt` | Replaced by `AppScaffold` + `ListHeader`/`ReadingHeader` |
| `core-ui/.../state/UiStateWrapper.kt`, `StateLayout`, `PagingStateLayout.kt` | Three state machines → one `UiState` + `PagingUiState` |
| `core-ui/.../widgets/CommandSurface.kt` (`ThreadCommandBar`, legacy `ThreadFilterBar`, `ThreadSearchField`) | Superseded |
| `core-ui/.../widgets/ReliabilityStates.kt` (`DefaultError`, `ThreadStatusBanner`, `ThreadLoadingState`) | Superseded by C16–C18 |
| `core-ui/.../widgets/CacheStatusBanner.kt` | Always-on banner → status pill |
| `core-ui/src/jvmMain/.../main.kt`, `wasmJsMain`, `jsMain` stubs | Dead scaffolding |
| `composeApp/.../feature/{search,bookmark,inbox,activity,operations,history,settings}` page shells | Replaced by templates T1–T11 |
| `feature-forum/.../topichub/TopicHubPage.kt`, `trend/TrendPage.kt`, `init/SourceInitScreen.kt` | Folded into channels/empty states |
| `feature-reader/.../ArticleWebViewPage.kt` | Folded into article actions |
| `Navigation replaceAll` in `ShellNavigator.kt:50-52` | Per-destination stacks |

### 9.3 Reuse (keep, port carefully)

| Asset | Action |
| --- | --- |
| `core-domain` reducers/use cases/repos | Keep untouched (292 test files are the safety net) |
| `core-data` sources, paging configs, SQLDelight | Keep; only add capability fields |
| `core-ui/.../richtext/*` (`RichText`, `SmartRichText`, parser, plugins) | Move into `:ui-content`, keep API, replace internals; make it non-blocking for long posts |
| `PhotoPalette` quantizer | Keep for the viewer background/HUD tint |
| `KeyedLazyListState` + anchor persistence | Keep, move to `:ui-kit` |
| `resolvePagingContentState` policy | Keep as pure policy, render with the new state host |
| `AppShortcutHost` dispatch model | Keep the dispatcher; replace the table with §4.6 |
| `AdaptiveModal` sheet-vs-dialog rule | Keep the rule, rebuild the component (C42) |
| `WorkspaceSession` | Extend to `NavState` (per-destination stacks + per-route anchors) |
| Reducer/holder tests | Keep; they must pass unchanged after each slice |

### 9.4 Port order (destination by destination, not page by page)

1. **Reading path first** (thread + post + media), because it is the product.
2. Channels/list (the second-most used surface, and it validates the row grammar).
3. Composer (highest risk: IME, uploads, drafts, dialect toolbars).
4. Library + Inbox (mostly list + state consolidation).
5. Feed + Home (aggregation, empty states, "why am I seeing this").
6. Settings/Network/Accounts/Auth (long tail, but must be complete before deleting `UserPage`).
7. Search overlay, then Chat.

### 9.5 Slices and acceptance gates

Old pages stay mounted behind `LocalPresentationMode` (`legacy` / `v2`) so `main` never breaks; the
flag is deleted at S6.

**S0 — Foundations (no visible change to shipping screens)**
Build `:ui-tokens`, `:ui-kit`, the component gallery route, and the screenshot harness.
Acceptance:
- Contrast unit test: the 12 pairs in §2.4 asserted (±0.05), plus every `on*` pair ≥4.5:1.
- Token test: every semantic token resolves in light/dark/AMOLED, zero `null`.
- Gallery screenshots: 24 primitives × 8 states at 390/840/1280, × 3 themes (goldens committed).
- Lint gates on: no hex, no raw dp, no `MaterialTheme.colorScheme` in `:ui-kit` composites, 44dp targets.
- `PageTestHost` now wraps `LocalWindowGeometry` (fixes `PageUiTestSupport.kt:39-50` always testing
  Expanded/800dp).
Exit: gallery reviewed; tokens frozen.

**S1 — Shell v2**
Rail, source switcher, 3-pane geometry, resizable splitter, `NavState` with per-destination stacks,
command palette, overlay ladder, status pill, shortcut table + help sheet.
Acceptance:
- `NavStateTest`: switching destinations preserves stack + scroll; deep link pushes; `replaceAll`
  absent; back ladder order asserted step by step.
- Keyboard test: every binding in §4.6 dispatches exactly one action; no duplicate binding (table test).
- Screenshots: 4 widths × 3 themes of the shell with the legacy pages mounted inside.
- No destination renders a hero or a second scaffold (grep gate + screenshot review).
Exit: shell usable end-to-end with legacy content.

**S2 — Reading path**
`TopicListRow`/`FeedRow`, thread template, `PostStream`/`PostItem`/`PostActionBar`, floor rail,
jump-to-floor, quote/sub-replies, media grid + viewer v2.
Acceptance:
- Interaction tests: `J/K` moves focus with wraparound at edges (no wrap at ends); `Esc` ladder;
  reply round-trip against a fake connector; quote inserts `>>No.x` (NMB) / blockquote (Discourse);
  optimistic like rolls back on failure.
- Scroll anchor test: load-previous keeps the visible post at the same offset (±2dp).
- Screenshots: thread at 390/840/1280/1680 × 3 themes, with 0/1/3/9 images, with poll, with nested
  replies, with a blocked post.
- Perf: 300-post thread scrolls at ≥55fps on the reference Android device; image decode never on the
  main thread.
Exit: reading path feature-complete for Tieba; NMB/Discourse render without source branches.

**S3 — Composer**
Dock + full composer, toolbar by dialect, uploads with progress/retry, drafts + recovery, emoji/
mentions/tags, validation and limits.
Acceptance: enter/newline vs Ctrl+Enter; IME composition never sends; draft restore after process
death; 9-image upload with one forced failure + retry; over-limit blocks send with a reason; publish
error preserves content. Screenshots at 3 widths × 2 themes (light/dark) + keyboard-open phone.

**S4 — Library, Inbox, Home, Feed**
State consolidation to one `UiState`, selection model, sticky date headers, source health tab.
Acceptance: empty-reason matrix (§5.4) rendered for all 6 reasons; selection survives scrolling;
undo delete; Inbox tabs degrade correctly per source; Home first-run flow.

**S5 — Settings, Network, Accounts, Auth, Chat**
One settings surface, searchable, instant-save rows, network diagnostics, one auth flow, chat.
Acceptance: every setting has a summary line and instant feedback; auth flow works for cookie and
webview sources; account switch does not restart the app; chat send/edit/delete/react.

**S6 — Demolition**
Delete `core-ui` legacy packages and the `presentation` flag; turn on all lint gates as errors; delete
the 21 `*PageSmokeTest.kt`; keep reducer/holder tests.
Acceptance: `./gradlew build` with gates; screenshot suite green on CI; APK size not larger than
0.56 + 5%; zero `s_[0-9a-f]{10}` references from v2 surfaces.

### 9.6 Lint and CI gates

| Gate | Rule |
| --- | --- |
| `NoRawColor` | `Color(0x…)` outside `:ui-tokens` fails |
| `NoRawDp` | `NN.dp` outside `:ui-tokens` fails (allow `0.dp`, `1.dp` for hairlines via token) |
| `NoLegacyTokens` | imports of `coreui.theme.Dimens`, `ThreadSemanticColors` fail |
| `NoHashStrings` | new `s_[0-9a-f]{10}` keys fail; v2 modules may not reference them |
| `NoSourceBranch` | `when (…SourceType…)` in `:ui-*`/`feature-*` presentation fails |
| `NoSecondScaffold` | more than one `Scaffold` per route fails |
| `NoContentSizeAnimation` | `animateContentSize` on a list item fails |
| `BlurAllowlist` | `blur(` only in C03/C34/C42-over-media |
| `TouchTarget` | interactive node < 44dp fails |
| `IconLabel` | icon-only `IconButton` without `contentDescription` fails |
| `StringNamespace` | v2 keys must be `thread2.<area>.<name>` |

Screenshot harness: one Compose test rule rendering a route into a fixed-size surface with
`LocalWindowGeometry`, `LocalThreadTokens`, locale `zh-CN`, bundled fonts (Inter + Noto Sans SC
subset) to avoid CI font flake; goldens per route × width × theme; 1% pixel tolerance; failure
artifacts uploaded.

### 9.7 Risks

| Risk | Impact | Mitigation |
| --- | --- | --- |
| CJK typography looks wrong with Inter fallback | "still not modern" | Bundle Noto Sans SC subset; test at 12.5/15/17 with real Chinese strings; no positive tracking |
| Deleting cards exposes weak content density | Lists feel empty | Density tokens + meta line discipline; screenshot review at 3 densities |
| Per-destination stacks break deep links/persistence | Lost position | `NavState` tests first (S1), migration of `WorkspaceSession` additive |
| Tieba/NMB parity regressions during port | Users lose features | Port per destination, keep old flag until S6; reducer tests unchanged |
| Screenshot suite flaky on CI | Gates ignored | Pinned fonts, fixed locale/density, 1% tolerance, artifacts |
| `:ui-content` becomes a god module | Coupling | Split rules in §9.1; composer and media are separate packages with their own tests |
| AMOLED + hairlines look like a wireframe | Ugly | AMOLED uses `hairline` only between rows, never around blocks; reviewed screenshots |
| 22 routes is still a lot for the rail | Navigation confusion | 5 destinations + contextual chat; search is a command; settings in footer |

---

## 10. Anti-patterns (do not)

### 10.1 Layout and structure

1. **Do not** put a hero, banner, greeting or KPI row above the first content row. The budget is
   96dp (header + filter).
2. **Do not** wrap a list item in a card. Rows are rows; separators are hairlines.
3. **Do not** nest a surface inside a surface (`ForumThreadCard.kt:127-147` is the cautionary tale).
4. **Do not** create a second scaffold/header for a special page. Use `ListHeader`/`ReadingHeader`
   variants.
5. **Do not** add an eyebrow above a title. The title is the title.
6. **Do not** render an empty-state widget outside the list *and* inside it (see `InboxPage.kt:221-223`).
7. **Do not** make the primary destination's root a detail screen with a back arrow (the current
   `TopicPage` defect).
8. **Do not** show internal IDs (`threadId`, `sourceId`, `channelId`) as subtitles.
9. **Do not** introduce a new breakpoint. There are four (§3.1).
10. **Do not** place the primary action only at the top of a scrolling form on a phone.

### 10.2 Color, type and material

11. **Do not** use `alpha` to fake a surface level. Use a token.
12. **Do not** use a border to make a card visible; if a container needs a border to be seen, it should
    not be a container.
13. **Do not** use `outline`/`inkMuted` for body text or timestamps below 4.5:1.
14. **Do not** tint icon-only buttons with the source accent. Source accents are identity dots only.
15. **Do not** use pure black in light mode or pure white in dark/AMOLED.
16. **Do not** apply letter-spacing to CJK text.
17. **Do not** use uppercase transforms on Chinese copy, and no all-caps English metric labels
    ("12 THREADS" is banned).
18. **Do not** use more than one accent color in a single viewport (plus source dots).
19. **Do not** use gradients, glow, noise, or "paper shader" backgrounds.
20. **Do not** add blur outside C03/C34/C42-over-media.
21. **Do not** use `RoundedCornerShape(50)` or any radius not in the 5-token set.
22. **Do not** hardcode `⌘`; use the platform modifier glyph.

### 10.3 Motion and feedback

23. **Do not** use `animateContentSize` on list items.
24. **Do not** animate list item appearance (staggered entrance, per-item fade) — it makes scrolling
    feel slow.
25. **Do not** loop any animation except the skeleton shimmer (and never on AMOLED/reduced motion).
26. **Do not** show a spinner for a <200ms action; use optimistic UI + rollback.
27. **Do not** hide the result of an action: every mutation gets an inline state change or a toast
    with Undo where destructive.
28. **Do not** scroll the list on refresh unless it is already at the top.
29. **Do not** animate a route with a different duration than `dur.route` (280ms).

### 10.4 Interaction

30. **Do not** make long-press, hover or swipe the *only* path to an action. Every one is mirrored in
    a `⋯` menu and a shortcut.
31. **Do not** add a gesture without a visible affordance (hover reveal, chevron, or first-run hint).
32. **Do not** intercept long-press on selectable text; text selection wins.
33. **Do not** send on `Enter` in the forum composer. Chat sends on Enter; the composer does not.
34. **Do not** submit while an IME composition is active.
35. **Do not** let `Esc` pop a destination root or exit the app.
36. **Do not** put a destructive action in the primary (right) position without confirmation, and do
    not confirm non-destructive actions.
37. **Do not** hide filter state in a drawer. Chips in the bar, always.
38. **Do not** leave a "clear filters" action off-screen in a horizontal chip bar.
39. **Do not** replace a destination's whole back stack when switching tabs.
40. **Do not** require a double tap to zoom on desktop without also offering `+`/`-`/wheel.

### 10.5 Content and copy

41. **Do not** invent per-page empty-state copy. Use the six reasons.
42. **Do not** write "Oops", "哎呀", exclamation marks, or emoji in system copy.
43. **Do not** say "加载中..." as the only loading state — use skeletons that match the final layout.
44. **Do not** show a count you cannot keep accurate; if the count is stale, label it ("12+", "约 1.2k").
45. **Do not** mix source vocabulary in shared chrome: pick the shared word, map it in the dialect.

### 10.6 Code-facing

46. **Do not** read `MaterialTheme.colorScheme`/`typography` in feature code.
47. **Do not** construct `TextStyle`, `Color`, or spacing values outside `:ui-tokens`.
48. **Do not** branch on `SourceType` in presentation; read `SourceDialect`.
49. **Do not** add a second `UiState` type; one `UiState` + one `PagingUiState`.
50. **Do not** put navigation inside a ViewModel/StateHolder; effects carry intents, the screen
    performs navigation.
51. **Do not** add a feature module dependency or a new Gradle module without updating §9.1.
52. **Do not** ship a component without a gallery entry and a screenshot golden.
53. **Do not** use `IconButton` without `contentDescription`, or a clickable without a role.
54. **Do not** rely on color alone to convey state (unread, error, selected) — pair with shape/text/icon.

### 10.7 Copy and tone (for whoever writes strings)

- Chinese copy is the source of truth; English is a translation, not the reverse.
- Sentence case, no trailing punctuation on labels, full sentences in helper text.
- Numbers: `1.2万` / `1.2k` by locale; always tabular figures; never `12 THREADS`.
- Time: relative under 24h (`2小时前`), absolute after (`12-01 14:20`); tooltips show the absolute time.
- Buttons are verbs (`发布`, `回复`, `保存`), never `确定` alone when a verb exists.
- Errors say what happened and what to do next, with the source's own message in Details.

---

## Appendix A — Counts and how they were derived

| Unit | Count | Derivation |
| --- | --- | --- |
| Color tokens | 44 | 34 semantic roles (§2.1 light, mirrored in §2.2/2.3) + 5 source hues × 2 tints |
| Type tokens | 12 | Table in §2.6 |
| Space tokens | 12 | `s0…s11`; semantic aliases resolve to these |
| Radius tokens | 5 | §2.7 |
| Border tokens | 3 | §2.7 |
| Elevation tokens | 4 | §2.7 |
| Motion tokens | 10 | 6 durations + 4 easings (§2.8) |
| Density modes | 3 | §2.10 |
| Layout tokens | 15 | 4 width + 2 height classes + 6 pane dims + 3 header heights |
| Icon sizes | 4 | 16/20/24/32 |
| Z-layers | 7 | §5.1 |
| **Total tokens** | **119** | sum |
| Primitives | 24 | P01–P24 |
| Composites | 48 | C01–C48 |
| **Total components** | **72** | |
| Page templates | 11 | T1–T11 |
| Routes | 22 | §6.0 |
| Shortcuts | 49 | §4.6 |
| Gestures | 19 touch + 9 pointer | §7.1–7.2 |

## Appendix B — Open questions and required follow-ups

1. **`docs/reference/feature-matrix.md` is missing.** §8.4's capability list is derived from
   `SourceCapabilities.kt` plus the three inventories. A feature matrix must be produced before S2 to
   confirm which flags Tieba/NMB/Discourse actually honour; otherwise the dialect table will encode
   assumptions.
2. **String migration.** 529 hash keys still exist. This spec forbids new ones and requires the
   `thread2.*` namespace for v2 copy, but the old keys remain until S6. A re-key script is a
   prerequisite for the copy pass (audit Appendix B.4 asks whether they are generated).
3. **Serif reading font.** §2.6 makes the serif opt-in for articles only. If product wants serif by
   default, it must be validated against Forum posts (mixed CJK + emoji), not just articles.
4. **Desktop distribution.** Custom title bar / window chrome is out of scope; the shell assumes the OS
   window frame. If a custom frame is wanted later, the rail gains 32dp top padding.
5. **`home` content on first run.** The 3-step setup is specified, but the ordering of
   source/login/channel choice depends on connector UX that does not exist yet for Discourse.
6. **Chat on phone.** Chat is a rail destination on desktop but an Inbox tab on phone; if chat usage
   grows, it becomes the 6th bottom-bar item (max 5 today).
7. **Localization.** Layout is validated for zh-CN and en-US; German-length strings are out of scope
   for v2.0 (no `values-de`), so no truncation guarantees beyond CJK/Latin.
