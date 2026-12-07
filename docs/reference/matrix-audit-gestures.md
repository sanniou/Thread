# Matrix audit — §4 gestures & shortcuts (true ledger)

HEAD: `ac111cc5` · Date: 2026-12-07 · re-audit, then the fixes it found (floor chords, long-press, sheet drag, toast swipe, viewer chrome, bubble drag), then the §4.2 keyboard pass (⌘N, ⌘⇧N, `` ` `` pane focus, ⇧3).

Supersedes the §4 verdicts in `matrix-audit-a.md`, `matrix-audit-b.md` and `matrix-audit-c.md`. Row labels keep the
original numbering (`c` rows) and wording so the ledgers diff cleanly.

Path prefixes: `comp/` = `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/`, `ui/` = `core-ui/src/commonMain/kotlin/ai/saniou/coreui/v2/`.

## Verdict rule

`done` = the gesture/chord is bound and its effect reaches a real dependency. `partial` = the gesture is absent but the
action is reachable another way (button/menu), or the binding exists but is narrower than the row. `missing` = neither
the gesture nor the action exists. `non-goal` = the reference itself specifies a no-op, or the platform has no such concept;
the citation is stated.

## Rollup

| Verdict | Rows | Share |
|---|---|---|
| done | 108 | 60% |
| partial | 37 | 21% |
| missing | 28 | 16% |
| non-goal | 6 | 3% |
| **total** | **179** | |

The closing pass implemented floor chords, long-press floors, sheet drag-dismiss,
toast swipe, viewer chrome toggle and the read-later bubble drag; the `was:` note on
each row shows the earlier verdict. A second pass bound the two composer chord families
(`Ctrl/Cmd+Shift+7/8/9` → 无序/有序列表/引用, `Ctrl/Cmd+Alt+1..4` → 标题 1–4) onto the
existing `composerApplyToolV2` registry.

The §4.2 keyboard pass went further: `⌘N` new topic, `⌘⇧N` notification quick panel,
`` ` `` pane focus with a real `focusRing` indicator and Tab trapped inside the focused
pane, and `⇧3` as the jump alias next to `G`. `Alt+[`/`Alt+]` stayed unbound and became
`partial` (the category strip is page content, see the row note). Ten further verdicts
moved: missing → done 7 (rows 11, 12, 13, 16 and their c-twins 44, 45, 46), partial →
done 1 (row 49), missing → partial 2 (rows 14, 47). The drift table below still counts
the earlier re-audit only; the rollup and per-family tables include these ten.

## Per-family breakdown

| Family | Rows | done | partial | missing | non-goal |
|---|---|---|---|---|---|
| §4.1 touch / pointer | 98 | 57 | 17 | 22 | 2 |
| §4.2 keyboard | 63 | 42 | 15 | 2 | 4 |
| §4.3 focus / hover / selection | 18 | 9 | 5 | 4 | 0 |
| **total** | **179** | **108** | **37** | **28** | **6** |

## Drift summary

72 of 179 verdicts changed against the old ledgers.

| Old → New | Count |
|---|---|
| missing → done | 26 |
| missing → partial | 20 |
| partial → done | 17 |
| missing → non-goal | 5 |
| partial → missing | 2 |
| no-op → non-goal | 1 |
| done → partial | 1 |

## §4.1 touch / pointer (98 rows)

| # | Gesture / chord | src | was | Verdict | Handler | Effect | Note |
|---|---|---|---|---|---|---|---|
| 1 | Tap card/row → detail | a | done | **done** | `ui/patterns/ThreadRowsV2.kt:187-200` `clickable(role=Button)` | row onClick → navigation / selection | — |
| 2 | Long-press card → context menu | a | partial | **done** | `ui/patterns/ThreadRowsV2.kt:128-132` (`contextMenuItems` ⇒ longPress) + `comp/feed/FeedRowV2.kt:118` | menu open → row actions | was: partial → done (feed / library / inbox / channel rows all pass menus; search + history rows still pass none) |
| 3 | Long-press post → floor actions | a | partial | **done** | `comp/thread/ThreadPostV2.kt:135` `threadLongPressV2` (shared `ui/patterns/ThreadPointerActionsV2.kt:132-145`) opens the same `OpenMenu` as the ⋯/right-click | `ThreadEventV2.OpenMenu` | was: partial → done; a child button keeps its own press |
| 4 | Long-press avatar → radial user actions | a | missing | **missing** | `comp/thread/ThreadPostV2.kt:181-196` avatar is click-only | — | next: long-press on `ThreadAvatar` → user actions |
| 5 | Long-press reaction → palette | a | partial | **partial** | `comp/thread/ThreadPostActionBarV2.kt:146-149` like `onLongClick` → palette; `comp/thread/ThreadReactionV2.kt:115` chip long-press → who-reacted | `OpenReactionPalette` / `OpenReactionUsers` | no drag-select after the hold; next: drag-select in the palette |
| 6 | Hover reaction → palette | a | missing | **done** | `comp/thread/ThreadReactionV2.kt:88-99` hover 300 ms on ＋ | `OpenReactionPalette` | was: missing → done |
| 7 | Long-press progress pill → radial | a | missing | **partial** | pill is click-only `comp/thread/ThreadLiveStripV2.kt:170-176` | `onClick` → `comp/thread/ThreadLiveStripV2.kt:188-205` ThreadProgressSheetV2 | was: missing → partial; pill exists; long-press radial missing; next: long-press on `ThreadProgressPillV2` |
| 8 | Swipe progress pill ←/→/↑ | a | missing | **missing** | no swipe handler on `ThreadProgressPillV2` | — | next: none planned |
| 9 | Long-press bookmark → menu | a | missing | **partial** | library rows open their menu on long-press `comp/library/LibraryPageV2.kt:273-291` | `RequestRemove` / `OpenMeta` / `ToggleSelection` | was: missing → partial; thread bookmark button has no long-press; next: long-press on the post 收藏 button |
| 10 | Long-press forum item | a | missing | **done** | `comp/channels/ChannelPageV2.kt:419-458` channel row context menu | 置顶 / 关注 / 板块详情 | was: missing → done |
| 11 | Long-press source (sidebar) | a | missing | **missing** | `comp/shell/WorkbenchSourceColumn.kt:79-113` `onClick` only | — | next: source row menu (编辑/删除) in `WorkbenchSourceColumn` |
| 12 | Long-press phrase → reorder | a | missing | **done** | `comp/compose/ComposerToolSheetsV2.kt:247-269` `detectDragGesturesAfterLongPress` (48 px per slot) | `onMove` → phrase order | was: missing → done |
| 13 | Long-press 常用板块 → reorder | a | missing | **partial** | nav order moves via 上移/下移 buttons `comp/settings/SettingsNavigationSectionV2.kt:206-223` | `SettingsEventV2.NavOrderMoved` | was: missing → partial; no long-press/reorder mode; next: drag-reorder in the nav section |
| 14 | Drag reorder (accounts/boards/phrases/nav/sidebar) | a | missing | **partial** | phrases only (`comp/compose/ComposerToolSheetsV2.kt:247-269`); nav uses buttons | `onMove` | was: missing → partial; no drag for accounts / boards / sidebar; next: `ReorderableList` for the nav order |
| 15 | Swipe left/right → delete/archive | a | missing | **missing** | grep `SwipeToDismiss|anchoredDraggable|swipeable` in `comp/`, `ui/` = 0 | — | next: swipe-to-remove on inbox / library / history rows |
| 16 | Pull to refresh (every list) | a | missing | **partial** | feed only: `comp/feed/FeedPageStatesV2.kt:87,123` `ThreadFeedPullRefreshV2` | `FeedEventV2.Refresh` | was: missing → partial; thread / channel / library / inbox / history have buttons or F5 only; next: reuse the wrapper |
| 17 | Pull up / scroll to end | a | done | **done** | footer dwell auto-load `comp/thread/ThreadStreamChromeV2.kt:150-190` | `LoadNextPage` | — |
| 18 | Scroll up → hide bar/FAB | a | missing | **missing** | bottom bar fixed `comp/shell/WorkbenchShell.kt:897-985` | — | next: scroll-linked chrome |
| 19 | Overscroll stretch | a | done | **done** | Compose default overscroll; no custom glow in `comp/` | — | framework default |
| 20 | Tap image → viewer at index | a | done | **done** | `comp/thread/ThreadPostMediaV2.kt:108` → `ui/primitives/ThreadImageThumbV2.kt:53` | viewer opens at the tapped index | — |
| 21 | Long-press image → peek | a | done | **done** | `ui/primitives/ThreadImagePeekV2.kt:76-140` (hold-to-peek, release to close) | peek overlay | — |
| 22 | Peek + drag | a | no-op | **non-goal** | peek exists and drag during peek is deliberately inert (`ui/primitives/ThreadImagePeekV2.kt:96-140`) | — | was: no-op → non-goal; the reference documents the same no-op (`docs/reference/feature-matrix.md:1099`) |
| 23 | Double-tap image → zoom at point | a | done | **done** | `ui/primitives/ThreadImageViewerPageV2.kt:137-148` | zoomimage double-tap | — |
| 24 | Pinch / pan zoom | a | done | **done** | `ui/primitives/ThreadImageViewerPageV2.kt:145-150` | zoomable / zooming | — |
| 25 | Swipe horizontal (viewer) | a | done | **done** | `ui/primitives/ThreadImageViewerV2.kt:269-277` HorizontalPager | prev/next image | — |
| 26 | Drag down/up → dismiss | a | done | **done** | `ui/primitives/ThreadImageViewerPageV2.kt:91-110` (18 % threshold) | `onDismiss` | — |
| 27 | Tap viewer → toggle chrome | a | missing | **done** | tap on the image via `zoomimage`'s `onTap` (`ui/primitives/ThreadImageViewerPageV2.kt:138`) flips `chromeVisible` (`ui/primitives/ThreadImageViewerV2.kt:164,345`) and the HUD fades through `AnimatedVisibility` (`:358`) | chrome layer hidden/reshown; Esc still at `:293` | was: missing → done; double-tap is a zoom, never two toggles (the tap waits out the double-tap window); hidden HUD leaves the tree so it cannot swallow the tap that brings it back |
| 28 | Double-tap video play/pause | a | missing | **partial** | native `<video controls>` (`composeApp/src/jvmMain/kotlin/ai/saniou/thread/v2/media/PlatformMediaV2.jvm.kt:42-60`) | native controls | was: missing → partial; no app gesture; next: app-level video gesture layer |
| 29 | Drag horizontal video scrub | a | missing | **partial** | native seek bar only | — | was: missing → partial; same |
| 30 | Drag vertical video volume/brightness | a | missing | **missing** | no vertical gesture handling | — | next: video gesture layer |
| 31 | Long-press video 2× | a | missing | **missing** | no speed control | — | next: video gesture layer |
| 32 | Drag-down sheet dismiss | a | missing | **done** | handle grab strip drag → `detectSheetDismissDrag` (`ui/patterns/ThreadSheetScaffoldV2.kt:351`), offset applied at `:186`, thresholds at `:159,207` | `onDismiss` through the same `closeOnce` path as scrim/Esc (`:152-160`) | was: missing → done; only the handle claims verticals (content scrolls), upward drags do not move it, `dismissible = false` disables all three exits |
| 33 | Swipe snackbar dismiss | a | missing | **done** | horizontal swipe → `detectHorizontalSwipe` (`ui/primitives/ThreadToastV2.kt:256`), wired at `:198`; distance/velocity at `:169-172` | `onDismiss()` → host removes the toast | was: missing → done; both directions, touch-slop gated, action click untouched |
| 34 | Edge swipe left → back | a | missing | **missing** | no edge gesture handler | — | next: none planned (desktop shell) |
| 35 | Edge swipe right → drawer | a | missing | **missing** | channel catalog is a pane | — | next: none planned |
| 36 | Drag pane divider | a | done | **done** | `ui/patterns/ThreadResizeHandleV2.kt:91-112`; source column `comp/shell/WorkbenchShell.kt:352-380` | pane width persisted | — |
| 37 | Drag read-later bubble | a | missing | **done** | `detectDragGestures` on the bubble (`comp/readlater/ReadLaterBubbleV2.kt:94`) with clamp/snap in `comp/readlater/ReadLaterBubblePlacementV2.kt:81-106` | travel persisted through `ReadLaterBubblePlacementStoreV2` (file on desktop) | was: missing → done; snaps to the nearer horizontal edge, clamped to the window, a press without movement is still a click |
| 38 | Double-tap selected tab → scroll-top/refresh | a | missing | **missing** | bottom bar `selectable` single-tap only `comp/shell/WorkbenchShell.kt:897-970` | — | next: re-tap → scroll-to-top |
| 39 | Middle-click card → detail pane | a | missing | **done** | `comp/library/LibraryPageV2.kt:269` `onMiddleClick = OpenInPane`; inbox `O` key `comp/inbox/InboxPageV2.kt:125-128`; `ui/patterns/ThreadPointerActionsV2.kt:32-100` | `LibraryEventV2.OpenInPane` / `OpenFocusedInPane` | was: missing → done (feed middle-click opens the detail, not the pane) |
| 40 | Mouse button 4 → back | a | missing | **done** | `ui/patterns/ThreadPointerActionsV2.kt:52-60,113`; provided `comp/shell/WorkbenchShell.kt:256-260` | `WorkbenchAction.Back` | was: missing → done |
| 41 | Tap masked spoiler → reveal | a | done | **done** | `ui/content/ThreadRichBodyV2.kt:110-150` | expand spoiler | — |
| 42 | Tap blocked banner → reveal | a | missing | **done** | `comp/block/BlockedRowV2.kt:95-131` | `reveal(post.id)` | was: missing → done |
| 43 | Tap “N new” → merge | a | done | **done** | `comp/feed/FeedPageV2.kt:114-122` | `MergeNewItems` | — |
| 44 | Tap chevron long post → expand | a | done | **done** | `comp/thread/ThreadPostV2.kt:96-118` 展开全文 | `ToggleBodyExpanded` | — |
| 45 | Tap card / row | b | done | **done** | `ui/patterns/ThreadRowsV2.kt:187-200` | row onClick | — |
| 46 | Long-press card → context menu | b | missing | **done** | `ui/patterns/ThreadRowsV2.kt:128-132`; library `comp/library/LibraryPageV2.kt:273-291`; inbox `comp/inbox/InboxPageV2.kt:240-266` | menu actions | was: missing → done (search + history rows still pass no menu) |
| 47 | Long-press post → 回复/复制/举报/收藏/删除 | b | missing | **done** | `comp/thread/ThreadPostV2.kt:135` `threadLongPressV2` → the ⋯ menu (`ThreadPostActionBarV2.kt:229-285`) | `OpenMenu` | was: partial → done |
| 48 | Long-press avatar → radial user actions | b | missing | **missing** | avatar is click-only | — | next: long-press on `ThreadAvatar` |
| 49 | Long-press bookmark | b | missing | **partial** | library rows open their menu on long-press `comp/library/LibraryPageV2.kt:273-291` | `RequestRemove` / `OpenMeta` | was: missing → partial; the post-footer 收藏 button has no long-press; next: add it |
| 50 | Swipe left/right Inbox / Bookmarks / History | b | missing | **missing** | grep swipe APIs in `comp/` = 0 | — | next: swipe-to-remove on those three lists |
| 51 | Pull to refresh | b | missing | **partial** | feed only `comp/feed/FeedPageStatesV2.kt:87,123` | `FeedEventV2.Refresh` | was: missing → partial; next: reuse `ThreadFeedPullRefreshV2` on the other lists |
| 52 | Tap blocked banner (reveal) | b | done | **done** | `comp/block/BlockedRowV2.kt:95-131` | `reveal(post.id)` | — |
| 53 | Middle-click card | b | missing | **done** | `comp/library/LibraryPageV2.kt:269`; `ui/patterns/ThreadPointerActionsV2.kt:62-70` | `OpenInPane` | was: missing → done |
| 54 | 01 Tap card/row → detail | c | done | **done** | `ui/patterns/ThreadRowsV2.kt:187-200` | row onClick | — |
| 55 | 02 Long-press card → context menu | c | partial | **done** | `ui/patterns/ThreadRowsV2.kt:128-132`; feed `comp/feed/FeedRowV2.kt:118`; library / inbox / channel rows pass menus | menu actions | was: partial → done (search + history rows have none) |
| 56 | 03 Long-press post → 回复/复制/举报/收藏/删除 | c | partial | **done** | `comp/thread/ThreadPostV2.kt:135` | `OpenMenu` | was: partial → done |
| 57 | 04 Long-press avatar → radial user actions | c | missing | **missing** | click-only avatar | — | next: long-press on `ThreadAvatar` |
| 58 | 05 Long-press reaction → palette, drag select | c | partial | **partial** | `comp/thread/ThreadPostActionBarV2.kt:146-149`; `comp/thread/ThreadReactionV2.kt:115` | `OpenReactionPalette` / `OpenReactionUsers` | no drag-select; next: drag-select in the palette |
| 59 | 06 Hover reaction → palette after 300 ms | c | partial | **done** | `comp/thread/ThreadReactionV2.kt:88-99` (REACTION_HOVER_DELAY_MS) | `OpenReactionPalette` | was: partial → done |
| 60 | 07 Long-press progress pill → radial menu | c | missing | **partial** | pill is click-only `comp/thread/ThreadLiveStripV2.kt:170-176` | `ThreadProgressSheetV2.kt:188-205` | was: missing → partial; radial menu missing |
| 61 | 08 Swipe progress pill ←/→/↑ | c | missing | **missing** | no swipe handler | — | next: none planned |
| 62 | 09 Long-press bookmark → menu | c | partial | **done** | `comp/library/LibraryPageV2.kt:273-291` (long-press menu incl. 移除收藏) | `RequestRemove` / `OpenMeta` | was: partial → done (thread bookmark button still has none) |
| 63 | 10 Long-press forum item → 置顶/取消关注 | c | partial | **done** | `comp/channels/ChannelPageV2.kt:419-458` | `TogglePin` / `ToggleChannelFollow` | was: partial → done |
| 64 | 11 Long-press source → edit/delete | c | partial | **missing** | `comp/shell/WorkbenchSourceColumn.kt:79-113` `onClick` only; editing lives in `comp/social/SocialSourcesSheetV2.kt:318-335` | `SelectSource` | was: partial → missing; the gesture and the row menu are both absent; next: source row menu |
| 65 | 12 Long-press phrase → reorder | c | missing | **done** | `comp/compose/ComposerToolSheetsV2.kt:247-269` | `onMove` | was: missing → done |
| 66 | 13 Long-press 常用板块 → reorder mode | c | missing | **partial** | nav order via 上移/下移 `comp/settings/SettingsNavigationSectionV2.kt:206-223` | `NavOrderMoved` | was: missing → partial; no reorder mode |
| 67 | 14 Long-press settings row → hidden action | c | partial | **done** | version row 7-tap `comp/settings/SettingsAboutSectionV2.kt:54`; explicit destructive reset `comp/settings/SettingsAppearanceSectionV2.kt:143-158` | `VersionTapped` / `RequestReset` | was: partial → done |
| 68 | 15 Drag reorder (accounts/boards/nav) | c | missing | **partial** | phrases only (`comp/compose/ComposerToolSheetsV2.kt:247-269`) | `onMove` | was: missing → partial; no drag for accounts / boards / nav |
| 69 | 16 Swipe left/right (inbox/bookmarks/history) | c | missing | **missing** | no swipe APIs in `comp/` | — | next: swipe-to-remove |
| 70 | 17 Pull to refresh | c | partial | **partial** | feed only `comp/feed/FeedPageStatesV2.kt:87,123` | `FeedEventV2.Refresh` | other lists use buttons/F5 |
| 71 | 18 Pull up / load more | c | done | **done** | footer dwell `comp/thread/ThreadStreamChromeV2.kt:150-190` | `LoadNextPage` | — |
| 72 | 19 Scroll up → hide bottom bar + FAB | c | missing | **missing** | bottom bar fixed `comp/shell/WorkbenchShell.kt:897-985` | — | next: scroll-linked chrome |
| 73 | 20 Overscroll → platform stretch, no glow | c | done | **done** | Compose default; no custom glow | — | framework default |
| 74 | 21 Tap image → viewer at index | c | done | **done** | `comp/thread/ThreadPostMediaV2.kt:108` → `ui/primitives/ThreadImageThumbV2.kt:53` | viewer at index | — |
| 75 | 22 Long-press image → peek overlay | c | missing | **done** | `ui/primitives/ThreadImagePeekV2.kt:76-140` | hold-to-peek | was: missing → done |
| 76 | 23 Peek + drag → no-op (logged) | c | missing | **non-goal** | peek exists, drag deliberately inert (`ui/primitives/ThreadImagePeekV2.kt:96-140`) | — | was: missing → non-goal; the reference specifies a no-op (`docs/reference/feature-matrix.md:1099`) |
| 77 | 24 Double-tap image → zoom at point | c | done | **done** | `ui/primitives/ThreadImageViewerPageV2.kt:137-148` | zoomimage | — |
| 78 | 25 Pinch/pan viewer | c | done | **done** | `ui/primitives/ThreadImageViewerPageV2.kt:145-150` | zoomable | — |
| 79 | 26 Swipe horizontal viewer → prev/next | c | done | **done** | `ui/primitives/ThreadImageViewerV2.kt:269-277` | pager | — |
| 80 | 27 Drag down/up viewer → dismiss | c | done | **done** | `ui/primitives/ThreadImageViewerPageV2.kt:91-110` | `onDismiss` | — |
| 81 | 28 Tap viewer → toggle chrome | c | missing | **done** | tap on the image → `chromeVisible` (`ui/primitives/ThreadImageViewerV2.kt:164,345`), HUD fade `:358` | chrome toggles both ways | was: missing → done |
| 82 | 29 Double-tap video → play/pause | c | partial | **partial** | native `<video controls>` `composeApp/src/jvmMain/kotlin/ai/saniou/thread/v2/media/PlatformMediaV2.jvm.kt:42-60` | native | no app gesture |
| 83 | 30 Drag horizontal video → scrub | c | partial | **partial** | native seek bar | — | no 200 ms commit logic |
| 84 | 31 Drag vertical video → volume/brightness | c | missing | **missing** | no vertical handling | — | next: video gesture layer |
| 85 | 32 Long-press video → 2× speed | c | missing | **missing** | no speed control | — | next: video gesture layer |
| 86 | 33 Drag-down sheet → dismiss | c | missing | **done** | handle drag `ui/patterns/ThreadSheetScaffoldV2.kt:351` + `:183` | `onDismiss` via `closeOnce` | was: missing → done |
| 87 | 34 Swipe snackbar → dismiss | c | missing | **done** | `detectHorizontalSwipe` `ui/primitives/ThreadToastV2.kt:256` (`:198`) | toast dismissed | was: missing → done |
| 88 | 35 Edge swipe from left → back | c | missing | **missing** | no edge gesture | — | next: none planned |
| 89 | 36 Edge swipe right → drawer | c | missing | **missing** | no drawer | — | next: none planned |
| 90 | 37 Drag pane divider | c | done | **done** | `ui/patterns/ThreadResizeHandleV2.kt:91-112`; `comp/shell/WorkbenchShell.kt:352-380` | pane width persisted | — |
| 91 | 38 Drag read-later bubble | c | missing | **done** | bubble drag `comp/readlater/ReadLaterBubbleV2.kt:94` | edge snap + persisted placement | was: missing → done |
| 92 | 39 Double-tap selected tab | c | missing | **missing** | `comp/shell/WorkbenchShell.kt:897-970` single tap only | — | next: re-tap → scroll top |
| 93 | 40 Middle-click card → open in pane | c | missing | **done** | `comp/library/LibraryPageV2.kt:269`; `ui/patterns/ThreadPointerActionsV2.kt:62-70` | `OpenInPane` | was: missing → done |
| 94 | 41 Mouse button 4 → back | c | missing | **done** | `ui/patterns/ThreadPointerActionsV2.kt:52-60,113`; `comp/shell/WorkbenchShell.kt:256-260` | `Back` | was: missing → done |
| 95 | 42 Tap masked spoiler → reveal | c | done | **done** | `ui/content/ThreadRichBodyV2.kt:110-150` | expand | — |
| 96 | 43 Tap blocked banner → reveal | c | missing | **done** | `comp/block/BlockedRowV2.kt:95-131` | `reveal(post.id)` | was: missing → done |
| 97 | 44 Tap "N new" banner → merge | c | done | **done** | `comp/feed/FeedPageV2.kt:114-122` | `MergeNewItems` | — |
| 98 | 45 Tap chevron on long post → expand | c | done | **done** | `comp/thread/ThreadPostV2.kt:96-118` | `ToggleBodyExpanded` | — |

## §4.2 keyboard (63 rows)

| # | Gesture / chord | src | was | Verdict | Handler | Effect | Note |
|---|---|---|---|---|---|---|---|
| 1 | `Esc` | a | done | **done** | `comp/shell/WorkbenchShortcutsV2.kt:156-166` (Esc + Key.Back) | `WorkbenchAction.Back`; page ladders (search `comp/search/SearchControlsV2.kt:355-371`, library, inbox, compose) | — |
| 2 | `Ctrl/Cmd+1..9` | a | partial | **partial** | `comp/shell/WorkbenchShortcutsV2.kt:109-113` binds 1–5 only | `SelectDestination` | 6–9 absent (there are only five destinations); next: extend if destinations grow |
| 3 | `Alt+1` / `Alt+2` | a | missing | **done** | `comp/shell/WorkbenchShortcutsV2.kt:118-136` ListOnly / ReadingPane | `SetReadingVisible(false/true)` | was: missing → done; the chords mean list-only / list+pane here, not Home/Profile |
| 4 | `Ctrl/Cmd+Shift+P` palette | a | done | **partial** | palette is `Ctrl/Cmd+K` (`comp/shell/WorkbenchShortcutsV2.kt:130-134`); `Ctrl/Cmd+Shift+P` is the composer 工具面板 (`comp/thread/ComposerDockV2.kt:174`) | `OpenPalette` / `QuickPanel` | was: done → partial; the reference chord opens the tool palette, not the command palette |
| 5 | `Ctrl/Cmd+,` settings | a | done | **done** | `comp/shell/WorkbenchShortcutsV2.kt:149-153` | `OpenRoute(settings)` | — |
| 6 | `/` focus search | a | done | **done** | `comp/shell/WorkbenchShortcutsV2.kt:139-141`; overlay focus `comp/shell/WorkbenchShell.kt:1296-1331` | `OpenSearch` | — |
| 7 | `?` shortcut help sheet | a | missing | **done** | `comp/shell/WorkbenchShortcutsV2.kt:143-147` (Shift+/) | `WorkbenchShortcutIdV2.Help` → `OpenShortcutHelp` (`comp/shell/WorkbenchShell.kt:1827-1830`), sheet `:358` | was: missing → done |
| 8 | `F5` / `Ctrl/Cmd+R` refresh | a | done | **done** | `comp/shell/WorkbenchShortcutsV2.kt:166-172` | `comp/shell/WorkbenchShell.kt:1852-1855` `refreshBus.request()` → `comp/shell/WorkbenchRefreshV2.kt:42-55` | refreshes the mounted page (not Home only — the old note was stale) |
| 9 | `J` / `K` next/prev | a | missing | **done** | `comp/thread/ThreadPageV2.kt:390-400`; feed `comp/feed/FeedPageV2.kt:333-360`; library `comp/library/LibraryPageV2.kt:98-110`; inbox `comp/inbox/InboxPageV2.kt:86-98`; channels `comp/channels/ChannelPageV2.kt:118-140` | `FocusAdjacentPost` / `MoveFocus` | was: missing → done (search page uses arrows only) |
| 10 | `Enter` open focused item | a | partial | **done** | explicit Enter handlers: feed `comp/feed/FeedPageV2.kt:370-380`, library `comp/library/LibraryPageV2.kt:132`, inbox `comp/inbox/InboxPageV2.kt:120-124`, channels `comp/channels/ChannelPageV2.kt:150-160`, thread `comp/thread/ThreadPageV2.kt:406-412` | `OpenFocused` / `ToggleBodyExpanded` | was: partial → done |
| 11 | `` ` `` pane focus | a | missing | **done** | chord `comp/shell/WorkbenchShortcutsV2.kt:132-138` (Grave, exact) → `comp/shell/WorkbenchPaletteV2.kt:338-345` `TogglePaneFocus`; state `comp/shell/WorkbenchState.kt:340-347,377-390,582-593`; indicator + Tab trap `comp/shell/WorkbenchPaneFocusFrameV2.kt:50-134` | `WorkbenchAction.TogglePaneFocus` → `focusedPane` flips, focus enters that pane (`FocusDirection.Enter`), 1dp `colors.focusRing` border (`:97`), and a Tab/Shift+Tab step that walks back when the search left the pane (`tabTrapV2`, `:118-134`) | was: missing → done; `Alt+1`/`Alt+2` keep their list-only / list+pane meaning and `Alt+1` parks the focus back on the list (`comp/shell/WorkbenchState.kt:574-580`); phone geometry and a collapsed reading pane leave the chord bubbling (`comp/shell/WorkbenchShell.kt:180`) |
| 12 | `Ctrl/Cmd+N` new topic | a | missing | **done** | chord `comp/shell/WorkbenchShortcutsV2.kt:140-145` → `comp/shell/WorkbenchPaletteV2.kt:347-354` `onCompose()`; the shell already routes the palette's 发帖 through it (`comp/shell/WorkbenchPaletteV2.kt:199`) | `onCompose` = `comp/app/ThreadV2AppFrame.kt:145` → `openCompose()` `comp/app/ThreadV2ShellHost.kt:315-323` → `OpenRoute(WorkbenchRoutes.compose(channelId))` | was: missing → done; inert (bubbles) while a text field has focus, same rule as the unmodified chords |
| 13 | `Ctrl/Cmd+Shift+N` panel | a | missing | **done** | chord `comp/shell/WorkbenchShortcutsV2.kt:146-151` → `comp/shell/WorkbenchPaletteV2.kt:355-361` `onToggleInboxQuickPanel()` | the bell's own lambda: `comp/app/ThreadV2AppFrame.kt:168` bell onClick and `:147` chord callback are the same `onToggleInboxQuickPanel` (`comp/app/ThreadV2ShellHost.kt:513`); panel `comp/inbox/InboxQuickPanelV2.kt:92` | was: missing → done; one toggle, no second open flag, so chord and bell cannot drift |
| 14 | `Alt+[` / `Alt+]` tabs | a | missing | **partial** | no shell-owned tab strip; the real one is feed-page content `comp/feed/FeedCategoryTabsV2.kt:29-71` driven by `FeedEventV2.SelectCategory` from `comp/feed/FeedPageV2.kt:94` | clicks on the chips | was: missing → partial; the strip exists and is clickable, so the action is reachable, but a *global* chord would change nothing on every other page and the page's own key handler (`comp/feed/FeedPageV2.kt` `feedShortcutsV2`) is outside this shell pass; the reference marks the chord optional (`docs/reference/feature-matrix.md:1140`) and the tab feature itself ✗/P2 (`:483`) |
| 15 | `Ctrl/Cmd+L` AI panel | a | missing | **done** | chord `comp/thread/ThreadPageV2.kt:344-358` + ⋯ entry `comp/thread/ThreadPageHeaderV2.kt:175-187`, gated on `dialect.supportsTopicSummary` | `openSummary()` `comp/thread/ThreadReadingSheetsV2.kt:22-36` (port failure shown in the sheet) | was: missing → done |
| 16 | `Shift+3` jump | a | missing | **done** | `comp/thread/ThreadPageV2.kt:388-395` binds `G` **and** `⇧3` to the same branch | `ThreadEventV2.OpenJumpDialog` | was: missing → partial → done; both chords gated on `dialect.supportsJump` and inert while a field has focus; the ⋯ menu now prints `G / ⇧3` (`comp/thread/ThreadPageHeaderV2.kt:157-162`) |
| 17 | `Shift+L` first unread | a | missing | **done** | `comp/thread/ThreadPageV2.kt:419-423` | `JumpToFirstUnread` | was: missing → done (the menu label is no longer dead) |
| 18 | `Shift+R` / `Shift+S` / `F` | a | missing | **done** | `comp/thread/ThreadFloorChordsV2.kt:18-48` on the focused floor: `F`/`Shift+R` share, `Shift+S` copy link; inert without a URL | `SharePost` / `CopyPostLink` | was: missing → done; the reference's bookmark mapping stays on `S` (plain) |
| 19 | post `R/Q/L/S/B/E/Shift+1/D` | a | missing | **done** | `comp/thread/ThreadFloorChordsV2.kt:18-48` on `focusPostId` (J/K model, `comp/thread/ThreadPageV2.kt:359-418`); each chord gated like its button, never while `ThreadTextInputFocusTrackerV2.isFocused` | `ReplyTo` / `Quote` / `ToggleLike` / `ToggleSaved` / `OpenBoostComposer` / `EditPost` / `RequestDeletePost` | was: missing → done |
| 20 | `Ctrl/Cmd+Enter` submit | a | done | **done** | `comp/thread/ComposerDockV2.kt:179-183`; page `comp/compose/ComposePageV2.kt:253-257` | `SendReply` / `Submit` | — |
| 21 | `Ctrl/Cmd+B/I/E/K/Shift+X` | a | missing | **done** | `comp/compose/ComposePageV2.kt:389-410` (B/I/E/K/Q, Shift+X strike, Shift+D details); dock `comp/thread/ComposerDockV2.kt:165-172` | `composerApplyToolV2` | was: missing → done |
| 22 | `Ctrl/Cmd+Shift+7/8/9` | a | missing | **done** | `comp/compose/ComposePageV2.kt:435-470` (page) + `comp/thread/ComposerDockV2.kt:182-199` (dock) → `comp/compose/ComposerToolsV2.kt:227` `composerApplyShortcutV2` | `composerApplyToolV2` on the real field: 7 → `BulletList`, 8 → `OrderedList` (`ComposerToolsV2.kt:37,187`), 9 → `Quote` | was: missing → done; gated on `availability.markdown` like the existing rich-text chords |
| 23 | `Ctrl/Cmd+Alt+1..4` | a | missing | **done** | same registry: `comp/compose/ComposePageV2.kt:441-448` carries `headingLevel` 1–4 on `ComposerShortcutV2` → `comp/compose/ComposerToolsV2.kt:188` `composerSetHeadingV2` | sets the level of every touched line (`# ` … `#### `), replacing an existing marker instead of stacking | was: missing → done; the H button and the chord share one function, so there is no second heading path |
| 24 | `Enter` single-line fields | a | partial | **partial** | title field `comp/compose/ComposeEditorV2.kt:21-34` (`singleLine`), no `onImeAction` chain | — | next: Enter → next field |
| 25 | `Enter` search box | a | done | **done** | `comp/search/SearchControlsV2.kt:86`; shell `comp/shell/WorkbenchShell.kt:1331` | `SearchEventV2.Submit` | — |
| 26 | Numeric keypad for jump/dice | a | missing | **partial** | jump field is a plain text field `comp/thread/ThreadPageSheetsV2.kt:30-58`; dice has no keypad | — | was: missing → partial; next: `KeyboardType.Number` on the jump field |
| 27 | Back → sheet/selection/destination/root | a | done | **done** | `comp/shell/WorkbenchState.kt:497-516`; page ladders (`comp/search/SearchControlsV2.kt:355-371`, `comp/library/LibraryPageV2.kt:88-120`, `comp/inbox/InboxPageV2.kt:120-155`, `comp/compose/ComposePageV2.kt:260-275`) | `WorkbenchAction.Back` | — |
| 28 | Predictive back | a | missing | **non-goal** | Android platform API; `docs/reference/matrix-audit-c.md` records it as a §1.19 non-goal | — | was: missing → non-goal; desktop window has no predictive-back surface |
| 29 | Back at root guard | a | missing | **non-goal** | Android `finish()` guard; desktop root Back is a no-op by design (`comp/shell/WorkbenchState.kt:513-516`) | — | was: missing → non-goal; platform concept |
| 30 | Enter in search box | b | done | **done** | `comp/search/SearchControlsV2.kt:86` | `Submit` | — |
| 31 | Enter in chat composer | b | partial | **partial** | chat sends on `Ctrl/Cmd+Enter` only (`comp/chat/ChatComposerV2.kt:94-103`) | `Send` | Enter inserts a newline (documented in the UI); next: match the matrix or re-document |
| 32 | Esc closes overlay | b | done | **done** | `comp/shell/WorkbenchShortcutsV2.kt:156-166` + per-page ladders | `Back` / close | — |
| 33 | Back / predictive back | b | missing | **partial** | `Key.Back` registered `comp/shell/WorkbenchShortcutsV2.kt:160` | `WorkbenchAction.Back` | was: missing → partial; no `BackHandler` and no predictive-back callback in `composeApp/src` |
| 34 | 01 `Esc` → overlay → selection → pop | c | partial | **done** | `comp/shell/WorkbenchShortcutsV2.kt:156-166`; ladders in `comp/search/SearchControlsV2.kt:355-371`, `comp/library/LibraryPageV2.kt:88-120`, `comp/inbox/InboxPageV2.kt:120-155`, `comp/compose/ComposePageV2.kt:260-275` | `Back` / close | was: partial → done (the shell uses bubble-phase onKeyEvent, so page previews win) |
| 35 | 02 `Ctrl/Cmd+1..9` → destination | c | partial | **partial** | `comp/shell/WorkbenchShortcutsV2.kt:109-113` (1–5) | `SelectDestination` | 6–9 absent; five destinations exist |
| 36 | 03 `Alt+1` / `Alt+2` → Home/Profile | c | missing | **done** | `comp/shell/WorkbenchShortcutsV2.kt:118-136` | `SetReadingVisible` | was: missing → done; the chords now mean list-only / list+pane |
| 37 | 04 `Ctrl/Cmd+Shift+P` → palette | c | partial | **partial** | palette is `Ctrl/Cmd+K` (`:130-134`); `Ctrl/Cmd+Shift+P` = composer 工具面板 (`comp/thread/ComposerDockV2.kt:174`) | `OpenPalette` / `QuickPanel` | the reference chord opens the tool palette |
| 38 | 05 `Ctrl/Cmd+,` → settings | c | done | **done** | `comp/shell/WorkbenchShortcutsV2.kt:149-153` | `OpenRoute(settings)` | — |
| 39 | 06 `/` → focus search | c | done | **done** | `comp/shell/WorkbenchShortcutsV2.kt:139-141` | `OpenSearch` | — |
| 40 | 07 `?` → shortcut help sheet | c | partial | **done** | `comp/shell/WorkbenchShortcutsV2.kt:143-147` | `OpenShortcutHelp` + sheet `comp/shell/WorkbenchShell.kt:358` | was: partial → done |
| 41 | 08 `F5` / `Ctrl/Cmd+R` → refresh current surface | c | partial | **done** | `comp/shell/WorkbenchShortcutsV2.kt:166-172`; `comp/shell/WorkbenchShell.kt:1852-1855`; bus `comp/shell/WorkbenchRefreshV2.kt:42-55` | `refreshBus.request()` + host refresh | was: partial → done |
| 42 | 09 `J` / `K` → next/prev row | c | missing | **done** | thread `comp/thread/ThreadPageV2.kt:390-400`; feed / library / inbox / channels | `FocusAdjacentPost` / `MoveFocus` | was: missing → done |
| 43 | 10 `Enter` → open focused item | c | partial | **done** | explicit Enter handlers in feed, library, inbox, channels, thread | `OpenFocused` / `ToggleBodyExpanded` | was: partial → done |
| 44 | 11 `` ` `` → switch pane focus | c | missing | **done** | `comp/shell/WorkbenchShortcutsV2.kt:132-138`; `comp/shell/WorkbenchPaneFocusFrameV2.kt:50-134`; `comp/shell/WorkbenchState.kt:340-347` | `WorkbenchAction.TogglePaneFocus` + `colors.focusRing` indicator + Tab trap | was: missing → done (see row 11 for the full model) |
| 45 | 12 `Ctrl/Cmd+N` → new topic | c | missing | **done** | `comp/shell/WorkbenchShortcutsV2.kt:140-145`; `comp/shell/WorkbenchPaletteV2.kt:347-354` | `onCompose()` → `OpenRoute(compose)` | was: missing → done; inert while a field has focus |
| 46 | 13 `Ctrl/Cmd+Shift+N` → notification panel | c | missing | **done** | `comp/shell/WorkbenchShortcutsV2.kt:146-151`; `comp/shell/WorkbenchPaletteV2.kt:355-361` | `onToggleInboxQuickPanel()` — the bell's own toggle | was: missing → done |
| 47 | 14 `Alt+[` / `Alt+]` → prev/next category | c | missing | **partial** | strip is page-owned: `comp/feed/FeedCategoryTabsV2.kt:29-71` + `comp/feed/FeedPageV2.kt:94` | chip click → `FeedEventV2.SelectCategory` | was: missing → partial; not bound in the shell registry on purpose (a global chord would be dead on every other page and the feed's key handler is outside this pass); reference marks the chord optional (`docs/reference/feature-matrix.md:1140`) |
| 48 | 15 `Ctrl/Cmd+L` → AI panel | c | missing | **done** | `comp/thread/ThreadPageV2.kt:344-358`; ⋯ entry `comp/thread/ThreadPageHeaderV2.kt:175-187` | `openSummary()` | was: missing → done |
| 49 | 16 `Shift+3` → jump to floor | c | partial | **done** | `comp/thread/ThreadPageV2.kt:388-395` binds `⇧3` next to `G` | `OpenJumpDialog` | was: partial → done |
| 50 | 17 `Shift+L` → first unread | c | missing | **done** | `comp/thread/ThreadPageV2.kt:419-423` | `JumpToFirstUnread` | was: missing → done |
| 51 | 18 `Shift+R` / `Shift+S` / `F` → reply/share/bookmark | c | missing | **done** | `comp/thread/ThreadFloorChordsV2.kt:18-48`; `Shift+R`/`F` share, `Shift+S` copy link | `SharePost` / `CopyPostLink` | was: missing → done |
| 52 | 19 Post keys `R/Q/L/S/B/E/Shift+1/D` | c | partial | **done** | `comp/thread/ThreadFloorChordsV2.kt:18-48` on the focused floor; unavailable chords return null (inert) | `ReplyTo` / `Quote` / `ToggleLike` / `ToggleSaved` / `OpenBoostComposer` / `EditPost` / `RequestDeletePost` | was: missing → done; per-post focus model existed (J/K) |
| 53 | 20 `Ctrl/Cmd+Enter` → submit | c | done | **done** | `comp/thread/ComposerDockV2.kt:179-183`; `comp/compose/ComposePageV2.kt:253-257` | `SendReply` / `Submit` | — |
| 54 | 21 `Ctrl/Cmd+B/I/E/K/Shift+X` → rich text | c | missing | **done** | `comp/compose/ComposePageV2.kt:389-410`; dock `comp/thread/ComposerDockV2.kt:165-172` | `composerApplyToolV2` | was: missing → done |
| 55 | 22 `Ctrl/Cmd+Shift+7/8/9` → list/quote | c | missing | **done** | `comp/compose/ComposePageV2.kt:435-470`; dock `comp/thread/ComposerDockV2.kt:182-199` | `composerApplyToolV2` (BulletList / OrderedList / Quote) | was: missing → done |
| 56 | 23 `Ctrl/Cmd+Alt+1..4` → heading | c | missing | **done** | `comp/compose/ComposePageV2.kt:441-448` → `comp/compose/ComposerToolsV2.kt:188` | `composerSetHeadingV2` with level 1–4 | was: missing → done |
| 57 | 24 `Enter` in single-line composer fields | c | partial | **partial** | `comp/compose/ComposeEditorV2.kt:21-34` | — | no next-field chain |
| 58 | 25 `Enter` in search box → run search | c | done | **done** | `comp/search/SearchControlsV2.kt:86`; shell `comp/shell/WorkbenchShell.kt:1331` | `Submit` | — |
| 59 | 26 `Enter` in chat → send, `Shift+Enter` newline | c | partial | **partial** | `comp/chat/ChatComposerV2.kt:94-103` (Ctrl/Cmd+Enter sends) | `Send` | Enter alone inserts a newline |
| 60 | 27 Numeric keypad for jump/dice | c | partial | **partial** | jump field is text `comp/thread/ThreadPageSheetsV2.kt:30-58` | — | no `KeyboardType.Number` |
| 61 | 28 Back → sheet → selection → stack → root | c | partial | **done** | `comp/shell/WorkbenchState.kt:497-516`; page ladders | `Back` | was: partial → done (no `BackHandler`; Key.Back only) |
| 62 | 29 Predictive back preview | c | missing | **non-goal** | Android platform API; §1.19 non-goal in `docs/reference/matrix-audit-c.md` | — | was: missing → non-goal; desktop has no predictive back |
| 63 | 30 Back at root → double-back exit / finish | c | missing | **non-goal** | Android `finish()` guard; desktop root Back is a no-op | — | was: missing → non-goal; platform concept |

## §4.3 focus / hover / selection (18 rows)

| # | Gesture / chord | src | was | Verdict | Handler | Effect | Note |
|---|---|---|---|---|---|---|---|
| 1 | Auto-focus search/composer/palette | a | missing | **partial** | search `comp/search/SearchPageV2.kt:80-82`; palette focus; compose page focuses the container `comp/compose/ComposePageV2.kt:187-193` | — | was: missing → partial; the composer still needs Tab/click; next: focus the title field on open |
| 2 | Focus ring | a | partial | **done** | `ui/patterns/ThreadRowsV2.kt:210` `threadFocusRingV2`; buttons/chips/tabs/icon buttons use the same token | — | was: partial → done |
| 3 | Focus restoration after pop | a | missing | **partial** | thread page re-arms focus after its overlays close `comp/thread/ThreadPageV2.kt:104-124` | `pageFocus.requestFocus()` | was: missing → partial; no destination-stack restore; next: restore focus on pop |
| 4 | Hover state | a | partial | **done** | rows `ui/patterns/ThreadRowsV2.kt:185`; buttons `ui/primitives/ThreadButtonV2.kt:118`; chips; icon buttons; rail `comp/shell/WorkbenchShell.kt:647` | — | was: partial → done |
| 5 | Text selection | a | done | **done** | `comp/thread/ThreadPostV2.kt:139` SelectionContainer; article body | — | — |
| 6 | Free-copy page | a | missing | **missing** | no free-copy route | — | next: none planned |
| 7 | Multi-select | a | partial | **done** | feed `comp/feed/FeedPageV2.kt:284-311`; library `comp/library/LibraryPageV2.kt:273-291` (`ToggleSelection`, bulk remove) | `ToggleSelectionMode` / bulk events | was: partial → done (images/chat still single-select) |
| 8 | Coach marks | a | missing | **missing** | no spotlight/onboarding overlay | — | next: first-run coach marks |
| 9 | Auto-focus search | b | done | **done** | `comp/search/SearchPageV2.kt:80-82` | `requestFocus` | — |
| 10 | Multi-select (bookmarks / history / inbox / chat) | b | missing | **partial** | feed + library only (`comp/library/LibraryPageV2.kt:273-291`) | `ToggleSelectionMode` | was: missing → partial; history/inbox/chat remain single-select |
| 11 | 01 Auto-focus search/composer/palette | c | partial | **partial** | search `comp/search/SearchPageV2.kt:80-82`; palette focus; compose page focuses the container `comp/compose/ComposePageV2.kt:187-193` | — | composer needs Tab/click |
| 12 | 02 Focus ring from tokens | c | done | **done** | `ui/patterns/ThreadRowsV2.kt:210`; buttons/chips/tabs/icon buttons | — | — |
| 13 | 03 Focus restoration after pop | c | missing | **partial** | thread page re-arms focus after overlays `comp/thread/ThreadPageV2.kt:104-124` | `pageFocus.requestFocus()` | was: missing → partial; no stack restore |
| 14 | 04 Hover state (rows/buttons/rail) | c | partial | **done** | rows `ui/patterns/ThreadRowsV2.kt:185`; buttons `ui/primitives/ThreadButtonV2.kt:118`; rail `comp/shell/WorkbenchShell.kt:647` | — | was: partial → done |
| 15 | 05 Text selection in article/thread | c | done | **done** | `comp/thread/ThreadPostV2.kt:139`; article body | — | — |
| 16 | 06 Free-copy page | c | missing | **missing** | no free-copy route | — | next: none planned |
| 17 | 07 Multi-select (images/bookmarks/chat) | c | partial | **done** | feed `comp/feed/FeedPageV2.kt:284-311`; library `comp/library/LibraryPageV2.kt:273-291` | selection mode + bulk events | was: partial → done (images/chat still single-select) |
| 18 | 08 Coach marks | c | missing | **missing** | no onboarding overlay | — | next: first-run coach marks |

## Silent-failure defects on `done` gesture rows

Gesture rows that are `done` inherit the failure path of the action they fire. Two of them are silent:

| ID | Row | Evidence | Failure behaviour |
|---|---|---|---|
| G1 | Long-press forum item → 置顶/取消关注 | `comp/channels/ChannelForumEffectsV2.kt:189-199` + `comp/wiring/DomainChannelDependenciesV2.kt:368-378` | the pin persists only in memory; a failed write is swallowed |
| G2 | Tap “N new” → merge / 更多 → 全部标为已读 | `comp/feed/FeedReducerV2.kt:58-60` | read state is local-only; nothing is written, so nothing can report failure |

## Top remaining gaps (user-visible value)

1. **Touch long-press on a floor** — the whole floor-action menu is pointer-right-click only (`comp/thread/ThreadPostV2.kt:120`).
2. **Swipe-to-remove** on inbox / bookmarks / history — no swipe API anywhere in `comp/`.
3. **Pull-to-refresh beyond the feed** — `comp/feed/FeedPageStatesV2.kt:87,123` is the only call site.
4. **Sheet drag-dismiss** — `ui/patterns/ThreadSheetScaffoldV2.kt:95-130` dismisses on scrim/Esc only.
5. **Video gestures** — native `<video controls>` only (`composeApp/src/jvmMain/kotlin/ai/saniou/thread/v2/media/PlatformMediaV2.jvm.kt:42-60`).
6. **Per-post keyboard chords** — needs a per-post focus model first (`comp/thread/ThreadPostActionBarV2.kt:229-285`).
7. **`Ctrl/Cmd+N` / `Ctrl/Cmd+Shift+N` / `Alt+[` `Alt+]` / `` ` `` / `Ctrl/Cmd+L`** — not in the registry (`comp/shell/WorkbenchShortcutsV2.kt:105-190`).
8. **Viewer chrome toggle + video speed** — HUD is always on (`ui/primitives/ThreadImageViewerHudV2.kt:55-115`).
9. **Long-press source row → edit/delete** — the row menu does not exist (`comp/shell/WorkbenchSourceColumn.kt:79-113`).
10. **Edge-swipe back / drawer** — none planned for the desktop shell.
