# lightdao (氢岛) — Reference Inventory

Source read directly from `/home/jichang/workspace/github/0-saniou/lightdao` at commit on disk
(`pubspec.yaml:5` → `version: 1.5.0+51`, `pubspec.yaml:8` → `sdk: ^3.8.1`, CI pins Flutter
`3.32.4`, `.github/workflows/code_quality.yaml`). 143 Dart files, ~20,808 LOC under `lib/`.

## Coverage summary (counts used below)

- **Endpoints:** 18 network endpoints — 15 against X岛 infrastructure (13 live + the dead
  `Api/ref` JSON and `nmb.ovear.info` notice JSON) and 3 third-party (Google CSE, GitHub release
  API, GitHub APK asset) — plus 2 image-CDN URL patterns (`thumb/`, `image/`) and a CDN speed-test
  probe that reuses #1/#8.
- **Screens:** 21 live route-level screens + 1 legacy dead screen (`ThreadPage`).
- **Modal surfaces:** 29 dialogs / bottom sheets / overlays.
- **Reusable widgets:** 21 table rows / 30 distinct classes.
- **Gestures & interactions:** 38 behaviours (no keyboard shortcuts at all).

---

Legend for citations: `path:line`. All paths are repo-relative to the lightdao root.

---

## 1. Module / package graph

### 1.1 Directory map (LOC)

| Path | LOC | Role |
|---|---|---|
| `lib/main.dart` | 432 | Bootstrap, Hive adapter registration, theme assembly, consent gate, clipboard intake, launch update check |
| `lib/data/` | 2,119 | Hive-persisted models (`setting.dart` 859, `phrase.dart` 278, `thread_filter.dart` 52, `trend_data.dart`, `daily_trend.dart`, `update_policy.dart`, `third_party_consent.dart`) + `xdao/` wire models |
| `lib/data/xdao/` | 945 | `reply.dart` 141, `thread.dart` 118, `forum.dart` 161, `ref.dart` 138, `timeline.dart` 51, `feed_info.dart` 96, `post.dart`, `notice_info.dart` |
| `lib/utils/` | 2,509 | `xdao_api.dart` 1011 (all HTTP), `page_manager.dart` 661 (paging state machine), `xdao_cdn.dart` 58, `google_cse_api.dart` 127, `update_checker.dart` 106, `update_downloader.dart`, `kv_store.dart` 137, `throttle.dart` 131, `content_widget_factory.dart` 113, `time_parse.dart`, `bench_flags.dart`, `frame_log.dart` |
| `lib/ui/page/` (top level) | 7,799 | `thread2.dart` 1556, `forum_page.dart` 1524, `thread.dart` 1253 (legacy), `more_page.dart` 1058, `trend_page.dart` 554, `drawing_board_page.dart` 403, `xdao_image_viewer.dart` 397, `app_page.dart` 361, `third_party_consent_page.dart` 340, `search.dart` 298, `pop_ref_view_page.dart` 55 |
| `lib/ui/page/more/` | 2,232 | `setting.dart` 1032, `cookies_management.dart` 387, `about.dart` 317, `theme_selector.dart` 255, `replys.dart` 121, `filters.dart` 62, `icon_select.dart` 58 |
| `lib/ui/page/debug/` | 632 | `reply_dialog.dart` 322, `tsukuyomi_test.dart` 310 |
| `lib/ui/widget/` | 4,140 | `util_funtions.dart` 1288 (reply sheet), `ref_view.dart` 580, `top_bar.dart` 424, `sharp_stretch.dart` 415, `reply_item.dart` 363, `previewable_image.dart` 248, `drag_dismissible.dart` 235, `scroll_hide_bar.dart` 133, `line_limited_html_widget.dart` 130 |
| `packages/anchored_slivers` | 1,218 | In-repo path package: anchored SliverList + anchored masonry grid + floating header |
| `packages/tsukuyomi_list` | 7,705 | Vendored fork of Flutter list machinery (variable-extent list with `initialScrollIndex`, `sliverLeading`) |
| `packages/flutter_cached_network_image` | submodule | `.gitmodules` → `https://github.com/lxchx/flutter_cached_network_image`; forked `cached_network_image` (dependency_overrides at `pubspec.yaml:94`) |

### 1.2 Internal packages

- `anchored_slivers` (`packages/anchored_slivers/pubspec.yaml`, `version: 0.1.0-dev`, requires Flutter ≥3.32.0).
  Exports (`packages/anchored_slivers/lib/anchored_slivers.dart`): `SliverAnchorController`
  (`lib/src/controller.dart:11`, fields `anchorIndex`, `pinnedIndex`), `SliverAnchoredFloatingHeader`
  (`lib/src/floating_header.dart`), `SliverAnchoredList` / `SliverAnchoredMasonry`
  (`lib/src/widgets.dart:25`, `:115`), render objects `RenderSliverAnchoredList`,
  `RenderSliverAnchoredMasonry` (`lib/src/render_sliver_anchored.dart`).
  Purpose: keep the item under a fixed "anchor line" pixel-still when items above/below change size
  (prepending previous pages, expanding refs). Used by `forum_page.dart:485`,
  `thread2.dart:989,1082`, `trend_page.dart:1..`, `more/replys.dart:1`.
- `tsukuyomi_list` (`packages/tsukuyomi_list`): own copies of `scrollable.dart`, `viewport.dart`,
  `scroll_activity.dart`, `interactive_viewer.dart` under `lib/src/tsukuyomi/` plus Flutter-derived
  originals under `lib/src/flutter/`. Used only by `search.dart:13` (results list) and
  `debug/tsukuyomi_test.dart:5`. Provides `TsukuyomiListScrollController`, `initialScrollIndex`,
  `sliverLeading`/`sliverTrailing`.

### 1.3 Dependencies actually used (declared in `pubspec.yaml`)

| Dependency | Used in | Purpose |
|---|---|---|
| `provider ^6` | 19 files, e.g. `main.dart:26`, `data/setting.dart:440` | single `ChangeNotifier` (`MyAppState`) + `Provider.of` reads |
| `breakpoint ^1.2` | 17 files | `Breakpoint.fromMediaQuery(context)`, `WindowSize.xsmall/small/medium`, `gutters` |
| `hive ^2.2.3` | `data/*`, `utils/kv_store.dart` | persistence (`hive_flutter` declared but unused) |
| `http ^1` | `utils/xdao_api.dart`, `utils/google_cse_api.dart`, `utils/update_checker.dart` | all JSON/HTML calls |
| `dio ^5.8` | `update_checker.dart:2`, `update_downloader.dart:2`, `more/about.dart:4` | APK download w/ progress + CancelToken |
| `flutter_widget_from_html ^0.15` | 10 files | renders NMBXD HTML content, titles, board names, 版规 |
| `flutter_cache_manager ^3.3` | `data/global_storage.dart` | image cache (30 d) and thread-json cache (5 d) |
| `cached_network_image` (path fork) | `previewable_image.dart`, `xdao_image_viewer.dart`, `search.dart` | image loading w/ progress |
| `skeletonizer ^2` | `forum_page.dart:1077`, `thread2.dart:968`, `ref_view.dart` | shimmer skeleton placeholders |
| `photo_view ^0.14` | `xdao_image_viewer.dart:12,153` | pinch-zoom image viewer |
| `share_plus ^10` | `forum_page.dart`, `thread2.dart`, `more/about.dart`, `xdao_image_viewer.dart` | share thread URL / image file |
| `swipeable_page_route ^0.4` | 7 files | iOS-style swipe-back page route option |
| `dynamic_color ^1.7` | `main.dart:72`, `more/theme_selector.dart:1` | Material You wallpaper colors |
| `dropdown_button2` | `util_funtions.dart:3` (board + cookie pickers), `more/setting.dart:4` (start board) | pill-shaped dropdowns |
| `reorderable_grid` | `util_funtions.dart:19` | reorder phrases in reply sheet |
| `flutter_hooks` | `forum_page.dart:6` (`HookBuilder`/`useState` for reorder mode) | local state in drawer |
| `flutter_staggered_grid_view` | `trend_page.dart:4` | non-sliver masonry for the fixed-app-bar branch |
| `image_picker` | `util_funtions.dart`, `drawing_board_page.dart`, `cookies_management.dart` | gallery picks (reply image, QR image) |
| `file_picker` | `more/setting.dart` | backup save/restore |
| `gal ^2.3` | `xdao_image_viewer.dart`, `drawing_board_page.dart` | save image to system gallery |
| `permission_handler ^12` | `xdao_image_viewer.dart:16`, `more_page.dart:21` | storage/photos/phone permissions |
| `mobile_scanner ^7` + `flutter_qr_reader_plus` | `cookies_management.dart:7,8` | live QR scan + decode from image |
| `variable_app_icon ^0.0.3` | `main.dart:27`, `more/icon_select.dart:6` | switch launcher icon (6 aliases) |
| `url_launcher` | `more_page.dart:23`, `about.dart`, `consent page` | open nmbxd Member page / repo / homepage |
| `loader_overlay ^4` | `main.dart:147` wraps app; `util_funtions.dart`, `more_page.dart`, `data/setting.dart` | blocking loading overlay |
| `synchronized` | `utils/throttle.dart:3` | locks in `IntervalRunner` |
| `intl` | `time_parse.dart`, `trend_page.dart` | date formatting |
| `html ^0.15` | `xdao_api.dart:12`, `data/xdao/ref.dart:2` | ref-page DOM parsing |
| `crypto` | `utils/uuid.dart` | SHA-256 device-derived subscription UUID |
| `package_info_plus` | `main.dart`, `about.dart` | version display / compare |
| `path_provider` | `update_checker.dart`, `drawing_board_page.dart`, `xdao_image_viewer.dart` | temp/download dirs |
| `path` | `more/setting.dart` | join backup path |

Declared but **not imported anywhere** under `lib/`: `google_nav_bar`, `hidable`,
`transparent_image`, `saver_gallery`, `flutter_image_gallery_saver`, `chewie`,
`shared_preferences`, `json_annotation`/`json_serializable` (no `@JsonSerializable` in tree).

### 1.4 State management

- One global store: `MyAppState with ChangeNotifier` (`lib/data/setting.dart:440`), created in
  `main()` (`lib/main.dart:56`) and provided at the root via `ChangeNotifierProvider`
  (`lib/main.dart:68`).
- `MyAppState.setState(fn, {markRebuild = true})` (`lib/data/setting.dart:447-462`) is the write
  path: it captures `baseCdn`/`refCdn`/`consentedServices` before mutating, re-applies network
  settings when those changed (`applyNetworkSettings()`), optionally `notifyListeners()`, then
  `await saveSettings()` (Hive write on every mutation).
- Read sites use `Provider.of<MyAppState>(context)` (rebuild) or `listen: false` (actions); 19 files
  import provider. No Riverpod/Bloc/GetX, no `InheritedWidget` of its own, no streams.
- Sub-state notifications are `ValueNotifier`s, not Providers:
  - `PageManager.previousPageStateNotifier` / `nextPageStateNotifier` hold `PageState`
    (`page_manager.dart:73-74`, sealed states `PageHasMore`/`PageFullLoaded`/`PageLoading`/`PageError`
    at `:12-41`).
  - `ValueNotifier<ForumSelection> _forumSelectionNotifier` shared by `AppPage` and `ForumPage`
    (`app_page.dart:43`, `forum_page.dart:26`).
  - `ValueListenableBuilder` rebuilds around each notifier; page-level `setState` is triggered from
    notifier listeners via `addPostFrameCallback` (`forum_page.dart:150-157`).
- Animation/scroll controllers are per-page objects: `ScrollHideController`
  (`scroll_hide_bar.dart:12`), `SliverAnchorController` (`packages/anchored_slivers/lib/src/controller.dart:11`),
  `TabController` (`theme_selector.dart:22`), `PageController` (`xdao_image_viewer.dart:48`).
- Screen widgets frequently are `StatefulWidget` + `StatefulBuilder` closures for dialog-local state
  (e.g. `more_page.dart:84`, `util_funtions.dart:92`).

### 1.5 Routing / navigation

- No named routes, no `onGenerateRoute`, no `Router`/`go_router`. Everything is imperative
  `Navigator.push` with a route built inline.
- Route factory: `MyAppState.createPageRoute({required WidgetBuilder builder})`
  (`setting.dart:493-499`) → `SwipeablePageRoute` when `setting.enableSwipeBack` else
  `MaterialPageRoute`. Several files duplicate this same conditional locally
  (`more_page.dart:601-609`, `more/setting.dart:225-233`, `ref_view.dart:110-118`,
  `thread2.dart:650-665`).
- Predictive back: `ThemeData.pageTransitionsTheme` uses `PredictiveBackPageTransitionsBuilder`
  for Android when `setting.predictiveBack` (`main.dart:155-160`, dark theme `:167-172`); manifest
  sets `android:enableOnBackInvokedCallback="true"` (`AndroidManifest.xml:9`).
- Shell navigation: `AppPage` keeps four pages alive in an `IndexedStack`
  (`app_page.dart:320`): `ForumPage`, `starPage(context)`, `TrendPage`, `MorePage` (`:78-83`);
  destinations declared at `:180-200` (板块/收藏/趋势/更多).
- Thread entry is centralized: `MyAppState.navigateThreadPage2(...)`
  (`setting.dart:750-843`) — prefers `viewHistory` (page + reply id), else a supplied `ThreadJson`,
  else fetches page 1 behind `loaderOverlay` and pushes `ThreadPage2`.
- Clipboard deep-link substitute: `main.dart:227` `threadUrlRegex =
  r'(https?:\/\/)?www\.nmbxd1?\.com\/(m\/)?t\/(\d+)'`; on launch and on `AppLifecycleState.resumed`
  (`main.dart:427-431`) reads the clipboard and offers 「检测到串链接」 dialog (`main.dart:375-412`)
  with 取消(本链接不再提示) / 取消 / 确认.
- No OS-level deep links: `AndroidManifest.xml` has no `VIEW`/`BROWSABLE` intent filter (only
  `queries` for `https`, `:190-197`); `ios/Runner/Info.plist` has no `CFBundleURLSchemes`.
- Back handling specifics: `PopScope(canPop: false)` in image viewer (`xdao_image_viewer.dart:89`),
  drag-dismissible (`drag_dismissible.dart:210`), drawing board (`drawing_board_page.dart:337`),
  APK download dialog (`about.dart:183`), consent first run (`third_party_consent_page.dart:49-50`).

### 1.6 Persistence

- `PersistentKVStore<int, LightDaoSetting>('SettingsProvider')` (`setting.dart:441`) → Hive box
  `KVStore::SettingsProvider`, single key `0`, file opened in app documents dir
  (`kv_store.dart:105-109`).
- Adapters registered in `main()` (`main.dart:38-58`): `CookieSettingAdapter`,
  `LightDaoSettingAdapter`, `MaterialColorAdapter` (typeId 3), `ColorAdapter` (4),
  `LRUCacheAdapter<int, ReplyJsonWithPage>` (6), `ReplyJsonAdapter` (7),
  `ReplyJsonWithPageAdapter` (8, declared in the *legacy page* `thread.dart:65`),
  `ThreadUserDataAdapter`, `TimelineAdapter` (9), `ForumListAdapter` (11), `ForumAdapter` (10),
  `ForumThreadFilterAdapter` (12), `IdThreadFilterAdapter` (13), `UserHashFilterAdapter` (14),
  `TrendDataAdapter` (15), `PhraseAdapter` (16), `FavoredItemTypeAdapter` (17),
  `FavoredItemAdapter` (18).
- Settings schema: `LightDaoSetting` (`setting.dart:73`) with `@HiveField` 0–50 — cookies,
  currentCookie, refCollapsing/refPoping, dark-mode flags, isCardView, collapsedLen, theme colors,
  dynamicThemeColor, viewHistory, replyHistory, starHistory, threadUserData, selectIcon, feedUuid,
  useAmoledBlack, fontSizeFactor, dividerBetweenReply, cacheTimelines, cacheForumLists,
  fixedBottomBar, displayExactTime, favoredForums (deprecated), threadFilters, latestTrend,
  dragToDissmissImage, dontShowFilttedForumInTimeLine, phrases, enableSwipeBack,
  initForumOrTimelineId/initIsTimeline/initForumOrTimelineName, predictiveBack, columnWidth,
  isMultiColumn, viewPoOnlyHistory, seenNoticeDate (unused), phraseWidth, fetchTimeout,
  favoredItems, forumFontSizeFactor, checkUpdateOnLaunch, baseCdn, refCdn, updatePolicy,
  askedServices, consentedServices.
- In-memory LRUs serialized into Hive: `LRUCache<int, ReplyJsonWithPage>(5000)` for `viewHistory`
  and `viewPoOnlyHistory` (`setting.dart:298`, `:354`), `LRUCache` implementation at `kv_store.dart:6`
  (head = newest; read promotes; `capacity == -1` = unbounded).
- Backup: `MyAppState.exportSettingToFile` / `importSettingFromFile` (`setting.dart:466-477`) copy
  the Hive box file; UI at `more/setting.dart:768-836` (`lightdao_backup_YYYYMMDD.hive` via
  `file_picker`).
- Network caches:
  - `MyImageCacheManager` key `MyImagelibCachedImageData`, `stalePeriod: 30 days` (`data/global_storage.dart:7-17`).
  - `MyThreadCacheManager` key `MyThreadlibCachedImageData`, `stalePeriod: 5 days` (`:19-29`);
    used for thread JSON and ref HTML by URL (`xdao_api.dart:495`, `:686`).
  - `noticeCacheManager` key `notice`, 30 min, `maxNrOfCacheObjects: 1` (`xdao_api.dart:983-991`).
- `shared_preferences` is declared but never used.

### 1.7 Code generation

- `hive_generator: 2.0.1` + `build_runner`; generated files `lib/data/*.g.dart`
  (`setting.g.dart` 378 lines, `thread_filter.g.dart`, `trend_data.g.dart`, `phrase.g.dart`,
  `data/xdao/forum.g.dart` 129, `data/xdao/timeline.g.dart` 53). `analysis_options.yaml` excludes
  `**/*.g.dart`.
- `json_serializable` is declared but unused (all `fromJson` factories are hand-written, e.g.
  `data/xdao/reply.dart:36-63`, `thread.dart:25-61`).
- CI regenerates with `flutter pub run build_runner build --delete-conflicting-outputs`
  (`.github/workflows/code_quality.yaml`).

---

## 2. API / transport inventory

### 2.1 Hosts

| Constant / use | Value | Code |
|---|---|---|
| Default base API (JSON) | `https://api.nmb.best` | `utils/xdao_api.dart:39` |
| Posting host | `https://www.nmbxd.com` | `:40` |
| `getLastPost` host | `https://www.nmbxd1.com` | `:41` |
| Ref HTML host | `https://www.nmbxd1.com` | `:42` |
| Official base (consent-off) | `https://www.nmbxd.com` | `utils/xdao_cdn.dart:4` |
| Official ref (consent-off) | `https://www.nmbxd1.com` | `utils/xdao_cdn.dart:7` |
| Base candidates | `api.nmb.best`, `www.nmbxd.com`, `www.nmbxd1.com`, `api.nmb.fastmirror.org` | `xdao_cdn.dart:16-21` |
| Ref candidates | `www.nmbxd.com`, `www.nmbxd1.com` | `xdao_cdn.dart:24-27` |
| Image CDN | `https://image.nmb.best/thumb/<img><ext>`, `.../image/<img><ext>` | `previewable_image.dart:151,160,240-241`, `xdao_image_viewer.dart:76,143` |
| Notice | `https://nmb.ovear.info/nmb-notice.json` | `xdao_api.dart:1000` |
| Search | `https://www.googleapis.com/customsearch/v1` | `google_cse_api.dart:113` |
| Update API | `https://api.github.com/repos/lxchx/lightdao/releases/latest` | `update_checker.dart:26-27` |
| APK asset | `browser_download_url` of asset named `app-release.apk` | `update_checker.dart:47-52` |

No proxy, no DoH, no custom DNS, no `HttpOverrides`, no certificate pinning. `http.Client` is shared
per module and injectable for tests (`xdao_api.dart:26`, `google_cse_api.dart:9`). Cleartext is
allowed at the platform level (`AndroidManifest.xml:7` `android:usesCleartextTraffic="true"`).

### 2.2 CDN resolution and consent gating

- `applyCdnSetting(baseCdn, refCdn)` (`xdao_api.dart:158-166`) normalizes values, remembers `auto`,
  and fires `_autoSelectCdns()` without awaiting.
- `_normalizeCdn` trims and strips a trailing `/`; empty or `auto` → fallback (`:168-177`).
- Auto speed test (`:181-231`): sequentially GETs `$host/Api/getForumList` (base) and
  `$host/Home/Forum/ref?id=1` (ref) with a 3 s timeout, accepts HTTP 200 **or 403**, records
  elapsed ms keyed by ms, keeps the smallest. Note the `Map<int,String>` keyed by elapsed-ms
  can collide, last write wins.
- Path segment differs per host: `_apiSegment(host)` returns `Api` when the host contains
  `nmbxd`, otherwise `api` (`:233-235`). So `api.nmb.best/api/thread` vs `www.nmbxd.com/Api/thread`.
- Post/ref/lastpost host selection (`:242-270`): if base contains `api.nmb.best`, posting goes to
  `www.nmbxd.com`, `getLastPost` to `www.nmbxd1.com`; ref HTML always `$refCdn/Home/Forum/ref`.
- Consent gate: `resolveEffectiveCdnSetting({thirdPartyConsented, storedBaseCdn, storedRefCdn})`
  (`xdao_cdn.dart:40-57`) returns the official pair when not consented — no third-party mirror and
  no auto-test (which would itself contact mirrors). Saved values are preserved, not deleted.
  Wired via `MyAppState.applyNetworkSettings()` (`setting.dart:707-714`).

### 2.3 Endpoint table

All under `lib/utils/xdao_api.dart` unless noted. `cookie` is always sent as header
`Cookie: userhash=<hash>`; no other auth exists.

| # | Method + path | Params | Response / parser | Cache | Caller |
|---|---|---|---|---|---|
| 1 | `GET {base}/{api}/getForumList` (`:337`) | — | JSON list → `ForumList.fromJson` | none | `MyAppState.tryFetchForumLists` (`setting.dart:544`) |
| 2 | `GET {base}/{api}/getTimelineList` (`:360`) | — | JSON list → `Timeline.fromJson` | none | `tryFetchTimelines` (`setting.dart:507`) |
| 3 | `GET {base}/{api}/showf` (`:381`) | `id`=fid, `page`≥1 | JSON list → `ThreadJson` | none | `ForumPageManager.fetchPage` (`page_manager.dart:620-630`) |
| 4 | `GET {base}/{api}/timeline` (`:422`) | `id`, `page` | JSON list → `ThreadJson` | none | `TimelinePageManager` (`page_manager.dart:652-662`) |
| 5 | `GET {base}/{api}/thread` (`:545` → `_getThreadGeneric` `:485`) | `id`, `page` | single JSON → `ThreadJson`; also validates page count | `MyThreadCacheManager` by URL; returns cache only if `threadPageCount(replyCount) > page` | `ThreadPageManager` (`page_manager.dart:418-445`) |
| 6 | `GET {base}/{api}/po` (`:560`) | `id`, `page` | same as #5 (only-PO stream) | same | `ThreadPageManager(isPoOnly: true)` |
| 7 | `GET {base}/{api}/ref` (`:655`) | `id` | JSON → `RefJson` | `getSingleFile` (5 d) | **unused** (legacy JSON ref path) |
| 8 | `GET {refCdn}/Home/Forum/ref` (`:676`, URI `:255`) | `id` | HTML → `RefHtml.fromHtml`; JSON `{info:…}` or `.error` → exception | `MyThreadCacheManager`; unparseable cached content is evicted | `RefView`, `TrendPage`, `ThreadPage2` header pre-seed |
| 9 | `POST {postHost}/Home/Forum/doPostThread.html` (`:759`) | multipart: `content`, `fid`, `name`, `title`, `water`=1/0, file `image` | HTML `.success` / `.error`; then #11 | none | reply sheet (post thread) |
| 10 | `POST {postHost}/Home/Forum/doReplyThread.html` (`:784`) | multipart: `content`, `resto`=tid, `name`, `title`, `water`, `image` | same | none | reply sheet (reply) |
| 11 | `GET {lastPostHost}/{api}/getLastPost` (`:873`) | — | JSON → `Post` | none | after #9/#10 |
| 12 | `GET {base}/{api}/feed` (`:893`) | `uuid`, `page` | JSON list → `FeedInfo`; empty body → `[]` | none | favorites sync (`more_page.dart:156`) |
| 13 | `POST {base}/{api}/addFeed` (`:927`) | query `uuid`, `tid` | body says `订阅大成功→_→` | none | sync |
| 14 | `POST {base}/{api}/delFeed` (`:946`) | query `uuid`, `tid` | body says `取消订阅成功!` | none | sync |
| 15 | `GET https://nmb.ovear.info/nmb-notice.json` (`:997`) | — | `NoticeInfo` | 30 min, 1 object | **unused** |
| 16 | `GET https://www.googleapis.com/customsearch/v1` (`google_cse_api.dart:99`) | `q`, `cx`, `key`, `num=10`, `start` | `GcseSearchResult` | none | `CSEPageManager` (`page_manager.dart:583`) |
| 17 | `GET api.github.com/.../releases/latest` (`update_checker.dart:26`) | — | `tag_name`, `body`, `assets[]` | none | launch check / about page |
| 18 | `GET <browser_download_url>` (`update_checker.dart:83`) | — | binary APK to downloads dir | — | about page / auto update |

Error contract: `getOKJsonList`/`getOKJsonMap` (`xdao_api.dart:298-345`) turn
`{success:false,error:…}` into `XDaoApiNotSuccussException`, other non-list/map bodies into
`XDaoApiMsgException` (which tries `json.decode` on the message to unwrap `"\u…"` escapes,
`:273-288`).

### 2.4 Cookies / auth

- Identity = one `userhash` cookie value. `CookieSetting{cookieHash, name, displayName}`
  (`setting.dart:28-48`), `getShowName()` renders `"displayName (name)"` or `name`.
- Header injection only where a cookie is passed: `{'Cookie': 'userhash=$cookie'}`
  (`xdao_api.dart:392-397`, `:433-438`, `:524-529`, `:688-693`, `:877-882`).
- Public endpoints (#1, #2, #12, #13, #14) send no cookie at all.
- Multiple accounts: `cookies` list + `currentCookie` index; `getCurrentCookie()`
  (`setting.dart:483-487`) is safe-indexed. Reply sheet lets you pick a different account per post
  (`util_funtions.dart:720-760`) and "本串记住当选饼干" stores `threadUserData[tid].replyCookieName`
  (`setting.dart:423-437`, `util_funtions.dart:104-137`).
- No login flow in-app: `更多 → 用户系统` opens `https://www.nmbxd1.com/Member` externally
  (`more_page.dart:869-873`). Cookies are added by QR scan / QR image / manual paste
  (`cookies_management.dart:239-353`), QR payload must be JSON `{name, cookie}`
  (`parseCookieQrCode` `:216-237`).

### 2.5 Headers / redirects

- Requests only ever set `Content-Type: application/x-www-form-urlencoded` (public GETs, feed,
  notice) or `Cookie`. No custom User-Agent, no Accept, no Referer, no CSRF token.
- Redirects: `followRedirects = false`, manual loop up to 5 (`_getWithCookiePreservedRedirects`
  `xdao_api.dart:109-156`) because Dart's default follow drops the `Cookie` header on cross-host
  30x (documented at `:695-710`). It:
  - rejects non-`https` targets (`:139-141`);
  - if a `Cookie` header is present, requires the next host to be in an allowlist
    (`_buildCookieRedirectHostAllowlist` `:85-107`: all base/ref candidates, post hosts,
    `www.`/non-`www.` toggles, plus the initial host and current configured hosts), else throws
    `重定向到不受信任的域名：<host>`;
  - gives up with `重定向次数过多` after 5 hops.
- POSTs use the same manual redirect logic inside `_sendRequest` (`:809-871`), additionally
  requiring `Location` presence and https, and re-sending the multipart body to the new host.

### 2.6 Pagination model

- Thread pages: server returns **1 tips + 19 replies** per page; `_repliesPerPage = 19`
  (`xdao_api.dart:48`), `threadPageCount(replyCount) = max(1, ceil(replyCount/19))` (`:54-55`).
  Avoids the off-by-one for exact multiples (418 → 22 pages, not 23).
- Empty page convention: a page consisting of a single reply with `id == 9999999` (Tips) is folded
  to `[]` (`page_manager.dart:433-435`) and, on the "previous page" side, only page 1 counts as
  "really at the top" (`page_manager.dart:249-256`).
- Forum/timeline have no declared page size (`pageMaxSize: null`); `_isLastPage` = empty list
  (`page_manager.dart:144-150`). Timeline additionally clamps with `Timeline.maxPage`
  (`page_manager.dart:631-660`, `if (page > maxPage) return []`).
- Forum/timeline paging is deduplicated by thread id via
  `DeduplicatingPageManagerMixin` (`:336-380`): already-seen ids are treated as data drift and
  **replace in place** at the cached (page,index); new ids are appended. Page advance uses raw
  server item count, not the deduped count, so a fully-duplicate page still advances
  (`:294-312`).
- Search paging: `start = totalItemsCount + 1` (page 1 uses `start = 1`), `num = 10`
  (`page_manager.dart:583-600`, `google_cse_api.dart:112`); fewer than 10 items → `PageFullLoaded`.
- Thread refresh of last page: `ThreadPageManager.forceLoadNextPage()` (`page_manager.dart:447-551`)
  refetches the current last page when it is not full (to pick up new replies), preserving the
  Tips sentinel item, and returns the number of new items (0 → UI shows 「没有更多回复了！」).

### 2.7 Uploads (posting)

- `postThread` / `replyThread` (`xdao_api.dart:759-808`) build a `MultipartRequest` with fields
  `content`, `fid` (or `resto`), `name`, `title`, `water` (`"1"`/`"0"`), plus `image` file part
  (`MultipartFile.fromPath('image', path)`, `:823`).
- Success is determined by parsing the HTML response for `.success` (`:849-851`); `.error` text is
  surfaced as `XDaoApiNotSuccussException` (`:853-858`), otherwise `未知错误`.
- After success the app performs `getLastPost` (#11) and converts it via `ReplyJson.fromPost`
  (`reply.dart:65-81`), inserting into `replyHistory` (`util_funtions.dart:1081-1091`, `:1115-1125`).
- Watermark is opt-in per post (checkbox only visible when an image is attached,
  `util_funtions.dart:626-643`).

### 2.8 HTML scraping

- Ref pages (`/Home/Forum/ref?id=`): `RefHtml.fromHtml` (`data/xdao/ref.dart:79-137`) reads
  - `threadId` from `.h-threads-info-id` `href` via `/t/(\d+)`;
  - `id` from `.h-threads-info-id` text with `No.` stripped;
  - `.h-threads-info-title`, `.h-threads-info-email`, `.h-threads-info-uid` (drops first 3 chars
    `"ID:"`), `.h-threads-info-createdat`, `.h-threads-content` `innerHtml`;
  - SAGE from `.h-threads-tips` containing `SAGE`;
  - admin from `.h-threads-info-uid font[color="red"]`;
  - image from `.h-threads-img-a[href]`, split on `image/` and `.` → `img`/`ext`.
- Error detection (`parseRefHtmlBody` `xdao_api.dart:730-757`): JSON with `info` key, or HTML
  `.error` element text (e.g. 「必须登入领取饼干」) → exception; parse failure → `串不存在`.
- Posting response text scraping as in §2.7.
- 429 handling: one retry after 1 s for ref HTML only (`xdao_api.dart:713-718`).
- Ref fetches are serialized by a global `IntervalRunner<RefHtml>` with 150 ms spacing
  (`xdao_api.dart:673-675`); page-level runners use 750 ms (`thread2.dart:107`) and 350 ms
  (`trend_page.dart:34`).

### 2.9 Search (third-party)

- `googleCseSearch({q, allowed, cx = 'a72793f0a2020430b', key = 'AIzaSyD2OeVt3FHS98PqRzynqcKnCRzc47igpbM', start, client})`
  (`google_cse_api.dart:99-127`). Engine id and API key are **hard-coded in the client**.
- Throws `ThirdPartyConsentRequiredException('串搜索')` before any socket use when `allowed == false`
  (`:106-108`) — the gate lives in the transport layer, not only the UI.
- Result model: `GcseItem{title, link, htmlSnippet, imageUrl}` with image from
  `pagemap.cse_image[0].src` (`:26-30`); `totalResults` / `nextPage[0].startIndex` parsed but the
  app re-derives `start` from item count instead.
- UI reads thread id from `link` via `/t/(\d+)` and page via `[?&]page=(\d+)`
  (`search.dart:270-292`); unrecognized link → SnackBar 「无法识别串号」.

### 2.10 Update check (third-party)

- `UpdateChecker.checkUpdate()` (`update_checker.dart:29-65`): `tag_name` minus leading `v`,
  `body` as Markdown changelog, first asset named `app-release.apk`. Version compare takes the
  first three dot-separated ints only (`:67-76`) — a 4th component is ignored and non-numeric
  tags throw.
- Download via Dio to `getDownloadsDirectory() ?? getExternalStorageDirectory() ??
  getApplicationDocumentsDirectory()`, filename `lightdao_v<version>.apk`, progress callback only
  when `total != -1`, cancellable (`:78-106`). Install via `AppInstaller.installApk`
  (`update_downloader.dart:41-43`).
- Policy: `UpdatePolicy{auto=0, check=1, never=2}` (`data/update_policy.dart:8-25`);
  `resolveUpdatePolicy` maps legacy `checkUpdateOnLaunch` when the new field is null and downgrades
  `auto`→`check` on non-Android (`:56-73`); `resolveConsentedUpdatePolicy` forces `never` when the
  `update` service is not consented (`:83-99`). Effective value exposed as
  `LightDaoSetting.effectiveUpdatePolicy` (`setting.dart:364-372`).
- Launch behavior in `main.dart:253-345`: `never` → skip; `check` → SnackBar 「发现新版本: x, 请到
  关于页面更新」 with action 「跳转到关于」; `auto` → background download, then SnackBar
  「新版本 x 已下载」 with 「安装」 (10 s duration), falling back to the `check` hint on failure.

### 2.11 Third-party consent model

- Service catalogue `kThirdPartyServices` (`data/third_party_consent.dart:36-59`), stable ids:
  - `update` (`:26`) — GitHub update check + APK download;
  - `cdn` (`:30`) — third-party mirrors, custom line, and auto speed test;
  - `google_cse` (`:33`) — thread search sent to Google.
- Two independent lists on the settings: `askedServices` (`@HiveField(49)`) and
  `consentedServices` (`@HiveField(50)`) — "asked" ≠ "accepted", so a refusal is not re-asked
  (`data/third_party_consent.dart:64-93`).
- Startup gate: `_AppRoot` (`main.dart:196-219`) renders `ThirdPartyConsentPage` while
  `shouldAskConsent(setting.askedServices)` is true; `MyHomePage` (and therefore all list fetches in
  its `initState`) is never constructed until decided.
- Decisions: `recordConsentPageDecision(allowed)` (`setting.dart:680-689`) writes the whole current
  id set into `asked`, and into `consented` only on accept; `setThirdPartyConsentFromSettings`
  (`:694-702`) revokes everything on decline (settings-page semantics differ deliberately from the
  startup re-ask).
- Re-ask on catalogue growth: only the new ids are listed (`newServices`, page at
  `third_party_consent_page.dart:76-115`), declining affects only those.
- Per-feature gates: update policy/service (`settings` tile `more/setting.dart:657-663`, about page
  `about.dart:31`, `:65-77`), CDN pickers (`more/setting.dart:619-646` disabled when not allowed),
  search (`search.dart:41-44`, plus transport throw).
- `resetAppSettings` (`setting.dart:720-755`) preserves consent decisions and user data, resets
  `baseCdn`/`refCdn` to `auto`.

### 2.12 Timeouts, retries, throttles

- Global `setting.fetchTimeout` (default 3 s, `@HiveField(42)`) applied to timeline/forum list
  fetches (`setting.dart:508,545`) and to `ThreadPageManager.timeout` (default 10 s) /
  `CSEPageManager.timeout` (10 s) per-request (`page_manager.dart:424,589`).
- Posting hard-coded `.timeout(Duration(seconds: 10))` (`util_funtions.dart:1069,1103`).
- Favorites sync retries each page up to 5 times with exponential backoff (100 ms << n), aborting if
  a single backoff would exceed 1 s for reads / 2 s for writes (`more_page.dart:130-180, 393-440`).
- `IntervalRunner` (`throttle.dart:5-44`) enforces minimum spacing between ref fetches; `Throttle`
  (`:107-131`) drops calls inside the interval (used by the legacy thread page only).
- 429 → single 1 s retry (ref HTML only).

---

## 3. Pages / routes inventory

### 3.1 Screens

| # | Screen | File:line | Entry | Structure |
|---|---|---|---|---|
| 1 | Third-party consent | `third_party_consent_page.dart:11` | startup gate / 设置→第三方服务 | `Scaffold` + `AppBar('第三方服务说明')` (no back on first run) + scrollable `ListView` of cards/`_Item`s + fixed bottom row 「不同意」/「同意」 |
| 2 | App shell | `app_page.dart:14` | `main.dart:349` | `Scaffold` + `Row[ NavigationDrawer / NavigationRail / Expanded(IndexedStack) ]` + phone `NavigationBar` + page FAB + per-page `Drawer` |
| 3 | Forum / timeline feed | `forum_page.dart:38` | shell tab 0 | `CustomScrollView`: top bar sliver (3 modes) + `SliverAnchoredMasonry` grid of `ReplyItem` cards + footer state sliver; `RefreshIndicator` around it |
| 4 | Favorites ("收藏") | `more_page.dart:81` (`starPage`) → `ReplysPage` `more/replys.dart:12` | shell tab 1, also 更多→收藏 | `ReplysPage` (anchored list) of `HistoryReply`; app-bar actions 同步 + 配置 |
| 5 | Trend ("趋势") | `trend_page.dart:22` | shell tab 2 | `CustomScrollView` + floating header + `SliverAnchoredMasonry` of trend cards; phone variant may use `MasonryGridView` |
| 6 | More ("更多") | `more_page.dart:592` | shell tab 3 | stat card (收藏/发言/浏览 counts) + 6 `ListTile`s |
| 7 | Settings | `more/setting.dart:36` | 更多→设置 | `Scaffold`+`AppBar('设置')`+`ListView` with 5 `SettingsSection`s |
| 8 | About | `more/about.dart:17` | 更多→关于; update SnackBar action | icon card + version/check-update + author + repo link |
| 9 | Cookie management | `more/cookies_management.dart:12` | 更多→饼干管理; reply sheet when no cookie | list of cookie cards + 「添加饼干」 |
| 10 | Filter management | `more/filters.dart:7` | 更多→屏蔽管理 | list of filter cards with delete |
| 11 | Theme selector | `more/theme_selector.dart:8` | 更多→主题选择 | `AppBar` + `TabBar(浅色/暗色)` + two `ThemeListView`s |
| 12 | App icon selection | `more/icon_select.dart:8` | 设置→氢岛图标选择 | `GridView` of 6 icons |
| 13 | Search results | `search.dart:15` | forum search dialog 「搜索」 | `AppBar` with inline `TextField` + Tsukuyomi list; consent-required alternate body |
| 14 | Thread ("串") | `thread2.dart:84` | every thread tap | `Scaffold` + `CustomScrollView[SliverAnchoredFloatingHeader(AppBar), SliverAnchoredList]` + `BottomAppBar` + docked FAB |
| 15 | Image viewer | `xdao_image_viewer.dart:27` | image tap | transparent `Scaffold` + `PageView(PhotoView)` + floating bottom control pill |
| 16 | Drawing board | `drawing_board_page.dart:13` | reply sheet 「画板」; image viewer edit | `AppBar(画板)` + `DrawingBoard` with default tools + custom color tool |
| 17 | Ref popup page | `pop_ref_view_page.dart:6` | ref long-press 「单独弹出」 / deep ref tap | blur-backed transparent page with a single expanded `RefView` |
| 18 | Replys page (generic) | `more/replys.dart:12` | 收藏 / 发言 / 浏览 | anchored list + floating or fixed top bar |
| 19 | QR scanner | `cookies_management.dart:172` | 添加饼干→扫描二维码 | `MobileScanner` full-bleed |
| 20 | Debug: Tsukuyomi list test | `debug/tsukuyomi_test.dart:23` | 设置→高级→调试 | list playground + FABs + `SlidingAppBar` |
| 21 | Debug: reply dialog test | `debug/reply_dialog.dart:8` | 设置→高级→调试 | button + replica of the reply sheet |
| — | Legacy thread page | `thread.dart:26` | **not instantiated anywhere** | older `SliverList` implementation, `AnimatedContainer` bottom bar |

### 3.2 Dialogs, sheets, overlays

| Surface | File:line | Contents / actions |
|---|---|---|
| 版规 dialog | `forum_page.dart:306-333` | title 「版规」, 150-high `FadingScrollView` of `HtmlWidget(forumInfo)`, 「了解」 |
| 搜索/跳转 dialog | `forum_page.dart:167-241` | autofocus `TextField` (串号或搜索词); left action 「跳转到No.x」 (enabled only for `^[1-9]\d*$`), right action 「搜索(需科学上网)」 → `SearchPage` |
| 屏蔽操作 (feed card) | `forum_page.dart:544-616` | 「屏蔽串No.x」, 「屏蔽饼干<hash>」, 「在时间线屏蔽<版面>」 (timeline only) |
| Thread item action | `thread2.dart:602-760` | title `No.x`/`Tips`; 「引用该串/引用回复」, 「复制内容」, 「屏蔽No.x」, 「屏蔽饼干<hash>」 |
| Ref action | `ref_view.dart:99-220` | 「复制内容」 (only after load), 「复制引用号」, 「折叠引用」, 「单独弹出」 |
| 跳页 dialog | `thread2.dart:293-465` | first/prev, numeric field, `/ maxPage`, next/last, 「跳到页尾」 checkbox on last page, 取消/确定 |
| 字体大小 dialog | `thread2.dart:167-200` | slider 0.7–1.3, 6 divisions, live-applied, 「确定」 |
| Reply bottom sheet | `util_funtions.dart:24-1217` | see §4.2 |
| 骰子范围 dialog | `util_funtions.dart:790-970` | 起/止 fields, ±1/10/100/1000 steppers, 取消/确定, inserts `[a,b]` or `[n]` when one side is 0 |
| 添加短语 dialog | `util_funtions.dart:452-514` | 名称/值, 取消/添加 (result `name` + `value`) |
| 图片 long-press peek | `previewable_image.dart:63-183` | full-screen blurred `OverlayEntry` + animated `CachedNetworkImage` (original with thumb underlay) |
| 发现新版本 dialog | `about.dart:125-174` | Markdown changelog in `FadingScrollView`, 「复制下载链接」, 「下载」 |
| 下载进度 dialog | `about.dart:176-330` | `LinearProgressIndicator` + %, cancel on dismiss, 「打开」on success |
| 确认重置 dialog | `more/setting.dart:730-767` | warning text, 取消/确定 |
| 配置订阅ID dialog | `more_page.dart:28-79` | `TextField` + 「从设备信息生成一个(长按)」 (phone permission) + 取消/确定 |
| 同步订阅 dialog | `more_page.dart:223-370` | radio 「本地👈云端」/「本地👉云端」, 「不做删除」 checkbox, generated description, 取消/确定 |
| 同步进度 dialog | `more_page.dart:101-165` | blur `Dialog` + live status text |
| 取消收藏 dialog | `more_page.dart:501-535` | 保持收藏 / 不再收藏 |
| 删除发言记录 dialog | `more_page.dart:551-580` | 取消 / 删除 |
| 删除浏览记录 dialog | `more_page.dart:722-750` | 取消 / 删除 |
| 新增饼干 sheet | `cookies_management.dart:239-300` | 扫描二维码 / 选择二维码图片 / 手动创建 |
| 手动创建 dialog | `cookies_management.dart:306-352` | Name + Cookie fields, 确认 |
| 饼干备注 dialog | `cookies_management.dart:62-110` | note field, 确定 |
| 颜色选择 dialog | `more/theme_selector.dart:168-205` | `ColorPicker`, 确定 |
| 更新策略 dialog | `more/setting.dart:182-225` | 3 `RadioListTile`s with label+description; non-Android note |
| CDN 选择 dialog | `more/setting.dart:57-180` | radio presets + 自动 + 自定义 (https validation), 取消/确定 |
| 剪贴板串链接 dialog | `main.dart:373-414` | 「检测到串链接」, 取消(本链接不再提示)/取消/确认 |
| 调试页面选择 | `more/setting.dart:837-885` | TsukuyomiList 测试 / 弹窗全屏测试 |
| 画板退出/保存 dialog | `drawing_board_page.dart:265-300` | 取消 / 放弃画板内容，直接退出 / 保存(替换原有图片) |

### 3.3 Layout, tabs, drawers, FABs, bars

- **Adaptive navigation thresholds** (`breakpoint` package, `app_page.dart`):
  - width < `WindowSize.small` → bottom `NavigationBar` (`:326-345`) + per-page `Drawer`
    (`:121-150`, `drawerEdgeDragWidth = width/3`, `:209`) + page FAB (`:152-166`).
  - `xsmall < width < medium` → `NavigationRail(labelType: all)` with a transparent FAB as the
    drawer opener (`:286-317`).
  - width ≥ `medium` → `NavigationDrawer` in an `AnimatedContainer` collapsing 256 ↔ 128 dp
    (`:213-283`), plus the current page's drawer content appended below a `Divider` when expanded.
- **Tabs**: only `ThemeSelectorPage` has a `TabBar`/`TabBarView` (浅色/暗色, `theme_selector.dart:37-60`).
  Board/timeline switching is *not* tabs — it is drawer selection driving
  `ValueNotifier<ForumSelection>` (`forum_page.dart:26-36`, `:1235-1360`).
- **Drawers**: content is supplied per page by `ScaffoldAccessoryBuilder.buildDrawerContent`
  (`scaffold_accessory_builder.dart:14`). Forum drawer = 「常用板块」 reorderable section +
  「时间线」 expansion + one `ExpansionTile` per forum group (`forum_page.dart:1230-1460`). Trend
  drawer returns `null` (`trend_page.dart:592-595`).
- **FABs**: forum page FAB = `FloatingActionButton.extended('发串', Icons.edit)`
  (`forum_page.dart:1473-1500`), also rendered inline in the top bar for width ≥ small
  (`forum_page.dart:343-378`); thread page FAB = circular `Icons.create` docked
  (`thread2.dart:1500-1510`, `floatingActionButtonLocation: endDocked`). FABs hide with the bar via
  `ScrollHideFab` (`scroll_hide_bar.dart:106-133`) unless `fixedBottomBar`.
- **Bottom bars**: shell `NavigationBar` (4 destinations, `app_page.dart:333-344`); thread
  `BottomAppBar` with notched shape and 3 icon buttons (收藏 / 页跳转 / 字体)
  (`thread2.dart:1466-1492`); reply sheet has no bottom bar (send is in the tool row).
- **Wide-screen multi-column**: `isMultiColumn` + `columnWidth` (default 445 dp,
  `setting.dart:189`, `:193`) → `crossAxisCount = (maxWidth / columnWidth).toInt() + 1`
  in the forum feed (`forum_page.dart:271-275`) and trend page (`trend_page.dart:249-254`).
  Thread page is always single-column.
- **Top bar modes**: `topBarModeOf(context, fixedBottomBar:)` (`top_bar.dart:119-130`) returns
  `phone` (< `WindowSize.small`), `hideOnScroll` (sidebar layout + height < 480 dp + no fixed bar)
  or `pinnedGlass`. Renderers: `SliverAppBar` (`forum_page.dart:416-430`), `solidTopBarSliver`
  (`top_bar.dart:404-437`), `glassTopBarHeader` + `GlassTopBar` (`top_bar.dart:182-330`, `:339-360`).

### 3.4 Loading / empty / error states

| Surface | Loading | Empty | Error |
|---|---|---|---|
| Forum feed, first load | full-width shimmer skeletons, 7 × column count (`forum_page.dart:492-500`, `:1077-1160`); scroll physics locked (`:378-380`) | 「这里什么都没有... ( ´_ゝ`)」 (`:470-479`) | centered 「加载失败: e」 + 「重试」 (`:451-467`) |
| Forum feed, next page | 1 skeleton card (`:498`) | 「--- 已到达世界的尽头 ---」 (`:1170-1185`) | 「加载更多失败: e」 + 「重试」 (`:1186-1210`) |
| Thread, first page | skeleton reply (`thread2.dart:956-975`) | 「(｀･ω･)」+「暂时没有回复噢」+「刷新」 (`:1264-1325`) | 「( ;´д`)」+「加载回复内容失败」+ reason + 「重试」 (`thread2.dart:1334-1405`) |
| Thread, next page | skeleton (`thread2.dart:1209`) | 「到底了(　ﾟ 3ﾟ)」+「刷新试试？」 (tap → `forceLoadNextPage`) (`:1240-1268`) | 「后页加载失败/超时」 + 重试 (`thread2.dart:1407-1428`) |
| Thread, previous page | skeleton (`:1173-1182`) | 「加载前页的回复」 button (`:1145-1170`) | 「前页加载失败/超时」 + 重试 (`:1185-1210`) |
| Trend | centered `CircularProgressIndicator` (`trend_page.dart:290`) | falls back to rendering the raw trend thread (`_buildTrendSource` `:345-355`) | 「获取趋势失败: e」 + 「重试」 (`:330-343`) |
| Search | centered spinner (`search.dart:184`) | 「没有结果噢(´・ω・`)」 (`:199-201`) | 「加载超时/失败」 + 重试 (`:226-238`) |
| Search, no consent | — | — | full-page explanation card + 「去设置」 (`:129-177`) |
| Ref inline | skeleton label shimmer on the `>>No.x` chip (`ref_view.dart:300-350`) | — | red `>>No.x: <error>`, tap retries (`:542-575`) |
| History/收藏/浏览 | — | empty list (no placeholder) | — |
| Settings/CDN/update gating | — | — | disabled tiles with explanatory subtitle (`more/setting.dart:619-663`) |

---

## 4. Components / buttons inventory

### 4.1 Reusable widgets

| Widget | File:line | Contract / behaviour |
|---|---|---|
| `ReplyItem` | `ui/widget/reply_item.dart:20` | Renders one post: `userHash` (bold; error color for admin), `po` `Badge` when `poUserHash` matches (`:118-140`), relative time (hidden for Tips), `No.<id>` (or `topRightWidget`), 「已SAGE」, title, name, HTML body via `LineLimitedHtmlWidget` (unless `noMoreParse` → plain `HtmlWidget`), trailing `LongPressPreviewImage` when `img != ''`. Params: `contentHeroTag`, `imageHeroTag`, `contentNeedCollapsed`, `collapsedRef`, `refCache`, `isThreadFirstOrForumPreview`, `inCardView`, `isRawPicMode`, `imageNames`, `imageInitIndex`, `onImageEdit`, `throttle`, `topRightWidget` |
| `FilterableThreadWidget` | `reply_item.dart:264` | Applies `threadFilters`; blocked content collapses into a row with animated visibility icon + 「因 <reason> 屏蔽\n点击临时展开，长按取消屏蔽」 (`:320-360`) |
| `LongPressPreviewImage` | `ui/widget/previewable_image.dart:13` | Thumb in list; long-press = full-screen peek overlay w/ 20 px blur backdrop + haptic; tap = `XdaoImageViewer` |
| `RefView` | `ui/widget/ref_view.dart:24` | Inline `>>No.x` quote: collapsed chip → expanded box (`InputDecorator`, green border `#789922`-ish `Color(255,120,153,34)`), po badge, SAGE, title/name, nested refs with depth counter, image, 「查看原串」 |
| `MaskedContainer` | `utils/content_widget_factory.dart:11` | `[h]…[/h]` spoiler: paints `colorScheme.primary` over child until tapped |
| `ContentWidgetFactory` | `utils/content_widget_factory.dart:51` | `WidgetFactory` subclass: intercepts `font[color="#789922"]` containing `>>(\d+)` → `RefView`; `hidable` element → `MaskedContainer` |
| `LineLimitedHtmlWidget` | `ui/widget/line_limited_html_widget.dart:8` | Char-count truncation (`collapsedLen`), bottom `ShaderMask` fade only while collapsed, chevron expand/collapse, intercepts `nmbxd?.com/t/<id>` link taps |
| `DividerWrapper` | `ui/page/thread2.dart:31` | Optional divider under a reply (setting `dividerBetweenReply`) |
| `ScrollHideController` / `ScrollHideBottomBar` / `ScrollHideFab` | `ui/widget/scroll_hide_bar.dart:12/65/106` | 1:1 finger-following hide (delta / bar height), settle at 0/1 (`:33-62`), content slides out (not compressed) |
| `GlassTopBar` | `ui/widget/top_bar.dart:182` | Hand-built M3 top bar (not `AppBar`, so `BackdropFilter` can blur real content), light/dark glass presets (`kGlassStyleLight/Dark` `:77-99`), text/icon glow, left-edge fade into sidebar (`kTopBarEdgeFade = 24`) |
| `solidTopBar` / `solidTopBarSliver` / `glassTopBarHeader` | `top_bar.dart:379-397`, `:400-437`, `:339-360` | The other two top-bar renderers |
| `IconText` | `ui/widget/icon_text.dart:6` | Chip-like icon+text row, icon size 18 default, decoupled color |
| `FadingScrollView` | `ui/widget/fading_scroll_view.dart:3` | `SingleChildScrollView` + scrollbar + bottom `ShaderMask` fade, only when scrollable |
| `SharpStretchingOverscrollIndicator` / `SharpStretchScrollBehavior` | `ui/widget/sharp_stretch.dart:52/400` | Flutter's M3 stretch overscroll re-implemented without `FilterQuality` offscreen layers (see header comment `:1-10`) |
| `DragDismissible` / `ExitSignal` | `ui/widget/drag_dismissible.dart:20/3` | Vertical drag-to-dismiss with slide+scale+background fade, threshold 0.2, multi-pointer guard, programmatic exit signal |
| `SlidingAppBar` | `ui/widget/slivding_app_bar.dart:3` | Visibility-animated AppBar (debug page only) |
| `ScaffoldAccessoryBuilder<T>` | `ui/widget/scaffold_accessory_builder.dart:10` | `buildDrawerContent`, `buildFloatingActionButton`, `onReLocated` hooks |
| `HistoryReply` | `ui/page/more_page.dart:993` | Post preview + optional quoted reply `Card.filled` + divider |
| `SettingsSection` / `SettingsTile.{inputTile,switchTile,sliderTile}` | `more/setting.dart:892/932/985/1001` | Section header (primary color) and 3 tile factories |
| `PhraseEditDialog` | `ui/widget/util_funtions.dart:1219` | Named edit dialog for a phrase (defined, not referenced) |
| `_SectionTitle` / `_Item` | `third_party_consent_page.dart:294/314` | Consent page typography blocks |

### 4.2 Reply bottom sheet (`util_funtions.dart:24`)

`showReplyBottomSheet(context, isPostThread, threadOrforumId, maxPage, thread, imageFile, onImageChanged, titleControler, nameControler, contentControler, onReplySuccess)`

| Control | Label / icon | Placement | Behaviour |
|---|---|---|---|
| More menu | `Icons.more_vert` → `MenuAnchor` (`:121-165`) | top-left | 「更多编辑项」 toggles title+author fields (checkbox trailing); 「本串记住当选饼干」 toggles per-thread cookie memory |
| Drag handle | 50×3 rounded bar (`:180-195`) | top-center | visual affordance only |
| Fullscreen toggle | `Icons.fullscreen` / `fullscreen_exit` (`:199-210`) | top-right | switches between `ListView(shrinkWrap)` sheet and full-height `Scaffold`-in-sheet layout (`:1149-1214`) |
| 标题 | underlined `TextField` (`:232-262`) | row under top bar (animated) | clear button when non-empty |
| 作者 | underlined `TextField` (`:264-300`) | same row, flex 1 | clear button |
| 正文/回复 | outlined multiline `TextField` (`:532-600`) | body | `maxHeight: 200`, `minLines: 2`, expands in fullscreen; tapping it closes the phrase picker |
| 添加水印 | `CheckboxMenuButton` (`:626-643`) | image row, right of preview | only visible when an image is attached; sends `water=1` |
| Image preview | 100-high thumb + `Icons.cancel` (`:604-624`) | above tool row | removes attachment |
| Board picker | `DropdownButton2<Forum>` pill (`:660-716`) | left of cookie pill, posting only | board list from `forumMap` |
| Cookie picker | `DropdownButton2<CookieSetting>` pill (`:718-760`) | right of board / full width when replying | shows `(记忆)` suffix for the remembered cookie |
| Dice | `Icons.casino` (`:790-965`) | tool row | opens range dialog, appends `[a,b]` |
| Phrases | `Icons.emoji_emotions` (`:967-985`) | tool row | toggles phrase grid, hides IME (`TextInput.hide`) |
| Gallery | `Icons.photo` (`:987-1005`) | tool row | `image_picker` gallery |
| Draw | `Icons.draw` (`:1007-1030`) | tool row | pushes `DrawingBoardPage`, result replaces attachment |
| Send | `Icons.send` (`:1032-1145`) | tool row, right | disabled unless text or image; requires a cookie (SnackBar + 「饼干管理」 action); forces title/author row open if those fields are non-empty; shows `loaderOverlay`; posts, clears fields, inserts `replyHistory`, calls `onReplySuccess` |
| Phrase grid | `SliverGrid` / `SliverReorderableGrid` (`:309-500`) | collapsible 250-high area | tap inserts at caret (or appends); long-press drag reorders; 「结束」/「自定义」 and 「添加」 buttons |

### 4.3 Screen action inventory (label → icon → placement → behaviour)

**Forum feed top bar** (`forum_page.dart:302-386`): 版规 (`Icons.info`, only if `forumInfo` non-empty)
→ dialog; 搜索 (`Icons.search`) → 搜索/跳转 dialog; 发串 (`FloatingActionButton.extended`, `Icons.edit`,
width ≥ small) → reply sheet in post mode (timeline → forum named 「综合版1」 or first forum).
Title block: board name (`HtmlWidget`) + 「X岛・nmbxd.com」, tap scrolls list to top
(`:365-383`).

**Feed card** (`forum_page.dart:520-760`): tap → open thread; long-press → 屏蔽 operation dialog.
Card-view action row: 更多 (`Icons.more_vert`, filled tonal), 分享 (`Icons.share`, shares
`https://www.nmbxd1.com/t/<id>`), 收藏 (`Icons.favorite`/`favorite_border`), 评论
(`Icons.message` with `Badge` count). List-view row (35-high `InkWell`s): 分享/收藏/评论 labels.
Timeline-only `ActionChip` with the board name jumps to that board (`:922-950`).

**Thread app bar** (`thread2.dart:995-1080`): share (`Icons.share`); overflow `PopupMenuButton` with
two `CheckedPopupMenuItem`s — 「原图模式」 toggles `_isRawPicMode`, 「仅看Po」 lazily creates
`_poPageManager` (seeded from `viewPoOnlyHistory`), scrolls to top and toggles `_isPoOnlyMode`.
Title: `"<forum>・<id>"` + 「X岛・nmbxd.com」.

**Thread bottom bar** (`thread2.dart:1466-1492`): 收藏 (favorite toggle, stores anchor reply),
页跳转 (`Icons.move_down`) → jump dialog, 字体大小 (`Icons.format_size`) → slider dialog.

**Thread header/reply** long-press → action dialog (§3.2). Header shows `Divider` and either the
previous-page button or its loading/error row.

**Ref chip** (`ref_view.dart:224-260`): tap expands, or when nesting depth
`inRefView >= refPoping - 1` opens `PopRefViewPage`; long-press → ref action dialog.

**Trend card** (`trend_page.dart:380-520`): tap opens thread (uses cached `RefHtml` as header when
available); rank chrome (`Icons.numbers` colored amber/grey/brown for 1–3), heat
(`Icons.whatshot_outlined`), board `Chip`, `Icons.fiber_new_outlined` chip for new entries. App bar
info button → 「说明: 数据取自No.50248044」 dialog with 「查看原串」.

**More page** (`more_page.dart:614-880`): 收藏 count tile → star page; 发言 count → reply history;
浏览 count → view history; 主题选择 (with 暗色 switch, turn-off-follow-system SnackBar);
饼干管理; 屏蔽管理; 用户系统 (external browser); 设置; 关于.

**Favorites page** (`more_page.dart:81-540`): app bar 同步订阅 (`Icons.sync`) runs the cloud sync
flow (fetch all feed pages, diff by thread id, choose direction, optional deletes, per-item retry,
「同步完成」); 配置 (`Icons.manage_accounts`) → 订阅 ID dialog. Long-press a favorite → 取消收藏 dialog.

**Settings** (`more/setting.dart`): 个性化 — 暗色跟随系统 (280), 卡片风格 (290), 纯黑 (300),
分割线 (310), 拖拽退出看图 (320), 图标选择 (334), 侧滑返回 (346), 预测性返回 (357), 启动版面 (372).
显示 — 固定底栏&顶栏 (436), 分栏 (446), 分栏宽度 300–800/10 (457), 精确时间 (470), 时间线隐藏屏蔽版面
(481), 引用折叠层数 1–10 (492), 引用弹窗层数 1–20 (505), 折叠长度 100–3100/15 (518), 串内字号
0.7–1.3 (531), 论坛字号 0.7–1.3 (545), 表情列宽 75–250 (559). 网络 — 第三方服务 (583), 默认请求 CDN
(619), 引用请求 CDN (636). 功能 — 更新策略 (657), 拉取超时 (666, validated ≥ 1 at `:926-934`).
高级 — 清缓存(长按) (695), 重置自带表情(长按) (712), 重置 App 配置(长按) (730), 备份 (768),
恢复 (807), 调试 (837).

**Cookie page** (`cookies_management.dart`): tap row selects cookie; `Icons.edit` sets note;
`Icons.delete` deletes with index fix-up (`:115-160`); 「添加饼干」 opens the 3-way add sheet.
Selected row shows `Icons.cookie_rounded` in primary color, others `cookie_outlined`.

**Image viewer controls** (`xdao_image_viewer.dart:213-320`): index badge `n / total` (only when
>1 image, blur pill), 编辑 (`Icons.draw`, only when `onEdit != null`), 关闭 (`Icons.close`),
分享 (`Icons.share` → temp file + `Share.shareXFiles`), 保存 (`Icons.save` → permission ladder then
`Gal.putImage`).

**Consent page**: 「不同意」 `OutlinedButton` / 「同意」 `FilledButton`, fixed bottom row
(`third_party_consent_page.dart:262-290`); homepage link `TextButton` (`:212`).

---

## 5. Gestures / interactions

| # | Gesture | Where | Behaviour |
|---|---|---|---|
| 1 | Tap thread card / row | `forum_page.dart:898`, `:981` | open `ThreadPage2` (passes header `ThreadJson`) |
| 2 | Long-press thread card | `forum_page.dart:899`, `:982` | 屏蔽 operation dialog |
| 3 | Long-press drawer board | `forum_page.dart:1397`, `:1440` | add to 常用板块 (no-op if already there) |
| 4 | Long-press 常用板块 row | `forum_page.dart:1359` | enter reorder mode (drag handles + delete icons + 「完成」) |
| 5 | Drag reorder (drawer) | `forum_page.dart:1264-1330` | `ReorderableListView` → `onReorder` mutates `favoredItems` |
| 6 | Drag reorder (phrases) | `util_funtions.dart:309-345` | `SliverReorderableGrid` with `onReorder` |
| 7 | Long-press phrase / tap | `util_funtions.dart:335-400` | edit hint 「点击编辑，长按拖动」; tap inserts at caret |
| 8 | Pull-to-refresh (feed) | `forum_page.dart:276-282` | `RefreshIndicator` (`edgeOffset: 100`) reconstructs the page manager |
| 9 | Scroll-to-load-more | `forum_page.dart:88-96` (1.5 screens ahead), `thread2.dart:846-860` (1 viewport ahead) | `tryLoadNextPage()` |
| 10 | Tap nav destination again | `app_page.dart:104-111` | `onReLocated` (scroll to top) else open drawer |
| 11 | Tap title block | `forum_page.dart:365-383` | animate to top (`Durations.medium1`) |
| 12 | Tap 「到底了…刷新试试？」 | `thread2.dart:1223-1260` | `forceLoadNextPage()`, SnackBar 「没有更多回复了！」 when 0 |
| 13 | Tap 「加载前页的回复」 | `thread2.dart:1149-1170` | jump to index 1 then `tryLoadPreviousPage()` |
| 14 | Long-press post (thread) | `thread2.dart:1101-1103`, `:1418-1420` | thread/reply action dialog (quote/copy/block) |
| 15 | Tap ref chip | `ref_view.dart:226-252` | expand inline or open popup page at max depth |
| 16 | Long-press ref | `ref_view.dart:254-256`, `:288-290` | ref action dialog (copy content / copy ref id / collapse / pop out) |
| 17 | Tap masked spoiler | `content_widget_factory.dart:24-40` | reveal/hide `[h]` content |
| 18 | Tap long post's chevron | `line_limited_html_widget.dart:79-95` | expand/collapse truncated content |
| 19 | Tap blocked post banner | `reply_item.dart:311-317` | temporary expand; long-press → remove that filter |
| 20 | Tap image | `previewable_image.dart:186-220` | open image viewer with full sibling list + hero |
| 21 | Long-press image (peek) | `previewable_image.dart:184-185` | peek overlay; release (`onLongPressUp`) hides |
| 22 | Pinch / double-tap zoom | `xdao_image_viewer.dart:153-170` | `PhotoView` (min scale = contained); >1 pointer disables paging (`_scaleOnly`) |
| 23 | Vertical drag in viewer | `drag_dismissible.dart:240-255`, `xdao_image_viewer.dart:147-152` | drag-to-dismiss when setting on and not zoomed; threshold 0.2 |
| 24 | Horizontal swipe in viewer | `xdao_image_viewer.dart:133-140` | `PageView` between images (disabled while zoomed) |
| 25 | Tap viewer | `xdao_image_viewer.dart:127-131` | toggle bottom control pill |
| 26 | Swipe back | `SwipeablePageRoute` when `enableSwipeBack` (`setting.dart:493-499`) | full-screen swipe-back gesture |
| 27 | System back | `PopScope` in viewer/drag/board/consent/download | custom exit animation or refusal |
| 28 | Long-press 「刷新时间线和板块缓存」 | `more/setting.dart:695-710` | clears caches and refetches |
| 29 | Long-press 「重置自带表情」 | `:712-728` | drops `canEdit == false` phrases then re-inserts `xDaoPhrases` |
| 30 | Long-press 「重置 App 配置」 | `:730-767` | confirm dialog → `resetAppSettings()` |
| 31 | Long-press 「从设备信息生成」 | `more_page.dart:44-76` | request phone permission, derive UUID |
| 32 | Long-press custom theme | `more/theme_selector.dart:168-205` | color picker dialog |
| 33 | IME / Enter | `search.dart:122-123` (`textInputAction: search`, `onSubmitted`) | run search; all other fields are plain multiline |
| 34 | Keyboard shortcuts | — | none: no `Shortcuts`, `Actions`, `CallbackShortcuts`, `KeyboardListener`, or `LogicalKeyboardKey` anywhere in `lib/` |
| 35 | Clipboard intake | `main.dart:358-431` | on launch/resume, nmbxd thread URL → dialog |
| 36 | Copy | `ref_view.dart:168-176` (ref id), `thread2.dart:660-760` (free-copy page with `SelectionArea`), `about.dart:150-160` (download URL) | `Clipboard.setData` |
| 37 | Share | `forum_page.dart:655`, `:749`, `thread2.dart:1014`, `xdao_image_viewer.dart:329` | `Share.share` URL / `shareXFiles` |
| 38 | Haptic | `previewable_image.dart:64` | light impact on peek |

Selection: content is selectable only in the 「自由复制」 page (`SelectionArea`, `thread2.dart:700-740`),
the ref free-copy page (`ref_view.dart:135-160`), 版规 dialog (`forum_page.dart:320`), and the
changelog (`about.dart:141`). Normal feed/thread bodies are not selectable.

---

## 6. Theme / design system

- **Material 3** everywhere: `ThemeData(useMaterial3: true, colorScheme: …)`
  (`main.dart:151-161` light, `:163-176` dark). No custom `TextTheme`, no custom fonts
  (`pubspec.yaml` `fonts:` block is commented out) — platform default typography, scaled per-view via
  `textTheme.apply(fontSizeFactor: …)` (`forum_page.dart:514-524`, `thread2.dart:1115-1122`).
- **Color**: `ColorScheme.fromSeed` from `lightModeThemeColor` / `darkModeThemeColor`
  (`main.dart:77-86`); dynamic (wallpaper) colors when `dynamicThemeColor` is on, re-seeded from
  `lightDynamic.primary` because the raw dynamic scheme was too flat (comment `:87-89`);
  `DynamicColorBuilder` at `main.dart:72`. Default seed = `Color.fromARGB(255,241,98,100)`
  (Tips pink, `setting.dart:328-329`), custom seeds default `Color.fromARGB(255,96,125,138)`
  (`setting.dart:636-637`). Presets in `theme_selector.dart:124-149`: Tips粉, 水鸭青
  `(0,150,136)`, 天空蓝 `(100,140,204)`, 伊藤橙 `(255,153,0)`, 淡雅紫 `(102,106,178)`.
- **AMOLED**: `useAmoledBlack` sets `scaffoldBackgroundColor: Colors.black` and
  `appBarTheme.backgroundColor: black` in dark theme (`main.dart:134-136`, `:166`, `:175`);
  `topBarBaseColor` deliberately reads `scaffoldBackgroundColor` so the glass bar follows it
  (`top_bar.dart:135-137`).
- **Theme mode**: follow system / manual (`main.dart:177-181`), quick toggle on 更多 page
  (`more_page.dart:822-840`).
- **Spacing**: single unit `breakpoint.gutters` everywhere; halved (`gutters / 2`) for intra-item
  padding, full for card padding and list spacing (`forum_page.dart:483-486`). Common constants:
  corner radius 12 (cards/`InkWell`), 16 (bottom sheet top), 30 (pickers), 50 (viewer pills), 10
  (image thumbs), 100 (ref chip label).
- **Shapes/elevation**: `shadowColor: Colors.transparent` on cards + `Card.filled` for tonal
  surfaces; `BottomAppBar(shape: CircularNotchedRectangle())` for the docked FAB; `Badge` for reply
  counts and the `po` marker.
- **Top-bar glass tokens** (`top_bar.dart`): light `sigma 15`, tint opacity `0.82`, glow radius 12,
  2 layers, glow opacity 1.0 (`:77-86`); dark `sigma 12`, `0.86`, radius 10, 2 layers, `0.9`
  (`:88-98`); `kCompactWindowHeight = 480` (`:29`); `kTopBarEdgeFade = 24` (`:107`);
  `_relayoutNudge = 1.0001` text-scale hack to force re-layout when only shadows change
  (`:197-207`).
- **Iconography**: Material `Icons.*` only (no custom icon font, no SVG assets).
- **Animations**: `Durations.short1/short2/short3/short4/medium1/medium3/long1/long4` (M3 tokens) for
  peek (300 ms controller), ref expand (`AnimatedSize`), phrase/title sections, nav drawer width
  (300 ms `easeInOut`), scroll-to-top (`linearToEaseOut`/`easeOutExpo`), bottom-bar settle (180 ms
  `easeOut`), image viewer page transition (opaque: false), popup ref page fade.
- **Motion reductions for perf**: image `fadeInDuration`/`fadeOutDuration` forced to zero
  (`previewable_image.dart:230-237`), no per-image `onImageLoaded` listener, `_BottomFade`
  `ShaderMask` only while collapsed (`line_limited_html_widget.dart:44-49`), `SliverAnchoredList`
  `cacheExtent` = 3 screens on thread page (`thread2.dart:982`), `ShaderMask`/`BenchFlags` escape
  hatches (`LD_BENCH_OFF=fade,img,blur,nofade`, `bench_flags.dart:1-11`).
- **Skeletons**: `Skeletonizer` + `ShimmerEffect` using `onPrimaryContainer` at alpha 70/50
  (`forum_page.dart:1077-1090`, `thread2.dart:956-975`).
- **Dark-mode specific**: `AnnotatedRegion<SystemUiOverlayStyle>` with transparent status/nav bars
  and brightness-following icons (`main.dart:140-148`, `top_bar.dart:155-171`);
  `SystemUiMode.edgeToEdge` at `main.dart:36`.
- **Wide-screen**: three nav modes and 3-mode top bar (§3.3); the masonry column formula uses
  `+1` so a partially-filled column is allowed (a 1000 dp window with 445 dp columns → 3 columns).

---

## 7. Feature matrix

| Feature | Status | Where |
|---|---|---|
| Timeline feeds | ✅ timeline list + per-timeline paging with `maxPage`, 版规 popup, favorite from drawer | `setting.dart:501-525`, `page_manager.dart:631-660`, `forum_page.dart:1384-1422` |
| Forum/board browsing | ✅ grouped forum lists from API, drawer expansion, per-board 版规 `msg` | `data/xdao/forum.dart:114`, `forum_page.dart:1423-1465` |
| Card vs list layout | ✅ `isCardView` switch, separate action rows | `forum_page.dart:640-760`, `more/setting.dart:290` |
| Multi-column masonry | ✅ per-setting column width | `forum_page.dart:271-275`, `:485` |
| Thread view | ✅ header + replies, anchored scroll, page jump, next/prev page, header preserved | `thread2.dart` |
| Only-PO mode | ✅ separate `/po` endpoint, own history LRU, per-thread manager | `xdao_api.dart:560-566`, `page_manager.dart:418-420`, `thread2.dart:1035-1065` |
| Original-image mode | ✅ toggles `image/` vs `thumb/`; long-press peek always uses original | `thread2.dart:1066-1073`, `previewable_image.dart:151,240` |
| Reply / new thread | ✅ multipart, board + cookie pickers, watermark, success SnackBar with 「查看回复」 | `util_funtions.dart:24-1217` |
| Quote | ✅ long-press → insert `>>No.<id>\n` into the composer | `thread2.dart:610-660`, `ref_view.dart:168` |
| Image attachments | ✅ gallery pick, draw-on-image, preview, remove | `util_funtions.dart:987-1030`, `drawing_board_page.dart` |
| Custom lines (CDN) | ✅ presets + custom https host + auto speed test, consent-gated | `xdao_api.dart:158-231`, `more/setting.dart:60-180,619-646` |
| Subscriptions (cloud feed) | ✅ add/del/list feed by UUID, bidirectional diff sync with retries | `xdao_api.dart:893-963`, `more_page.dart:81-540` |
| Favorites (local) | ✅ `starHistory` with anchor page/reply, long-press to unfavorite | `setting.dart:113-114`, `thread2.dart:265-291` |
| History | ✅ view history + po-only history (LRU 5000) with resume-to-reply | `kv_store.dart:6`, `setting.dart:107-108`, `:195-196`, `thread2.dart:587-660` |
| Reply history (发言) | ✅ local list with delete | `more_page.dart:541-590` |
| Filter/block | ✅ by board (timeline only), thread id, cookie; inline collapse + temporary reveal + long-press unblock; management page | `data/thread_filter.dart`, `reply_item.dart:264-363`, `more/filters.dart` |
| Search | ✅ thread-id jump (local) + Google CSE keyword search (consent-gated) | `forum_page.dart:167-241`, `search.dart`, `google_cse_api.dart` |
| Settings | ✅ 5 sections, 31 rows (9 personalized / 11 display / 3 network / 2 feature / 6 advanced) | `more/setting.dart` |
| Consent | ✅ 3 services, asked/consented split, first-run blocking page, re-ask on new items, settings revoke-all | §2.11 |
| Update | ✅ 3 policies, manual check, background auto-download, install, cancel, progress | §2.10 |
| Theme | ✅ dynamic color, 2 modes, AMOLED, 5 presets + custom picker, per-view font scaling | §6 |
| App icon switching | ✅ 6 aliases via `activity-alias` + `variable_app_icon` | `AndroidManifest.xml:19-126`, `more/icon_select.dart` |
| Backup / restore | ✅ Hive file copy | `setting.dart:466-477`, `more/setting.dart:768-836` |
| QR cookie import | ✅ camera scan + decode-from-image + manual | `cookies_management.dart:172-353` |
| Custom phrases / emotes | ✅ 151 built-in entries, insert-at-caret, reorder, add, reset | `data/phrase.dart:41-278`, `util_funtions.dart:300-520` |
| Dice | ✅ range dialog → `[a,b]` / `[n]` | `util_funtions.dart:790-965` |
| Trend board | ✅ scrapes thread 50248044, parses `DailyTrend`, caches 30 min-ish in settings | `xdao_api.dart:965-981`, `data/daily_trend.dart`, `trend_page.dart` |
| Notice / announcement | ❌ dead: `getNotice()` and `seenNoticeDate` never referenced | `xdao_api.dart:997`, `setting.dart:199` |
| User system / login | ◐ external browser only | `more_page.dart:854-860` |
| Notifications / push | ❌ none | — |
| Drafts | ❌ composer text lives in memory only (controllers), lost on close | `util_funtions.dart:24` |
| Multi-select / batch actions | ❌ none (only per-item long-press menus) | — |
| OS deep links / share-target | ❌ clipboard paste instead | `main.dart:358` |
| Keyboard shortcuts / desktop UX | ❌ none | — |

---

## 8. "Thread absorption checklist" — generic vs NMBXD-specific

### 8.1 Generic, portable to another imageboard/forum client

| Pattern | Source of truth | Notes for porting |
|---|---|---|
| Sealed paging state machine + bidirectional page manager (`PageHasMore/PageFullLoaded/PageLoading/PageError(retry)`) | `utils/page_manager.dart:12-334` | Reusable as-is; carries the subtle rules: advance on raw item count, dedupe-and-patch in place, `_EmptyPreviousPageException` only for mid-list empty pages |
| Anchored list/masonry keeping the reading position while prepending pages | `packages/anchored_slivers` | Independent package; also used to make the floating header ignore position corrections |
| Skeleton-on-first-load, 1 skeleton card on append, distinct error rows with retry | `forum_page.dart:1077`, `thread2.dart:960` | Cheap and high perceived quality |
| Finger-following hide/show of bottom bar + FAB (1:1 delta, settle 0/1, ignore out-of-range and programmatic scrolls) | `ui/widget/scroll_hide_bar.dart` | Pure widget, no domain knowledge |
| 3-mode top bar (phone / hide-on-scroll / pinned glass) with light/dark glass tokens and glow | `ui/widget/top_bar.dart` | Depends only on `breakpoint` + `Theme`; note the "don't use AppBar for BackdropFilter" finding (`:186-190`) |
| Adaptive shell: bottom bar → rail → collapsible drawer, per-page drawer/FAB injection via a `ScaffoldAccessoryBuilder` mixin | `app_page.dart`, `scaffold_accessory_builder.dart` | The accessory-builder pattern avoids a global nav service |
| Reply composer as an expandable bottom sheet with fullscreen escape, safe-area + `viewInsets` handling, board/cookie dropdowns, tool row | `ui/widget/util_funtions.dart:24-1217` | The layout logic (ListView shrinkWrap vs full-height CustomScrollView) is the reusable part |
| Phrase/emoticon library with caret-aware insertion, long-press reorder grid, add/edit | `util_funtions.dart:300-520`, `data/phrase.dart` | `TextSelection` insertion helper is generic |
| Long-press "peek" overlay with blur backdrop and animated rect→fullscreen image | `ui/widget/previewable_image.dart` | Works with any image URL builder |
| Image viewer: PageView + PhotoView + drag-to-dismiss + multi-pointer guard + save/share/edit pill | `ui/page/xdao_image_viewer.dart`, `ui/widget/drag_dismissible.dart` | `_scaleOnly` logic (disable paging/dismiss while zoomed) is the key detail |
| Inline quote expansion with depth limit, collapse rules, popup page, copy actions | `ui/widget/ref_view.dart`, `pop_ref_view_page.dart` | Depth policy is configurable (`refCollapsing`, `refPoping`) |
| Content sanitization pipeline: strip quote-newline, `[h]` → spoiler, autolink bare URLs without breaking existing anchors, char-count truncation + fade | `reply_item.dart:20-95`, `content_widget_factory.dart`, `line_limited_html_widget.dart` | Regexes are generic except the quote color |
| Filter system with 3 filter kinds, inline blocked banner, temporary reveal, long-press to remove | `data/thread_filter.dart`, `reply_item.dart:264` | Good UX template for any blocklist |
| Third-party consent framework: stable ids, asked≠consented, blocking first-run page, re-ask only new items, per-feature gates at transport layer | `data/third_party_consent.dart`, `third_party_consent_page.dart`, `google_cse_api.dart:106` | Notably better than a single boolean; ids must never be renamed |
| Update policy enum with legacy-migration and platform downgrade, background download + install SnackBar | `data/update_policy.dart`, `main.dart:253-345` | Domain-free |
| Cookie redirect allowlist + manual cookie-preserving redirects | `xdao_api.dart:86-156` | General HTTP hardening trick worth copying |
| Backup/restore of the Hive box file, settings reset that preserves user data vs config | `setting.dart:466-477`, `:720-755` | The config/user-data split is a good rule |
| Clipboard thread-link intake on resume | `main.dart:358-431` | Substitute for deep links |
| Perf escape hatches (`BenchFlags`, frame timing log) and the "no offscreen layer" overscroll | `bench_flags.dart`, `frame_log.dart`, `sharp_stretch.dart` | Useful on low-end Android |

### 8.2 NMBXD-specific (must be re-derived for another board)

| Thing | Source | Why NMBXD-only |
|---|---|---|
| Endpoint set `/Api/{getForumList,getTimelineList,showf,timeline,thread,po,ref,feed,addFeed,delFeed,getLastPost}` + `/Home/Forum/{doPostThread,doReplyThread}.html` | `xdao_api.dart` | X岛's own routes; `Api` vs `api` casing varies per host (`:233`) |
| `userhash` cookie as sole identity; no login endpoint | `xdao_api.dart:392` | Textboard-specific |
| 19 replies/page, page-1 tips, Tips sentinel id `9999999`, `ReplyCount` capitalization | `xdao_api.dart:48-55`, `page_manager.dart:433` | Wire-format quirks |
| HTML ref page + CSS class contract (`.h-threads-info-*`, `.h-threads-content`, `.h-threads-img-a`, `.error`) | `data/xdao/ref.dart:79-137` | Scraping |
| Post result as HTML `.success`/`.error`; "订阅大成功→_→" plain-text success | `xdao_api.dart:849`, `:929` | No JSON status on writes |
| `>>No.123` quote markup in `<font color="#789922">`, `[h]…[/h]` spoiler, `[a,b]` dice syntax, `sage`, red-name `admin` | `reply_item.dart:21`, `content_widget_factory.dart:95`, `util_funtions.dart:940`, `reply.dart:16-17` | Board culture/format |
| Image CDN `image.nmb.best/{thumb,image}/<id><ext>` and the `img`+`ext` split model | `previewable_image.dart:240`, `ref.dart:113-119` | Host-specific |
| Base/post/ref/last-post host trio and mirror list (`api.nmb.best`, `fastmirror.org`, `www.nmbxd.com`, `www.nmbxd1.com`) | `xdao_api.dart:39-42`, `xdao_cdn.dart:16-27` | Infrastructure |
| Cross-host 30x that must retain the cookie (`www.nmbxd.com` → `www.nmbxd1.com`) | `xdao_api.dart:109-156`, `:695-710` | That deployment's redirect behavior |
| Trend board scraped from thread `50248044` with `DailyTrend.fromContent` regexes (`1. Trend 123 [board] New`, `>>No.x`, `—————<br />` separators) | `xdao_api.dart:965-981`, `daily_trend.dart:34-105` | One canonical thread |
| Subscription "feed" API keyed by a device-derived UUID (SHA-256 of Android ID + salt `lightdaouuidgenerator`) | `xdao_api.dart:893`, `utils/uuid.dart:5-22` | Board-specific cloud favorites |
| Google CSE engine id `a72793f0a2020430b` + embedded API key | `google_cse_api.dart:101-102` | Tied to the site's indexed corpus |
| Update repo `lxchx/lightdao`, asset name `app-release.apk` | `update_checker.dart:26`, `:47-52` | Project-specific |
| A岛 emote set (151 entries incl. multi-line ASCII art) | `data/phrase.dart:41-278` | Community content |
| Board-name quirk: timeline posts fall back to forum named 「综合版1」 when posting from a timeline | `forum_page.dart:361-372` | Site convention |
| Red-name/admin/SAGE presentation rules and Tips pseudo-user handling (`userHash == 'Tips'`) | `reply_item.dart:117,179`, `page_manager.dart:429` | Site semantics |
| 版规 as HTML in `Forum.msg` / `Timeline.notice` | `forum_page.dart:302-355` | Data source |

---

## 9. Appendix — risks, dead code, inconsistencies found

1. **Hard-coded Google CSE key** in `google_cse_api.dart:101-102` — extractable from the APK; rate
   limiting/quota abuse is on the project's key.
2. **No certificate pinning, cleartext allowed** (`AndroidManifest.xml:7`), and a custom mirror can be
   any https host typed by the user; cookies for reading are sent to it after consent — the consent
   page says so (`third_party_consent_page.dart:155-170`), but the redirect allowlist only covers
   *redirect* targets, not user-typed hosts.
3. **Broad Android permission set**: `READ_PHONE_STATE`, `MANAGE_EXTERNAL_STORAGE`,
   `REQUEST_INSTALL_PACKAGES`, `CAMERA`, legacy storage (`AndroidManifest.xml:163-174`) — the phone
   permission is only used to derive the subscription UUID (`more_page.dart:44-76`).
4. **iOS `Info.plist` usage strings are empty**: `NSCameraUsageDescription`,
   `NSPhotoLibraryUsageDescription`, `NSPhotoLibraryAddUsageDescription`,
   `NSMicrophoneUsageDescription` are declared as keys with no `<string>` value
   (`ios/Runner/Info.plist:50-53`); camera/photo features will be rejected or crash on iOS.
5. **Legacy dead code**: `lib/ui/page/thread.dart` (`ThreadPage`, 1253 LOC) is never instantiated,
   yet the *live* `ReplyJsonWithPage` model + Hive adapter (typeId 8) live inside it
   (`thread.dart:49-99`), and every history entry imports that page file.
6. **Unused API surface**: `fetchRef` (JSON ref endpoint) `xdao_api.dart:655`, `getNotice` `:997`,
   `NoticeInfo`, `seenNoticeDate`, `replyPage()` `more_page.dart:541`, `PhraseEditDialog`,
   `SlidingAppBar` (debug only), `settingUuid()` `more_page.dart:886` (duplicate of
   `settingFeedUuid`).
7. **Dead dependencies** (§1.3) — `google_nav_bar`, `hidable`, `chewie`, `saver_gallery`,
   `flutter_image_gallery_saver`, `transparent_image`, `shared_preferences`, `json_serializable`.
8. **Duplicated route factory** in 4 files instead of always using `createPageRoute`
   (`more_page.dart:601`, `more/setting.dart:225`, `ref_view.dart:110`, `thread2.dart:650`).
9. **No pull-to-refresh in the thread page**; refresh requires tapping 「刷新试试？」 at the very
   bottom (`thread2.dart:1223-1260`) — inconsistent with the feed page.
10. **Composer and per-thread view state are ephemeral**: draft text/image/fullscreen live in the
    reply-sheet controllers only (`util_funtions.dart:24`), and 原图模式 / 仅看Po reset on every
    `ThreadPage2` open (`thread2.dart:104-110`) — neither is stored in settings.
11. **`_selectBestCdn` keys results by elapsed milliseconds** (`xdao_api.dart:210-231`) — two hosts
    with the same ms collide and the later overwrites the earlier.
12. **`fetchTimeout` guard exists only on the settings input** (`more/setting.dart:926-934`); a
    restored/tampered backup with `fetchTimeout <= 0` silently breaks all list loads.
13. **Consent semantics differ by entry point** (startup re-ask declines only new items; settings
    declines everything) — intentional but easy to regress; covered by
    `test/third_party_consent_flow_test.dart`, `test/search_consent_test.dart`.
14. **`AndroidManifest` launcher icon aliases** (6 `activity-alias` entries) mean removing/changing
    an icon id breaks users' launcher shortcuts.
