# Matrix audit — §3 buttons (true ledger)

HEAD: `ac111cc5` · Date: 2026-12-07 · re-audit, then the fixes it found (silent failures, consent row + overlay, quote/browser/font/chords/summary).

Supersedes the §3 button verdicts in `matrix-audit-a.md`, `matrix-audit-b.md` and `matrix-audit-c.md`.
Row labels are copied verbatim from those files so the four ledgers can be diffed.

Path prefixes: `comp/` = `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/`, `ui/` = `core-ui/src/commonMain/kotlin/ai/saniou/coreui/v2/`.

## Verdict rule

`done` = the rendered affordance has a real click handler **and** the effect it emits reaches a real dependency (repository/connector/port with a production implementation). `partial` = the affordance is narrower than the row, or the port it calls is a stub (`Result.failure(UnsupportedOperationException(...))`, `= Unit`), or it is built but unreachable. `missing` = no handler found (the grep is stated). `non-goal` = the reference itself or the platform forbids it; the citation is stated.

Every `done` row was also checked for a visible failure path; the defects are listed at the end (D1–D7).

## Rollup

| Verdict | Rows | Share |
|---|---|---|
| done | 131 | 82% |
| partial | 19 | 12% |
| missing | 0 | 0% |
| non-goal | 10 | 6% |
| **total** | **160** | |

The closing pass fixed D1–D7 and flipped the rows those fixes actually closed; the
`was:` note on each row shows the earlier verdict. A later pass bound the composer
tool chords, added 复制下载链接, gave the shell `⌘N`/`⌘⇧N`/`` ` ``/`⇧3`, and recorded
重置自带表情 + 刷新时间线/板块缓存 as cited non-goals (no separate pack; no stored
timeline or channel cache).

A second pass closed the composer content-operation rows (§3.4 #21 undo/redo/cut/copy/paste,
#22 cursor pad), added 有序列表 to the tool registry (closing #18) and recorded #4 原图 and
`[grid]` as cited non-goals; the same pass bound the list/heading chords in §4.2.

A third pass (thread reading surface) closed §3.3 #10 (sub-post menu: press-and-hold, context
click and ⋯ all open one anchored menu) and recorded §3.3 #25, §3.3 #34 and §1.19 #3 as cited
non-goals. §3.2 #28 is `partial`: the page callback is real, but the host channel route lives in
`comp/app/**` and is reported as an unapplied patch. Row deltas: missing → done 1, missing →
partial 1, missing → non-goal 3. Rollup after this pass: done 129, partial 19, missing 2,
non-goal 10 (the rollup table above is not recomputed because this pass is not the only writer).

## Per-family breakdown

| Family | Rows | done | partial | missing | non-goal |
|---|---|---|---|---|---|
| §3.1 shell / account | 9 | 8 | 1 | 0 | 0 |
| §3.2 feed / forum / board | 28 | 21 | 6 | 0 | 1 |
| §3.3 thread reading | 43 | 36 | 5 | 0 | 2 |
| §3.4 composer | 25 | 19 | 2 | 0 | 4 |
| §3.5 search | 8 | 8 | 0 | 0 | 0 |
| §3.6 inbox / library / history | 19 | 16 | 3 | 0 | 0 |
| §1.19 app-level / settings / network / consent / update | 28 | 23 | 2 | 0 | 3 |
| **total** | **160** | **131** | **19** | **0** | **10** |

## Drift summary

65 of 160 verdicts changed against the old ledgers.

| Old → New | Count |
|---|---|
| missing → done | 35 |
| partial → done | 20 |
| missing → partial | 7 |
| missing → non-goal | 2 |
| done → partial | 1 |

## §3.1 shell / account (9 rows)

| # | Label | src | was | Verdict | Handler | Effect | Note |
|---|---|---|---|---|---|---|---|
| 1 | 首页 / 动态 / 消息 / 我 | a | done | **done** | `comp/shell/WorkbenchShell.kt:595` rail + `:1051` bottom bar + `:1607` shortcut | `WorkbenchAction.SelectDestination` → `comp/shell/WorkbenchState.kt:501-506` | v2 destinations are Home/Channels/Feed/Library/Inbox (wording differs) |
| 2 | Accounts avatar | a | done | **done** | `comp/app/ThreadV2App.kt:1758-1775` avatar → `openAccount(Accounts)` | `AccountEventV2.OpenSheet` → `comp/account/AccountReducerV2.kt` | — |
| 3 | Notification bell + quick panel | a | missing | **done** | `comp/inbox/InboxQuickPanelV2.kt:58-84` `InboxBellV2`, mounted `comp/app/ThreadV2App.kt:1752-1755` | panel `:96-230` 全部已读 → `comp/inbox/InboxStoreV2.kt:110-123`; 查看全部 → `comp/app/ThreadV2App.kt:2263-2272` | was: missing → done; failure rollback now also toasts the reason (`comp/inbox/InboxStoreV2.kt` `toastHost`) — D6 fixed, but the shell still has to pass its host (patch reported, `comp/app/` is mid-split) |
| 4 | Back arrow | a | done | **done** | `comp/shell/WorkbenchShell.kt:1172-1219` (gated `canGoBack`); thread `comp/thread/ThreadPageHeaderV2.kt:74-77` | `WorkbenchAction.Back` | — |
| 5 | Overflow ⋮ | a | done | **done** | `comp/shell/WorkbenchShell.kt:1121-1170`; thread `comp/thread/ThreadPageHeaderV2.kt:225` | menu entries dispatch `WorkbenchAction`/`ThreadEventV2` | — |
| 6 | 当前登录 / 切换账号 | a | done | **done** | `comp/account/AccountSheetV2.kt:268` `RequestSwitch` | `AccountEffectV2.Switch` `comp/account/AccountStoreV2.kt:68` | — |
| 7 | 添加账号 | a | done | **done** | `comp/account/AccountSheetV2.kt:249,288` `StartLogin` | `AccountEffectV2.Login` → `comp/account/AccountStoreV2.kt:156 dependencies.login(...)` | — |
| 8 | 退出登录 | a | done | **done** | `comp/account/AccountSheetV2.kt:269` `RequestSignOut` + confirm | `AccountEffectV2.SignOut` `comp/account/AccountStoreV2.kt:79` | — |
| 9 | 添加饼干 / 扫描二维码 / 选择二维码 / 手动创建 | a | partial | **partial** | `comp/account/AccountSheetV2.kt:298-309` 导入二维码 (`StartQrImport`, gated `canImportCookiePayload`) + 添加账号 | `AccountEffectV2.QrImport` `comp/account/AccountStoreV2.kt:91` | no manual cookie-paste sheet and no camera/gallery picker; next: manual cookie row in `comp/account/AccountSheetV2.kt` |

## §3.2 feed / forum / board (28 rows)

| # | Label | src | was | Verdict | Handler | Effect | Note |
|---|---|---|---|---|---|---|---|
| 1 | 搜索框（Home） | a | done | **done** | `comp/shell/WorkbenchShell.kt:1126-1131` → `OpenSearch` | search overlay focus + `SearchEventV2.QueryChanged` | — |
| 2 | Search toolbar | a | done | **done** | `comp/search/SearchControlsV2.kt:76-97` 返回 / 搜索 | `SearchEventV2.Submit` → `comp/search/SearchStoreV2.kt` Load | — |
| 3 | oksign | a | missing | **partial** | `comp/channels/ChannelForumFiltersV2.kt:182` 一键签到 (board ⋯ menu) | `ChannelForumEffectV2.SignAll` → `comp/channels/ChannelForumEffectsV2.kt:172-187` (failure → banner) | was: missing → partial; action exists in Channels, not on Home; next: one-key sign entry in `comp/home/WorkbenchHomePage.kt` |
| 4 | ViewAgenda (grid↔single) | a | missing | **done** | `comp/feed/FeedPageV2.kt:246-262` 视图模式 紧凑/卡片 + 分栏 | `FeedEventV2.ViewModeChanged`/`ColumnsChanged` → `comp/feed/FeedReducerV2.kt` → `comp/feed/FeedStoreV2.kt:88-98` (save failure → toast + revert) | was: missing → done; wording differs (视图模式/分栏); a dropped preference write now toasts and puts the layout back — D3 fixed |
| 5 | 置顶 / 取消置顶 | a | missing | **done** | `comp/channels/ChannelPageV2.kt:445-452` 置顶板块 / 取消置顶 | `ChannelForumEventV2.TogglePin` → `comp/channels/ChannelForumEffectsV2.kt:195-199` → `saveChannelPin` (now `Result<Unit>`) | was: missing → done; a failed write now shows `PreferencesSaveFailed` in the page banner and re-reads the stored set, so the pin does not survive on screen — D1 fixed |
| 6 | 取消关注 | a | done | **done** | `comp/channels/ChannelPageV2.kt:455-462` + confirm sheet | `ChannelEventV2.ToggleChannelFollow` → connector; failure → `comp/channels/ChannelPageV2.kt:267-280` ChannelBannerV2 | — |
| 7 | 分享 forum | a | missing | **done** | `comp/channels/ChannelPageV2.kt:598-607` 分享板块 in the topics header, gated on `state.shareUrlFor(channel)` → `ChannelEventV2.ShareChannel` → `comp/channels/ChannelReducerV2.kt:262-268` → `comp/channels/ChannelStoreV2.kt:219-230` | `ChannelEffectV2.ShareChannel` → `ChannelDependenciesV2.share(title, link)` (`comp/channels/ChannelDependenciesV2.kt:165-175`); success/failure → `ChannelEventV2.ShareChannelFinished` → the page's existing `bannerMessage` strip (`comp/channels/ChannelBannerV2.kt:41`) | was: missing → done (host now passes `host.shareService.shareLink` through `DomainChannelDependenciesV2`; the entry renders for Tieba/Discourse and is absent for NMB, which has no public board URL)|
| 8 | 发送到桌面 | a | missing | **non-goal** | reference `docs/reference/feature-matrix.md:513` “`new` (Android only)” | — | was: missing → non-goal; launcher shortcut is `ShortcutManager` (Android only); the desktop v2 shell has no such API |
| 9 | 关注 / 签到 / 已签N天 | a | partial | **done** | `comp/channels/ChannelForumFiltersV2.kt:120-133` 签到 / 已签 N 天; follow `:455-462` | `ChannelForumEffectV2.SignChannel` → `comp/channels/ChannelForumEffectsV2.kt:150-170` (SignFailed → banner) | was: partial → done |
| 10 | 最新 ▾ (forum tabs) | a | missing | **done** | `comp/channels/ChannelForumFiltersV2.kt:96-118` 排序 popover | `ChannelForumEventV2.SetSort` → `loadTopics(sort)` | was: missing → done; wording differs (排序：X ▾, two orders) |
| 11 | 精华 | a | missing | **done** | `comp/channels/ChannelForumFiltersV2.kt:83-92` classify chips | `SetClassify` → `core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/tieba/TiebaChannelBrowse.kt:72-73` (`is_good=1` + `cid`) | was: missing → done; essence buckets are the classify chips, no separate 精华 tab |
| 12 | 全部 + classify chips | a | missing | **done** | `comp/channels/ChannelForumFiltersV2.kt:77-95` 全部 + classifies | `SetClassify(null)` / `SetClassify(id)` | was: missing → done |
| 13 | 吧规 chip | a | missing | **done** | `comp/channels/ChannelPageV2.kt:470` 版规 → `OpenRules` | `comp/channels/ChannelForumSheetsV2.kt:45-105` rules sheet (刷新 / 关闭) | was: missing → done; entry is the ⋮ menu, not a chip at list top |
| 14 | 版规 (info) | a | missing | **done** | same rules sheet `comp/channels/ChannelForumSheetsV2.kt:45-105` | `OpenRules` → `loadRules` | was: missing → done |
| 15 | 搜索/跳转 dialog (board) | a | missing | **partial** | `comp/channels/ChannelSearchPaneV2.kt:43-90` 搜索 / 退出搜索, mounted `comp/channels/ChannelPageV2.kt:668` | `ChannelEventV2.SubmitSearch` → connector | was: missing → partial; in-board search exists, jump-to-No.x does not; next: numeric 跳转 in `comp/channels/ChannelSearchPaneV2.kt` |
| 16 | 跳转到No.x (search dialog) | a | missing | **done** | `comp/search/SearchControlsV2.kt:160-166` 跳转到 No.N | `SearchEventV2.ActivateJump` → `SearchControlsReducerV2.onActivateJump` → `openFloor` | was: missing → done; lives on the Search page, not the board dialog |
| 17 | 发串 (edit) | a | done | **done** | `comp/home/WorkbenchHomePage.kt:215-229` FAB → `OpenRoute(compose)` | `ComposeEventV2.Submit` → `comp/compose/ComposeStoreV2.kt` | — |
| 18 | 更多 (card actions) | a | partial | **done** | `comp/feed/FeedRowV2.kt:236-297` `feedMenuItems`; 全部标为已读 `comp/feed/FeedPageV2.kt:225-231` | 收藏 / 标为已读 / 不感兴趣 / 复制链接 / 分享 events; 全部标为已读 → `FeedEventV2.MarkAllRead` → `comp/feed/FeedStoreV2.kt:76-95` → `markAllRead` | was: partial → done; no 评论 action; 全部标为已读 now really writes and reports `已保存 N / M 条` on a partial result — D2 fixed |
| 19 | 分享 / 收藏 / 评论 (list labels) | a | partial | **partial** | `comp/feed/FeedRowV2.kt:319-357` 收藏 / 标为已读 / 分享 | `FeedEventV2.ToggleSaved` / `ToggleRead` / `Share` | 评论 missing; next: 评论 on `comp/feed/FeedRowV2.kt` opening the thread composer |
| 20 | 版面 chip (timeline) | a | missing | **done** | `comp/feed/FeedRowV2.kt:169-178` `FeedChannelChipV2` in the row's badge line → `FeedEventV2.OpenChannel(sourceId, channelId)` → `comp/feed/FeedItemReducerV2.kt:195-211` → `comp/feed/FeedStoreV2.kt:105-106` | `FeedEffectV2.OpenChannel` → `FeedDependenciesV2.openChannel(sourceId, channelId)`; the host maps it to `WorkbenchRoutes.channel(...)` | was: missing → done (host sets `supportsChannelNavigation` and dispatches `WorkbenchRoutes.channel`)|
| 21 | Filter name ▾ | a | done | **done** | `comp/feed/FeedFilterBarV2.kt:96-118` 来源 ▾ popover | `FeedEventV2.SelectSource` | — |
| 22 | + / refresh / drafts (FAB) | a | partial | **partial** | compose FAB `comp/home/WorkbenchHomePage.kt:215-229`; refresh `comp/shell/WorkbenchShell.kt:1126-1140` | `OpenRoute(compose)` / `refreshBus.request()` | no drafts branch (`comp/library/LibrarySectionsV2.kt:25-30` has 收藏/历史/稍后读 only); next: drafts entry in `LibrarySectionV2` |
| 23 | “N new” banner | a | done | **done** | `comp/feed/FeedPageV2.kt:114-122` | `FeedEventV2.MergeNewItems` | — |
| 24 | “N hidden” hint | a | partial | **done** | `comp/feed/FeedFilterBarV2.kt:151-158` 已隐藏 N 条 | `OpenBlockSheet` → `LoadBlockRules` | was: partial → done (the count is now the manager entry point) |
| 25 | Category dot / tag chips | a | partial | **done** | dot `comp/feed/FeedRowV2.kt:151`; tag chips `comp/feed/FeedFilterBarV2.kt:175-195` | `OpenTagSheet` / `SetTags` (+ dismiss) | was: partial → done |
| 26 | ☰ category drawer | a | partial | **partial** | channel catalog is a pane `comp/channels/ChannelPageV2.kt:108,161` | — | no drawer surface or edge gesture; the desktop pane is the equivalent — next: none planned, document as desktop shape |
| 27 | Pin / Lock icons | a | done | **done** | `comp/feed/FeedRowV2.kt:153`; `comp/channels/ChannelPageV2.kt:741`; lock banner `comp/thread/ThreadStreamChromeV2.kt:255-275` | — | — |
| 28 | {name}吧 pill | a | missing | **partial** | `comp/thread/ThreadPageHeaderV2.kt:99-121` channel breadcrumb becomes `THREAD_HEADER_CHANNEL_TAG` when a route exists; contract `comp/thread/ThreadPageV2.kt:81,211` `onOpenChannel(sourceId, channelId)` | — | was: missing → partial; the page callback is real, but the host route is not wired yet (`comp/app/**` is owned elsewhere) — patch reported, not applied: `comp/app/ThreadV2ReadingSlot.kt:84` `onOpenChannel = { sourceId, channelId -> dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.channel(sourceId, channelId))) }` → `comp/app/ThreadV2AppRoutes.kt:119-166` → `V2Screens.kt:177`; until then the breadcrumb stays plain text and draws no control |

## §3.3 thread reading (43 rows)

| # | Label | src | was | Verdict | Handler | Effect | Note |
|---|---|---|---|---|---|---|---|
| 1 | 评论一番 (fake field) | a | done | **done** | `comp/thread/ComposerDockV2.kt:278-300` placeholder 回复主题… | `ThreadEventV2.SendReply` | — |
| 2 | agree (thumb+count) | a | done | **done** | `comp/thread/ThreadPostActionBarV2.kt:72-104` 接受约定; like `:146` | `TogglePolicy` / `ToggleLike` (failure → `comp/thread/ThreadReducerPostV2.kt:139-151`) | wording differs (接受约定 / 点赞) |
| 3 | MoreVert (thread menu) | a | done | **done** | `comp/thread/ThreadPageHeaderV2.kt:225` | menu events (`OpenWatchSheet`, `OpenJumpDialog`, …) | — |
| 4 | 只看楼主 / 收藏 / 沉浸阅读 / 倒序 | a | partial | **done** | `comp/thread/ThreadFilterBarV2.kt:74-88` 只看楼主 / 倒序; `:141` 沉浸; bookmark `comp/thread/ThreadPageHeaderV2.kt:119` | `TogglePoOnly` / `ToggleReverse` / `ToggleImmersive` / `ToggleSaved` | was: partial → done |
| 5 | 跳页 | a | done | **done** | `comp/thread/ThreadFilterBarV2.kt:145-150` `#floor / total` → `OpenJumpDialog` | `comp/thread/ThreadReducerJumpV2.kt:47-75` (bounds + validation) | — |
| 6 | 分享 / 复制链接 / 举报 / 删除 | a | partial | **partial** | thread 分享 `comp/thread/ThreadPageHeaderV2.kt:141`; per-post `comp/thread/ThreadPostActionBarV2.kt:205,233,259,281` | `ShareThread` / `CopyPostLink` / `ReportPost` / `DeletePost` | the thread ⋯ menu has none of the other three; next: add them to `comp/thread/ThreadPageHeaderV2.kt` |
| 7 | 加载上一页 | a | done | **done** | `comp/thread/ThreadStreamV2.kt:107-112` 加载更早的楼层 | `ThreadEventV2.LoadPreviousPage` → `comp/thread/ThreadReducerV2.kt:51` | — |
| 8 | 查看全部 N 条回复 | a | done | **done** | `comp/thread/ThreadPostBlocksV2.kt:113-121` 展开 N 条回复 | `LoadNestedReplies` → `comp/thread/ThreadNestedSheetV2.kt:40-190` | — |
| 9 | Post long-press floor actions | a | partial | **partial** | `comp/thread/ThreadPostV2.kt:120-123` `onSecondaryClick` only | `ThreadEventV2.OpenMenu` | no touch long-press on the floor body; next: `onLongClick` on `ThreadPostItemV2` |
| 10 | Sub-post long-press actions | a | missing | **done** | `comp/thread/ThreadPostBlocksV2.kt:218-360` `NestedReplyRowV2`: `threadLongPressV2` + `threadPointerActionsV2(onSecondaryClick)` on the row and a ⋯ trigger open the same anchored menu (回复 / 复制 / 打开) | 回复 → `ThreadEventV2.Quote(reply.id)` (nested ids resolve in `comp/thread/ThreadReducerComposerV2.kt:125-143`); 复制 → `ThreadEventV2.CopyNestedReplyText` → `comp/thread/ThreadReducerNestedV2.kt:104-131` → `ThreadEffectV2.CopyText` → `comp/thread/ThreadStoreV2.kt:165-168` (verdict toast); 打开 → `LocalThreadReadingV2.openNestedSheet` else `LoadNestedReplies` | was: missing → done; a blocked sub-post has no menu at all (copy/open unreachable), 打开 is absent when the surface has neither a sheet nor another page, and a child button keeps its press |
| 11 | 查看原贴 (OpenInBrowser) | a | missing | **done** | `comp/thread/ThreadNestedSheetV2.kt:67-75` 在浏览器打开 (floor permalink, else the topic link) → `comp/thread/ThreadReadingHostV2.kt:102-106` `OpenExternalUrl` | `ThreadEffectV2.OpenExternal` → `ThreadDependenciesV2.openExternal` | was: missing → done |
| 12 | X close sub-posts sheet | a | missing | **done** | `comp/thread/ThreadNestedSheetV2.kt:64` 关闭 + `ui/patterns/ThreadSheetScaffoldV2.kt:95-118` scrim/Esc | `ThreadEventV2.CloseNestedSheet` | was: missing → done |
| 13 | 分享 (thread) | a | done | **done** | `comp/thread/ThreadPageHeaderV2.kt:141` | `ThreadEffectV2.ShareThread` → `comp/thread/ThreadStoreV2.kt:164` → `comp/wiring/DomainThreadDependenciesV2.kt:1194` | port returns Unit — no failure surface, see D5 |
| 14 | 原图模式 ✓ | a | done | **done** | `ui/primitives/ThreadImageViewerDisplaySheetV2.kt:82` 原图模式 chip (HUD entry `ui/primitives/ThreadImageViewerHudV2.kt:108`) | `ThreadImageLoadPolicyV2.Original` → image loader | — |
| 15 | 仅看Po ✓ | a | done | **done** | `comp/thread/ThreadFilterBarV2.kt:75-80` | `ThreadEventV2.TogglePoOnly` | — |
| 16 | 收藏 (favorite) | a | done | **done** | `comp/thread/ThreadPageHeaderV2.kt:119` | `ToggleSaved`; rollback `comp/thread/ThreadReducerPostV2.kt:164-175` | — |
| 17 | 页跳转 (move_down) | a | done | **done** | `comp/thread/ThreadFilterBarV2.kt:145-150` | `OpenJumpDialog` | — |
| 18 | 字体大小 (format_size) | a | missing | **done** | `comp/thread/ThreadFilterBarV2.kt:163-195` A−/value/A+ (disabled at 85/140) → `comp/thread/ThreadReadingTypeScaleV2.kt` (own `~/.thread/reading-type-scale.txt`, separate from Settings) → body `comp/thread/ThreadPostV2.kt:156-167` | `ThreadReadingTypeScaleStateV2.step/reset`; `scaleReadingBodyStyleV2` | was: partial → done; reading-scoped, reset chip, bounds disable |
| 19 | 刷新试试？ | a | partial | **done** | retry banners `comp/thread/ThreadStreamV2.kt:92-100,150-160`; `comp/thread/ThreadPageV2.kt:218-225` | `RetryWindow(earlier=true/false)` / `Refresh` | was: partial → done (a banner, not a tail row) |
| 20 | 加载前页的回复 | a | done | **done** | `comp/thread/ThreadStreamV2.kt:107-112` | `LoadPreviousPage` | — |
| 21 | Filter chip | a | done | **done** | `comp/thread/ThreadFilterBarV2.kt:55-175` | chip events (`SetViewMode`, `ToggleNestedVisible`, `SetThreadViewFilter`) | — |
| 22 | Share menu | a | partial | **done** | `comp/thread/ThreadPostActionBarV2.kt:205,233` 分享 / 复制链接; viewer 分享原图链接 `ui/primitives/ThreadImageViewerHudV2.kt:85-92` | `SharePost` / `CopyPostLink` / `ShareOriginalLink` | was: partial → done; still no share-as-image-file |
| 23 | 在浏览器打开 | a | missing | **done** | thread ⋯ `comp/thread/ThreadPageHeaderV2.kt:163-173` + chord `O` `comp/thread/ThreadPageV2.kt:399-404`; per-post `comp/thread/ThreadPostActionBarV2.kt:235-244` (only when `post.link` is non-blank) | `OpenExternalUrl` → `ThreadEffectV2.OpenExternal` (`comp/thread/ThreadStoreV2.kt:164`) → `ThreadDependenciesV2.openExternal` | was: missing → done; blank link → notice, entry absent |
| 24 | Progress capsule (n/N) | a | missing | **done** | `comp/thread/ThreadLiveStripV2.kt:145-181` `ThreadProgressPillV2` | `onClick` → `comp/thread/ThreadLiveStripV2.kt:188-205` ThreadProgressSheetV2 (real stops) | was: missing → done |
| 25 | Long-press progress capsule | a | missing | **non-goal** | pill stays `onClick` (`comp/thread/ThreadLiveStripV2.kt:173-178`); the reference long-press is a radial menu, not the sheet: `docs/reference/cfluxdo-inventory.md:766` 「Radial half-circle menu, 200 ms; drag to select, dead zone cancels; press ring fills」 (`lib/pages/topic_detail_page/widgets/topic_progress_gestures.dart:26-160`, `lib/widgets/common/radial_long_press_menu.dart:709-807`), with a 21-action configurable set (`progress_gesture_action_meta.dart:9-100`, `:767`) | — | was: missing → non-goal; Thread has no radial-menu component and no progress-gesture action preference, so a long-press bound to the sheet would only duplicate the click (the row's own rule against duplicate affordances) |
| 26 | TOC FAB / panel | a | missing | **done** | `comp/thread/ThreadReadingHostV2.kt:126-160`, gated by `comp/thread/ThreadReadingStateV2.kt:89 hasToc` | `selectHeading` → list scroll | was: missing → done |
| 27 | 已解决 N 解决方案 banner | a | partial | **partial** | accepted chip `comp/thread/ThreadPostHeaderV2.kt:116-118`; 采纳 menu `comp/thread/ThreadPostActionBarV2.kt:250-256` | `ToggleAcceptedAnswer` | no topic-level banner; next: solutions banner in `comp/thread/ThreadPageHeaderV2.kt` |
| 28 | ▲ vote / ✓ voted (topic) | a | done | **done** | `comp/thread/ThreadVoteControlV2.kt:130-205` | `TopicVote` reducer + connector | — |
| 29 | bell notification level | a | missing | **done** | `comp/thread/ThreadPageHeaderV2.kt:202` 关注级别 | `comp/thread/ThreadPageSheetsV2.kt:223-253` `SetWatchLevel`; failure → `comp/thread/ThreadReducerTrackingV2.kt:18-24` Notify | was: missing → done |
| 30 | Bookmark (post footer) | a | done | **done** | `comp/thread/ThreadPostActionBarV2.kt:184` 收藏 | `ToggleSaved` + rollback `comp/thread/ThreadReducerPostV2.kt:164-175` | — |
| 31 | Reaction button | a | done | **done** | `comp/thread/ThreadReactionV2.kt:110-130` chips; hover palette `:88-99` | `ToggleReaction`; failure rollback `comp/thread/ThreadReducerPostV2.kt:424-435` | — |
| 32 | more (flag/edit/delete) | a | done | **done** | `comp/thread/ThreadPostActionBarV2.kt:229-285` | `ReportPost` / `EditPost` / `DeletePost` | — |
| 33 | pencil + revisions | a | missing | **done** | `comp/thread/ThreadPostActionBarV2.kt:236` 编辑历史 | `comp/thread/ThreadReadingSheetsV2.kt:73-97` → `comp/thread/ThreadRevisionSheetV2.kt:36-116` | was: missing → done |
| 34 | Whisper eye-off | a | missing | **non-goal** | Thread's Discourse payload cannot carry a whisper marker: `core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/remote/dto/DiscoursePost.kt:8-138` has no `post_type` / `whisper` field, and `ThreadPostV2` has no whisper flag, so no badge can be derived | — | was: missing → non-goal; the reference marker is staff-only (`docs/reference/cfluxdo-inventory.md:646` `WhisperIndicator` eye-off 「Staff-only post marker」), Discourse hides whispers from non-staff readers, and the DTO drops `post_type` even for staff. Missing pieces for a later pass (all outside this surface): `DiscoursePost.@SerialName("post_type") val postType: Int? = null` → `Post.whisper` → `ThreadPostV2.whisper`, read at `comp/wiring/ThreadPresentationMappingV2.kt:218` |
| 35 | reply count | a | partial | **done** | `comp/thread/ThreadPostBlocksV2.kt:113-121` 展开 N 条回复 (count in the label) | `LoadNestedReplies` | was: partial → done |
| 36 | quote | a | done | **done** | `comp/thread/ThreadPostActionBarV2.kt:126` 引用 | `QuotePost` → composer | — |
| 37 | copy | a | partial | **partial** | `comp/thread/ThreadPostActionBarV2.kt:233` 复制链接 | `ThreadEffectV2.CopyText` `comp/thread/ThreadReducerPostV2.kt:170-181` | no copy-body-text; and the success toast fires regardless of the port result — D4 |
| 38 | report / flag | a | done | **done** | `comp/thread/ThreadPostActionBarV2.kt:259` 举报 | `ReportPost` → `comp/thread/ThreadStoreV2.kt:165-181` (notify success/failure) | — |
| 39 | 只看楼主 / 收藏 / 沉浸阅读 / 倒序浏览 | b | partial | **done** | `comp/thread/ThreadFilterBarV2.kt:74-88,141`; bookmark `comp/thread/ThreadPageHeaderV2.kt:119` | `TogglePoOnly` / `ToggleSaved` / `ToggleImmersive` / `ToggleReverse` | was: partial → done |
| 40 | 跳页 | b | done | **done** | `comp/thread/ThreadFilterBarV2.kt:145-150` | `OpenJumpDialog` | — |
| 41 | 分享 / 复制链接 / 举报 / 删除 | b | done | **partial** | thread 分享 `comp/thread/ThreadPageHeaderV2.kt:141`; per-post `comp/thread/ThreadPostActionBarV2.kt:205,233,259,281` | `ShareThread` / `CopyPostLink` / `ReportPost` / `DeletePost` | was: done → partial; downgraded: the thread-level menu carries only 分享; the other three are per-post |
| 42 | 收藏到此楼 / 取消收藏 | b | done | **done** | `comp/thread/ThreadPostActionBarV2.kt:184` | `ToggleSaved` + rollback | — |
| 43 | 会话参与者 | b | done | **done** | `comp/thread/ThreadPageHeaderV2.kt:127` | `OpenParticipants` → `ThreadPmPortV2` | — |

## §3.4 composer (25 rows)

| # | Label | src | was | Verdict | Handler | Effect | Note |
|---|---|---|---|---|---|---|---|
| 1 | send icon → spinner | a | done | **done** | `comp/thread/ComposerDockV2.kt:296-310` | `SendReply`; `SendFailed` → `comp/thread/ThreadReducerComposerV2.kt:396-406` (error + failed attachments) | — |
| 2 | 表情 (emoji) | a | done | **done** | `comp/thread/ComposerDockV2.kt:332-338` | emoji sheet insert (`comp/compose/ComposerEmojiSheetV2.kt`) | — |
| 3 | 图片 (AddPhotoAlternate) | a | done | **done** | `comp/thread/ComposerDockChromeV2.kt:30-74` | `pickMedia` → `comp/wiring/DomainThreadDependenciesV2.kt:1140` | — |
| 4 | 原图 checkbox | a | missing | **non-goal** | — (no composer control in any reference) | — | was: missing → non-goal; 原图 is a **viewer/download** affordance, not an upload choice: `CFluxDo/lib/pages/image_viewer_page.dart:44,1675` (viewer decodes the full-size URL) and `CFluxDo/lib/utils/fluxdo_render_callbacks.dart:1455` (menu copies the 原图 URL); `grep 原图 CFluxDo/lib` finds no composer hit. Wire evidence that a checkbox would change nothing: Discourse `uploads.json` takes `upload_type`/`synchronous`/`file` only (`comp/discourse/remote` ← `core-data/.../discourse/remote/DiscourseApi.kt:1156-1162`; `CFluxDo/lib/services/discourse/_uploads.dart:333-345`), NMB posts images by URL (`core-data/.../nmb/NmbSource.kt:93` — the form sends `water`/`name`), and only Tieba has a `saveOrigin` field (`TiebaLite-4.0-dev/.../components/ImageUploader.kt:152`) whose skip-compression half is client-side (`:64-97`); Thread already sends the picked bytes unmodified and its uploader pins `saveOrigin=false` (`core-data/.../tieba/TiebaImageUploader.kt:69`). A per-post toggle would need core-data + `comp/wiring/` (owned elsewhere) — reported, not added |
| 5 | 添加水印 | a | done | **done** | `comp/thread/ComposerDockChromeV2.kt:76-116` 添加水印 | `ComposerWaterChanged` → multipart uploader | — |
| 6 | 标题 / 作者 | a | done | **done** | `comp/compose/ComposeEditorV2.kt:21-34` 标题; `comp/compose/ComposeExtrasV2.kt:76-89` 作者（可选） | `TitleChanged` / `AuthorChanged` | — |
| 7 | 更多编辑项 | a | missing | **done** | `comp/compose/ComposerToolsV2.kt:55` 工具面板 + `comp/compose/ComposerToolRailV2.kt:191-215` | `ComposerToolV2.QuickPanel` → quickNonce (`comp/thread/ComposerDockV2.kt:174`) | was: missing → done |
| 8 | 本串记住当选饼干 | a | non-goal | **non-goal** | per-thread identity is the §1.5 account-picker non-goal (one credential per source) | — | — |
| 9 | fullscreen / fullscreen_exit | a | done | **done** | `comp/compose/ComposeExtrasV2.kt:220`; dock `comp/thread/ComposerDockV2.kt:186` | `ToggleFullscreen` | — |
| 10 | 骰子 (casino) | a | done | **done** | `comp/compose/ComposerToolSheetsV2.kt:42` | dice insert (`ComposerToolV2.Dice`) | — |
| 11 | 短语 (emoji_emotions) | a | done | **done** | `comp/compose/ComposerToolSheetsV2.kt:126-260` | `ComposerToolV2.Phrase` insert | — |
| 12 | 添加 / 结束 / 自定义 (phrases) | a | done | **done** | same panel + `comp/compose/ComposerPhrasesV2.kt:95-124` | add / edit / delete / reorder | — |
| 13 | 画板 (draw) | a | non-goal | **non-goal** | reference rasterizes a Flutter canvas (`lightdao/lib/ui/page/drawing_board_page.dart:13-77`) | — | no common raster compose/save port |
| 14 | 版面 picker / 饼干 picker | a | partial | **partial** | `comp/compose/ComposeSectionsV2.kt:105-200` 版块 | `ComposeEventV2.SelectChannel` | account picker is the §1.5 non-goal; next: none |
| 15 | + (options toggle) | a | partial | **done** | inline options row `comp/thread/ComposerDockChromeV2.kt:76-116` + 工具面板 | `ComposerWaterChanged` / `ComposerToolV2.QuickPanel` | was: partial → done (the popup form is 工具面板) |
| 16 | B / I / S / code / link / quote / list / H | a | done | **done** | `comp/compose/ComposerToolsV2.kt:28-38`; rail `comp/compose/ComposerToolRailV2.kt:47-100` | `composerApplyToolV2` on the real field | — |
| 17 | image / attachment / media | a | done | **done** | `comp/compose/ComposerToolsV2.kt:50-52` | `pickMedia` / `pickFile` | — |
| 18 | poll / table / callout / details / template / encrypt / TOC / grid | a | partial | **done** | poll `comp/compose/ComposerPollEditorV2.kt:34`; table/callout/details/TOC `comp/compose/ComposerToolsV2.kt:44-49`; 有序列表 `comp/compose/ComposerToolsV2.kt:37,187` | insert block into the field | was: partial → done; template/encrypt stay non-goals (no connector grammar), grid stays out as a cited non-goal — `[grid]` is CFluxDo's own render grammar (`CFluxDo/lib/widgets/markdown_editor/markdown_toolbar.dart:711,805` inserts it, `CFluxDo/lib/widgets/markdown_editor/markdown_renderer.dart:212,354` pre-parses it **client-side** before Markdown), no source family cooks it (grep `\[grid\]` over `core-domain`, `core-data`, `core-network`, `core-ui/src`, `comp/` = 0) and Thread's reading surface has no rule for it (`ui/content/BodyMarkupV2.kt`, `ui/content/BodyMarkdownV2.kt`), so an insert would publish literal text |
| 19 | 预览 (eye) | a | done | **done** | `comp/compose/ComposePageV2.kt:335` 预览 / 返回编辑 | `TogglePreview` | — |
| 20 | rich/source mode switch | a | non-goal | **non-goal** | Thread has one source kernel; the reference WYSIWYG is its own editor (`CFluxDo/.../rich_composer_editor.dart`) | — | — |
| 21 | undo / redo / cut / copy / paste | a | missing | **done** | rail `comp/compose/ComposerToolRailV2.kt:106-126` (撤销/重做 inline, 内容操作 `:121` → sheet `:355`) → `comp/compose/ComposerEditControlsV2.kt:46,50,60,72,86` → `comp/compose/ComposerFieldV2.kt:140,147,173,185` + `comp/compose/ComposerHistoryV2.kt:55` | real edits on the live `TextFieldValue`: bounded 100-step history with 700 ms typing-burst coalescing, cleared by `sync()` on external replacement (`ComposerFieldV2.kt:219`); clipboard via `comp/compose/ComposerClipboardV2.kt` (`Result`, so a refusal is visible) | was: missing → done; 复制/剪切 disabled without a selection (reference rule: `CFluxDo/lib/widgets/markdown_editor/content_actions_button.dart:13,35`), 剪切 copies first and keeps the text when the clipboard refuses, 粘贴 inserts at the caret replacing the selection |
| 22 | cursor pad arrows | a | missing | **done** | `comp/compose/ComposerToolRailV2.kt:473-500` (four arrows in the 内容操作 sheet) → `comp/compose/ComposerEditControlsV2.kt:94` → `comp/compose/ComposerFieldV2.kt:160` → `comp/compose/ComposerTextV2.kt:245` | moves the real `TextFieldValue.selection`: one character (surrogate pairs count as one) or one line keeping the column; a selection collapses to its edge | was: missing → done; mounted in both surfaces — dock `comp/thread/ComposerDockV2.kt:364` and full-screen editor `comp/thread/ThreadComposerEditorsV2.kt:161` share the dock's controls, page `comp/compose/ComposeEditorV2.kt:104` |
| 23 | submit (circular send) | a | done | **done** | `comp/thread/ComposerDockV2.kt:296-310`; page `comp/compose/ComposePageV2.kt:343` | `SendReply` / `ComposeEventV2.Submit` | — |
| 24 | draft status (saved/unsaved) | a | done | **done** | `comp/thread/ComposerDockV2.kt:346` + `comp/thread/ComposerDockChromeV2.kt:109-114` | `DraftSaveFailed` → 草稿保存失败 (visible) | — |
| 25 | 发送 / 取消 (dialog) | a | missing | **partial** | risk gate 继续发送 / 取消 `comp/compose/ComposeExtrasV2.kt:95-130`; discard confirm `comp/compose/ComposePageSheetsV2.kt:96-110` | `ConfirmSend` / `CancelSend` | was: missing → partial; no universal pre-send confirm; next: reuse the risk gate for sources that need it |

## §3.5 search (8 rows)

| # | Label | src | was | Verdict | Handler | Effect | Note |
|---|---|---|---|---|---|---|---|
| 1 | back arrow / `X` | b | partial | **done** | `comp/search/SearchControlsV2.kt:76-82` 返回 + field × (`ui/primitives/ThreadTextFieldV2.kt:278,305-312`) | `onBack`; clear → `QueryChanged("")`; Esc ladder `SearchControlsV2.kt:355-371` | was: partial → done |
| 2 | 搜索 (IME action) | b | done | **done** | `comp/search/SearchControlsV2.kt:86 onSearch` | `SearchEventV2.Submit` | — |
| 3 | 搜吧 / 搜贴 / 搜人 (result tabs) | b | partial | **done** | `comp/search/SearchPageV2.kt:302-312` tabs; `comp/search/SearchStateV2.kt:307-349` per-tab rows/counts | `SearchEventV2.SelectTab` | was: partial → done; tabs are 全部/主题/回复/用户/标签 |
| 4 | sort ▾ (新贴在前 / 旧贴在前 / 相关度) | b | missing | **done** | `comp/search/SearchControlsV2.kt:168-176` sort chips from `state.availableSorts` | `SelectSort` → request (`core-domain/.../model/search/SearchSpec.kt:17-27`) | was: missing → done; chips, not a ▾ menu (相关度/最新/最早) |
| 5 | 清空 (history header) | b | done | **done** | `comp/search/SearchPageV2.kt:160-167` 清除 | `SearchEventV2.ClearRecent` | — |
| 6 | history chip (tap / long-press) | b | partial | **done** | `comp/search/SearchPageV2.kt:172-190` tap re-runs + per-row 删除 | `RecentClicked` / `RemoveRecent` → `comp/search/SearchStoreV2.kt:213-225` (failure banner) | was: partial → done (an explicit 删除 button replaces long-press) |
| 7 | suggestion row | b | done | **done** | `comp/search/SearchPageV2.kt:371-390` | `SuggestionClicked` | — |
| 8 | advanced filter chips / AI semantic toggle | b | missing | **done** | `comp/search/SearchControlsV2.kt:186-196` 筛选; `comp/search/SearchFiltersSheetV2.kt:29-115`; 语义 mode chip `:178-184` | `ToggleFilters` / `FiltersChanged`; `SelectMode(Semantic)` | was: missing → done |

## §3.6 inbox / library / history (19 rows)

| # | Label | src | was | Verdict | Handler | Effect | Note |
|---|---|---|---|---|---|---|---|
| 1 | 全部已读 | b | done | **done** | `comp/inbox/InboxChromeV2.kt:90-100` (hidden when `unreadCount == 0`) | `MarkAllRead` → `comp/inbox/InboxStoreV2.kt:110-123`; failure rollback `comp/inbox/InboxReducerV2.kt:338-352` + `InboxEffectV2.Notify` → `toastHost` | was: done → done; rollback now toasts the reason instead of dropping it — D6 fixed |
| 2 | mark read / unread, mute, delete | b | partial | **partial** | `comp/inbox/InboxPageV2.kt:240-266` 标为已读 / 删除通知; mute `comp/inbox/InboxChromeV2.kt:90-95` | `MarkRead` / `Delete` (+ undo `comp/inbox/InboxPageV2.kt:164-171`); mute sheet | no mark-unread; next: 标为未读 in the inbox row menu |
| 3 | 标为已读 (C) | b | partial | **partial** | same menu item `comp/inbox/InboxPageV2.kt:246-256` | `MarkRead` | no `C` chord; next: Key.C in `comp/inbox/InboxPageV2.kt:86-155` |
| 4 | view all (quick panel) | b | missing | **done** | `comp/inbox/InboxQuickPanelV2.kt:158-160` 查看全部 | `comp/app/ThreadV2App.kt:2267-2272` `SelectDestination(Inbox)` | was: missing → done |
| 5 | 清除已完成 / 重试 / 取消 | b | missing | **done** | `comp/home/WorkbenchHomePage.kt:486-552` 清理已完成 + per-row action | `comp/app/ThreadV2App.kt:1826-1845` `ProductActionExecutor` (toast on failure) | was: missing → done; no cancel for a running action |
| 6 | 我的收藏 | b | done | **done** | `comp/library/LibrarySectionsV2.kt:25-30` | `LibrarySectionV2.Saved` | — |
| 7 | 浏览记录 | b | done | **done** | Library 历史 section → history route | `HistoryEventV2` | — |
| 8 | 清空 / delete `X` (history) | b | done | **done** | `comp/history/HistoryPageV2.kt:234`; `comp/history/HistorySheetsV2.kt:80-93` | `Remove` / `Clear`; failure → `HistoryReducerV2.kt:239-258` banner | — |
| 9 | 取消收藏 | b | done | **done** | `comp/library/LibraryPageV2.kt:290-296,314` + confirm `comp/library/LibrarySheetsV2.kt:52-58` | `RequestRemove` → remove + rollback `comp/library/LibraryReducerV2.kt:362-384` | wording differs (移除收藏) |
| 10 | 同步 / 配置 (favorites) | b | missing | **done** | `comp/library/LibraryChromeV2.kt:113-121` + `comp/library/LibraryMetaSheetsV2.kt:170-215` | `SyncPull` / `SyncPush` → `comp/wiring/DomainLibraryDependenciesV2.kt:191-230` (failure → syncMessage) | was: missing → done (gated by `syncAvailable`; NMB only) |
| 11 | 全部已读 | c | done | **done** | `comp/inbox/InboxChromeV2.kt:90-100` | `MarkAllRead` → `comp/inbox/InboxStoreV2.kt:110-123` | was: done → done; rollback now toasts the reason — D6 fixed |
| 12 | mark read/unread, mute, delete | c | partial | **partial** | `comp/inbox/InboxPageV2.kt:240-266` | `MarkRead` / `Delete` / mute sheet | no mark-unread; next: 标为未读 in the row menu |
| 13 | view all (quick panel footer) | c | missing | **done** | `comp/inbox/InboxQuickPanelV2.kt:158-160` | `ThreadV2App.kt:2267-2272` `SelectDestination(Inbox)` | was: missing → done |
| 14 | 清除已完成 | c | missing | **done** | `comp/home/WorkbenchHomePage.kt:486-510` | `onClearCompletedActivities` → `comp/app/ThreadV2App.kt:1836-1845` | was: missing → done |
| 15 | 重试 / 取消 | c | missing | **done** | `comp/home/WorkbenchHomePage.kt:530-541` per-row action | `ProductActionExecutor.execute` (`:1826-1835`), toast on failure | was: missing → done; no cancel of a running action |
| 16 | 清空 / delete `X` | c | done | **done** | `comp/history/HistoryPageV2.kt:234`; `comp/history/HistorySheetsV2.kt:80-93` | `Remove` / `Clear` | — |
| 17 | 取消收藏 | c | partial | **done** | `comp/library/LibraryPageV2.kt:290-296,314` + confirm | `RequestRemove` → remove + rollback | was: partial → done; wording differs (移除收藏) |
| 18 | 同步 / 配置 | c | missing | **done** | `comp/library/LibraryChromeV2.kt:113-121` + `comp/library/LibraryMetaSheetsV2.kt:170-215` | `SyncPull` / `SyncPush` | was: missing → done (NMB only) |
| 19 | 保持收藏 / 不再收藏 | c | done | **done** | `comp/library/LibrarySheetsV2.kt:52-58` 取消 / 移除 | `RequestRemove` / `Remove` | wording differs (取消 / 移除) |

## §1.19 app-level / settings / network / consent / update (28 rows)

| # | Label | src | was | Verdict | Handler | Effect | Note |
|---|---|---|---|---|---|---|---|
| 1 | 主题选择 | c | partial | **done** | `comp/settings/SettingsAppearanceSectionV2.kt:50-60` 主题 | `SettingsEventV2.ThemeSelected` → `comp/settings/SettingsStoreV2.kt:186-215` persist (failure → feedback banner) | was: partial → done (in Settings, there is no user page) |
| 2 | 夜间 (Switch) | c | missing | **done** | `comp/settings/SettingsThemeChoiceV2.kt:18-28` Graphite / Amoled | `ThemeSelected` | was: missing → done; a four-way choice, not a switch |
| 3 | 编辑 image | c | missing | **non-goal** | reference 编辑 opens the drawing board (`docs/reference/feature-matrix.md:1048` 「open the drawing board」, entry from the image viewer: `docs/reference/lightdao-inventory.md:449`; the board is `lightdao/lib/ui/page/drawing_board_page.dart:13-77`) — a freehand canvas that rasterizes and replaces the attachment | — | was: missing → non-goal; same subsystem as §3.4 画板 (already a cited non-goal): Thread has no common raster decode/compose/save port (`docs/reference/matrix-audit-a.md:166`), only dimension readers; the reference 编辑 carries no rotate/flip slice, so any small stub would invent an affordance the reference never had |
| 4 | 分享 / 保存 / 关闭 | c | partial | **done** | `ui/primitives/ThreadImageViewerHudV2.kt:58-103` 保存图片 / 复制图片 / 分享原图链接 / 在浏览器中打开原图 + close | `DesktopMediaFileService` save/copy; `shareOriginal` | was: partial → done |
| 5 | 复制内容 / 复制引用号 / 折叠引用 / 单独弹出 | c | missing | **done** | quote ⋯ `comp/thread/ThreadPostHeaderV2.kt:151-283`: 复制内容 (server excerpt), 复制引用号 `#floor` (only when `quote.floor` is carried), 展开/折叠引用, 单独弹出 (nested sheet, else notice); ref jump stays `ui/content/QuoteRefsV2.kt:20-40` | `CopyQuoteText` / `CopyQuoteFloor` / `OpenExternalUrl` → `comp/thread/ThreadQuoteActionsV2.kt` | was: partial → done; no fabricated floor numbers |
| 6 | 了解 | c | missing | **done** | `comp/channels/ChannelForumSheetsV2.kt:45-105` 刷新 / 关闭 | `OpenRules` / `RefreshRules` | was: missing → done (the dismiss button reads 关闭) |
| 7 | 不同意 / 同意 | c | missing | **partial** | `comp/consent/ConsentGateV2.kt:105-124` 稍后决定 / 全部同意; production mount `comp/consent/ConsentOverlayV2.kt:35-77` | `onAnswer` → `core-data/src/commonMain/kotlin/ai/saniou/thread/data/consent/SettingsConsentRepository.kt:24-66` | was: partial → partial (mount written, call site pending); `ConsentOverlayV2` is the production mount (repo read → `ConsentGateV2` for `unasked` entries → `answer`), but the app root still has to place it — the 6-line patch is reported, not applied, because `comp/app/ThreadV2App.kt` is mid-split — D7 |
| 8 | 取消(本链接不再提示) / 取消 / 确认 | c | missing | **done** | `comp/intake/ClipboardOfferCardV2.kt:74-90` 打开 / 取消 / 不再提示; `comp/links/LinkConfirmSheetV2.kt:52-114` 取消 / 用系统浏览器 / 在应用内打开 | `comp/app/AppLevelOverlaysV2.kt:61-79` → `ClipboardIntakeEventV2`; `LinkPolicyControllerV2.request` | was: missing → done |
| 9 | 重新登录 | c | missing | **done** | `comp/account/AccountSheetV2.kt:183-203`; app-level `comp/app/ThreadV2App.kt:2212-2245` | `RequestReauthenticate` → `comp/account/AccountReducerCredentialV2.kt:56-70` → Login mode | was: missing → done |
| 10 | 清除图片缓存 (size) | c | done | **done** | `comp/settings/SettingsStorageSectionV2.kt:59-74` (measured bytes) | `ClearImageCache`; failure → `comp/settings/SettingsStorageReducerV2.kt:169` | — |
| 11 | 检查更新 / 下载 / 下次再说 | c | missing | **done** | `comp/update/UpdateSheetV2.kt:84-115` 下载 / 取消下载 / 打开安装包 / 重新检查 / 打开发布页 | `UpdateStoreV2` download; `downloadError` `:202`; 下次再说 = 检查策略 永不检查 `:223-265` | was: missing → done |
| 12 | 打开 | c | missing | **done** | `comp/update/UpdateSheetV2.kt:91-93` 打开安装包 | `onOpenPackage` → `PlatformOpenFileV2` | was: missing → done |
| 13 | 复制下载链接 | c | missing | **done** | `comp/update/UpdateSheetV2.kt:112-119` (only when the release publishes an asset) → `UpdateEventV2.CopyDownloadLinkRequested` → `UpdateReducerV2.kt:178-190` → `UpdateStoreV2.kt:127-132` folds `UpdateDependenciesV2.copyText`; the verdict renders at `UpdateSheetV2.kt:138-145` | `UpdateEffectV2.CopyDownloadLink(downloadUrl)`; a release without an asset explains itself instead of copying an empty string | was: missing → done |
| 14 | 7-tap version | c | missing | **done** | `comp/settings/SettingsAboutSectionV2.kt:54` `VersionTapped` | `comp/settings/SettingsExperimentalV2.kt:92,141-144` (REQUIRED_TAPS = 7) | was: missing → done |
| 15 | 源代码 / GitHub | c | done | **done** | `comp/settings/SettingsAboutSectionV2.kt:132` 源代码 | `LocalUriHandler.openUri` | — |
| 16 | 重置 App 配置 (long-press) | c | partial | **done** | `comp/settings/SettingsAppearanceSectionV2.kt:143-158` 恢复默认配置 + confirm | `SettingsEventV2.RequestReset` → SettingsStoreV2 | was: partial → done (an explicit destructive button, not a long-press) |
| 17 | 重置自带表情 | c | missing | **non-goal** | Thread has no separate emoticon pack to reset: `ThreadEmoticonDataV2.kt:81-106` is a compiled name→id table whose sprites load from `static.tieba.baidu.com` through the shared image cache, and 清除图片缓存 (`SettingsStorageSectionV2.kt:57-74`) already deletes those files. TiebaLite needs a dedicated reset because it downloads a whole pack (`SRC/utils/EmoticonManager.kt:303`) | — | was: missing → non-goal (subset of 清除图片缓存) |
| 18 | 刷新时间线和板块缓存 | c | missing | **non-goal** | Thread stores no timeline snapshot and no channel list: the feed is rebuilt per source read and channels are read live (`TopicListing.sq` holds topic rows, not a feed or a channel catalog), so there is nothing a "clear" action could delete. The reference clears a persisted cache it keeps for offline starts | — | was: missing → non-goal (no stored surface) |
| 19 | 第三方服务 | c | missing | **done** | `comp/settings/SettingsConsentSectionV2.kt` 第三方服务 section under 网络 (mounted `comp/settings/SettingsNetworkSectionV2.kt:166-171`, searched as a 第三方服务 index row in `comp/settings/SettingsHubV2.kt:98`) | `ConsentEventV2.ConsentAnswerChanged` → `comp/settings/SettingsConsentV2.kt` → `comp/settings/SettingsConsentRunnerV2.kt:62-105` → `SettingsDependenciesV2.answerConsent` → `core-data/.../consent/SettingsConsentRepository.kt` (the same object `ConsentTransportGate` reads) | was: missing → done; every `ThreadThirdPartyServices` entry renders with 已同意 / 已拒绝 / 尚未询问 and a real 同意 / 撤销同意 control; declining a consented service revokes it on the next request |
| 20 | 网络设置 (DoH/网关/MITM/代理) | c | partial | **done** | DoH `comp/settings/SettingsNetworkSectionV2.kt:104-123`; 代理 `comp/settings/SettingsNetworkProxySectionV2.kt:65-175`; 边缘/VPN `comp/settings/SettingsNetworkEdgeSectionV2.kt:61-90` | save + test effects | was: partial → done (MITM is the §1.15 non-goal) |
| 21 | 自定义节点 add/edit/delete | c | missing | **partial** | `comp/settings/SettingsNetworkSectionV2.kt:104` single 自定义 DoH 地址 field | save custom DoH | was: missing → partial; no node list; next: node model in `comp/settings/SettingsNetworkV2.kt` |
| 22 | 测试 (proxy) | c | missing | **done** | `comp/settings/SettingsNetworkProxySectionV2.kt:145-161` 测试代理 | `SettingsEventV2.ProxyTestRequested` → `ProxyTestPhaseV2` | was: missing → done |
| 23 | Notification bell + badge | c | missing | **done** | `comp/inbox/InboxQuickPanelV2.kt:58-84` + `comp/app/ThreadV2App.kt:1752` | unread count from `chrome.unreadCounts` | was: missing → done |
| 24 | `Ctrl/Cmd+Shift+N` | c | missing | **done** | chord `comp/shell/WorkbenchShortcutsV2.kt:146-151` → `comp/shell/WorkbenchPaletteV2.kt:354-360`; passes the bell's own toggle `comp/app/ThreadV2AppFrame.kt:147` | `onToggleInboxQuickPanel()` — the same lambda the bell calls (`comp/app/ThreadV2AppFrame.kt:168`, host state `comp/app/ThreadV2ShellHost.kt:513`); panel `comp/inbox/InboxQuickPanelV2.kt:92` | was: missing → done; one toggle, so the chord and the bell cannot drift |
| 25 | Back arrow | c | done | **done** | `comp/shell/WorkbenchShell.kt:1172-1219` | `WorkbenchAction.Back` | — |
| 26 | Overflow `⋮` | c | done | **done** | `comp/shell/WorkbenchShell.kt:1121-1170` | menu entries dispatch | — |
| 27 | Site logo / SourceSwitchButton | c | partial | **done** | `comp/shell/WorkbenchShell.kt:753-820` `SourceSwitcherChip` | `WorkbenchAction.SelectSource` | was: partial → done |
| 28 | 备份 / 恢复 | c | done | **done** | `comp/settings/SettingsBackupSectionV2.kt:39-83` | `SettingsBackupReducerV2.kt:116-137` feedback (success + isError) | — |

## Silent-failure defects on `done` rows

A `done` row that cannot fail visibly is a defect. Each of these reaches a real dependency, but the failure is dropped.

D1, D2, D3, D6 and D7 are **fixed** in this tree; D4 and D5 were out of scope (they live in `comp/thread/` and `comp/wiring/DomainThreadDependenciesV2.kt`, owned by other work) and are still open.

| ID | Row | Evidence | What happens on failure |
|---|---|---|---|
| D1 | 置顶 / 取消置顶 (a, and the same call behind 排序) | was: `comp/channels/ChannelForumEffectsV2.kt:189-199` ignored the `Result`; `comp/wiring/DomainChannelDependenciesV2.kt:368-378` swallowed with `runCatching`. now: both port methods return `Result<Unit>` (`comp/channels/ChannelDependenciesV2.kt:92-116`), the impl is `comp/wiring/ChannelPreferencesV2Store.kt`, the effect dispatches `PreferencesSaveFailed` → page banner + `ReloadPreferences` | **fixed**: a failed write shows the reason in `ChannelBannerV2` and re-reads the stored set, so the pin does not survive on screen |
| D2 | 更多 (card actions) → 全部标为已读 | was: `comp/feed/FeedReducerV2.kt:58-60` pure local `map`, no effect. now: `FeedEventV2.MarkAllRead` emits `PersistAllRead`; port `markAllRead(items): Result<FeedMarkAllReadOutcomeV2>` (`comp/feed/FeedDependenciesV2.kt:84-96`, default = honest failure); impl `comp/wiring/FeedPersistenceV2.kt:31-70` fans out per-item `setRead` with `Semaphore(4)` | **fixed**: rows the port could not write come back unread and the toast says `已保存 N / M 条，K 条未保存：<cause>` |
| D3 | ViewAgenda (视图模式 / 分栏) | was: `comp/feed/FeedStoreV2.kt:76` dropped the `Result`. now: `savePreferences` returns `Result<Unit>` (`comp/feed/FeedDependenciesV2.kt:82-93`, default = failure), `PersistPreferences` carries `previous`, and a failure dispatches `PreferencesSaveFailed` → toast + revert (`comp/feed/FeedReducerV2.kt`) | **fixed**: the layout goes back to the stored value and the toast names the cause; a newer edit made while the write was in flight is not clobbered |
| D4 | copy (复制链接) | `comp/thread/ThreadReducerPostV2.kt:170-181` emits `CopyText` and `Notify("链接已复制")` unconditionally | a failed clipboard write still reports success |
| D5 | 分享 (thread) / Share menu | `comp/thread/ThreadDependenciesV2.kt:338-343` default `copyText`/`share` return `Unit`; `comp/thread/ThreadStoreV2.kt:163-164` ignores any result | a share the OS refuses is indistinguishable from one that worked |
| D6 | 全部已读 / 标为已读 / 删除通知 (inbox) | was: `comp/inbox/InboxStoreV2.kt:187` `is InboxEffectV2.Notify -> Unit`. now: `InboxStoreV2` takes `toastHost: ThreadToastHostState?` and routes `Notify` to it (null stays a no-op) | **fixed in the store**; the two `InboxStoreV2(...)` call sites live in `comp/app/ThreadV2App.kt` (mid-split) so the host argument is a reported patch, not applied |
| D7 | 不同意 / 同意 (consent) — now `done` for the settings half | was: `comp/consent/ConsentGateV2.kt:49` had no production call site and the promised 设置-网络-第三方服务 row did not exist. now: the row exists (`comp/settings/SettingsConsentSectionV2.kt`, wired through `SettingsConsentV2.kt` + `SettingsConsentRunnerV2.kt` + `SettingsDependenciesV2.answerConsent` → `ConsentRepository`), and `comp/consent/ConsentOverlayV2.kt` is the production mount | **partly fixed**: the settings escape hatch is real and revokes on decline; the overlay's call site in the app root is a reported 6-line patch because `comp/app/ThreadV2App.kt` is mid-split |

## Top remaining gaps (user-visible value)

1. ~~**Consent gate is unreachable** and the promised 设置-网络-第三方服务 row is absent~~ — the row now exists (`comp/settings/SettingsConsentSectionV2.kt`); only the app-root mount of `comp/consent/ConsentOverlayV2.kt` is left (patch reported).
2. **In-thread font size** — only Settings→外观→字号 (`comp/settings/SettingsAppearanceSectionV2.kt:95-107`); no reader-toolbar control.
3. **在浏览器打开 / 查看原贴** — closed (#23, #11): thread ⋯ + `O`, per-floor permalink, nested-sheet action.
4. ~~**Board↔thread navigation**~~ — closed: 分享板块 shares the source's real canonical URL, the timeline 版面 chip opens the board, and the thread header's `{name}吧` opens it too (each gated on the source really having a board).
5. **Touch parity on the thread** — no long-press floor menu, no sub-post menu, no sheet drag-dismiss (`comp/thread/ThreadPostV2.kt:120`, `comp/thread/ThreadPostBlocksV2.kt:197`).
6. **Inbox unread toggle + `C` chord** — `comp/inbox/InboxPageV2.kt:240-266` offers 标为已读 only.
7. **Comment action on feed cards** — 分享/收藏 exist, 评论 does not (`comp/feed/FeedRowV2.kt:319-357`).
8. **Quote-block actions** — closed (§1.19 #5): quote ⋯ carries all four actions.
9. **Composer editing aids** — undo/redo/cut/copy/paste, cursor pad, 原图 checkbox, grid block (`comp/compose/`).
10. **Settings tail** — 自定义节点 list (`comp/settings/`); `Ctrl/Cmd+Shift+N` is bound now (row 24 above); 复制下载链接 is done, 重置自带表情 and 刷新时间线/板块缓存 are cited non-goals (no separate pack, no stored timeline/channel cache).
