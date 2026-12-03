# Thread UI/UX Audit — Fresh Read of the Current Compose Code

Status: audit only, no product code changed.
Repository: `Thread` (Kotlin Multiplatform + Compose Multiplatform, Voyager + Kodein).
Commit audited: `a6a787ca` (2026-12-03, branch `main`), `thread.version=0.56.0` (`gradle.properties:14`).
Scope: everything under `core-ui/`, `composeApp/src/commonMain`, `feature-forum/`, `feature-reader/`, `feature-feed/`, plus the desktop entry point.

This document deliberately ignores prior Thread design docs as evidence. Where an existing doc
(`doc/ADAPTIVE_UI.md`, `docs/architecture/*`) disagrees with the code, the code wins and the
disagreement is recorded in §2.8 / §5.4.

---

## 0. Verdict in one page

Thread is **not** a small Compose app with a few rough edges. It is a ~44k-line Compose UI
(370 commonMain Kotlin files, 427 `@Composable` functions) that carries the sediment of at least
three partial redesigns **without deleting the previous layer** (new `foundation/` + `atoms/` +
`patterns/` next to legacy `widgets/` + `Dimens`, two state models, two headers). The result is a
product whose *screens* are individually decent but whose *system* is ambiguous:

| Symptom | Measurement (verified) |
| --- | --- |
| Two competing token stacks | `core-ui/.../foundation/*` (new) vs `core-ui/.../theme/Dimens.kt` + `Theme.kt` (legacy). 125 `Dimens.` references vs 127 `MaterialTheme.spacing`/`.spacing` references. |
| Two component vocabularies | `atoms/ThreadButton` vs `widgets/SaniouButton`/`SaniouTextButton`; `patterns/ThreadFilterBar` vs `widgets.ThreadFilterBar`; `atoms/ThreadSearchField` vs `widgets.ThreadSearchField`; `patterns/ThreadStateHost` vs `state/UiStateWrapper`+`StateLayout` vs `state/PagingStateLayout`. |
| Two page headers | `patterns/ThreadScreenScaffold.kt:55` (eyebrow/title/subtitle/meta + divider) and `widgets/DetailScaffold.kt:47` (68dp min bar). Feed uses a third: `ContextHero` inside a bare `Scaffold`. |
| Card soup instead of hierarchy | Surfaces and background differ by **1.06:1** (light) / **1.07:1** (dark); separation comes from 0.5dp borders at **1.37:1** (light) / **1.76:1** (dark) with **25 distinct alpha values** (`alpha = 0.x f`) spread across 21 hand-written `BorderStroke` sites. |
| Chrome dominates content | 6 of 10 destinations stack: fixed header + "ContextHero" + 4 KPI cards + search field + 1–2 filter chip rows + (always-on) cache banner before the first list item — e.g. `InboxPage.kt:143-183`, `ActivityCenterPage.kt:145-182`. |
| Localization is structurally broken | **529 of 908** string keys are hash-obfuscated `s_xxxxxxxxxx` (e.g. `s_523e40a074` = "发现"/"Discover"). Copy cannot be rewritten or reviewed without regenerating keys. |
| Actions are duplicated, not prioritized | Channel page exposes the same 5 commands in both the top bar (`TopicPage.kt:220-265`) and the bottom action bar (`TopicPage.kt:269-379`). |
| Internal IDs leak into UI copy | `TopicDetailScreen.kt:135`, `UserPage.kt:77`, `ForumDetailPage.kt:101` render source/thread/channel IDs as subtitles. |
| The primary destinations do not share a shell | Forum root is a *detail* scaffold with a back arrow (`TopicPage.kt:182`); Reader root hand-rolls its header (`ReaderScreen.kt:241-264`); Feed root uses a hero (`UnifiedFeedPage.kt:157-198`). |

**Recommendation: a full rewrite of the presentation layer is justified — but not a rewrite of the
domain/data layers.** `core-domain`, `core-data`, `core-network` and the pure reducers/state holders
are the most valuable assets here (§5). The UI layer should be re-founded on one token set, one
component set, one state model, one navigation model, and one string namespace — then screens can be
ported one by one without the current ambiguity.

A "polish pass" is not viable: fixing the visual system requires deleting one of the two token
stacks; fixing navigation requires changing what a destination *is* (today switching tabs
`replaceAll`s the stack, §1.4); fixing the chrome requires deleting `ContextHero` from root pages,
which is a layout decision per page, not a style tweak.

---

## 1. Information architecture

### 1.1 Screens and routes (complete inventory)

Navigation is Voyager `Screen` objects. There is exactly one `Navigator` for the whole product
(`AppShell.kt:145-148`), created with the persisted workspace root and
`NavigatorDisposeBehavior(disposeSteps = false)`.

**Workspace destinations** — the single navigation contract is the enum at
`composeApp/src/commonMain/kotlin/ai/saniou/thread/app/Destination.kt:52-91`, mapped to roots at
`Destination.kt:104-118`:

| # | Destination | Key | Root screen | Root implementation | Scaffold used at root |
| --- | --- | --- | --- | --- | --- |
| 1 | `FORUM` | `forum` | `ForumRoute` (`app/Routes.kt:26`) | `ChannelPage` (`feature-forum/.../home/ChannelPage.kt:35`) → `TopicPage` (`feature-forum/.../topic/TopicPage.kt:102`) | `ThreadDetailScaffold` (`TopicPage.kt:182`) — a detail scaffold as a root |
| 2 | `READER` | `reader` | `ReaderRoute` (`app/Routes.kt:33`) | `ReaderPage` (`feature-reader/.../reader/ReaderScreen.kt:72`) | raw `Scaffold` + custom header (`ReaderScreen.kt:241`) |
| 3 | `FEED` | `feed` | `FeedRoute` (`app/Routes.kt:40`) | `UnifiedFeedPage` (`feature-feed/.../workflow/UnifiedFeedPage.kt:81`) | raw `Scaffold` + `ContextHero` (`UnifiedFeedPage.kt:157-198`) |
| 4 | `SEARCH` | `search` | `GlobalSearchPage` (`composeApp/.../feature/search/GlobalSearchPage.kt:75`) | same | `ThreadScreenScaffold` |
| 5 | `BOOKMARKS` | `bookmarks` | `BookmarkPage` (`composeApp/.../feature/bookmark/BookmarkPage.kt:92`) | same | `ThreadScreenScaffold` |
| 6 | `INBOX` | `inbox` | `InboxPage` (`composeApp/.../feature/inbox/InboxPage.kt:59`) | same | `ThreadScreenScaffold` |
| 7 | `ACTIVITY` | `activity` | `ActivityCenterPage` (`composeApp/.../feature/activity/ActivityCenterPage.kt:71`) | same | `ThreadScreenScaffold` |
| 8 | `OPERATIONS` | `operations` | `OperationsPage` (`composeApp/.../feature/operations/OperationsPage.kt:79`) | same | `ThreadScreenScaffold` |
| 9 | `SETTINGS` | `settings` | `SyncSettingsPage` (`composeApp/.../feature/settings/SyncSettingsPage.kt:44`) | same | `ThreadScreenScaffold` |
| 10 | `HISTORY` | `history` | `HistoryPage` (`composeApp/.../feature/history/HistoryPage.kt:52`) | same | `ThreadScreenScaffold` |

`DestinationPlacement` (`Destination.kt:39`) decides rail grouping: 7 primary
(FORUM, READER, FEED, SEARCH, BOOKMARKS, INBOX, HISTORY) and 3 secondary
(ACTIVITY, OPERATIONS, SETTINGS).

**Detail / task routes** (pushed on the single navigator):

| Route | Definition | Pushed from | Notes |
| --- | --- | --- | --- |
| `TopicPage` | `topic/TopicPage.kt:102` | `ChannelPage.kt:148`, `SearchPage.kt`, `TopicHubPage.kt` | Channel thread list; also the Forum root |
| `TopicDetailPage` | `topicdetail/TopicDetailScreen.kt:69` | `TopicPage.kt:385`, `ChannelPage.kt:80`, `SubscriptionPage.kt`, `BookmarkPage.kt` | Replies pager; `ReadingCanvas` |
| `PostPage` | `post/PostPage.kt:65` | `TopicPage.kt:280`, `TopicDetailScreen.kt:172`, `ActivityCenterPage.kt:93` | New thread / reply / floor reply / draft resume |
| `FeedTopicRoute` | `app/Routes.kt:60` | `AppShell`, `ShellNavigator`, `InboxPage`, `GlobalSearchPage`, `HistoryPage` | Topic detail with `LocalForumSourceId` override |
| `ForumUserRoute` | `app/Routes.kt:72` | `ShellNavigator.kt:156`, `ActivityCenterPage.kt:104` | Wraps `UserPage` |
| `UserPage` | `user/UserPage.kt:50` | `TopicPage.kt:262,374` | Account hub (cookies, reorder, login) |
| `UserDetailPage` | `user/UserDetailPage.kt:49` | `TopicPage.kt:395`, `TopicDetailScreen.kt`, `SubscriptionPage.kt` | Profile + topics/comments tabs |
| `ForumDetailPage` | `forumdetail/ForumDetailPage.kt:68` | `TopicPage.kt:345`, `TopicDetailScreen.kt:149` | Forum profile card |
| `SearchPage` (channel/source scoped) | `search/SearchPage.kt:54` | `TopicPage.kt:248,327`, `GlobalSearchPage.kt:106`, `ChannelPage.kt:82` | Second search surface next to `GlobalSearchPage` |
| `TrendPage` | `trend/TrendPage.kt:97` | `ChannelPage.kt:166` (when no channel selected) | Ranked/trend tabs |
| `TopicHubPage` | `topichub/TopicHubPage.kt:53` | `TrendPage.kt:144` only | Topic-as-hub (discourse-style) |
| `SubscriptionPage` | `subscription/SubscriptionPage.kt:107` | `ChannelPage.kt:80` | Cloud pull/push of follows |
| `SourceManagerPage` | `source/SourceManagerPage.kt:90` | `ChannelPage.kt:84`, `OperationsPage.kt:131,151` | Add/edit sources |
| `SourceInitScreen` | `init/SourceInitScreen.kt:47` | rendered inline by `ChannelPage.kt:123-131` (not pushed) | One-button "initialize source" |
| `ImagePreviewPage` | `image/ImagePreviewPage.kt:64` | `TopicPage.kt:388`, `TopicDetailScreen.kt:215`, `SubscriptionPage.kt:191` | Pager + zoom + save |
| `ArticleDetailPage` | `articledetail/ArticleDetailPage.kt:80` | `ReaderScreen.kt:194,199`, `Routes.kt:48`, `BookmarkPage`, `HistoryPage`, `GlobalSearchPage` | Article reader |
| `ArticleWebViewPage` | `articledetail/ArticleWebViewPage.kt:33` | `ArticleDetailPage.kt:128` | Fallback web view |
| `SocialDetailPage` | `social/SocialDetailPage.kt:86` | `FeedRoute` (`Routes.kt:54`), `InboxPage.kt:102`, `ShellNavigator.kt:107` | Fediverse-ish post detail |
| `LoginWebView`, `LoginScreen`, `ManualLoginDialog` | `ui/login/LoginWebView.kt:24`, `ui/login/LoginScreen.kt:7`, `ui/login/ManualLoginDialog.kt` | `UserPage.kt:105` | Three auth surfaces |
| `CloudflareVerificationDialog` | `feature/challenge/CloudflareVerificationDialog.kt` | `OverlayHost.kt:129` | Shell-level challenge |

Total: **10 workspace roots + 18 task routes** (several declared together in `app/Routes.kt`; 26 files
declare `Screen` implementations), one navigator, one back stack.

### 1.2 Shell

`AppShell` (`AppShell.kt:92-134`) owns theme → session gate → `WorkspaceShell`. Inside
(`AppShell.kt:136-312`):

- `ThreadAdaptiveWindow` (`core-ui/.../layout/AdaptiveLayout.kt:124-143`) classifies the window;
- `WorkspaceNavigationSuite` (`core-ui/.../widgets/WorkspaceNavigation.kt:83-118`) renders a bottom
  bar (Compact) or rail (everything else);
- `CompositionLocalProvider` injects 8 platform/content services (`AppShell.kt:272-283`);
- `OverlayHost` (`app/OverlayHost.kt:117-162`) owns challenge + command palette + destructive-command
  confirmation;
- `SnackbarHost` at `AppShell.kt:309`;
- `AppShortcutHost` (`app/AppShortcuts.kt:130-151`) dispatches one prioritized key table.

Compact navigation detail: `primaryItems = items.filterNot { it.bottom }.take(4)`
(`WorkspaceNavigation.kt:128`). Because of enum order, phones get **Forum, Reader, Feed, Search**;
Bookmarks, Inbox and History go to the overflow sheet. The overflow sheet then lists **all** items
again: `primaryItems.forEach` at line 210 followed by `overflowItems.forEach` at line 214 — the four
visible tabs are duplicated inside the sheet.

### 1.3 IA defects (ranked by impact)

1. **Switching a destination destroys the previous stack.** `ShellNavigator.open` does
   `navigator.replaceAll(screen)` (`ShellNavigator.kt:50-52`); the session effect does the same
   (`AppShell.kt:194-199`). There is no per-destination back stack, so "Forum → thread → author →
   switch to Reader → switch back to Forum" lands on the channel list, not the author. This is the
   single biggest IA limitation for a desktop "workspace" product.
2. **The three primary destinations have three different headers** (see §1.1 table). Users learn
   three header grammars in the three places they spend 80% of their time.
3. **Redundant eyebrow labels.** 5 of the 7 `ThreadScreenScaffold` pages pass an `eyebrow` that restates
   the title: 收件箱 / 通知收件箱 (`InboxPage.kt:126-127`), 活动 / 活动中心
   (`ActivityCenterPage.kt:129-130`), 来源健康 / 来源运维 (`OperationsPage.kt:116-117`),
   本地搜索 / 全局发现 (`GlobalSearchPage.kt:155-156`), 备份与同步 / 数据与同步
   (`SyncSettingsPage.kt:108-109`). The eyebrow row costs ~16dp per page for zero information.
4. **Settings is not settings.** `SyncSettingsPage` contains appearance, smart collections, social
   sources, content blocks, import/export, WebDAV and the reader scheduler — but **no** account
   management, notifications, cache/storage, about, or licenses. Account management lives five taps
   away at Forum → 用户中心 → login (`UserPage.kt:50-114`). The label says 数据与同步 while the
   destination is the app's only settings surface.
5. **Three overlapping "activity" surfaces.** `INBOX` (remote notifications, `InboxPage.kt`),
   `ACTIVITY` (local background tasks **and** refresh failures, `ActivityCenterSections.kt:155-…`,
   `ActivityCenterPage.kt:154`), `OPERATIONS` (source health and refresh diagnostics,
   `OperationsPage.kt:171-…`). Activity explicitly surfaces refresh failures that Operations also
   owns; both route to the same repair commands.
6. **Two search surfaces.** `GlobalSearchPage` (local DB search, filters by type/collection) and
   `SearchPage` (remote, per source/channel). Nothing in the UI explains which one answers what;
   `GlobalSearchPage` even offers "open remote search" as a suggestion action
   (`GlobalSearchPage.kt:218-224`).
7. **History is a destination but has no reason to be.** It is the same list primitives
   (`TopicCard` + `ArticleItem`, `HistoryPage.kt:136-160`) with a 3-chip type filter. It is not in
   the 4 phone tabs and has no digit shortcut (`Destination.kt:77-82`).
8. **Two near-duplicate "notifications" affordances**: Inbox (`Icons.Default.Inbox` in the rail) and
   Activity (`Icons.Default.NotificationsActive`), with Inbox also using `NotificationsActive` inside
   its own hero (`InboxSections.kt:91-94`).
9. **`TopicPage` is both a root and a drill-down.** It is pushed from Search/TopicHub *and* rendered
   as the Forum root, so its back affordance is conditional
   (`TopicPage.kt:203-219`): menu button when it is a root, back arrow when pushed.

---

## 2. Visual system actually used

### 2.1 Two token stacks, partially wired together

| Layer | File | Depth | Status |
| --- | --- | --- | --- |
| Semantic foundation (new) | `core-ui/src/commonMain/kotlin/ai/saniou/coreui/foundation/ThreadColors.kt`, `ThreadSpacing.kt`, `ThreadRadius.kt`, `ThreadBorders.kt`, `ThreadElevation.kt`, `ThreadTypography.kt` | 17-color semantic set, 13 spacing slots, 6 radii, hairline alphas, 4 elevations, 11 text roles | Installed by `ThreadTheme` (`theme/Theme.kt:223-232`), read via `MaterialTheme.threadColors/spacing/threadRadius/threadElevation/threadTextStyles` |
| Misc scale (legacy) | `core-ui/src/commonMain/kotlin/ai/saniou/coreui/theme/Dimens.kt` | width thresholds, 8 paddings, 5 radii, icon/avatar/image sizes, `size_56`, `size_120`, `drawer_header_height` | Still imported **125×** across UI code |
| Material scheme | `theme/Color.kt`, `Theme.kt:44-106`, `Shape.kt`, `Type.kt` | M3 `ColorScheme`, `Shapes(8/12/16/20/28)`, full `Typography` | Real M3 scheme, indigo/teal |
| Deprecated semantic colors | `Theme.kt:108-175` (`ThreadSemanticColors`) | success/warning/readerSurface | Marked `@Deprecated`; still provided to composition |
| Motion | `theme/Motion.kt` | `ThreadMotion` + reduced-motion-aware spec helpers | Good, but only used by some animations |

Concrete consequences:

- `ThreadTheme` installs `ThreadTextStyles.Default` from the *baseline* typography
  (`theme/Theme.kt:229`), so `MaterialTheme.threadTextStyles.pageTitle` is `headlineMedium` (26sp) —
  the same role Material exposes anyway. Both are used in the same files, e.g.
  `ThreadScreenScaffold.kt:164-193` uses `textStyles.*` while `ThreadSection.kt:37-45` mixes
  `threadTextStyles` and `typography`.
- `ThreadSpacing` is installed twice with different values: once in `ThreadTheme`
  (`Theme.kt:219-222`, using `LocalThreadWindowInfo.current`, which at that point is still the
  **default** `Expanded/800dp`) and again inside `ThreadAdaptiveWindow`
  (`AdaptiveLayout.kt:130-139`, using the real constraints). The comment at `AdaptiveLayout.kt:130-132`
  admits this. Any surface above the adaptive boundary gets the wrong padding.
- Density is expressed twice: `ThreadSpacing.compact/comfortable/spacious`
  (`ThreadSpacing.kt:40-58`) and `ThreadUiPreferences.sectionSpacing/itemSpacing`
  (`Theme.kt:147-158`). Both are computed from the same user setting and used by different widgets.
- 667 `NN.dp` literals across the UI modules; only 87 of them sit in the token layer
  (e.g. `ForumImageGrid.kt:46` `val spacing = 6.dp`, `ImagePreviewPage.kt:245` `bottom = 120.dp`,
  `DetailScaffold.kt:90` `min = 68.dp`). The token layer is advisory, not enforced.

### 2.2 Color (measured)

`theme/Color.kt:11-70` defines a single indigo/teal palette for both themes; there is no dynamic
color, no per-source accent, no elevation tint usage (`surfaceTint` defined but never read).

Measured WCAG contrast (computed from the hex values):

| Pair | Ratio | Verdict |
| --- | --- | --- |
| light `onSurfaceVariant` on `surface` | 7.35:1 | fine |
| light `outline` on `surface` (used for timestamps, `ArticleItem.kt:121`) | **3.00:1** | fails AA for small text |
| light `outline` on `background` | **2.82:1** | fails |
| light `surface` on `background` | **1.06:1** | card/background separation invisible |
| light `outlineVariant` on `surface` (card border) | **1.37:1** | border is a ghost |
| dark `surface` on `background` | **1.07:1** | same problem inverted |
| dark `outlineVariant` on `surface` | **1.76:1** | border is a ghost |
| dark `onSurfaceVariant` on `surface` | 11.24:1 | fine |
| light `primary` on `surface` | 6.14:1 | fine, but `primary` is used for eyebrows, chip labels, links, metrics, icon tints and card accents simultaneously |

The design consequence is exactly what the code shows everywhere: because surfaces are 1.06:1 apart,
every container must draw a border to be visible; because borders are 1.37:1, containers look flat
and slightly dirty; because `primary` is the only accent, everything competes (see the hero cards,
chips, tags, timestamps and links all in indigo).

25 distinct hard-coded alphas (`alpha = 0.18f` … `alpha = 0.92f`) are used to fake a surface hierarchy
that the token layer never defines. Examples: `WorkspaceNavigation.kt:291` (`primaryContainer.copy(alpha = 0.92f)`),
`ModernLayout.kt:265` (`primaryContainer.copy(alpha = 0.90f)`), `CacheStatusBanner.kt:73` (`0.30f`),
`DetailScaffold.kt:84` (`0.65f`), `CacheStatusBanner.kt:73` (`0.30f`), `AdaptiveModal.kt:61` (`0.45f`).

### 2.3 Typography

- No custom typeface: `theme/Font.kt:9` — `val appFontFamily: FontFamily? = null`, with the font code
  commented out at lines 5-7. The product renders in the platform default (Roboto on Android,
  whatever Skiko resolves on desktop). The "2026 reading workspace" comment at `theme/Color.kt:6-8`
  is not backed by typography work.
- The M3 scale is complete but very heavy above `titleLarge`: `headlineMedium` 26sp/34,
  `headlineSmall` 22sp/30 (`Type.kt:109-122`). Page titles use 26sp, hero titles 22sp, card titles
  16sp — three title sizes within 100dp of vertical space on every root page.
- Body copy is 14sp/20 (`bodyMedium`) with `letterSpacing = 0.1.sp`; metadata is 12sp with
  `0.4.sp` (`Type.kt:151-164`). The positive letter-spacing on CJK body text is unnecessary and makes
  dense Chinese lists look airy and slightly misaligned.
- Reading surfaces do not use a reading typeface or measure control beyond width:
  `ArticleDetailPage.kt:306` `widthIn(max = uiPreferences.readerWidth)` with a slider in settings
  (`SyncSettingsAppearanceSection.kt:122-133`), but line height is applied only via the `readerLineHeight`
  preference and body style.

### 2.4 Shape, spacing, density

- `Shapes.extraLarge = 28.dp` (`Shape.kt:13`) is used for heroes, banners, modals and empty-state
  badges; `ThreadRadius.lg = 18.dp` for cards (`ThreadRadius.kt:25,30-40`). So the two systems
  disagree about what a card corner is (18 vs 20dp `shapes.large`) and both are in use
  (`ThreadCard` uses `threadRadius.cardShape()`; `ContextHero` uses `shapes.extraLarge`).
- `RoundedCornerShape(50)` (percent) appears 7× next to `ThreadRadius.full = 999.dp` and
  `chipShape() = CircleShape` — three idioms for "pill".
- Density: the user setting has three values, but the effect is limited to `pageHorizontal`,
  `pageVertical`, `section`, `cardPadding`, `listGap` (`ThreadSpacing.kt:40-58`). Font size is a
  separate slider (0.85…1.4×, `Theme.kt:231`) and line height a third. Nothing coordinates them, so
  "Compact + large font" is expressible and produces clipped rows.

### 2.5 Cards, borders, elevation

- `ThreadCard` (`core-ui/.../atoms/ThreadCard.kt:32-61`) is the intended single card: `surface`,
  hairline border, radius 18dp, zero elevation, inner padding from tokens.
- In practice 21 further `BorderStroke(...)` sites hand-roll surfaces (`ModernLayout.kt` ×4,
  `WorkspaceNavigation.kt` ×2, `ReliabilityStates.kt` ×2, `AdaptiveLayout.kt` ×2,
  `ImagePreviewPage.kt` ×2, `UnifiedActionBar.kt`, `DetailScaffold.kt`, `CommandSurface.kt`,
  `CacheStatusBanner.kt`, `AdaptiveModal.kt`, …), each with its own alpha.
- Cards are nested: `TopicCard` renders a `ThreadCard` **inside** another `ThreadCard` for recent
  replies (`feature-forum/.../ui/components/ForumThreadCard.kt:127-147`). That produces a card in a
  card in a list of cards, with three border radii visible at once.
- Elevation is defined (`ThreadElevation.none/low/medium/high`) but `shadowElevation` is explicitly
  set to `0.dp` at essentially every surface; overlays are distinguished only by scrim + border.
  `AdaptiveModal.kt:57-64` sets `shadowElevation = 0.dp` for a modal `Dialog` on desktop.

### 2.6 Density of information

Measured chrome stack on root destinations (top to bottom, before first item):

| Page | Blocks above content | Approx. vertical cost |
| --- | --- | --- |
| `InboxPage` | header (eyebrow+title+subtitle) → `InboxHero` → 4 KPI cards → search field → kind filters → source filters | ~420dp |
| `ActivityCenterPage` | header → `ContextHero` → 4 KPI cards → search field → filter chips | ~400dp |
| `UnifiedFeedPage` | `ContextHero` → always-on cache banner → optional inline error → list | ~230dp |
| `ReaderPage` | custom header (search + actions) → cache banner → diagnostics banner → error → filter chips → list | ~250dp |
| `TopicPage` | detail bar (68dp) → optional cache banner → optional notice → `ContextHero` (as list header) → sub-forum chips → list | ~250dp |
| `GlobalSearchPage` | header → hero → card with collection chips + search + type chips → suggestions → results | ~380dp |

On a 640–800dp-tall phone this leaves roughly 40–55% of the viewport for actual content on four of
the seven primary screens.

### 2.7 Dark mode and desktop vs compact

- Dark mode is a second hard-coded palette, not a tonal derivation (`Color.kt:41-70`). Fine in
  isolation, but combined with the alpha-based borders it produces a "graphite mush": cards, rails
  and dialogs are all within 1.07:1 of each other, differentiated by 0.5dp lines at 0.28–0.65 alpha.
- `ThreadColors.readingSurface` (`ThreadColors.kt:35`) is defined but never used; article reading
  uses `MaterialTheme.colorScheme.surface` inside `ReadingCanvas` (`AdaptiveLayout.kt:227`).
- Desktop vs compact differences are real but coarse: rail vs bottom bar, permanent sidebar vs
  drawer (`AdaptiveLayout.kt:62-72`), page padding 16/22/28/36dp, `ArticleItem` thumbnail 132 vs
  148dp (`ArticleItem.kt:50-51`). Nothing about card density, list row height, or information
  revealed vs hidden changes with width, except the reader preview pane which requires **Large**
  (`>= 1600dp`, see §2.8 item 1).
- Hover/pressed states: Material defaults only; no `hoverable`/`Indication` customization anywhere
  (grep for `hoverable` returns 0). On desktop the whole rail, cards and chips have no pointer
  affordance.
- Focus: `AppShortcutHost` focusable root (`AppShell.kt:261-266`) + initial focus request
  (`WorkspaceNavigation.kt:104`). There is no focus ring styling and no traversal customization
  (`focusProperties` is never used). `ThreadBorders`/`ThreadColors.focusRing` exist but are unused
  (`grep focusRing` → definition only).

### 2.8 "Dated / rough" catalogue (with evidence)

1. **List-detail is unreachable on normal laptops.** `supportsListDetail` requires
   `widthClass == Large` (`AdaptiveLayout.kt:71-72`), and `Large` starts at `Dimens.LargeWidth =
   1600.dp` (`AdaptiveLayout.kt:106-111`, `Dimens.kt:10`). A 1440–1512dp laptop is `Expanded`, so the
   Reader preview pane (`ReaderScreen.kt:316-337`) never opens and the product has no master-detail
   at all. `Dimens.ExpandedWidth = 1440.dp` is used only as the default `LocalThreadWindowInfo`
   (`AdaptiveLayout.kt:96`), never as a threshold boundary — suspicious leftover.
2. **Uppercase English metric strings in a Chinese UI.** `TopicPage.kt:408` renders
   `"${detail.topicCount ?: threads.itemCount} THREADS"`; `TopicReplyItem.kt:120` renders `"#${reply.floor}"`;
   every `ContextHero` metric is `labelLarge` on `primary` (`ModernLayout.kt:296-303`). Hard-coded
   English + hard-coded formatting.
3. **HTML stripped with a regex in UI code.** `TopicPage.kt:406`:
   `detail.description.replace(Regex("<[^>]*>"), "").trim()`. No entity decoding, no line breaks.
4. **Icon-only toolbars with 3–6 actions.** `TopicPage.kt:220-265` (sign, rules, search, account),
   `SubscriptionPage.kt:141-166` (pull, push, set ID), `BookmarkPage.kt:141-165` (delete + cancel),
   `TopicDetailHeaderActions.kt:40-120`. On Compact these are 44dp targets with no labels and no overflow menu;
   they crowd the title (`DetailScaffold.kt:88-134`).
5. **Internal identifiers as subtitles.** `TopicDetailScreen.kt:135` (`s_119feabb02` + threadId),
   `UserPage.kt:77` (`s_bf7f516b9a` + sourceId), `ForumDetailPage.kt:101` (falls back to `channelId`).
6. **Duplicate action sets.** Channel page top bar and bottom `UnifiedActionBar` both expose sign,
   rules, search, account (`TopicPage.kt:220-265` vs `269-379`). Detail page exposes refresh and
   subscribe in both header actions and action bar (`TopicDetailScreen.kt:137-198`).
7. **Hard-coded "⌘" glyphs on every platform.** `CommandPalette.kt:146-155` builds shortcut labels
   as `"⌘1"…"⌘9"`; on Windows/Linux the real binding is Ctrl. The rail's semantics announces
   `index + 1` as the shortcut (`WorkspaceNavigation.kt:396`), which for History (index 9) claims a
   binding that does not exist (`Destination.kt:77-82` has `shortcutOrdinal = null`).
8. **Always-visible status banner.** `CacheStatusBanner` wraps itself in `AnimatedVisibility(visible = true)`
   (`CacheStatusBanner.kt:60-67`) and is rendered unconditionally on Forum (`ChannelPage.kt:134`),
   Feed (`UnifiedFeedPage.kt:214`) and Reader (`ReaderScreen.kt:281`), i.e. a permanent ~56dp chrome
   element that says "cache first" even when everything is healthy.
9. **Empty states are inconsistent.** Three families coexist: `ModernEmptyState`
   (`ModernLayout.kt:338-380`, used by Forum list), `ThreadEmptyState` +
   `ThreadEmptyReason` (`patterns/ThreadStateHost.kt:137-…`), and bespoke `EmptyContent`
   (`SubscriptionPage.kt:309-341`), `FeedEmptyState` (`UnifiedFeedPage.kt:243-253`),
   `ReaderEmptyState`, `EmptyCookieList` (`UserComponents.kt:74`). Copy, icon size and CTA placement
   differ in each.
10. **Skeletons.** `ThreadListSkeleton`, `TopicHeroSkeleton`, `TopicReplySkeleton`,
    `ThreadSkeleton`, `SkeletonLine`, shimmer gradient 0→1000f over 1200ms
    (`Shimmer.kt:76-106`). Five loading grammars, one of which (shimmer) is disabled only via the
    reduced-motion flag.
11. **`RichText` parses HTML on the UI thread for list rows.** `ArticleItem.kt:80-86` runs
    `RichText(text = summary, maxLines = 2)` per row; `RichText.kt` builds a stack-based parser and
    `AnnotatedString` per item (`RichText.kt:57-…`). Same in `TopicCard` via
    `CollapsibleThreadBody` (`CollapsibleThreadBody.kt:46-54`).
12. **`animateContentSize` on every list card.** `ListThreadPage.kt:119-120` applies
    `threadAnimateItem().animateContentSize(...)` per topic card; combined with async images this
    makes the list shift while scrolling.
13. **Composer has no send affordance near the keyboard.** Send is in the top bar
    (`PostPage.kt:193-199`); the bottom bar (`PostSections.kt:154-247`) has +/image/emoji/hide-keyboard
    only. On phones the primary action is at the opposite end of the screen from the IME.
14. **Login has three surfaces.** `LoginScreen` (chooser), `ManualLoginDialog` (cookie paste),
    `LoginWebView` (embedded flow) — `LoginScreen.kt:7`, `ManualLoginDialog.kt`, `LoginWebView.kt:24`.
15. **Dead/leftover files.** `core-ui/src/jvmMain/kotlin/ai/saniou/coreui/main.kt:6-11` is an empty
    `Window {}` demo app; `core-ui/src/wasmJsMain/.../main.kt` and `core-ui/src/iosMain/.../MainViewController.kt`
    exist while `core-ui` no longer ships a wasm target (commented out at `core-ui/build.gradle.kts:49`).

---

## 3. Page-by-page critique

Legend: **Chrome** = what sits above the content; **States** = loading/empty/error; **Actions** =
primary commands and their placement.

### 3.1 Forum root — `ChannelPage.kt:35` + `TopicPage.kt:102`

- **Layout.** `AdaptiveSidebarScaffold` (drawer < 1100dp, permanent 304–328dp sidebar above) wrapping
  a channel list. `TopicPage` then renders `ThreadDetailScaffold` with a 68dp bar, an optional cache
  banner, an optional notice card, a `ContextHero` as the *first list item* (`TopicPage.kt:399-428`),
  then sub-forum chips, then cards at 14dp gaps (`ListThreadPage.kt:102`).
- **Hierarchy.** Three "titles" before content: bar title (channel name), hero title (channel name
  again), sub-forum chips. The eyebrow is 版块 (`TopicPage.kt:184`), the subtitle is
  "N 主题 · 更新间隔" built by string concatenation (`TopicPage.kt:185-193`) with `" · "` hard-coded.
- **States.** Paging wrapper handles cached/loading/error/empty (`ListThreadPage.kt:69-92`);
  `ModernEmptyState` copy is a star icon with "no topics" — but that same empty state is shown when
  the *fetch* succeeded and returned zero, and when the source has no permission, with no
  distinction.
- **Actions.** 4 icon buttons in the bar + 7 in the bottom bar (create, sign, rules, search, forum
  detail, refresh, account — some duplicated). Refresh is contextual: it scrolls to top
  first if not at top (`TopicPage.kt:355-369`) — a surprising "refresh sometimes scrolls" behavior
  with no feedback.
- **Overflow.** `ThreadDetailScaffold` never truncates actions; at Compact width the title is
  squeezed to a few characters before the icons.
- **Keyboard.** `R` refresh, `MoveHome` scroll-to-top, `Esc` → `navigator.pop` (`TopicPage.kt:194`).
  Because the Forum root *is* a detail screen, it renders a back arrow (`TopicPage.kt:203-218`) whose
  `pop()` is a no-op on a single-entry stack (Voyager guards `pop()` with `canPop`). The root ends up
  with an inert primary navigation affordance — a structural, not cosmetic, defect.

### 3.2 Reader — `ReaderScreen.kt:72`

- **Layout.** Sidebar (sources with per-source article counts, scheduler section, add/edit/delete,
  long-press menu at `ReaderSidebar.kt:178`) + header + cache banner + diagnostics + filter chips +
  article list. Preview pane only at ≥1600dp (§2.8.1).
- **Header is hand-built** (`ReaderHeader.kt:74` `ContextHero` + inline search `ThreadSearchField`),
  so it neither matches `ThreadScreenScaffold` nor `ThreadDetailScaffold`.
- **States.** `ReaderEmptyState` distinguishes "no sources" vs "search empty"; the list has **no
  pull-to-refresh** (unlike Forum/Feed, `ListThreadPage.kt:61`); refresh is an icon and `Ctrl+R`.
- **Actions.** Duplicated between hero and sidebar (add source appears twice:
  `ReaderScreen.kt:151-156` and `209-212`). Export/import are hidden behind a subscription-format
  choice dialog (`ReaderTransferDialog`).
- **Scrolling.** Per-scope `LazyListState` restore via `KeyedLazyListState` +
  `onListPositionChanged` (`ReaderArticleList.kt:129-160`) — this is a genuine strength and should
  survive the rewrite.
- **Focus.** `Ctrl+K` sets search active and requests focus (`ReaderScreen.kt:92-94,161`); `Esc`
  clears search then deselects preview (`ReaderScreen.kt:163-171`). Good, but undiscoverable: no
  hint anywhere in the UI.

### 3.3 Feed — `UnifiedFeedPage.kt:81`

- **Layout.** No page header at all: `ContextHero` (icon + "动态" + subtitle + "N 个来源" metric +
  menu/refresh) is the header; then an always-on cache banner; then the timeline.
- **Mixed item types** (`PostItem`, `ArticleItem`, `SocialItem`, `UnifiedFeedPage.kt:287-306`) with
  two different card grammars (forum card vs article row vs social card). Vertical rhythm is
  `spacing.md` (12dp) — tighter than the Forum list's 14dp literal.
- **States.** `FeedEmptyState` branches on "has selection" vs "has sources" and offers refresh /
  filters. Failures render `ThreadInlineError` above the timeline while cached content stays
  (`UnifiedFeedPage.kt:225-234`) — the best reliability pattern in the app.
- **Actions.** Refresh in the hero; filters in the drawer. The drawer is the *only* place to change
  sources, so on desktop (permanent sidebar) it is fine, on compact it is two taps from a feed that
  looks wrong because of a filter.
- **Overflow.** `ContextHero` in non-compact mode is a single `Row` with `weight(1f)` identity +
  metric + actions (`ModernLayout.kt:232-252`); with a long source count and two actions it is tight
  but holds.

### 3.4 Topic detail — `TopicDetailScreen.kt:69`

- **Layout.** `ThreadDetailScaffold` + `ReadingCanvas` (`AdaptiveLayout.kt:206-242`) + `LazyColumn`
  with hero item, **sticky** filter bar, replies. `ReadingCanvas` gives a bounded surface with
  28dp padding and a 1dp border above 1100dp, and edge-to-edge below — a good idea, but it means the
  same screen changes its fundamental geometry at a breakpoint.
- **Hierarchy.** Hero card (author/floor/title/body/images/refs/upvote) then sticky filter bar
  (reply count, PO-only, reverse, jump page) then replies as individual cards
  (`TopicReplyItem.kt:82-177`).
- **States.** Metadata owns loading/error; replies own their own inline error
  (`TopicReplyList.kt:172-190`), so a failed reply page never removes the main post — good.
- **Actions.** Reply is emphasized in the bottom bar; bookmark/report/copy hide behind long-press on
  a reply (`TopicReplyItem.kt:85-92,179-217`) or an overflow menu in the header
  (`TopicDetailHeaderActions.kt`). Two different discovery mechanisms for the same actions.
- **Scrolling.** Auto-scroll to last read (`TopicReplyList.kt:84-95`), debounced anchor persistence
  (`TopicReplyList.kt:97-111`), bottom padding `spacing.huge * 2` = 80dp (`TopicReplyList.kt:120`).
  Jump-to-page is a dialog (`PageJumpDialog`) rather than a pager control.
- **Focus/keyboard.** `R` refresh, `G` jump page, `MoveHome` top, `Esc` back (via scaffold). No
  next/prev page keys, no `J/K` reply navigation.

### 3.5 Composer — `PostPage.kt:65`

- **Layout.** `ThreadDetailScaffold` + vertically scrolling column (`PostPage.kt:227-234`) with
  borderless `ThreadTextField` at `min = 200.dp` (`PostPage.kt:282-290`), optional title/name fields
  hidden behind a "+" toggle (`PostPage.kt:236-270`), image preview, bottom toolbar.
- **States.** Send-confirm dialog, discard-confirm dialog, inline error `AlertDialog`, success
  overlay, loading overlay, draft-saving label. Five overlays for one screen.
- **Actions.** Send top-right; discard top-right; everything else bottom. No character count, no
  formatting (bold/quote/link), no mention picker, no attachment list (single image only,
  `AttachmentPicker`).
- **IME.** `contentWindowInsets = WindowInsets.ime` (`PostPage.kt:224`) and
  `navigationBarsPadding()` inside the toolbar (`PostSections.kt:178,266,317`) — the only screen with
  correct IME handling.
- **Focus.** Auto-focus on open (`PostPage.kt:111-113`); no focus traversal order between title,
  name, body; the title field only exists after toggling options.

### 3.6 Search (global) — `GlobalSearchPage.kt:75`

- **Layout.** header (全局发现 / 本地搜索 / subtitle) → hero (search icon + "本地优先" metric) →
  one card containing collection chips, search field, type chips and a clear button → suggestion row
  → results. The search field is the **third** interactive element, below the hero and the
  collection chips.
- **Behaviour.** Min query length 2 (`GlobalSearchPage.kt:73`); input is debounced in the state
  holder (`GlobalSearchStateHolder.kt:186`, suggestions at `:220`). Results are either a paged
  collection or a single response (`GlobalSearchPage.kt:236-257`) — two list implementations in
  one screen.
- **States.** `ThreadStateHost` + `SearchGuidance` for short queries. No "no results for X" copy that
  names the query.
- **Keyboard.** The field is a `ThreadSearchField` with `ImeAction.Search` but there is no
  `onSearch` handler wired here (`GlobalSearchPage.kt:193-198`), so Enter does nothing.
- **Focus.** No autofocus (unlike the command palette and Reader search).

### 3.7 Bookmarks — `BookmarkPage.kt:92`

- **Layout.** header (title switches to "N selected" in selection mode, subtitle switches) → search
  field → tag chips → list of cards with optional inline selection checkbox.
- **Interaction.** Long-press enters selection mode (`BookmarkPage.kt:240-250`), bulk delete via a
  confirm dialog. Selection mode is state in the VM (`isSelectionMode`), so back/Esc does not exit
  it — there is no `Esc` binding on the page at all.
- **States.** `ThreadStateHost` with `toThreadUiState`; empty copy differs by filter presence.
- **Overflow.** Tag chips are a horizontally scrolling `ThreadFilterBar`; with many tags the "clear"
  affordance is off-screen.

### 3.8 Inbox — `InboxPage.kt:59`

- **Layout.** header (通知收件箱 / 收件箱 — redundant eyebrow) + "全部已读" text button → hero → 4 KPI
  cards → search → kind chips → source chips → list. Six chrome blocks.
- **States.** `ThreadStateHost` receives an `Empty` state whose `content` slot is a no-op
  (`InboxPage.kt:221-223`) — the state is rendered outside the list, so on empty the user sees two
  empty regions.
- **Actions.** Per-item actions (mark read/unread, mute source, delete) are inline icon buttons in
  `InboxEventCard`; "mark all read" is in the header. No bulk selection, no swipe.

### 3.9 Activity center — `ActivityCenterPage.kt:71`

- **Layout.** header + "清除已完成" → hero with failure count → 4 KPI cards → search → filter chips →
  grouped task cards with inline retry/cancel.
- **Overlap.** It shows source refresh failures (the same failures Operations reports) and deep-links
  into Operations (`ActivityCenterPage.kt:106-107`), which reinforces that these are one concept.
- **States.** Empty is `ThreadUiState.Empty` but the list is a plain `LazyColumn`; loading is not
  represented at all (the snapshot is always present).

### 3.10 Operations — `OperationsPage.kt:79`

- **Layout.** header + export/add-source (buttons on wide, icons on compact — a rare, correct
  adaptation at `OperationsPage.kt:120-163`) → hero (healthy/unhealthy) → filter chips → per-source
  health cards with expandable diagnostics.
- **States.** `ThreadUiState` with 4 empty reasons; diagnostic JSON in a modal with
  `SelectionContainer` (`OperationsPage.kt:37`), copy action.
- **Density.** Cards contain metric rows, last-error text and action rows — the densest screens in
  the app, and the only ones that feel like a real desktop tool.

### 3.11 Settings (data & sync) — `SyncSettingsPage.kt:44`

- **Layout.** single `verticalScroll` column of `ThreadSection`s: appearance (theme, density, font
  scale, reader width, line height), smart collections, social sources, content blocks, transfer,
  WebDAV, scheduler.
- **States.** Dialogs for import/export; working spinner at the bottom of the page
  (`SyncSettingsPage.kt:174-178`) — far from the button that started the work.
- **Problems.** No section navigation, no search, no per-section save feedback; sliders commit on
  every drag tick (`SyncSettingsAppearanceSection.kt:107-140` calls `AppearanceChanged` continuously),
  which writes preferences repeatedly.

### 3.12 History — `HistoryPage.kt:52`

- **Layout.** header (title + subtitle + meta count) → 3 chips → list with date separators.
- **States.** `ThreadStateHost` around a `LazyColumn` that itself handles refresh errors inline —
  two error surfaces for one list.
- **Problems.** Date separators are plain `Text` with `background(background)` so they do not stick;
  they scroll away. `TopicCard` is reused with `onUserClick = {}` (line 156), so tapping an author
  does nothing.

### 3.13 Media viewer — `ImagePreviewPage.kt:64`

- **Layout.** `HorizontalPager` over `ZoomAsyncImage` with palette-derived HUD
  (`PhotoPagerBackground` + `PhotoPalette`), top bar (back, "n / m", save), bottom zoom tool.
- **Interaction.** Tap toggles HUD; pinch/zoom/pan via SketchZoom; no double-tap-to-zoom (only +/−
  buttons and a slider, `ZoomImage.kt:150-200`); no swipe-down-to-dismiss; no shared-element
  transition from the grid.
- **States.** `"0 / 0"` hard-coded when empty (`ImagePreviewPage.kt:204`); white spinner on black;
  "no more images" chip at `bottom = 120.dp` magic offset (`ImagePreviewPage.kt:245-257`).
- **Responsiveness.** HUD uses fixed 16/12dp padding and 48dp buttons; on desktop the image is
  constrained by `ContentScale.Fit` in a full-window pager (no max width, no letterbox styling).

### 3.14 Secondary pages

| Page | Main issue |
| --- | --- |
| `UserPage.kt:50` (account hub) | `ThreadDetailScaffold` + subtitle = `sourceId`; cookie list reorder via drag handle on the whole card (`UserComponents.kt:83`) so dragging fights scrolling; delete per account with no undo. |
| `UserDetailPage.kt:49` | Tabs (topics/comments) as `SecondaryTabRow` + `HorizontalPager`; follow/edit live in an in-content `UserRelationHeader` only when capabilities allow (`UserDetailPage.kt:139-151`), so the profile can render with no primary action at all. |
| `ForumDetailPage.kt:68` | `LazyColumn` with `PaddingValues(spacing.md)` (12dp) instead of page padding, so it does not align with the channel page it was opened from; member preview is a horizontal scroll capped at 6 names with no “more” affordance (`ForumDetailPage.kt:258-274`). |
| `SubscriptionPage.kt:107` | 3 cloud/settings icon buttons in the header; empty state is bespoke; refresh is only pull-to-refresh (no button), inconsistent with the rest. |
| `SourceManagerPage.kt:90` | `ContextHero` + cards per source with capability badges; adding a Discourse source opens a dialog with 4 fields (`SourceManagerPage.kt:259-…`); no test-connection feedback. |
| `SourceInitScreen.kt:47` | Two-state page with a single button; uses legacy `StateLayout` and `SaniouButton`; reachable only as an inline branch of `ChannelPage` (`ChannelPage.kt:123-131`), so it has no back affordance. |
| `TrendPage.kt:97` | `SecondaryTabRow` + pager; list items are `TrendItemCard` with rank badges; history toggle in header. This is the fallback when no channel is selected, so it is the *first* thing some users see in Forum. |
| `TopicHubPage.kt:53` | Only reachable from Trend; duplicates `TopicCard` list + related forums chips; low value today. |
| `ArticleDetailPage.kt:80` | `ReadingCanvas` + `SelectionContainer` + `RichText`; font-size stepper in an overflow menu; web-view fallback; good selection/typography, but the two primary actions (bookmark, share) are unlabeled icons and the rest hide in a menu (`ArticleDetailPage.kt:195-290`). |
| `ArticleWebViewPage.kt:33` | A second rendering engine for the same content; no reading progress, no dark-mode injection. |
| `SocialDetailPage.kt:86` | `ThreadDetailScaffold` + `FlowRow` of 4 interaction chips (reply/repost/like/bookmark); layout is a single `LazyColumn` with a card per section; no thread context (parents/replies). |
| `LoginWebView.kt:24` / `LoginScreen.kt:7` / `ManualLoginDialog.kt` | Three auth surfaces with different error handling (webview failure, cookie validation, dialog). |
| `HistoryPage`, `BookmarkPage`, `InboxPage` | All three are "list + chips" and could share one list surface. |

### 3.15 Cross-cutting page problems

- **Header duplication**: `ThreadScreenScaffold` (`ThreadScreenScaffold.kt:87-115`) and
  `ThreadDetailScaffold` (`DetailScaffold.kt:67-139`) both implement title/eyebrow/subtitle/actions
  and system bars, with different heights (variable vs `min = 68.dp`), colors (surface + divider vs
  surface + 0.5dp border) and back affordances (`ThreadIconButton` vs `IconButton`).
- **Empty vs filtered empty**: `ThreadEmptyReason` exists but most bespoke empties ignore it; the
  user cannot tell "nothing here" from "your filter hides everything" on Forum, Feed, Bookmarks
  (partially), Subscription.
- **Error copy**: `DefaultError` (`ReliabilityStates.kt`) vs `ThreadErrorState` vs `ThreadInlineError`
  vs `ThreadStatusBanner` vs `CacheStatusBanner` — five error/warning presentations, three with
  retry, one without.
- **Snackbars**: 20 pages each create their own `SnackbarHostState`, and 8 repeat the same
  `LaunchedEffect(state.message) { show; clear }` block. Some pages additionally use the shell
  snackbar (`AppShell.kt:309`), so two snackbar hosts can be alive.
- **Scrolling**: only Forum and Feed wrap lists in `PullToRefreshWrapper`; Reader, Bookmarks, Inbox,
  Activity, Operations, History, Search do not. Sticky headers exist only in the topic reply list.
- **Focus after navigation**: nothing requests focus after a `push` except the command palette and
  Reader search; keyboard users land on the shell root and must Tab through the rail.

---

## 4. Interaction inventory

| Interaction | Where | Evidence | Gap / risk |
| --- | --- | --- | --- |
| Tap (card) | topics, articles, replies, bookmarks, inbox rows | `ThreadCard(onClick=…)`, `ForumThreadCard.kt:63-70` | `ArticleItem` uses raw `clickable` instead of `ThreadCard.onClick` (`ArticleItem.kt:53-55`) → no `Role.Button`, no selected semantics |
| Long-press | reply actions, topic hero menu, bookmark selection, image save/bookmark, source menu | `TopicReplyItem.kt:85-92`, `TopicHero.kt:163`, `BookmarkPage.kt:304-310`, `ForumImageGrid.kt:67-70`, `ReaderSidebar.kt:178`, `AppDrawerItem.kt:67-70` | Long-press is the *only* path to copy/report on replies; on desktop it is undiscoverable (no hover menu button) |
| Drag & drop reorder | account list only | `UserComponents.kt:66-84` (`sh.calvin.reorderable`) | No reorder for sources, channels, tabs, or bottom-nav items, although the session model already persists order-ish state |
| Swipe | none | 0 matches for `swipeable`/`SwipeToDismiss` | No swipe-to-delete/archive in Inbox, Bookmarks, History — the places where it is expected on mobile |
| Pull-to-refresh | Forum list, Feed, Subscription | `ListThreadPage.kt:61-64`, `UnifiedFeedPage.kt:235-239`, `SubscriptionPage.kt:223-226` | Missing on Reader, Bookmarks, Inbox, Activity, Operations, History, Search — inconsistent gesture vocabulary |
| Enter / IME | composer send, search fields, palette | `ImeAction` 19×; `PostSections.kt` toolbar; `ThreadTextField.kt:65-66` | Global search ignores IME search (`GlobalSearchPage.kt:193-198`); composer Enter inserts newline only |
| Keyboard shortcuts | `R` refresh, `G` jump page, `K` reader search, `B` sidebar, `Esc` close/back, `Ctrl+Shift+P` palette, `Ctrl+1..9` destinations, arrows+Enter in palette, `Home` scroll top | `ThreadShortcuts.kt:16-50`, `AppShortcuts.kt:76-122`, `AppShell.kt:224-252`, `CommandPalette.kt:220-230` | No discoverability surface (no `?` sheet), no conflict detection, `⌘` labels wrong on non-macOS, rail semantics advertises a History shortcut that does not exist |
| Back | Voyager internal back handler + `Esc` | Voyager `NavigatorBackHandler` (in `voyager-navigator` jar); `AppShell.kt:226`, `DetailScaffold.kt:70-72` | No app-level `BackHandler`; `Esc` on the Forum root is a no-op while the header still shows a back arrow; selection modes (Bookmarks) are not exited by back |
| Sidebar/drawer | Forum, Reader, Feed | `AdaptiveLayout.kt:151-203` | Drawer state is local to each page, so switching destinations loses open/closed state; no resize handle on desktop |
| Command palette | shell | `CommandPalette.kt:158-…`; `OverlayHost.kt:135-144` | Fuzzy search only over labels; no recents, no args, no inline preview; each keystroke restarts a `LaunchedEffect` with a fixed `delay(180)` before the DB query (`CommandPalette.kt:193-205`) |
| Image viewer | `ImagePreviewPage` | `HorizontalPager` + `ZoomAsyncImage` | No double-tap zoom, no swipe-to-dismiss, no shared-element transition, no caption/source attribution, no multi-select save |
| Dialogs / sheets | 12+ surfaces | `AdaptiveModal.kt:32-69` (bottom sheet on Compact, dialog otherwise), `ThreadConfirmDialog`, `ForumRulesDialog`, `PageJumpDialog`, `ReferenceSheet`, `SubCommentsSheet`, `ReportReasonDialog`, `SubscriptionIdDialog`, `DiscourseEditorDialog`, `ReaderTransferDialog`, `AddFeedSourceSheet`, `UserDataTransferDialog`, `CloudflareVerificationDialog` | Sheet vs dialog vs `AlertDialog` chosen per page, not per task type; `PostPage` uses raw `AlertDialog` (`PostPage.kt:146-158`) despite the rule in `doc/ADAPTIVE_UI.md` |
| Context menu | `DropdownMenu` on replies (`TopicReplyItem.kt:179-217`) | | Only one screen has a context menu; no right-click menu on desktop anywhere |
| Hover | none | 0 `hoverable` | Desktop cards/rail feel inert |
| Selection | text selection in article and diagnostics; bookmark multi-select | `SelectionContainer` (`ArticleDetailPage.kt:321,354`), `OperationsPage.kt:37` | Topic/reply text is not selectable (only copy via long-press), which blocks partial quoting |

---

## 5. Architecture constraints (what a rewrite must respect)

### 5.1 Presentation pattern actually in place

Every migrated slice is: `Contract` (State/Event/Effect) → pure `Reducer` → `StateHolder` (orchestration,
side effects) → `ViewModel` (thin adapter exposing `StateFlow`) → page composable taking `state` +
`onEvent`. Files: 27 `*Contract.kt`, 27 `*Reducer.kt`, 46 `*StateHolder.kt`, 28 `*ViewModel.kt`.
Voyager `ScreenModel` is the lifecycle owner, resolved through Kodein
(`core-common/.../compose/rememberParameterizedScreenModel.kt:32-41`).

This is genuinely good and worth keeping:

- reducers are pure and unit-tested (e.g. `feature-forum/src/commonTest/.../TopicDetailReducerTest.kt`);
- effects are separated (`TopicDetailEffects.kt`, `InboxEffect.kt`);
- paging state policy is modelled once (`resolvePagingContentState`, `PagingStateLayout.kt:19-32`) —
  keep the policy, replace the layout.

Problems a rewrite must fix:

1. **Three UI state models** — `UiStateWrapper` (`core-ui/.../state/UiStateWrapper.kt:13-17`, 33 files),
   `ThreadUiState` (`core-ui/.../patterns/ThreadStateHost.kt:57-72`, 17 files), and
   `PagingStateLayout` (10 call sites). Pages convert between them ad hoc
   (`toThreadUiState`, `HistoryPage.kt:79-83`, `InboxPage.kt:119-122`).
2. **ViewModels with 6–13 constructor dependencies.** `SyncSettingsViewModel` takes 13
   (`composeApp/.../di/AppModule.kt:38-54`), `GlobalSearchViewModel` 6. That is a god-object signal;
   a rewrite should split settings into appearance/data/sources/scheduler sub-state holders.
3. **DI is service-locator-ish in the shell**: `App()` resolves 16 dependencies by hand
   (`App.kt:100-117`) and injects 8 composition locals (`AppShell.kt:272-283`). Fine as a boundary,
   but it means every new page-level dependency is a shell edit.
4. **`ThreadAdaptiveWindow` is inside `ThreadTheme`**, so theme-level spacing is computed against the
   wrong window and corrected later — a rewrite should invert the order (window classification above
   theme) and delete the double provider.
5. **No navigation state model.** Session persistence stores one destination + one restorable content
   reference + three feature substates (`WorkspaceSession`, `core-domain/.../workspace/WorkspaceSession.kt:27-42`).
   A rewrite needs per-destination stacks and per-destination scroll, which the domain model does not
   yet express.

### 5.2 Reusable (keep as-is or with light changes)

| Asset | Why |
| --- | --- |
| `core-domain` reducers, use cases, repositories | Pure Kotlin, covered by 292 test files repo-wide |
| `core-data`, `core-network`, SQLDelight schema + source adapters | Source isolation, cache-first, paging configs |
| `RichText` / `RichTextHtmlParser` / `SmartRichText` + plugins | The only HTML-to-Compose renderer in the codebase; replace internals, keep API |
| `PhotoPalette` quantizer | Real value for the image viewer; palette-driven HUD is a good idea |
| `KeyedLazyListState` + list-anchor persistence | Correct per-scope scroll restore |
| `ThreadShortcut` dispatch model + `AppShortcutHost` | Simple and testable; needs a table + help sheet, not a redesign |
| `PullToRefreshWrapper`, `ThreadSkeleton` concepts | Thin wrappers; keep the idea, restyle |
| `AdaptiveModal` split (sheet vs dialog) | Correct platform behavior; keep decision rule |
| `SourceHealthCard`, `resolvePagingContentState` | Reliability thinking is a differentiator |
| `WorkspaceSession` domain model | Extend to per-destination stacks rather than replacing |

### 5.3 Must be replaced

| Asset | Why |
| --- | --- |
| `theme/Dimens.kt` + deprecated `ThreadSemanticColors` | Duplicate scale; delete in favor of one token set |
| `widgets/SaniouButton`/`SaniouTextButton` | Second button implementation, still 29 call sites |
| `widgets/ThreadFilterBar`, `widgets/ThreadSearchField`, `widgets/ThreadCommandBar` | Legacy generic APIs; superseded by `patterns`/`atoms`; only `SearchPage.kt` still uses the legacy pair |
| `widgets/DetailScaffold` vs `patterns/ThreadScreenScaffold` | Two headers; keep one with variants |
| `state/UiStateWrapper` + `StateLayout` + `state/PagingStateLayout` | Three state machines; collapse into one `UiState` + one paging adapter |
| `widgets/ModernLayout` (`ContextHero`, `ModernEmptyState`, `ThreadPage`, `ThreadContentColumn`, `PageHeader`, `SidebarHeader`, `SectionLabel`) | The "hero on every page" vocabulary; mostly unused by the new pages, still used for hero + empties |
| `foundation/ThreadTextStyles` semantic layer | Duplicates `MaterialTheme.typography` without adding constraints; replaced by an explicit product type ramp |
| Hash-named string resources | Blocks copy work, localization review, and design QA |
| `core-ui/src/jvmMain/.../main.kt`, wasm/js stubs | Dead scaffolding |

### 5.4 Doc-vs-code divergences worth knowing

- `doc/ADAPTIVE_UI.md:35-36` says Compact shows 社区、阅读、动态、收藏. Code shows
  社区、阅读、动态、**发现** (`WorkspaceNavigation.kt:128` + `Destination.kt:58-62`), Bookmarks is in
  the overflow sheet.
- `doc/ADAPTIVE_UI.md:87-89` says `ThreadCommandBar` is reused by Forum search, bookmarks and history.
  It is used once (`SearchPage.kt:6` import; call near line 95); Bookmarks/History use `ThreadFilterBar`
  only.
- `doc/ADAPTIVE_UI.md:15-27` correctly documents the 700/1100/1600 thresholds, but the product
  consequence (no list-detail below 1600dp) is not called out.
- `docs/architecture/target-presentation.md` prescribes "one immutable UiState", but three coexist
  (§5.1.1).

---

## 6. Three redesign directions

Each direction is a *product* position, not a skin. Pick one before touching pixels; the current
codebase is the union of all three and that is why it feels undecided.

### Direction A — Desktop-first content workspace ("reader OS")

**Thesis:** Thread is a keyboard-driven, multi-pane reading/work tool; phones get a reduced but
first-class version.

- Shell: three panes — source tree (nav rail 56dp + source sidebar 280dp) | list | detail. Detail
  opens in the third pane at ≥1000dp, as an overlay panel at 700–1000dp, as a push below 700dp.
- Navigation: per-destination stacks (Forum keeps its thread stack when you visit Reader), a real
  tab strip or rail with badges, and a status bar at the bottom (sync state, source health, queue)
  instead of the three always-on banners.
- Content: **rows, not cards.** 1px dividers, 32–40dp row rhythm, hover + selection states,
  right-click context menus, inline actions revealed on hover, `J/K`/`Enter`/`O` navigation.
- Composer: docked bottom pane (not a route) for replies; full-screen editor for new threads.
- Typography: one reading serif/sans pair, 14/20 UI, 17/28 reading, real measure control (60–80ch).
- **Trade-offs:** largest engineering delta (new pane logic + stacks + focus model); risks
  under-serving the Tieba-style phone audience; requires deleting `ContextHero` and the KPI cards;
  needs a real desktop QA rig (screenshots/goldens) that does not exist yet.

### Direction B — Mobile Material 3 expressive, desktop as scaled phone

**Thesis:** Thread is a phone app for Tieba/Discourse/RSS; M3 Expressive gives it personality and
speed, and desktop is the same app in a wider window.

- Shell: `NavigationBar` with 4 destinations + a "You" avatar tab; large collapsing top app bars
  (`LargeTopAppBar` with scroll behavior) per destination; dynamic color from the source avatar /
  article image (the `PhotoPalette` code already proves this is possible).
- Content: expressive lists (M3 `ListItem` variants), one hero **only** on the home screen, chips
  for filters, `LoadingIndicator` (M3 expressive) instead of five skeletons, `FloatingActionButton`
  menu for compose/refresh.
- Composer: bottom-sheet composer with a persistent send `FilledIconButton` in the IME toolbar.
- Desktop: 2-pane at ≥840dp; keep the rail but no third pane.
- **Trade-offs:** best fit for the existing phone-first features and the smallest vertical slice
  (can ship destination by destination); but M3 expressive on desktop looks like a tablet app and
  gives up the workspace ambition; dynamic color must be constrained or the indigo identity is lost;
  fewer places for the "operations/health" surfaces (they would move into Settings).

### Direction C — Source-adaptive surfaces ("one shell, many dialects")

**Thesis:** Thread's real differentiation is that it speaks Tieba, Discourse, RSS/Atom and social
protocols. The UI should be generated from a **source capability manifest**, not from a generic
"post" abstraction.

- Domain: add `SourceCapabilities` (already partially present: `state.capabilities.supportsChannelSign`,
  `supportsForumRules`, `supportsReplies`, `hasJumpPage`, `supportsAttachments`, …) as the single
  input to page composition.
- Shell: same rail/pane skeleton (can reuse Direction A's shell), but each destination renders a
  **dialect**: Tieba → 吧/楼层/只看楼主/签到; Discourse → categories/tags/solved/best-of; RSS →
  reader with unread counts and folders; social → thread with parents/reposts.
- Components: a small core (row, avatar, rich text, quote, image grid, action bar) + per-dialect
  slots (header badges, ordering control, reply affordances, composer toolbar).
- States: capability-driven empty/error copy ("this forum requires sign-in", "this feed has no
  entries yet") instead of a generic "no data".
- **Trade-offs:** highest conceptual payoff and the only direction that makes the multi-source story
  legible; but it needs a capability contract in `core-domain` (today capabilities are scattered
  booleans in each UiState), and QA multiplies by source count. Also the risk of over-abstraction —
  the current `TopicCard` already tries to serve three dialects and reads generic.

**Recommendation:** A as the shell + C as the content model, with B's expressive motion/color as the
visual language for compact widths. That combination is exactly what the existing code cannot express,
which is the argument for a rewrite rather than a reskin.

---

## 7. Prioritized rewrite backlog

P0 = must land before any screen port (otherwise the new screens inherit the ambiguity).
Each item names what to delete as well as what to add.

### P0 — Foundations (4–6 weeks, no visible screens)

1. **One token set.** Keep `foundation/` (colors, spacing, radius, borders, elevation, motion); delete
   `theme/Dimens.kt`, `ThreadSemanticColors`, `ThreadUiPreferences.sectionSpacing/itemSpacing`,
   `ThreadTextStyles`. Rebuild the ramp: 8 spacing steps, 4 radii (4/8/12/full), 1 hairline, 3 surface
   levels with real contrast (target ≥1.15:1 between adjacent levels, borders ≥3:1 against the
   surface they sit on).
2. **Fix the palette math.** Retune `Color.kt`: stop using `outline` for text (add a `meta` role at
   ≥4.5:1 on surface), give surfaces 3 tonal steps, define `surfaceContainer` values in both themes
   instead of alpha overlays, and add a second accent for source dialects. Verify with a contrast
   test (table-driven) in `core-ui/src/jvmTest`.
3. **One state model.** Delete `UiStateWrapper`/`StateLayout` and `PagingStateLayout`; define
   `UiState<T>` (Loading/Content/Empty(reason)/Error(retry)) and `PagingUiState<T>` adapters; convert
   the remaining 33 + 10 call sites mechanically. Keep `ThreadUiState` semantics, drop the name.
4. **One component set.** Delete `SaniouButton`, `SaniouTextButton`, `widgets.ThreadFilterBar`,
   `widgets.ThreadSearchField`, `widgets.ThreadCommandBar`, `widgets.ModernLayout` (after porting
   `ContextHero` → `PageHeader` and `ModernEmptyState` → `EmptyState`). One button (5 variants × 3
   sizes), one text field (4 appearances), one chip, one card/row container, one header.
5. **One header.** Replace `ThreadScreenScaffold` + `ThreadDetailScaffold` with `ScreenScaffold`
   (variants: root / detail / modal) with a single height contract, collapsing behavior on Compact,
   and an actions overflow rule (max 2 icons + menu).
6. **Strings.** Freeze the hash-key namespace, introduce a new `values/strings.xml` with semantic
   keys, port copy module by module, and add a lint that forbids new `s_[0-9a-f]{10}` keys. (529
   hashed keys are the single biggest tax on any copy/design iteration.)
7. **Navigation model.** Introduce `NavState` with per-destination stacks (Voyager `Navigator` per
   destination, or a single navigator with a destination-keyed back stack), `openRoot` vs `push`,
   and persistence of stacks + scroll + selected filter. Delete `replaceAll` semantics from
   `ShellNavigator`.
8. **Breakpoints.** 600 / 840 / 1200 / 1600 with named capabilities; make list-detail start at 1000
   (two panes) and three-pane at 1440; delete `Dimens.ExpandedWidth` as a non-threshold.

### P1 — Shell and chrome

9. Replace `ContextHero` on every root page with a **compact page header** (title + count + one
   primary action). Delete the 4-KPI metric rows on Inbox/Activity; move counts into the header or a
   filter row.
10. Replace the always-on `CacheStatusBanner` with a **status bar** (bottom on desktop, thin strip
    under the app bar on mobile) that is only visible when state is not "fresh".
11. Merge Inbox + Activity + Operations into one **Activity** destination with three filters
    (Messages / Tasks / Source health) and a single retry/repair surface. Delete two rail entries.
12. Settings becomes a real settings destination with sections + search: Account, Appearance,
    Reading, Sources, Notifications, Storage, Sync, About/Diagnostics. Move accounts out of
    `UserPage`.
13. Command palette: add a shortcut help sheet (`?`), platform-correct modifier labels (`Ctrl` vs
    `⌘`), recents, and fix the rail semantics to stop advertising a non-existent History shortcut.
14. Accessibility pass: `ThreadIconButton` 44dp → 48dp, `ThreadTag`/`ThreadChip` hit areas, focus
    rings from `ThreadColors.focusRing`, `Role.Row`/`selected` semantics on list rows, content
    descriptions for all icon-only actions, and a keyboard traversal test per screen.

### P2 — Source pages

15. **Forum list**: rows with 24dp avatar, title, one meta line, one metric row; no card per topic;
    no nested card for replies; sticky channel header with join/sign state; `J/K` + `Enter`.
16. **Topic detail**: reading column 680–760dp, reply rows with hover actions, floor/PO anchors in a
    right margin rail, page jump as a pager control, quote selection, and a docked reply composer.
17. **Reader**: keep the source sidebar and per-scope anchors; add pull-to-refresh, unread-first
    grouping, per-source accent color, and a real list-detail pane at ≥1000dp.
18. **Feed**: one row grammar for all item types (source badge + title + one line + time), filter
    state visible in the header (not only in the drawer), and a "why am I seeing this" affordance.
19. **Search**: single entry point. Global search first, with a "search in <source>" escape hatch;
    autofocus, Enter-to-search, recent queries, and result grouping by type.
20. **History/Bookmarks**: merge into one "Library" destination with tabs (Saved / History), shared
    selection mode, swipe-to-delete, and undo.
21. Delete or fold: `TopicHubPage` (into channel page), `ArticleWebViewPage` (into an action on
    article detail), `SourceInitScreen` (into an inline channel state), `TrendPage` (into the empty
    state of Forum), `LoginWebView`+`LoginScreen`+`ManualLoginDialog` (one auth flow with steps).

### P3 — Composer

22. New composer: bottom-docked for replies, full-screen for new threads; persistent send in the IME
    bar; title + body with visible labels (no hidden "+" options); formatting toolbar (quote, bold,
    link, spoiler, image, emoticon, dice for Tieba); attachment strip with multi-image; draft state
    with explicit "saved at" + discard confirm; character count; mention/quote chips.
23. Unified `AuthFlow` and `PostTarget` contracts so composer, reply, quote and draft resume share
    one code path (today `PostPage` carries 6 nullable params, `PostPage.kt:65-73`).

### P4 — Media

24. Image viewer v2: shared-element open/close, double-tap zoom, swipe-down dismiss, caption/source
    row, save/share sheet, multi-image pager with thumbnails, desktop arrow keys + `Esc`.
25. Image grid v2: aspect-ratio-aware single image (no fixed 280dp, `ForumImageGrid.kt:55-72`),
    consistent 2/3/4/9 layouts, "+N" overflow, progressive loading with a blurhash/thumbnail, and
    long-press → save sheet.
26. Avatar/emoji/attachment loading: one `AsyncImage` wrapper with placeholder, error, and cache
    policy (today `NetworkImage`, `ForumImage`, `ZoomAsyncImage`, `ThumbnailMemoryCacheStateImage`
    are four paths).

### P5 — Tests and guardrails

27. Keep reducer/state-holder tests (they are the safety net for the port). Add **screenshot tests**
    per screen at 3 widths × 2 themes; today only one page has a rasterization gate
    (`BookmarkScreenshotSmokeTest.kt:38`) and it only asserts "not a flat fill". Note that
    `PageTestHost` (`composeApp/src/jvmTest/.../feature/PageUiTestSupport.kt:39-50`) never wraps the
    page in `ThreadAdaptiveWindow`, so every smoke test runs against the default
    `LocalThreadWindowInfo` (Expanded/800dp) with `reducedMotion = true` — Compact layouts and all
    motion paths are untested.
28. Add token lint (no raw `NN.dp` in feature modules, no `Color(0x` outside theme, no `alpha = 0.xx`
    literals outside foundation), string-key lint (no new `s_` keys), and a "no second Scaffold"
    lint.
29. Add interaction tests for: destination switching preserves stacks; back exits selection modes;
    IME send; `Esc` closes topmost modal only; command palette keyboard loop; image viewer gestures.
30. Delete the 21 `*PageSmokeTest.kt` "does it compose" tests as their scope is replaced by
    screenshot + interaction tests; keep the reducer/holder tests.

### Delete / merge summary

| Remove | Reason |
| --- | --- |
| `theme/Dimens.kt`, `ThreadSemanticColors`, `ThreadUiPreferences.sectionSpacing/itemSpacing` | duplicate token systems |
| `widgets/SaniouButton.kt`, `SaniouTextButton` | duplicate buttons (29 call sites) |
| `widgets/CommandSurface.kt` (`ThreadCommandBar`, legacy `ThreadFilterBar`, `ThreadSearchField`) | superseded APIs, 1 consumer |
| `widgets/ReliabilityStates.kt` (`DefaultError`, `ThreadStatusBanner`, `ThreadLoadingState`) | superseded by `ThreadStateHost` |
| `state/UiStateWrapper.kt`, `state/PagingStateLayout.kt`, `StateLayout` | three state models |
| `widgets/ModernLayout.kt` (`ContextHero`, `ModernEmptyState`, `PageHeader`, `SidebarHeader`, `SectionLabel`) | hero/card vocabulary |
| `feature-forum/.../topichub/TopicHubPage.kt` | one caller (Trend) |
| `feature-reader/.../ArticleWebViewPage.kt` | fold into article actions |
| `feature-forum/.../init/SourceInitScreen.kt` | fold into channel empty state |
| `feature-forum/.../trend/TrendPage.kt` | fold into Forum empty state / discovery |
| `INBOX` **or** `ACTIVITY` destination (keep one) | overlapping concepts |
| `HISTORY` destination | fold into Library/Bookmarks |
| `core-ui/src/jvmMain/.../main.kt`, `core-ui/src/{wasmJs,js}Main` stubs | dead scaffolding |

**Merge, don't delete:** `OPERATIONS` into Activity (as a "Source health" filter);
`UserPage` account list into Settings → Account (keep `UserDetailPage`).

---

## Appendix A — Verification log

Commands used (all read-only):

```
find . -name "*.kt" -not -path "*/build/*" | wc -l                     # 1474
find core-ui composeApp feature-{forum,feed,reader} -path "*src/commonMain*" -name "*.kt" | wc -l   # 370
cat <those files> | wc -l                                              # 43561
grep -rho "@Composable" ... | wc -l                                    # 427
grep -rnE "(class|object) [A-Za-z]+.*: Screen *\{" ...            # 14 one-line decls
find ... -name "*.kt" -exec grep -l ") : Screen {"                     # 26 files declare Screen impls
grep -c "<string name=" values/strings.xml (5 modules)                 # 908 total, 529 hashed
grep -rn "Icons.Default\." ... | wc -l                                 # 253 (vs 32 outlined)
grep -rn "BackHandler" ...                                             # 0
grep -rn "swipeable|SwipeToDismiss" ...                                # 0
grep -rn "draggable" ...                                               # 1 file (UserComponents.kt:83)
grep -rn "Dimens\." ...                                                # 125
grep -rn "MaterialTheme.spacing" ...                                   # 127
grep -rhoE "[0-9]+\.dp" ...                                            # 667 total; 87 in theme+foundation
grep -rhoE "alpha = 0\.[0-9]+f" ... | sort -u | wc -l                  # 25 distinct
```

Contrast ratios computed from `theme/Color.kt` hex values (WCAG relative luminance).

**App run attempt.** The packaged desktop build
(`composeApp/build/compose/binaries/main-release/app/ai.saniou.thread/bin/ai.saniou.thread`) was
launched on the session's X display (`:0`). It started, performed network work and rendered one frame
of the Activity Center (nav rail with labels, hero, four KPI cards, search field, chip row, one task
card) — which matches the code reading of `ActivityCenterPage.kt:145-182`. The window stopped
repainting afterwards (all later captures were byte-identical) and `xdotool windowsize` was ignored,
so **no interaction-level or per-breakpoint verification was possible in this environment**. Every
layout/behaviour claim in this document is therefore derived from source, not from a live walkthrough.
Screenshots were not committed (they contained live account data).

## Appendix B — Open questions for the rewrite decision

1. Which platform is primary? The current code is phone-shaped with desktop ambitions; Directions A
   and B are mutually exclusive on effort allocation.
2. Is multi-source (Tieba + Discourse + RSS + social) the product's identity, or is Tieba the product
   and the rest integrations? Direction C only pays off in the first case.
3. Is the "operations/health" surface a user feature or a developer tool? If it is a tool, it should
   leave the rail and move into Settings → Diagnostics (and `AppShortcutHost` can expose dev keys).
4. Can the hash-named strings be regenerated from source automatically (they look generated)? If yes,
   a one-time re-keying script makes P0.6 much cheaper.
5. Is there an Android QA device/test matrix for the compact breakpoint? Nothing in the repo verifies
   Compact layout: `PageTestHost` never provides `ThreadAdaptiveWindow`, so smoke tests always run at
   the default Expanded classification.
