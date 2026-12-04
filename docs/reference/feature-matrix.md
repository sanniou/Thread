# Feature Matrix — TiebaLite · lightdao · CFluxDo → Thread capabilities

Status: synthesis deliverable, read-only over the references. No product code changed.
Inputs: `docs/reference/tiebalite-inventory.md`, `docs/reference/lightdao-inventory.md`,
`docs/reference/cfluxdo-inventory.md`, `docs/reference/thread-ui-audit.md`; reference sources
`TiebaLite-4.0-dev/`, `../lightdao/`, `../CFluxDo/` read only where an inventory detail was missing.
Thread evidence is the code at `a6a787ca` (`thread.version=0.56.0`, `gradle.properties:14`).

## 0. How to read this document

| Symbol | Meaning in the three reference columns |
|---|---|
| ✅ | present and complete in that reference |
| ◐ | present but partial, quirky, display-only path, or requires a non-default setting |
| ▣ | rendered but inert (display-only, no action) |
| ✗ | absent in that reference (do **not** infer a requirement from it) |
| — | not applicable to that source/protocol |

Thread status vocabulary (per §6):

| Token | Meaning |
|---|---|
| `reuse` | ships today and satisfies the row; only wiring/polish remains |
| `extend` | a partial implementation exists; behavior must be generalized |
| `new` | no implementation; must be built |
| `del·merge` | exists but must be deleted or merged into another destination/component |

Capability IDs are stable and generic (`domain.action`). They are **not** source-specific: a
capability is what Thread promises; each connector advertises which subset it can honor via
`SourceCapabilities` (`core-domain/.../model/SourceCapabilities.kt:6-44`) plus optional
`*Connector` interfaces (`core-domain/.../source/ConnectorRegistry.kt:19-202`).

Priority:

- **P0** — required before parity claims; blocks other rows or is a correctness/trust issue.
- **P1** — user-visible parity gap with a clear home in the shell.
- **P2** — differentiator / long-tail / platform-specific.

Counts and the top-10 gap list are in §8.

---

## 1. Capability map

Legend for "Applies": **T** TiebaLite (Tieba/NMB-adjacent Android app), **L** lightdao (NMBXD/Flutter),
**C** CFluxDo (Discourse/Flutter), **all** = all three.

### 1.1 Identity and session (`auth.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `auth.webview` | Embedded WebView sign-in | Open the platform's own login page inside an in-app WebView, scrape cookies on the success URL, then bootstrap the account record. | T, C | T: `wappass.baidu.com/passport?login&u=https%3A%2F%2Ftieba.baidu.com%2Findex%2Ftbwise%2Fmine`, completion detected on `tieba.baidu.com/index/tbwise/*` (`SRC/ui/page/login/LoginPage.kt:72-78,240-320`). C: `POST /session.json` executed by page JS inside the WebView, cookies synced, then `finalizeNativeLoginSuccess` (`cfluxdo lib/pages/webview_login_page.dart:310-1001`). L: absent — opens `https://www.nmbxd1.com/Member` externally. |
| `auth.cookieManual` | Manual cookie entry | Paste a session cookie string, validate by one authenticated read, store with a display name. | T, L | T: `ManualLoginDialog` (one of three auth surfaces, `ui/login/ManualLoginDialog.kt`). L: `手动创建` dialog with Name + Cookie (`cookies_management.dart:306-352`); cookie is the **only** identity (`userhash`). C: no cookie paste; uses email+password or API key. |
| `auth.cookieQr` | QR cookie handoff | Scan a QR that encodes credentials, or decode a QR image from the gallery. | L, C | L: live `MobileScanner` + `flutter_qr_reader_plus` gallery decode; payload must be JSON `{name, cookie}` (`cookies_management.dart:216-237`). C: **displays** a QR containing API key + OTP for another device, and **scans** to redeem (`qr_login_service.dart:27-330`). Opposite directions — build both. |
| `auth.apiKey` | API-key / token login | Authenticate with a long-lived token instead of cookies; token is revocable. | C | C: `GET /user-api-key/new` → `discourse://auth_redirect?payload=…&oneTimePassword=…` → RSA-OAEP → `POST /user-api-key` → silent `POST /user-api-key/otp` (`user_api_key_service.dart:21-645`). Thread already models `LoginStrategy.Api` and uses a Discourse User API Key field (`core-data/.../discourse/DiscourseSource.kt:68-75`). |
| `auth.accounts` | Multi-account store + switch | Keep N authenticated identities per source, switch without restart, re-verify after switch. | all | T: unlimited LitePal rows, `switchAccount(id)` + `ACTION_SWITCH_ACCOUNT` broadcast (`AccountUtil.kt:40-140`). L: `cookies[]` + `currentCookie` index, safe-indexed (`setting.dart:483-487`). C: ≤5/site (`account_store.dart:76-170`) — policy, not protocol. |
| `auth.accountsPerSource` | Per-source account scoping | Accounts are keyed by `(sourceId, uid)`, never globally. | all | L and C both scope per site/board; T's `Account` row has `uid` but history has **no** uid column (`History.kt`) — a defect not to copy. |
| `auth.logout` | Sign out | Clear the active identity, keep other accounts, optionally clear CF clearance. | all | T: immediate, **no confirm** (`AccountManagePage.kt`) — Thread must add one. C: `DELETE /session/{username}`, preserves `cf_clearance` (`_auth.dart:1440-1560`). L: delete cookie row with index fix-up. |
| `auth.sessionExpiry` | Expiry detection + re-auth | Recognize a logged-out response, show one actionable banner, never render a silent empty screen. | T, C | T: `force_login` endpoints throw `TiebaNotLoggedInException`; UI only toasts 请先登录 (`ForceLoginInterceptor.kt`) — no re-auth path. C: `discourse-logged-out` on 2xx blocks cookie deletion, then a probe decides `_t` authority (`app_cookie_manager.dart:36-70`; `session_token_authority.dart`). |
| `auth.anonymousRead` | Anonymous read | Browse/search/read without an account; writes prompt login. | all | T ✅; L ✅ (public endpoints send no cookie); C ◐ (guest mode exists, many feeds degrade). |
| `auth.credentialCopy` | Copy raw credential | Copy BDUSS (T) / userhash (L) for backup/debug, with a warning. | T, L | T: `title_copy_bduss` in the account sheet. L: cookie row shows full hash. Thread should gate behind a "developer" toggle. |
| `auth.onboarding` | First-run onboarding | Branded entry with guest / login / network-setup choices; blocking until decided. | C | C: `onboarding_page.dart:13`, 5 staggered sections, deep-link login initialized here. L has an equivalent blocking page but for *consent*, not auth (§1.16). |

### 1.2 Feed and discovery (`feed.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `feed.latest` | Chronological feed | Paged newest-first topic list for a source/channel. | T, L, C | T: `frsPage` (`rn=90`, `rn_need=30`) + `threadList` gap fill (`ForumThreadListViewModel`). L: `/showf?id&page` or `/timeline?id&page` (`xdao_api.dart:381,422`). C: `GET /latest.json` (`_topics.dart:7-45`). |
| `feed.personalized` | Recommended feed | Source-computed recommendation stream with "not interested" feedback. | T | T: protobuf `cmd=309264`, 11/page, `load_type` 1/2 (`PbPageRepository`, `PersonalizedViewModel:70,92`); dislike reasons via `submitDislike` (`PersonalizedViewModel:116`). |
| `feed.following` | Following feed | Posts from followed users/forums. | T | T: protobuf `cmd=309474` `concern/userlike` with `pageTag` + `lastRequestUnix` cursor (`ConcernViewModel:59,72`); logged-in only, no pull-to-top tip. |
| `feed.hot` | Hot / trending feed | Ranked list with tab codes; may be a scraped daily-trend thread. | T, L | T: `cmd=309661` `hotThreadList` with `tabCode` (`HotViewModel:54,66`); tabs come from the response. L: one canonical trend thread scraped and parsed into `DailyTrend` (`xdao_api.dart:965-981`). |
| `feed.timelineList` | Timeline set | Named timelines defined server-side, each with its own 版规/notice and `maxPage`. | L | L: `getTimelineList` → `Timeline{id,name,notice,maxPage}`; drawer expansion per timeline (`forum_page.dart:1384-1422`). |
| `feed.filters` | Filter enum + counts | latest / new / unread / unseen / top / hot with unread counts in the menu. | C | C: `TopicListFilter` (`filter_provider.dart:7-21`); counts from tracking state; `new` has `subset=topics` or `replies`. |
| `feed.subset` | New-subset switch | Restrict "new" to topics-only or replies-only. | C | C: `NewSubset` in the filter menu. |
| `feed.sort` | Sort + direction | Order by activity/creation/votes, ascending or descending. | L, C | C: `order`, `ascending` on every list endpoint. L: `default_sort_type` is a *forum* setting only (§1.3). |
| `feed.categoryTabs` | Pinned category tabs | Horizontal tabs of categories, reorderable, persisted, with an "all" tab. | C | C: `pinned_categories_provider.dart`; tab manager sheet (`category_tab_manager_sheet.dart:147`); `Alt+[`/`Alt+]` cycle. |
| `feed.tagFilter` | Tag filter | Multi-tag filter with AND semantics. | C | C: `tags[]` + `match_all_tags=true` (`_topics.dart:46-118`); tag selection sheet (`tag_selection_sheet.dart:12`). |
| `feed.dismiss` | Dismiss new/unread | Bulk-clear tracking state. | C | C: `PUT /topics/reset-new.json`, `PUT /topics/bulk.json operation=dismiss` (`_topics.dart:367-405`). |
| `feed.notInterested` | Negative feedback | Reason grid, optimistic removal, server report. | T | T: 2-column multi-select reasons, `submitDislike` with `dislike_from=homepage` (`DislikeBtn.kt:54`); local hide animation `shrinkVertically()+fadeOut()`. Thread has `ReactionConnector.submitNotInterested` declared (`ConnectorRegistry.kt:118-131`) but no UI. |
| `feed.newTopicsBanner` | "N new" prefetch banner | Detect new items, prefetch, merge on tap without losing scroll. | C | C: `topic_list_update_banner.dart`; `topic_list_updates_mixin.dart`. |
| `feed.keywordFilterHint` | Hidden-by-filter hint | "N hidden by keyword/blocklist" bar that opens the manager. | C | C: `keyword_filter_hint_bar.dart`; `topic_keyword_filter.dart`; `blocked_user_filter.dart`. |
| `feed.cardListToggle` | Card ↔ compact list | Switch row grammar and persist it. | L | L: `isCardView` with a **separate action row** per mode (`forum_page.dart:640-760`; setting row `卡片风格`). |
| `feed.multiColumn` | Multi-column masonry | N columns from a user-set column width; grid reads left-to-right. | L, C | L: `crossAxisCount = (width/columnWidth).toInt()+1`, default 445 dp (`forum_page.dart:271-275`); `isMultiColumn` + `分栏宽度 300–800/10`. C: adaptive card grid by breakpoint. |
| `feed.pullRefresh` | Pull to refresh | Gesture + indicator on every list surface, identical threshold. | all | T: custom 72 dp / 0.75 threshold (`PullToRefresh.kt:36-123`). L: `RefreshIndicator(edgeOffset: 100)` rebuilds the page manager (`forum_page.dart:276-282`). C: 41 `onRefresh` call sites + desktop refresh animation. |
| `feed.loadMore` | Infinite scroll | Prefetch before the end, dedupe, keep position. | all | T: 70 dp from end + 500 ms dwell (`LoadMore.kt:57-160`). L: 1.5 screens ahead on feed, 1 viewport on thread (`forum_page.dart:88-96`). C: page-based with `hasMore`. |
| `feed.scrollTop` | Re-tap to top / refresh | Tapping the active tab scrolls to top or refreshes (configurable). | all | T: re-tap emits `GlobalEvent.Refresh(id)` (`MainPage.kt:291-310`). L: `onReLocated` scroll-to-top else open drawer (`app_page.dart:104-111`). C: single/double tap configurable in bottom-nav settings. |
| `feed.offscreenRefresh` | Offline / stale strip | Non-blocking strip when cached data is shown or the last refresh failed. | C | C: offline strip + `LoadingDialog` separation (`topics_page.dart`); Thread already has `CacheStatusBanner` (always-on, must change to conditional — audit §2.8.8). |

### 1.3 Forum / category / tag (`forum.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `forum.catalog` | Channel catalog | Tree or grid of forums/categories with avatars, counts, grouping. | all | T: followed-forum grid `Adaptive(180.dp)`, pinned + recent sections (`HomePage.kt:386`). L: drawer groups + `常用板块` (`forum_page.dart:1230-1460`). C: category drawer + rail shortcuts + custom sidebar sections. |
| `forum.detail` | Forum profile | Intro, stats, moderators, member preview, level. | T, L, C | T: protobuf `cmd=303021` (`ForumDetailPage.kt:61`); member preview capped at 6 with no "more" (audit §3.14). L: `Forum.msg` = 版规 HTML only, no profile page. C: `/c/{slug}/{id}.json` + about topic. |
| `forum.rules` | Rules / 版规 | Read-only rules dialog or page, selectable text. | T, L | T: banner chip + chaptered page, `cmd=309690` (`ForumRuleDetailPage.kt:43`). L: 版规 dialog with 150-high fading scroll of `HtmlWidget`, button 「了解」 (`forum_page.dart:306-333`). |
| `forum.follow` | Follow / unfollow | Optimistic toggle with confirm on unfollow. | T, C | T: `/c/c/forum/like` · `unlike`; unfollow asks 确定要取消关注%s吧吗？. C: category/tag **notification level** is the equivalent (`POST /category/{id}/notifications`), not a follow graph. |
| `forum.sign` | Daily check-in | Per-forum sign with streak count in the label. | T | T: `/c/c/forum/sign`, button cycles 关注 → 签到 → 已签N天 (`ForumPage.kt:214`). |
| `forum.batchSign` | Batch sign (one-key) | Sign all followed forums in one job with progress + slow mode + schedule. | T | T: `msign` endpoint; foreground service, QS tile, boot receiver, 慢速模式, 自动签到时间 (`OKSignService.kt:39-260`). |
| `forum.classify` | Essence/classify chips | Horizontal chip row filtering the "good" list by `class_id`. | T | T: 全部 + categories, `goodClassifyId=0` for all (`ForumThreadListPage.kt:125-153`). |
| `forum.sort` | Default sort | 回复时间 / 发贴时间 as a per-forum or global default. | T, L | T: tap 最新 opens a sort dropdown, persisted as `default_sort_type`. L: same two values as `吧默认排序方式`. |
| `forum.subforum` | Sub-forum / `cid` | Filter a forum list by child category id. | T | T: `cid` + `lm=4` when present (`WebTiebaApi.kt:95`); sub-forum chips on the channel page. |
| `forum.notifyLevel` | Subscribe level | Watch / tracking / regular / muted per category or tag. | C | C: `notification_level` 0–4, `NotificationLevelButton` sheet (`notification_level_button.dart:77`). |
| `forum.sidebar` | Custom sidebar sections | User-defined link groups with reorder, backed by the server. | C | C: `/sidebar_sections.json` CRUD (`_sidebar_sections.dart:10-90`); `SidebarSectionEditPage`. |
| `forum.members` | Member/moderation roster | Bawu list, level rules, member stats. | T | T: protobuf endpoints `getBawuInfo`/`getLevelInfo`/`getMemberInfo` exist but **no UI** (`OfficialProtobufTiebaApi.kt:95-110`). Decide: build or delete. |
| `forum.pin` | Pin forum to top | Reorder/pin forums in the home grid. | T, C | T: 置顶/取消置顶 on the forum item, LitePal `TopForum`. C: pinned categories + reorderable rail shortcuts. |
| `forum.sendToDesktop` | Launcher shortcut for a forum | Create an OS shortcut that deep-links into the forum. | T | T: `ShortcutManager` request from the forum overflow (`ForumPage.kt:1000-1040`). Android-only. |

### 1.4 Thread / floors / nested replies (`thread.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `thread.detail` | Topic reader | First post + floors, with independent error states for metadata vs replies. | all | T: `ThreadPage.kt:483`. L: `thread2.dart:84` anchored list. C: `topic_detail_page.dart:123` post stream windows. |
| `thread.paging` | Floor paging | Page-number, cursor, or post-id window paging — connector-owned. | all | T: `pn` + `pid`/`last_pid`, `rn=15`, `new_total_page`. L: 19 replies/page, `threadPageCount = ceil(reply/19)`, Tips sentinel `9999999` folds to empty. C: `/t/{id}/posts.json?post_ids[]` windows. |
| `thread.jumpPage` | Jump to page/floor | Numeric entry with bounds validation and a first/prev/next/last affordance. | T, L, C | T: `PromptDialog`, message 当前 x/y 页, confirm disabled outside 1..total (`ThreadPage.kt:820-840`). L: first/prev + field + `/ maxPage` + next/last + 「跳到页尾」 (`thread2.dart:293-465`). C: `Shift+3` jump-to-floor + timeline sheet. |
| `thread.poOnly` | Author-only view | Reload filtered to the original poster, with its own saved position. | T, L | T: `lz=1`. L: dedicated `/po` endpoint **and** a separate history LRU `viewPoOnlyHistory` (`xdao_api.dart:560-566`). |
| `thread.descending` | Reverse order | Newest-first with an explicit "以下为最新回复" marker. | T | T: toggle reloads page 1 and reverses page math (`ThreadPage.kt:1150-1170,1305-1320`). |
| `thread.immersive` | Immersive reading | Hide avatars/metadata; forces author-only. | T | T: `ThreadPage.kt:1195-1215`. |
| `thread.loadPrevious` | Prepend previous page | Load the page above without a scroll jump. | T, L | T: 加载上一页 row with `AlignVerticalTop` (`ThreadPage.kt:1050-1080`). L: 「加载前页的回复」 button + anchored slivers keep the pixel (`packages/anchored_slivers`). |
| `thread.loadLatest` | Pull newest replies | When the window is at the tail, fetch only new replies. | T, L | T: `LoadLatestPosts` fallback when `!hasMore` (`ThreadPage.kt:1300-1330`). L: `forceLoadNextPage()` refetches a non-full last page and reports the delta (`page_manager.dart:447-551`); 「没有更多回复了！」 when 0. |
| `thread.stickyHeader` | Sticky reply header | "全部回复 N" + 全部/只看楼主 that stays pinned. | T | T: 13 sp bold sticky header (`ThreadPage.kt:1080-1130`). |
| `thread.nestedPreview` | Inline nested preview | Show N sub-replies per floor with 4-line ellipsis + "查看全部 N 条回复". | T, L | T: `floorCard` bg, 6 dp radius, 楼主 chip (`ThreadPage.kt:1900-1990`). L: inline refs with depth limit, collapse rules. |
| `thread.nestedSheet` | Nested replies sheet | Bottom sheet with the full 楼中楼 list and in-place reply. | T | T: two presentations — sheet and full page — with target scroll and in-place `ReplyDialog` (`SubPostsPage.kt:97,123`). |
| `thread.nestedTree` | Tree view | True parent/child tree with depth guides and collapse. | C | C: `/n/topic/{id}.json`, `/context/{post}.json`, `/children/{post}.json`; `NestedPostList` with gutter avatars and resume position (`_nested.dart:6-63`). |
| `thread.quoteRef` | Quote reference | `>>No.N` chips that expand inline, collapse by depth, and pop out. | L, C | L: `RefView` + `refCollapsing` / `refPoping` depth settings + `PopRefViewPage` (`ref_view.dart:24-260`). C: reply tree + `post_replies_sheet`. |
| `thread.spoiler` | Spoiler reveal | `[h]…[/h]` painted over until tapped. | L | L: `MaskedContainer` (`content_widget_factory.dart:11`). |
| `thread.richContent` | Rich content rendering | Text, links, images, video, voice, emoticons, @, spoilers, quotes, code highlight, onebox previews, math/mermaid. | all | T: content-type switch 0/9/27 text, 1 link, 2 emoticon, 3 image, 4 @, 5 video, 10 voice, 20 image; **no** polls/tables/barrage (`Extensions.kt:222-350`). L: HTML widget, `[h]` spoiler, refs, autolink. C: `fluxdo_render` node model, syntax highlight, `/onebox`, mermaid via ink/kroki, callouts, tables. |
| `thread.readProgress` | Progress + jump strip | Persistent read position, progress pill, floor timeline, first-unread jump. | C | C: `TopicProgress` + `TopicTimelineSheet` + Mojian right-rail timeline; `Shift+L` first unread; read timings `POST /topics/timings`. |
| `thread.toc` | Table of contents | DiscoTOC tree as side panel (wide) or FAB (narrow), first post only. | C | C: `topic_toc_provider.dart`; auto-expand ≥1336 px (`topic_detail_page.dart:2510-2520`). |
| `thread.filters` | In-thread filters | hot / author / other-user / top-level / activity / nested. | C | C: `_filter_actions.dart`; filter chip label changes in `TopicBottomBar`. |
| `thread.inTopicSearch` | Search inside a topic | Query the current topic's posts with match navigation. | C | C: `topic_search_provider.dart`; in-post highlight. |
| `thread.aiSummary` | AI summary / translation / post review | Streaming summary, translation, guideline review, chat over the topic. | C | C: `/discourse-ai/summaries/topic/{id}`, `ai_translation_service.dart`, `ai_post_review_service.dart`; `AiChatPage` with model picker and "insert to reply". |
| `thread.suggested` | Suggested topics | Related topics at the end of the stream. | C | C: `TopicMoreTopics`; `include_suggested=true` on post windows. |
| `thread.typing` | Typing / presence | "X 正在输入…" and who-is-reading. | C | C: `/presence/get`, `/presence/update`, `/discourse-presence/reply/{topicId}`; MessageBus typing channel. |
| `thread.liveUpdate` | Live topic updates | New posts/reactions arrive without a manual refresh. | C | C: MessageBus `/topic/{id}` and `/topic/{id}/reactions` (`topic_channel_provider.dart:27-28`). |
| `thread.markUnread` | Mark unread | Reset read state for the topic. | C | C: `DELETE /t/{id}/timings.json?last=1` (`_topics.dart:405`). |
| `thread.watch` | Watch level | Subscribe to a topic with a notification level (watching/tracking/regular/muted). | C | C: `POST /t/{id}/notifications` with `notification_level`; the bell button opens a level sheet (`_topics.dart:412`). Tieba's equivalent is the per-floor bookmark. |
| `thread.share` | Share / copy link | System share of the canonical URL, plus copy. | all | T: `https://tieba.baidu.com/p/{tid}` via `ACTION_SEND`. L: `https://www.nmbxd1.com/t/<id>`. C: share link **and** share-as-image (`share_image_preview.dart`). |
| `thread.edit` | Edit topic metadata | Title / category / tags after posting. | C | C: `PUT /t/-/{id}.json`, `EditTopicPage` (`_topics.dart:510`). T and L have no edit path at all. |
| `thread.delete` | Delete own topic | Confirm, then remove locally on success. | T | T: 删除 only for `isMyPost`, text 确定删除本贴？ (`ThreadViewModel:476`). |
| `thread.recover` | Restore deleted post | Undo a soft delete. | C | C: `PUT /posts/{id}/recover.json` (`_posts.dart:401-418`). |
| `thread.revisions` | Edit history | Diff view, hide/show, revert. | C | C: `/posts/{id}/revisions/{rev}.json`, `PostRevisionView`, `EditsIndicator` (`_revisions.dart:14-80`). |

### 1.5 Composer (`composer.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `composer.reply` | Reply to topic | Text (+ optional image), disabled until non-empty, upload-then-post. | all | T: bottom-sheet composer, counter, spinner replaces send (`ReplyPage.kt:742`). L: bottom sheet with fullscreen escape (`util_funtions.dart:24-1217`). C: `ReplySheet` inline/bottom-sheet with quote, upload, poll, preview, draft. |
| `composer.newThread` | Create topic | Title + body (+ category/tags where the source has them). | L, C | T: **absent** — the FAB shows + but toasts 该功能尚未实现 (`ForumPage.kt:620-630`); Thread *does* implement `createThread`. L: same sheet with 标题/作者/版面 pickers. C: `CreateTopicPage` with template, category, tags, poll, preview. |
| `composer.quoteReply` | Quote a floor | Insert a quote token at the caret and carry `quote_id`/`repostid`. | T, L, C | T: prefix `回复 #(reply, {portrait}, {name}) :` (`ReplyPage.kt:572-585`). L: `>>No.<id>\n` from long-press (`thread2.dart:610-660`). C: `reply_to_post_number` + inline quote. |
| `composer.mention` | @ mention picker | Autocomplete users/groups; validate mentions before send. | C | C: `/u/search/users`, `/composer/mentions`, `mention_autocomplete.dart`. T: can type an @ but **no picker**. |
| `composer.hashtag` | # tag/category autocomplete | Insert a hashtag with `#` autocomplete. | C | C: `/hashtags/search.json`, `hashtag_autocomplete.dart`. |
| `composer.emoji` | Emoji / emoticon panel | Grid insert at caret, cached asset set. | T, L, C | T: `#(name)` tokens → `static.tieba.baidu.com/tb/editor/images/client/{id}.png`, grid `Adaptive(48.dp)` (`ReplyPage.kt:540`; `EmoticonManager.kt:303`). L: 151 built-in phrases incl. ASCII art, editable, reorderable (`data/phrase.dart:41-278`). C: `/emojis.json` + sticker packs + search. |
| `composer.phrases` | Text snippets | Named reusable snippets, insert at caret, reorder/add/reset. | L | L: `SliverReorderableGrid`, 「点击编辑，长按拖动」, 「结束」/「自定义」/「添加」 (`util_funtions.dart:309-520`). |
| `composer.dice` | Dice syntax | Range dialog → `[a,b]` (or `[n]` when one side is 0). | L | L: `util_funtions.dart:790-970`, ±1/10/100/1000 steppers. |
| `composer.image` | Attach an image | Pick from gallery, preview, remove, upload. | all | T: ≤9, `原图` checkbox, chunked upload (`ImageUploader.kt:29-175`). L: single `image` part + `添加水印` checkbox (`util_funtions.dart:604-643`). C: multi + crop/compress/format + insert size (`image_upload_dialog.dart:61`). |
| `composer.multiImage` | Multiple attachments | N images with a removable strip and per-file progress. | T, C | T: ≤9 with `+` tile, remove `X`. L: **single** image only. C: `UploadTaskPanel` per-file progress/cancel/retry + `upload_ids[]`. Thread's `PostDraft.attachment` is singular (`core-domain/.../forum/PostDraft.kt:19`). |
| `composer.upload` | Upload pipeline | Chunking, resume, cancel, retry, size/quality policy. | all | T: 512 000-byte chunks, `resourceId=md5+chunkSize`, 5 MiB→1080p/JPEG95, origin ≤10 MiB (`ImageUploader.kt`). L: one multipart, no progress. C: `POST /uploads.json` or S3 multipart create/presign/complete/abort (`s3_multipart_upload.dart:55-228`). |
| `composer.uploadRetry` | Per-file retry / cancel | Resumable or retryable upload task with cancel and a progress state per file. | T, C | T: whole-post retry only (snackbar 重试). C: `UploadTaskPanel` with per-file progress, cancel and retry; `FormData` is single-use so the recovery layer refuses replay (`_uploads.dart:276-292`). |
| `composer.watermark` | Watermark toggle | Per-post watermark (username / forum name). | T, L | T: `pic_water_type` 0/1/2, default 2 (`ImageUploader.kt:45-47`). L: `water=1/0`, checkbox visible only with an image. |
| `composer.voice` | Voice message | Record, waveform, upload, insert a voice block. | C | C: AAC-LC, `[wrap=voice]`, `voice_recorder_sheet.dart:45`. T: playback only (`Voices.kt`). |
| `composer.media` | Video/audio attachment | Upload and embed with a player placeholder. | C | C: renames `.xz` to pass the extension whitelist, inserts `<video>`/`<audio>`, and the `![name\|video](...)` markdown form. |
| `composer.draw` | Draw on an image | Freehand editor that replaces the attachment. | L | L: `DrawingBoardPage` with default tools + custom color; entry from the tool row and from the image viewer (`drawing_board_page.dart:13`). |
| `composer.titleField` | Optional title | Title field shown only when needed. | T, L, C | T: hidden behind a `+` toggle (`PostPage.kt:236-270` in Thread — same defect). L: 标题 row under the top bar, animated. C: required for new topics. |
| `composer.authorField` | Optional author name | Anonymous display name. | L | L: 作者 field, `name` multipart field. |
| `composer.accountPicker` | Per-post account | Choose which identity posts, with per-thread memory. | L | L: cookie dropdown with `(记忆)` suffix; 「本串记住当选饼干」 (`util_funtions.dart:718-760`). |
| `composer.boardPicker` | Per-post board | Choose the destination board when posting a new thread. | L | L: `DropdownButton2<Forum>` pill, posting only. |
| `composer.draft` | Autosave | Debounced local draft keyed by target, deleted on success. | T, C | T: MD5 of `(threadId, postId, subPostId)`, 500 ms, deleted after send (`ReplyPage.kt:271-293`). L: **none** — controllers only, lost on close. C: local + server drafts with `sequence` conflict resolution (`draft_controller.dart`). |
| `composer.draftList` | Draft manager | List/resume/delete saved drafts, including server drafts. | C | C: `DraftsPage` with type badges (new topic / PM / reply), resume, delete, skeleton. T: no screen. |
| `composer.preview` | Render preview | 1:1 render of the final content before send. | C | C: QuickJS Discourse cook bundle, `markdown_renderer.dart` — exact parity with the server. |
| `composer.richText` | Formatting toolbar | Bold/italic/strike/code/link/quote/list/heading/spoiler. | C | C: 20-tool registry (`editor_tools.dart:39-240`) + `Ctrl+B/I/E/K/Shift+X`, `Ctrl+Shift+7/8/9`, `Ctrl+Alt+1..4`. T and L: plain text only. |
| `composer.richEditor` | WYSIWYG mode | Semantic rich editor with a source-mode escape. | C | C: `rich_composer/rich_composer_editor.dart` + `fluxdo_render/editor`; `ComposerModeButton` switches modes with "no coexistence". |
| `composer.charCount` | Counter / limit | Live counter; hard limit from the source's plugin rules. | T, C | T: counter with **no** enforced max (`ReplyPage.kt`). C: min-length plugins (`warden`, `reply-cost`, `character-counts`) resolved into composer rules (`composer_min_length_resolver.dart`). |
| `composer.warning` | Risk / rules gate | Blocking pre-send notice with "use official client" / "continue" / "abort". | T | T: shown once per open when `postOrReplyWarning` (default true) (`ReplyPage.kt:712-732`). |
| `composer.discardConfirm` | Discard guard | Confirm before losing text; keep the draft otherwise. | T, C | T: discard dialog + draft retention. C: draft restore/discard on open. Thread has five overlays on one screen (audit §3.5). |
| `composer.fullscreen` | Expand composer | Sheet ↔ full-height editor without losing text. | L | L: `Icons.fullscreen` toggle, `ListView(shrinkWrap)` ↔ full-height `CustomScrollView` (`util_funtions.dart:1149-1214`). |
| `composer.imeSend` | Send from the keyboard | Persistent send affordance next to the IME; Enter semantics documented. | C | C: `Ctrl/Cmd+Enter` submits; chat Enter sends / Shift+Enter newline. T: send is top-right, opposite the IME (audit §2.8.13). |
| `composer.pollBuilder` | Poll builder | Build a poll inline (type, options, min/max, chart, close). | C | C: `PollBuilderDialog` emits `[poll]` BBCode (`poll_builder_dialog.dart:178`). |
| `composer.template` | Topic template | Pick a server template and apply it. | C | C: `/discourse_templates`, `TemplateInsertDialog`. |
| `composer.encrypt` | Encrypted block | `[encrypt]` with algorithm + passphrase, and decrypt on read. | C | C: `crypto_encrypt_sheet.dart` / `crypto_decrypt_sheet.dart`. |
| `composer.blocks` | Block elements | Tables, callouts, details, math, local dates, TOC insert. | C | C: `ComposerTablePanel`, `CalloutEditDialog`, `LocalDateEditDialog`, `insertBlock` tool. |
| `composer.quickPanel` | Command palette for tools | Searchable tool list. | C | C: `Ctrl/Cmd+Shift+P` → `ComposerQuickPanel`. |

### 1.6 Media (`media.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `media.viewer` | Full-screen image viewer | Pager with counter, tap to toggle chrome, close gesture. | all | T: `PhotoViewActivity`, tap closes (`PhotoViewActivity.kt:106`). L: `XdaoImageViewer` with a floating control pill (`xdao_image_viewer.dart:213-320`). C: `ImageViewerPage` with hero transition (`image_viewer_page.dart:33`). |
| `media.zoom` | Pinch / double-tap zoom | Pinch, pan with bounds, double-tap at the tap point, +/− fallback. | all | T: zoomimage pinch + double-tap; **Thread has no double-tap** (audit §3.13). C: `extended_image_lite`, double-tap at point (`image_viewer_page.dart:1033`). |
| `media.pagerSwipe` | Swipe between images | Horizontal paging disabled while zoomed. | all | L: `_scaleOnly` — >1 pointer disables paging **and** dismiss (`xdao_image_viewer.dart:133-152`). T: prefetches adjacent `picPage` chunks of 10 at the ends (`PhotoViewActivity.kt:143-165`). |
| `media.dismiss` | Swipe-down / drag to dismiss | Drag-to-dismiss with scale/opacity, optional setting. | L, C | L: `DragDismissible`, threshold 0.2, `dragToDissmissImage` setting (`drag_dismissible.dart:20`). C: same pattern. T: none. |
| `media.peek` | Long-press peek | Hold to preview full-screen with blur backdrop, release to spring back. | T, L | T: animates from the slot to 80/60/40 % width by size class, 6 dp corners (`Images.kt:74-215`). L: 20 px blur + haptic, original on top of thumb (`previewable_image.dart:63-183`). |
| `media.save` | Save to gallery | Permission ladder, filename policy, feedback. | T, L, C | T: MediaStore `Pictures/TiebaLite` (`PhotoViewActivity.kt:236-250`). L: `gal` + `permission_handler`. C: save/copy/share menu. |
| `media.share` | Share image | Materialise a temp file then share. | all | T: download → `ACTION_SEND`. L: `Share.shareXFiles`. C: same + "copy image". |
| `media.grid` | Image grid layout | 1 full-width, 2–3 row, 4+ 3-column with `+N`. | all | T: `ThreadMedia` 1/2–3/4+ (`FeedCard.kt:431-594`). L: thumbs from CDN with `thumb/` vs `image/`. C: grid/carousel insert options. |
| `media.video` | Video playback | Player with controls, gestures, fullscreen, speed. | T, C | T: ExoPlayer, double-tap left/right to seek, drag scrub, 5 s auto-hide (`MediaControlGestures.kt`). C: custom controls, double-tap play/pause, horizontal seek, vertical volume/brightness, long-press 2× (`media_gesture_layer.dart`). L: **no** video. Thread: **none**. |
| `media.voice` | Voice playback | Stream voice with duration and a single tap target. | T | T: `VoiceView` streams `http://tieba.baidu.com/voice/...` (`Voices.kt`). |
| `media.rawMode` | Original-image mode | Toggle thumb-original, viewer always uses the original. | L | L: `原图模式` in the thread overflow; peek always fetches the original (`previewable_image.dart:240`). |
| `media.nightDim` | Dim images at night | Mask overlay on remote images in dark mode. | T | T: `imageDarkenWhenNightMode`, `#99000000` mask (`Images.kt:239-244`). |
| `media.loadPolicy` | Image loading policy | Smart/never/always-HQ/never, plus "load while scrolling". | T, L | T: 4 modes + `load_picture_when_scroll` (`Images.kt:62-71`). C: `thumbnail_max_width`, per-context cache. |
| `media.avatar` | Avatar rendering | Deterministic cache key, initial fallback, animated variants. | all | T: 24/36/48/56/96 dp sizes, initial placeholder (`Avatars.kt:33-38`). C: `SmartAvatar` blob/MD5 cache + animated avatars. |
| `media.cache` | Image cache management | Show size, clear, and rebuild. | T, L, C | T: Sketch disk/memory, 清除图片缓存 shows size (`MoreSettingsPage.kt:120-135`). C: cache breakdown per class (`data_management_page.dart:25`). |

### 1.7 Reactions, votes, polls, solutions, boosts (`react.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `react.upvote` | Like / agree | Optimistic toggle with rollback and a retry affordance. | all | T: `opAgree` `obj_type` 1/3, `agree_type=2`; optimistic partial change + rollback (`ThreadViewModel:411-439`). C: `POST /post_actions` `post_action_type_id=2`. L: favorite only (no like). |
| `react.downvote` | Dislike / 点踩 | Symmetric negative reaction. | T, C | T: same endpoint with `agree_type=5` (`MiniTiebaApi.disagree`), UI surface incomplete. C: Q&A `post_voting` ▲/▼. Thread: `ReactionConnector.downvote` exists (`ConnectorRegistry.kt:112-115`). |
| `react.custom` | Custom reaction palette | Pick from an emoji palette, long-press to change, see who reacted. | C | C: `discourse-reactions` toggle + `reactions-users.json`; touch drag / desktop hover 300 ms (`post_reaction_picker.dart`). |
| `react.count` | Reaction count display | Short-number formatting, filled state. | all | T: `getShortNumString` (万/亿). |
| `poll.vote` | Poll voting | Render single/multi/number polls, vote/unvote, show results chart. | C | C: `/polls/vote`, bar/pie charts, `is_expired` handling (`poll_builder.dart`). Thread: real poll payloads render in `ThreadPollV2`/`PollBlockV2` read-only or with voting per capability — Discourse (`polls` on any post) can vote, Tieba (`ThreadInfo.poll_info` / `origin_thread_info.poll_info`) shows results with no vote control (`hasPoll = true`, `supportsPollVoting = false`); no bar/pie chart, bars only. |
| `vote.topic` | Topic upvote plugin | Topic-level ▲ vote with voters list. | C | C: `/voting/vote`, `/unvote`, `/who`, `TopicVoteButton`. |
| `vote.postQA` | Q&A post voting + comments | Per-post ▲/▼ with score, voters, comments. | C | C: `/post_voting/*` (`_voting.dart:111-228`). |
| `solution.accept` | Solved / accepted answer | Mark/unmark a solution, banner, stamps, shared-issue. | C | C: `/solution/accept`, `/unaccept`, `/shared_issue`, `PostSolutionBanner`, `PostSolutionStamp`. |
| `boost.create` | Boost / repost with comment | Create a boost, list boosts, flag a boost, render danmaku. | C | C: `/discourse-boosts/*`, `BoostBubble`, `BoostDanmaku` (`_posts.dart:467-500`). |
| `react.flag` | Report a reaction/boost | Flag with a type + message. | C | C: `POST /discourse-boosts/boosts/{id}/flags`. |

### 1.8 Search and suggestions (`search.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `search.local` | Local (offline) search | Search the cache: topics, articles, comments, with type/collection filters. | — | Only Thread has this (SQLDelight FTS). No reference implements offline search; keep as a Thread differentiator. |
| `search.remote` | Remote full-text | Query the source; group by type; paginate. | all | T: 搜吧/搜贴/搜人 tabs (`SearchPage.kt:123`). L: Google CSE, 10/page (`google_cse_api.dart:99-127`). C: `/search.json` + `type_filter` (`_search.dart:9`). |
| `search.inChannel` | In-forum search | Scope the query to one forum, with sort + "threads only". | T, C | T: `/c/s/searchpost` with `only_thread`, `sm` 1 time / 2 relevance (`ForumSearchPostPage.kt:204`). C: `q` + `#category` / advanced filters. |
| `search.tabs` | Result type tabs | Separate result lists per entity, each with its own paging. | T | T: 搜吧/搜贴/搜人, each a pager page with independent refresh/load-more. |
| `search.sort` | Result sort | Newest / oldest / relevance. | T, C | T: 新贴在前 / 旧贴在前 / 相关度 (`SearchPage.kt`). C: `search` sort param. |
| `search.suggest` | Keyword suggestions | Debounced remote suggestions while typing. | T | T: protobuf `cmd=309438` `searchSug`, 500 ms debounce, `isforum` flag (`SearchViewModel:119`). |
| `search.history` | Search history | Persist, tap to re-run, per-item delete, clear all. | T, C | T: LitePal `SearchHistory`/`SearchPostHistory`; long-press to delete (`SearchPage.kt:420-470`). C: `/u/recent-searches.json`. |
| `search.highlight` | Keyword highlighting | Highlight matches in title and body. | T, C | T: `HighlightText` primary-colored spans (`Texts.kt:406`). C: highlighted query in `SearchPostCard`. |
| `search.media` | Media in results | Show 1–3 thumbnails or a video badge in result rows. | T | T: `SearchMedia` 1/2/3 grid (`Search.kt:323`). |
| `search.users` | User search | Autocomplete + result rows with level/intro. | T, C | T: `/mo/q/search/user`. C: `/u/search/users` (also feeds mentions). |
| `search.jumpToFloor` | Jump by post number | If the query is numeric, offer "jump to No.x" beside "search". | L | L: left action 「跳转到No.x」 enabled only for `^[1-9]\d*$` (`forum_page.dart:167-241`). |
| `search.tags` | Tag search / autocomplete | Tag filter search with category scoping. | C | C: `/tags/filter/search` (`_search.dart:55`). |
| `search.semantic` | AI semantic search | Embedding-based search when the plugin exists. | C | C: `/discourse-ai/embeddings/semantic-search`; toggle in the search page. |
| `search.advanced` | Advanced filter panel | Category, tags, status, date range applied to a query. | C | C: `SearchFilterPanel` (`search_filter_panel.dart:21`). |
| `search.mentionValidate` | Mention validation | Pre-send check that mentioned users exist. | C | C: `/composer/mentions`. |
| `search.empty` | Named empty state | "No results for X" with one suggestion action, distinct from "nothing here". | T, L, C | T: generic 这里什么都没有. L: 「没有结果噢(´・ω・`)」 and 「无法识别串号」 — names the failure, not the query. C: empty + retry. |

### 1.9 Library: bookmarks, read-later, history (`library.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `library.bookmark` | Bookmark a topic | Add/remove with optimistic state. | all | T: `addstore`/`rmstore`, `data` JSON. L: local `starHistory` with an anchor reply. C: `POST /bookmarks.json` `bookmarkable_type=Topic`. |
| `library.bookmarkFloor` | Bookmark a floor | Save the exact floor and reopen there. | T | T: `markPid` + floor, `title_collect_floor` ↔ `title_collect_on` (`ThreadPage.kt:1770-1860`). |
| `library.bookmarkUpdate` | Update the saved mark | On back, offer 更新收藏到 N 楼？ | T | T: back-press dialog + 「加载最新」 snackbar when the stored `maxPid` is older (`ThreadPage.kt:750-860`). |
| `library.bookmarkMeta` | Bookmark name + reminder | Name facets, reminder time, auto-delete preference. | C | C: `/bookmarks.json` `name`, `reminder_at`, `auto_delete_preference`; `BookmarkEditSheet`; bulk clear reminders (`_posts.dart:266-310`). |
| `library.bookmarkSync` | Cloud subscription sync | Push/pull the bookmark set by subscription id, with conflict direction. | T, L | T: `SubscriptionPage` pull/push by ID. L: `feed`/`addFeed`/`delFeed` by device UUID, bidirectional diff, 「不做删除」 checkbox, per-page retry (`more_page.dart:81-540`). |
| `library.bookmarkBulk` | Multi-select + bulk delete | Selection mode, count in the title, confirm, undo. | — | Thread only (`BookmarkPage.kt:240-250`); references have per-item only. |
| `library.readLater` | Read-later queue | Local queue with a floating bubble and a full-screen overlay. | C | C: 10-item bubble, edge-snap, blurred overlay with staggered entrance (`read_later_bubble.dart:10`). |
| `library.history` | Reading history (+ my replies) | Local record of opened topics with resume position; a separate list of my own replies where the source has no server tab. | all | T: LitePal `History{type,data,timestamp,count,extras}`, 100/page; **no uid column** (`History.kt`). L: LRU 5000 `viewHistory` + `viewPoOnlyHistory` + 发言 history (`more_page.dart:541-590`). C: server `/read.json` (`_users.dart:335`) + local `web_history`. |
| `library.historyForum` | Forum visit history | Recent forums as a horizontal chip row. | T | T: 浏览记录 section on Home when `homePageShowHistoryForum` (`HomePage.kt:470-520`). |
| `library.historyResume` | Resume exactly | Reopen at the saved floor/page + PO + sort. | all | T: `pid`, `seeLz`, `from=history`. L: `navigateThreadPage2` prefers `viewHistory` (page + reply id) (`setting.dart:750-843`). |
| `library.historyClear` | Delete one / clear all | Per-row delete and a guarded clear-all. | all | T: clear-all **unconfirmed** (`HistoryPage.kt:74-92`) — Thread must confirm. L: delete dialogs for 发言/浏览. C: search + clear. |
| `library.historyExport` | Export history | Export topics to Markdown/HTML/Notion with progress. | C | C: `ExportHistoryPage`, `export_sheet.dart:29`. |

### 1.10 Notifications and inbox (`inbox.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `inbox.list` | Unified notification list | Grouped by day/type, unread dot, type icon. | all | T: 回复/提到 tabs (`NotificationsPage.kt:39-45`). C: `/notifications` + 45 known types (46 with unknown) (`notification.dart:21-67`). L: **none**. |
| `inbox.kinds` | Kind taxonomy | Reply / mention / like / announcement / system / subscription / reader. | all | Thread already models `InboxKind{ANNOUNCEMENT,MENTION,REPLY,SUBSCRIPTION_UPDATE,READER_UPDATE,SYSTEM}` (`Inbox.kt:5-12`). T: `agreeme` endpoint exists, **no UI**. |
| `inbox.unreadBadge` | Unread badge | Count on the nav destination, cleared on visit. | T, C | T: `/c/s/msg?bookmark=1` + broadcast + nav badge (`NotifyJobService.kt:63`). C: MessageBus `/notification/{userId}` + local alert channel. |
| `inbox.markRead` | Mark read / all read | Per-item and bulk. | thread only? T ✗, C ✅ | T: **no** read/unread management, badge only. C: `PUT /notifications/mark-read` with `id` or `{}`. Thread has per-item mark read/unread (`InboxPage.kt` inline actions). |
| `inbox.mute` | Mute a source/thread | Stop future events from a source. | Thread only | T ✗, L ✗, C ◐ (DND channel). Thread has a mute action per row + `muted` on `InboxEvent`. |
| `inbox.delete` | Delete an event | Local delete with confirm. | Thread only | Thread inline delete; references do not delete notifications. |
| `inbox.poll` | Background polling | Periodic poll → OS notification, with an interval policy. | T, C | T: 30 min persisted job, any network, notification channel + broadcast (`NotifyJobService.kt:23-120`). C: foreground service + background poll interval from site settings (`background_notification_service.dart`). |
| `inbox.push` | Push transport | OS push instead of polling. | ✗ all | T ✗ (explicitly), L ✗, C ✗ (local notifications only). Keep out of parity claims. |
| `inbox.quickPanel` | Notification quick panel | Slide-in panel (desktop) / sheet (mobile) with recents + "view all". | C | C: `notification_quick_panel.dart:26`, drag handle, mark-all-read. |
| `inbox.deepRoute` | Route by type | Tap → the exact topic/post/PM/chat target. | T, C | T: tap opens thread or sub-posts, no inline reply. C: 45-type router. |
| `inbox.systemNotice` | Source announcement | A dismissible banner from the source. | L | L: `nmb-notice.json` + `seenNoticeDate` — **dead code** (`xdao_api.go:997`). Thread has `Notice` domain + `GetNoticeUseCase`. |

| `inbox.tasks` | Background task queue | Visible queue of refresh/sync jobs with retry, cancel and clear-finished. | — | Thread only: `ActivityCenter` models tasks, failures and repair actions (`ActivityCenterSections.kt:155`, `ActivityCenterPage.kt:154`). No reference exposes a task queue; TiebaLite only shows a snackbar retry. |

### 1.11 Private messages and chat (`chat.*`, `pm.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `pm.list` | PM mailbox | Inbox / Sent / Archive with paging. | C | C: `/topics/private-messages/{username}.json` ×3 (`_users.dart:296-330`) + master-detail. |
| `pm.compose` | Compose a PM | Recipient chips (users + messageable groups), title, body. | C | C: `target_recipients`, `PmRecipientField`, `/t/{id}/invite.json` to add participants. |
| `pm.archive` | Archive / move to inbox | Toggle PM state. | C | C: `/t/{id}/archive-message.json`, `/move-to-inbox.json` (`_topics.dart:492-508`). |
| `chat.channel` | Chat channel list | Public channels + DMs with unread/mention/mute/star. | C | C: `/chat/api/me/channels` (`_chat.dart:10`), 2 tabs (Channels / Direct). |
| `chat.message` | Send / receive messages | Message window with direction + last-read anchor. | C | C: `/chat/api/channels/{id}/messages?direction&target_message_id&fetch_from_last_read`; `POST /chat/{id}`. |
| `chat.editDelete` | Edit, delete, restore | Soft delete with restore. | C | C: `PUT`/`DELETE /chat/api/channels/{id}/messages/{mid}` + `/restore`, bulk delete by ids. |
| `chat.react` | Message reactions | Toggle an emoji reaction on a message. | C | C: `PUT /chat/{id}/react/{mid}`. |
| `chat.thread` | Message threads | Reply in a thread, thread read state. | C | C: `/chat/api/channels/{id}/threads`, `thread_id` on send. |
| `chat.pins` | Pinned messages | Pin/unpin, list, mark pins read. | C | C: `/pins` endpoints (`_chat.dart:428-480`). |
| `chat.typing` | Typing indicator | "X is typing" from the MessageBus. | C | C: `/chat-reply/{channelId}` channel (`chat_typing_provider.dart:31`). |
| `chat.upload` | Attachments in chat | Staged upload then `upload_ids[]`. | C | C: `_chat.dart:100-120`. |
| `chat.draft` | Per-channel/thread draft | Server-side chat drafts. | C | C: `PUT /chat/api/channels/{id}/drafts`, `/threads/{tid}/drafts`. |
| `chat.mute` | Mute / notification level | Per-channel mute + level. | C | C: `PUT /chat/api/channels/{id}/notifications-settings/me`. |
| `chat.browse` | Browse/join public channels | Search + join. | C | C: `/chat/api/channels?filter`, memberships endpoints. |
| `chat.members` | Member management | Add/remove, leave, rename, upgrade to group. | C | C: `ChatChannelMembersPage`, `PUT /chat/api/channels/{id}`. |
| `chat.search` | Chat search | Global or in-channel. | C | C: `/chat/api/search`. |
| `chat.summarize` | AI channel summary | Summarize since N hours. | C | C: `/discourse-ai/summarization/channels/{id}`. |
| `chat.flag` | Flag a message | Reason + note. | C | C: `POST .../messages/{mid}/flags`, `ChatFlagSheet`. |
| `chat.bookmark` | Bookmark a chat message | `bookmarkable_type=ChatMessage`. | C | C: `_chat.dart:482`. |

### 1.12 Profile, badges, trust, invites (`profile.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `profile.view` | Profile page | Header, stats, intro, verification chips, tabs. | all | T: 96 dp avatar, follow/edit button, 关注/粉丝/获赞, chips (sex, 贴吧ID, IP, 吧龄) (`UserProfilePage.kt:122`). C: banner, bio, 9 tabs, suspended/silenced banners. |
| `profile.tabs` | Activity tabs | Topics / replies / followed forums (T) or Summary/Activity/Topics/Replies/Likes/Reactions/Boosts/Votes/Solved (C). | T, C | T: 主题帖 / 回复 (self only) / 关注吧; Expanded → two-pane. C: 9 tabs + wide two-pane layout. |
| `profile.edit` | Edit own profile | Nickname, sex, intro (≤500), birthday. | T, C | T: `profileModify` supports birthday but the UI has no field (`EditProfileActivity.kt:105`). C: preferences + stats-edit page. |
| `profile.avatar` | Avatar upload + crop | Square crop then multipart upload. | T, C | T: uCrop → `POST /c/c/img/portrait` (`EditProfileViewModel:200-260`). C: `PUT /u/{username}.json` avatar upload. |
| `profile.follow` | Follow / unfollow user | Toggle with optimistic state. | T, C | T: `/c/c/user/follow`, `/unfollow` with `from_type=2`. C: `/u/{u}/follow...`. |
| `profile.block` | Block from profile | Add to black/white list. | T, C | T: 加入黑名单 / 加入白名单 in the profile overflow (`UserProfilePage.kt`). C: ignore/mute in `UserCard`. |
| `profile.copyId` | Copy user id | Copy numeric/opaque id with toast. | T, L | T: 贴吧ID + copy icon chip. L: cookie hash is the identity, copyable from settings. |
| `profile.badges` | Badges | Earned grid + per-badge grantees. | C | C: `/user-badges/{username}.json`, `MyBadgesPage`, `BadgePage`. |
| `profile.trust` | Trust level | TL rings, requirements, quotas, vetoes. | C | C: `TrustLevelRequirementsPage` (`trust_level_requirements_page.dart:17`). |
| `profile.invites` | Invite links | Create/list with redemptions + expiry. | C | C: `POST /invites`, `InviteLinksPage`, `/u/{u}/invited/pending`. |
| `profile.pending` | Own pending posts | See and withdraw posts held for review. | C | C: `GET /posts/{username}/pending.json`, `DELETE /review/{id}`, `PendingPostsPage`. |
| `profile.followList` | Followers / following lists | Paged lists of the graph. | C | C: `FollowListPage` (`follow_list_page.dart:16`). |
| `profile.activityExtra` | Reactions/boosts/votes/solutions tabs | Secondary activity streams. | C | C: `/discourse-reactions/posts/reactions.json`, `/topics/voted-by/{u}`, `/solution/by_user.json`, `/discourse-boosts/users/{u}/boosts-given.json`. |
| `profile.watch` | Monitor users ("追觅") | Poll selected users' posts/replies/likes at 10/30/60 s. | C | C: `SeekingPage` (`seeking_page.dart:27`) — rate-limit aware, disabled state. |
| `profile.statsEdit` | Choose visible stats | Reorder/select which stats appear on the card. | C | C: `ProfileStatsEditPage` (`profile_stats_edit_page.dart:16`). |

### 1.13 Safety: report, block, moderation (`safety.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `safety.reportPost` | Report a post/thread | Pick a reason, submit, or hand off to the official form. | all | T: `checkjubao` `category=1` returns a URL opened in the WebView (`TiebaUtil.kt:119-137`). C: `POST /post_actions` with `flag` + `post_action_types.json` reasons. L: none. Thread: `ReportConnector` + `ReportReasonDialog`. |
| `safety.reportUser` | Report a user | Report the account rather than a post. | C | C: user card → flag; T: absent. |
| `safety.blockKeyword` | Keyword blocklist | Space-separated keywords, AND matching, JSON storage. | T, L, C | T: 黑名单/白名单, `可用空格分隔多个关键词` (`BlockListPage.kt:72`). L: `threadFilters` (board/thread/cookie) — different axes. C: `topic_keyword_filter.dart` + `blocked_user_filter.dart`. Thread: `ContentBlock{KEYWORD, USER}` with **AND** semantics (`ContentBlock.kt:10-40`). |
| `safety.blockUser` | User blocklist | Hide a user's content everywhere. | T, L, C | T: black/white list + `BlockManager.shouldBlock`. L: 屏蔽饼干<hash> per thread/per feed. C: `blocked_user_filter.dart` + ignore/mute on the card. |
| `safety.blockScope` | Block by board/thread | Scope a filter to one board or one thread. | L | L: `屏蔽串No.x`, `在时间线屏蔽<版面>` (`forum_page.dart:544-616`), `thread_filter.dart` 3 kinds. |
| `safety.blockReveal` | Temporary reveal | Tap a blocked banner to reveal once; long-press to delete the rule. | L | L: 因 <reason> 屏蔽 / 点击临时展开，长按取消屏蔽 (`reply_item.dart:320-360`). |
| `safety.blockHideMode` | Tip vs fully hidden (+ hide video threads) | Setting: show "已屏蔽 N 楼" or remove entirely; optionally hide video threads entirely. | T, L | T: `hideBlockedContent` (`BlockableContent`). L: collapsed banner always present. |
| `safety.moderation` | Staff moderation | Ban/mute/pin/feature, review queue. | ✗ all | T ✗ (only delete own). L ✗. C ◐ (flagging + own pending only, no review queue). Treat as out of scope. |
| `safety.flagReason` | Flag reason taxonomy | Reason list from the server, with a free-text message. | C | C: `GET /post_action_types.json`, `PostFlagSheet`, `ChatFlagSheet`. |
| `safety.assign` | Assign a topic | Assign user/group with note + status. | C | C: `/assign/*` (`_assign.dart:8-67`), gated by `can_assign`. |
| `safety.policy` | Accept post policy | Per-post policy accept/unaccept. | C | C: `/policy/*` (`_policy.dart:9-79`). |

### 1.14 Settings, theme, reading, navigation (`settings.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `settings.hub` | Settings hub | Grouped sections with search and (desktop) master-detail. | all | T: 5 group pages. L: 5 sections / 31 rows (`more/setting.dart`). C: searchable hub with 9 sections + nested navigator (`settings_page.dart:28-412`). Thread: single scroll column, **no** search/section nav (audit §3.11). |
| `settings.theme` | Theme selection | Light/dark/system, presets, custom seed, per-theme variants. | all | T: 9 named + 纯黑 + 动态取色 + 自定义 + 透明 (`AppThemePage.kt:95`). L: 2 modes, 5 presets + custom picker, AMOLED, dynamic color (`theme_selector.dart:124-149`). C: 4 UI styles (墨笺/Claude/经典/VS Code) × palettes (`mojian_theme.dart:13`). |
| `settings.amoled` | Pure black | True-black surfaces for OLED. | T, L, C | T: `amoled_dark` (#000 toolbar/bg, #101010 cards). L: `useAmoledBlack`. C: appears per style. |
| `settings.dynamicColor` | Wallpaper color | Material You / dynamic accent with a contrast clamp. | T, L, C | L: re-seeds from `lightDynamic.primary` because the raw scheme was flat (`main.dart:87-89`). C: hue kept, saturation ≤0.62, contrast ≥4.5. |
| `settings.icon` | App icon variants | Switch launcher icon (activity-alias). | T, L | T: 4 alias variants + themed icon (A12). L: 6 aliases via `variable_app_icon` (`icon_select.dart:8`). |
| `settings.font` | Font family | System / bundled / imported / recommended. | C | C: `FontSettingsPage` with preview and a serif-titles toggle (`font_settings_page.dart:27`). T: `appFontFamily = null`. |
| `settings.fontScale` | UI font scale | Slider with live preview, bounded range. | all | T: `AppFontSizeActivity`. L: per-view `textTheme.apply(fontSizeFactor)` (串内字号 0.7–1.3, 论坛字号). C: content font scale multiplier. Thread: 0.85–1.4× (`AppearancePreferences.fontScale`). |
| `settings.content` | Content display details | Reply dividers, exact timestamps, collapse length, ref depth limits, emoji column width. | L | L: `分割线`, `精确时间`, `折叠长度 100–3100/15`, `引用折叠层数 1–10`, `引用弹窗层数 1–20`, `表情列宽 75–250` (`more/setting.dart` 显示 section). |
| `settings.density` | Density | Compact/comfortable/spacious affecting spacing only. | — | Thread only (`InterfaceDensity`). Must be coordinated with font scale (audit §2.4). |
| `settings.readerWidth` | Reading measure | Max line width / column width for reading surfaces. | C | C: max reading width 800; Thread: `readerWidthDp 520..1080`. |
| `settings.readerLineHeight` | Line height | Reading line-height multiplier. | — | Thread only (`readerLineHeight 1.2..2.2`). |
| `settings.pangu` | CJK/Latin spacing | Insert visual spacing between CJK and Latin. | C | C: `pangutext` package, reading setting. |
| `settings.navLayout` | Navigation layout | Bottom bar / rail / drawer / activity bar; floating or labelless. | all | T: compact→bottom, medium→rail, expanded→drawer, posture-aware (`MainPage.kt:213-238`). L: 3 modes + collapsible 256↔128 drawer (`app_page.dart:213-283`). C: rail (72/180) + VS Code activity bar (`adaptive_scaffold.dart:60-75`). |
| `settings.navReorder` | Reorder destinations | User-defined order/visibility; locked items. | C | C: `BottomNavSettingsPage` drag reorder, `home`/`profile` locked (`nav_entry_registry.dart:27`). |
| `settings.shortcuts` | Keyboard shortcut editor | Rebind, clear, reset by category; conflict detection. | C | C: `ShortcutSettingsPage` + `ShortcutAction` table (`shortcut_binding.dart:262-450`). |
| `settings.shortcutHelp` | Shortcut help sheet | `?` opens a grouped cheat sheet. | C | C: `ShortcutHelpDialog` (`shortcut_help_overlay.dart:15`). Thread: none (audit §4). |
| `settings.language` | Localization | Multiple locales with per-module bundles. | C | C: `slang` 4.14, zh/en/ja/ko (`lib/l10n/modules/*`). T: Chinese-only. Thread: 529 hash-obfuscated keys (audit §0). |
| `settings.storage` | Storage & cache | Per-class cache breakdown + clear, clear-on-exit. | L, C | L: 清缓存(长按) refreshes timeline/board caches (`more/setting.dart:695`). C: `DataManagementPage` with 6 classes. |
| `settings.backup` | Backup / restore | Export/import settings+data, with a user-data vs config split. | L, C | L: Hive file copy `lightdao_backup_YYYYMMDD.hive` (`setting.dart:466-477`); reset preserves consent + user data (`:720-755`). C: export/import backup (`data_management_page.dart:25`). Thread: `UserDataBundle` + WebDAV. |
| `settings.reset` | Reset app config | Guarded reset that keeps credentials/data. | L, C | L: 重置 App 配置 long-press + confirm. C: reset per section. |
| `settings.about` | About / diagnostics | Version, licenses, source link, logs, perf, update. | all | T: logo/version/source + 7-tap version unlock. L: version/check-update/author/repo (`about.dart:17`). C: about + logs + perf diagnostics + feedback (`about_page.dart:21`). |
| `settings.experimental` | Hidden/experimental flags | Unlock advanced toggles via a gesture. | T, C | T: 7 taps on the version (`AboutPage.kt`). C: developer mode (`about_page.dart`). |
| `settings.behavior` | Source-behavior prefs | Default sort, FAB function, hide reply entry, collected-thread defaults, show name+nickname. | T | T: 吧默认排序方式, 吧页面悬浮按钮功能 (发贴/刷新/回到顶部/隐藏), 收藏贴自动开启只看楼主, 收藏贴自动开启倒序浏览, 同时显示用户名和昵称, 首页显示最近逛的吧, 发贴回贴风险提示, 隐藏回贴入口, 不使用原生照片选择器 (`HabitSettingsPage.kt:49`). |
| `settings.translucent` | Background image theme | Crop/blur/alpha background behind translucent surfaces. | T | T: `TranslucentThemeActivity`, `custom_toolbar_primary_color`, `status_bar_darker` (`AppThemePage.kt:95`). |
| `settings.bottomBar` | Fixed bars / hide-on-scroll | Pin bars or hide them while scrolling with 1:1 finger tracking. | L | L: `固定底栏&顶栏` + `ScrollHideController` (`scroll_hide_bar.dart:12-133`). |

### 1.15 Network (`network.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `network.transport` | Per-source HTTP stack | Signed JSON, protobuf, multipart, web-cookie clients with distinct UAs. | T | T: 9 client objects (NEW/MINI/OFFICIAL/WEB/HYBRID/OFFICIAL_PROTOBUF/V12/POST/SOFIRE), sign interceptor, `st` anti-bot (`RetrofitTiebaApi.kt:83-412`). Thread has `TiebaCommonPlugins`, `StParamUtils`, Wire converters. |
| `network.cdn` | Image CDN resolution | Ask the source for CDN hosts, pick by weight/health. | T, L, C | T: origin-image substitution only (`imgsrc`/`imgsa`, `tieba.baidu.com`). L: `image.nmb.best/{thumb,image}/`, base+ref CDN presets + custom https + auto speed test (`xdao_cdn.dart:16-57`). C: `ldstatic.com` family, media Dio without cookies. Thread: `CdnManager` picks max `rate` from `getCdnPath()` (`core-data/.../manager/CdnManager.kt`). |
| `network.cdnConsentGate` | Mirror consent | Third-party mirrors only after explicit consent; official hosts otherwise. | L | L: `resolveEffectiveCdnSetting` returns the official pair when not consented, and auto-test itself is skipped (`xdao_cdn.dart:40-57`). |
| `network.cdnCustom` | Custom CDN host | Add a user host with https validation, then test it. | L | L: presets + 「自定义」 with an https check and a speed test (`more/setting.dart:57-180`). |
| `network.doh` | DNS over HTTPS | Built-in resolvers with bootstrap IPs and cache. | C | C: 7 presets (DNSPod/Tencent/CF/Canadian Shield/Ali/Quad9/Google) with bootstrap IPv4/IPv6 (`network_settings_service.dart:1730-1785`). T/L: none. Thread: **none**. |
| `network.ech` | ECH + TLS fingerprint | ECH ClientHello, key rotation, browser TLS replication, ECH record fetch. | C | C: Rust `ech.rs`, `browser_tls.rs`, `retry_configs` rotation, key pool ≤3 / 48 h. |
| `network.gateway` | Local gateway / MITM | Rewrite API+media through a loopback TLS gateway with a per-device CA. | C | C: gateway / fingerprint-only / MITM modes, `mitm_hosts`, leaf pinning on Linux/Windows (`network_settings_service.dart:334-370`). |
| `network.upstreamProxy` | Upstream proxy | HTTP / SOCKS5 / Shadowsocks with test. | C | C: `http_proxy_card.dart:12`, `upstream_pool.rs`. |
| `network.edgeSelect` | Cloudflare edge selection | Race candidate IPs, pin a winner, re-race on failure. | C | C: ≤32 candidates (atlas ≤10, 9 vendor domains, 4 community, CF CIDR samples, ≤8 custom), 8 concurrent, 4 s, `GET /cdn-cgi/trace` `h=linux.do` (`select.rs:99-167`; `probe.rs:343-395`). |
| `network.vpnGuard` | VPN coexistence | Detect a VPN and pause acceleration. | C | C: `VpnAutoToggleCard` (`vpn_auto_toggle_card.dart:11`). |
| `network.compat` | Compatibility mode | Route the main host through the WebView HTTP adapter. | C | C: persistent or session-only; excludes CDN and `/message-bus/` (`webview_adapter_settings_service.dart:12-110`). |
| `network.rateLimit` | Request scheduler | Concurrency + window limits, presets, reset. | C, L | C: 3 concurrent / 6 per 3 s default (`request_scheduler_config.dart:6-15`), `RateLimitCard`. L: `IntervalRunner` 150 ms ref spacing, page runners 750/350 ms. |
| `network.timeout` | Configurable timeout | Per-source request timeout with validation. | L | L: `fetchTimeout` default 3 s (lists) / 10 s (thread, CSE); posting hard-coded 10 s (`setting.dart`). |
| `network.redirectGuard` | Cookie-safe redirects | Manual redirects with an https + host allowlist when a cookie is attached. | L | L: 5 hops max, `重定向到不受信任的域名：<host>`, `重定向次数过多` (`xdao_api.dart:86-156`). |
| `network.cfChallenge` | Cloudflare challenge flow | Detect, verify in a WebView, ledger clearance, replay. | C | C: `cf-mitigated` classifier + 6-step recovery + draggable verification pill + per-host ledger (`cf_challenge_classifier.dart:25-100`; `cf_challenge_recovery.dart:110-395`). Thread: `CloudflareProtectionPlugin` + dialog. |
| `network.diagnostics` | Network logs / DNS records | Ring-buffer logs, DNS cache viewer, Eruda. | C | C: `AppLogsPage`, `DnsRecordsSheet`, `ErudaCard`. |
| `network.health` | Source health probe | Per-source status, last error, latency, repair actions. | — | Thread only (`SourceHealth`, `OperationsPage`). Keep and generalize. |

### 1.16 Consent and update (`consent.*`, `update.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `consent.thirdParty` | Third-party service consent | Stable service ids, asked≠consented, blocking first run, re-ask only new ids, per-feature transport gates. | L | L: ids `update`/`cdn`/`google_cse`; `askedServices` + `consentedServices` (`third_party_consent.dart:36-93`); transport throws `ThirdPartyConsentRequiredException` before any socket (`google_cse_api.dart:106-108`). |
| `consent.transportGate` | Gate at the transport layer | Refuse the request, not just hide the button. | L | L: same as above. This is the pattern worth copying verbatim. |
| `update.policy` | Update policy | auto / check-only / never, with legacy migration and platform downgrade. | L | L: `UpdatePolicy` + `resolveUpdatePolicy` + `resolveConsentedUpdatePolicy` (`update_policy.dart:8-99`). |
| `update.check` | Update check | Compare versions, show changelog, offer download. | L, C | L: GitHub releases, first three dotted ints only (`update_checker.dart:29-76`). C: GitHub proxy + releases (`update_service.dart`). T: AppCenter, self-build only. |
| `update.install` | Download + install | Progress, cancel, install intent, fallback hint. | L | L: Dio to downloads, `lightdao_v<version>.apk`, `AppInstaller.installApk` (`update_checker.dart:78-106`). |
| `update.changelog` | Changelog rendering | Markdown body with scroll + copy link. | L, C | L: `发现新版本` dialog with `FadingScrollView` (`about.dart:125-174`). |

### 1.17 Commerce / rewards / mini-apps (`commerce.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `commerce.store` | Storefront | Catalog, search, categories, sort, stock filter, product detail. | C | C: `ldcstore.com` + `api.shop/*` (`ld_store_service.dart:89-611`). |
| `commerce.checkout` | Checkout | Quantity, coupon, quote, submit, payment handoff, uncertain state. | C | C: `LdStoreCheckoutSheet` (`ld_store_checkout_sheet.dart:27`). |
| `commerce.orders` | Orders / coupons | Order list/detail, coupons. | C | C: `LdStoreOrdersPage`, `CouponsPage`. |
| `commerce.cdk` | CDK redemption | Received history, project detail, receive with hCaptcha. | C | C: `cdk.linux.do/api/v1/*`, `cdk_project_page.dart:26`. |
| `commerce.reward` | Reward/tip balance | Balance card + tip sheet with quick amounts. | C | C: `credit.linux.do`, `LdcRewardSheet` (`ldc_reward_sheet.dart:42`). |
| `commerce.oauth` | Third-party OAuth handoff | Browser/Connect OAuth with token exchange. | C | C: `connect.linux.do/oauth2/*`, `oauth_flow_helper.dart`. |
| `miniapp.directory` | Mini-app directory | Browse, search, sort, favorite. | C | C: `/mini-app-api/apps.json`, `mini_app_directory_page.dart:21`. |
| `miniapp.runtime` | Mini-app runtime | Sandboxed WebView with install prompt + discussion link. | C | C: `MiniAppPage` (`mini_app_page.dart:111`). |

### 1.18 Desktop (`desktop.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `desktop.masterDetail` | Master–detail | List pane + detail pane; the stack is truth, width is projection. | C | C: `MasterDetailLayout` + `selected_topic_provider` (`master_detail_layout.dart:46-120`). Thread: unreachable below 1600 dp (audit §2.8.1). |
| `desktop.panes` | Resizable panes | Drag divider, min width, ratio clamp. | C | C: min 240, `DraggableDivider` (`draggable_divider.dart:24-40`). |
| `desktop.filmstrip` | Pane transitions | Filmstrip slide when projecting a pane. | C | C: `PaneFilmstrip` (`pane_filmstrip.dart:11-60`). |
| `desktop.hover` | Hover affordances | Inline actions on hover, hover reaction picker. | C | C: 300 ms hover opens the reaction picker (`post_action_bar.dart:232-243`). Thread: 0 `hoverable` (audit §4). |
| `desktop.contextMenu` | Right-click menus | Pointer-anchored context menu. | C | C: `_message_bubble.dart:666-668`, `SwipeDismissiblePopupMenuButton`. |
| `desktop.middleClick` | Middle-click / mouse buttons | Open in pane; button 4 = back. | C | C: `topic_card.dart:140-165`; `main.dart:945-950`. |
| `desktop.keys` | Keyboard-first nav | J/K, Enter, O, `/`, `?`, `Alt+1/2`, `Ctrl+1..9`, pane focus. | C | C: `shortcut_binding.dart:262-450`; `Shift+3/L/R/S/F`, post-level `R/Q/L/S/B/E/D`. |
| `desktop.vscode` | Explorer-style reading | Activity bar, editor title bar, status bar, source-mode post body with line numbers. | C | C: `vscode_theme.dart:10-82`, `VscodeTopicRow`, `vscode_workbench_chrome.dart:18-220`. |
| `desktop.terminalReply` | Docked reply pane | Terminal-style composer sharing height with the reader. | C | C: `vscode_terminal_panel.dart:9-40`. |
| `desktop.webview` | Desktop WebView backend | WebView2 (Windows) / WPE (Linux) for login and mini-apps. | C | C: `flutter_inappwebview_windows` / `_linux` packages, `windows_webview_environment_service.dart`. |
| `desktop.windowState` | Window restore | Remember size/position/maximized per window. | C ◐ | C: window shown after the first frame (`windows/`); no explicit restore contract. Thread: none. |
| `desktop.tray` | Tray / background | Tray icon, background notifications, auto-update install. | C ○ | C: shell only, design doc D12/D13 — **not implemented**. Do not claim. |

### 1.19 App-level / platform (`app.*`)

| ID | Capability | Description | Applies | Source-specific notes |
|---|---|---|---|---|
| `app.deepLinks` | Deep links | `scheme://` routes for thread/forum/search/notifications + http link mapping. | T, C | T: `tblite://{thread,forum,favorite,search,history,notifications}`, plus official `com.baidu.tieba://unidispatch/frs?kw=` and `/pb?tid=` (`MainActivityV2.kt:234-260`). C: `/t/`, `/u/`, `/session/email-login/`, `fluxdo://`, `discourse://auth_redirect`. L: **none** (clipboard substitute). |
| `app.pendingLink` | Deferred deep link | Hold a link until login/session is ready, then route. | C | C: deep links initialized in onboarding and resolved post-login (`onboarding_page.dart:30-38`). |
| `app.clipboardIntake` | Clipboard link prompt | On launch/resume, offer to open a matching link; remember refusals per link. | T, L | T: tieba URLs only, dedup per session, 是否要打开剪贴板中的链接 (`MainActivityV2.kt:349-420`). L: regex `www.nmbxd1?.com/(m/)?t/(\d+)`, 检测到串链接 with 取消(本链接不再提示)/取消/确认 (`main.dart:358-431`). |
| `app.linkPolicy` | Link handling | In-app browser / custom tabs / system browser, with risk-tiered confirmation for external links. | T, C | T: `use_webview` + `use_custom_tabs` (mutually gated), `launchUrl` routing table (`utils.kt:151-228`). C: `AppLinkConfirm` / `ExternalLinkConfirm` with normal/risky/dangerous/blocked tiers. |
| `app.browser` | In-app browser | Address bar, web bookmarks, web history, downloads, back/forward. | C | C: `MyBrowserPage` + `WebViewPage` + `DownloadListPage` (`my_browser_page.dart:22`); a nav destination, not a modal. |
| `app.shareTarget` | Receive shares | Accept `ACTION_SEND` text/images from other apps. | ✗ all | T: no intent filter. L: no. C: no. New for Thread if desired. |
| `app.launcherShortcuts` | Static shortcuts | Long-press launcher entries. | T | T: 一键签到 / 我的收藏 / 搜索 / 消息 (`shortcut_new.xml`). |
| `app.qsTile` | Quick settings tile | System tile that triggers an action. | T | T: OK-sign tile (`OKSignTileService.java`). |
| `app.notifChannel` | Notification channels | Channel per category with importance. | T, C | T: one 消息 channel. C: chat/PM/notification alert channels. |
| `app.backgroundJob` | Scheduled background work | Persisted periodic job with network constraints. | T, C | T: 30 min JobScheduler, persisted, any network (`NotifyJobService.kt:23-120`). C: foreground `dataSync` service + poll interval. |
| `app.widget` | Home-screen widget | Glance/AppWidget. | ✗ all | Not present anywhere; out of scope. |
| `app.predictiveBack` | Predictive back | Android 14+ back preview; no legacy BackHandler. | L, C | L: `PredictiveBackPageTransitionsBuilder` + `enableOnBackInvokedCallback` (`main.dart:155-160`). C: `PredictiveBackCupertinoPageTransitionsBuilder`. Thread: 0 `BackHandler` (audit §1). |
| `app.edgeToEdge` | Edge-to-edge + insets | Transparent bars, manual insets, contrast enforcement off. | all | T: manual status/nav padding + `liftUpBottomBar`. L: `SystemUiMode.edgeToEdge` + `AnnotatedRegion`. C: inset repair on Android (`main.dart`). |
| `app.multiWindow` | Multi-window | State survives resize/split without reload. | T, C | T: VM + `rememberSaveable`. C: `AdaptiveScaffold` re-projects panes. |
| `app.crashReport` | Crash capture + fallback | Catch render errors and degrade rather than blank. | C | C: `Catcher2`, `render_crash_provider.dart`, `RenderCrashDetector`. |
| `app.perfGuards` | Perf diagnostics | Jank spans, frame log, escape hatches. | C, L | C: `frame_jank_monitor.dart`, `perf_diagnostics_page.dart:18`. L: `BenchFlags` + `frame_log.dart` (`LD_BENCH_OFF=fade,img,blur,nofade`). |

---

## 2. Feature matrix

One row per user-visible feature/action. Reference cells: ✅ full · ◐ partial/quirky · ▣ display-only · ✗ absent · — n/a.
"Thread" cells: `reuse` / `extend` / `new` / `del·merge` + the current implementation site.

### 2.1 Auth, accounts, session

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `auth.webview` | WebView login page (wappass / Discourse `/login`) | ✅ 登录页, cookie scrape, auto-close 1.5 s | ✗ opens Member page externally | ✅ 登录 → WebView, JS `POST /session.json` | `extend` — `LoginWebView.kt:24` exists | One auth flow: `auth.webview` is the default; show progress, detect success URL, then bootstrap account | P0 |
| `auth.cookieManual` | 手动创建 / 粘贴 Cookie | ✅ `ManualLoginDialog` | ✅ Name + Cookie dialog | ✗ | `extend` — `ManualLoginDialog.kt` | Validate with one authenticated read before saving; inline error, never a dead end | P0 |
| `auth.cookieQr` | 扫描二维码 / 选择二维码图片 | ✗ | ✅ camera + gallery decode, JSON `{name,cookie}` | ✅ 扫码登录 (redeems API-key OTP) | `new` | Camera + gallery decode, reject non-JSON payloads with a named error | P2 |
| `auth.apiKey` | User API Key / 授权登录 | ✗ | ✗ | ✅ browser OAuth + `discourse://auth_redirect` + OTP | `extend` — `LoginStrategy.Api` with an apiKey field | Keep the field for direct entry; add the browser handoff where the source advertises it | P1 |
| `auth.accounts` | 切换账号 / 长按切换账号 / Account switcher | ✅ unlimited, drawer avatar long-press | ✅ cookie list, tap to select | ✅ ≤5/site, `AccountSwitcherSheet` | `extend` — `UserPage.kt:50` + `UserComponents.kt:66-84` | Switch without restart; verify after switch; per-source scoping; never lose the previous account's cache | P0 |
| `auth.accountsPerSource` | per-source account scoping | ◐ uid rows, history has no uid | ◐ cookies keyed by name | ✅ ≤5 per site | `extend` — `AccountRepositoryImpl` keys by source | Accounts, caches and read state are scoped by `(sourceId, uid)`; switching source never leaks another source's identity | P0 |
| `auth.logout` | 退出登录 | ◐ immediate, **no confirm** | ✅ delete cookie row | ✅ `DELETE /session/{u}`, keeps `cf_clearance` | `new` | Confirm dialog with "keep local data" choice; preserve CF clearance | P1 |
| `auth.sessionExpiry` | 请先登录 / 登录已过期 | ◐ toast only | ◐ error text from API | ✅ verdict + heal + one verification round | `extend` — `TiebaNotLoggedInException` | One banner with a 重新登录 action; block writes only, keep reads | P0 |
| `auth.anonymousRead` | browse without login | ✅ | ✅ | ◐ | `reuse` | Never gate a read path behind login | P0 |
| `auth.credentialCopy` | 复制 BDUSS / copy cookie | ✅ | ✅ | ✗ | `new` (behind an advanced toggle) | Copy with a red warning; never log the value | P2 |
| `auth.onboarding` | First-run entry (guest / login / network) | ✗ | ✗ (consent gate only) | ✅ 5-stage `OnboardingPage` | `new` | Three exits: 先逛逛 (guest), 登录, 网络设置 | P1 |

### 2.2 Feeds and discovery

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `feed.personalized` | 推荐 | ✅ protobuf, endless, refresh tip | ✗ | ✗ | `reuse` — `PersonalizedPage` | Keep; add a "why am I seeing this" entry | P1 |
| `feed.following` | 关注 | ✅ `pageTag` cursor, logged-in only | ✗ | ✗ | `reuse` — `TiebaConcernPagingSource` | Add pull-to-top refresh tip; hide when logged out | P1 |
| `feed.hot` | 热门 | ✅ tab codes | ✗ | ✅ `hot.json` | `reuse` | Unify with `feed.latest` tab strip | P2 |
| `feed.timelineList` | 时间线 list in drawer | ✗ | ✅ per-timeline notice + maxPage | ✗ (categories serve this) | `reuse` — NMB source channels | Timeline = channel with a notice; do not add a new entity | P1 |
| `feed.latest` | 最新 / Latest | ✅ | ✅ | ✅ | `reuse` — `TopicPage` | Keep; move to rows not cards (audit P2.15) | P0 |
| `feed.filters` | Latest / New / Unread / Unseen / Top / Hot ▾ | ✗ | ✗ | ✅ with counts + dismiss | `extend` — `UnifiedFeedPage` has source chips only; no unread/top/new | One filter control per feed, source-declared values, counts when available | P1 |
| `feed.subset` | 主题 / 回复 subset | ✗ | ✗ | ✅ | `new` | Only shown when the source advertises it | P2 |
| `feed.sort` | 排序 (回复时间/发贴时间, order+asc) | ✅ | ✅ (forum default) | ✅ | `extend` — `sort_type` in Tieba connector | Per-feed control that persists per channel | P1 |
| `feed.categoryTabs` | Pinned category tabs | ✗ (chips only) | ✗ | ✅ reorder + manager | `extend` — sub-forum chips (`TopicPage`) | Reorderable, persisted, with an "all" tab | P2 |
| `feed.tagFilter` | 标签 filter | ✗ | ✗ | ✅ multi-tag AND | `new` (Thread has `Tag` domain + `TagRepository`) | Multi-select chips + clear, reflected in the header | P2 |
| `feed.dismiss` | 忽略新/未读 | ✗ | ✗ | ✅ reset-new + bulk dismiss | `new` | Bulk action in the filter menu with undo | P2 |
| `feed.notInterested` | 不感兴趣 (reason grid) | ✅ 2-col multi-select + submit | ✗ | ✗ | `extend` — `ReactionConnector.submitNotInterested` has no UI | Reason sheet → optimistic hide → server call → rollback toast | P1 |
| `feed.newTopicsBanner` | "N new" banner | ✗ | ✗ | ✅ prefetch + merge | `new` | Merge without losing scroll position | P2 |
| `feed.keywordFilterHint` | "N hidden by filter" bar | ✗ | ✅ blocked banner per item | ✅ hint bar → manager | `extend` — `ContentBlocksSection` in settings only | Hint bar on feeds with a link to the rule | P1 |
| `feed.cardListToggle` | 卡片风格 / grid↔list | ✅ 首页 grid↔single | ✅ card↔list with separate action rows | ◐ card style settings | `del·merge` — `TopicCard` is the only grammar | One row grammar + one compact variant; no per-screen duplicate | P1 |
| `feed.multiColumn` | 分栏 / column width | ◐ 180 dp adaptive grid | ✅ `columnWidth` 300–800 | ✅ breakpoint grid | `new` (desktop) | Columns from width with a min column width setting | P2 |
| `feed.pullRefresh` | Pull to refresh | ✅ | ✅ | ✅ 41 sites | `extend` — only Forum/Feed/Subscription (audit §4) | Every list surface; identical threshold; also on Reader/Inbox/History/Search | P0 |
| `feed.loadMore` | 加载中… / 没有更多了 | ✅ 70 dp + 500 ms | ✅ 1.5 screens ahead | ✅ | `reuse` — `resolvePagingContentState` | Keep the policy; unify the footer copy | P0 |
| `feed.scrollTop` | Re-tap tab → refresh / top | ✅ | ✅ scroll-to-top | ✅ single/double tap configurable | `extend` — tab re-tap only refreshes Forum | Re-tap = scroll top; long-press or double-tap = refresh | P2 |
| `feed.offscreenRefresh` | Stale/offline strip | ✗ | ◐ error rows only | ✅ offline strip | `extend` — `CacheStatusBanner` is always visible (audit §2.8.8) | Show only when stale/offline/failed; otherwise zero chrome | P0 |

### 2.3 Forum / category / tag

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `forum.catalog` | 首页 grid / 版块 drawer / category bar | ✅ pinned + 我的关注 + 浏览记录 | ✅ drawer groups + 常用板块 | ✅ drawer + rail shortcuts + sidebar | `reuse` — `ChannelPage`, `SubscriptionPage` | Keep; add reorder + pin | P0 |
| `forum.detail` | 吧信息 / forum about | ✅ avatar, 关注/主题 stats, slogan | ✗ | ✅ about topic | `extend` — `ForumDetailPage.kt:68` has no moderators and caps members at 6 | Show stats + moderators + "查看全部" members | P1 |
| `forum.rules` | 吧规 | ✅ chaptered page | ✅ 版规 dialog + 了解 | ✅ category about/pinned | `reuse` — `ForumRulesDialog` | Keep dialog on mobile, page on desktop | P1 |
| `forum.follow` | 关注 / 取消关注 | ✅ confirm on unfollow | ◐ favorite a board from drawer | ✅ notification level instead | `reuse` — `TiebaChannelMembership` | Optimistic toggle; confirm unfollow; show 已关注 | P0 |
| `forum.sign` | 签到 / 已签N天 | ✅ | ✗ | ✗ | `reuse` — `TiebaChannelSign` | Show streak; disable when signed | P0 |
| `forum.batchSign` | 一键签到 + 自动签到时间 | ✅ service + tile + boot receiver | ✗ | ✗ | `new` | Foreground job, progress notification, schedule; must not run signed-out | P2 |
| `forum.classify` | 全部 / 精华分类 chips | ✅ | ✗ | ✗ (tags) | `extend` — sub-forum chips only | Chip row driven by the source's classify list | P2 |
| `forum.sort` | 回复时间 / 发贴时间 | ✅ | ✅ 吧默认排序方式 | ✅ | `extend` | Per-forum override on top of the global default | P1 |
| `forum.subforum` | sub-forum chip (`cid`) | ✅ | ✗ | ✅ subcategory | `reuse` | Keep | P2 |
| `forum.notifyLevel` | 关注级别 (watching/tracking/…/muted) | ✗ (follow only) | ✗ | ✅ 5 levels per category/tag | `new` | Level sheet with the level names owned by the connector | P2 |
| `forum.sidebar` | 自定义侧栏分组 | ✗ | ✗ | ✅ CRUD + reorder | `new` | Local-first sections with optional server sync | P2 |
| `forum.members` | 吧务/等级/成员 | ▣ endpoints exist, **no UI** | ✗ | ✅ about topic | `new` (or delete the dead endpoints) | Member preview with "查看全部", moderator labels | P2 |
| `forum.pin` | 置顶 / 取消置顶 | ✅ | ◐ 常用板块 | ✅ pinned categories | `extend` | Long-press → pin; order persists per source | P1 |
| `forum.sendToDesktop` | 发送到桌面 | ✅ ShortcutManager | ✗ | ✗ | `new` (Android only) | Creates an OS shortcut deep-linking the forum | P2 |

### 2.4 Thread, floors, nested replies

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `thread.detail` | 帖子 / 串 / topic reader | ✅ | ✅ | ✅ | `reuse` — `TopicDetailScreen.kt:69` | Port to rows + reading column 680–760 dp | P0 |
| `thread.paging` | 上一页/下一页/加载更多 | ✅ `pn`+`pid` | ✅ 19/page + Tips fold | ✅ post windows | `reuse` — paging adapter | Keep three strategies behind one `PagingSpec` | P0 |
| `thread.jumpPage` | 跳页 / 跳到页尾 | ✅ numeric prompt | ✅ first/prev/next/last + checkbox | ✅ Shift+3 + timeline | `extend` — `PageJumpDialog` only | Pager control + numeric entry; never a bare dialog | P1 |
| `thread.poOnly` | 只看楼主 / 仅看Po | ✅ | ✅ separate endpoint + history | ✅ filter=author | `reuse` — `seeLz` flag | Persist per thread; own scroll anchor | P0 |
| `thread.descending` | 倒序浏览 | ✅ with marker | ✗ | ✅ sort param | `extend` — `ToggleReverseOrder` exists (`TopicDetailScreen.kt:206`); the marker text is missing | Reverse with an explicit "以下为最新回复" marker | P1 |
| `thread.immersive` | 沉浸阅读 | ✅ | ✗ | ✅ VS Code / Mojian modes | `new` | Hides avatars/metadata; forces author-only | P2 |
| `thread.loadPrevious` | 加载上一页 | ✅ keeps position | ✅ anchored slivers | ✅ | `extend` — no prepend path | Prepend without a visual jump (anchor by index+offset) | P1 |
| `thread.loadLatest` | 刷新试试 / 没有更多回复了 | ✅ `LoadLatestPosts` | ✅ `forceLoadNextPage` delta | ✅ | `new` | Refetch the tail only; report the delta | P1 |
| `thread.stickyHeader` | 全部回复 N / 全部 · 只看楼主 | ✅ 13 sp sticky | ✗ | ✅ bottom bar filter chip | `extend` — sticky bar exists but is a card row | Sticky, compressed 44 dp, with the filter control inline | P1 |
| `thread.nestedPreview` | 查看全部 N 条回复 / inline 楼中楼 | ✅ 4-line ellipsis + 楼主 chip | ✅ inline refs with depth | ✅ reply tree sheets | `reuse` — `SubCommentsSheet`, `TopicReplyItem` | Cap at N with an explicit "查看全部" | P0 |
| `thread.nestedSheet` | 楼中楼 sheet / full page | ✅ both | ✅ popup page | ✅ `PostRepliesSheet` | `reuse` — `SubCommentsSheet` | One surface (sheet) + target scroll + in-place reply | P1 |
| `thread.nestedTree` | nested tree view | ✗ | ✗ | ✅ depth guides + collapse + resume | `new` | Only when the connector advertises tree support | P2 |
| `thread.quoteRef` | >>No.N / 引用 | ✅ `#(reply,…)` prefix | ✅ expand + pop out + copy | ✅ reply tree | `new` (Thread has quote fields, no ref chips) | Chip → expand inline → depth limit → pop-out page | P1 |
| `thread.spoiler` | [h]…[/h] reveal | ✗ | ✅ tap to reveal | ◐ `[spoiler]` markdown | `new` | Paint-over until tapped; never leak in previews | P2 |
| `thread.richContent` | 富内容 (link/image/video/voice/代码/onebox/公式) | ◐ no polls/tables/barrage | ✅ HTML + spoiler + refs | ✅ syntax + onebox + mermaid | `extend` — `RichText` + plugins; no syntax highlight, onebox or mermaid | One renderer path for lists and detail; unknown types degrade to text | P1 |
| `thread.readProgress` | progress pill / 楼层 timeline | ✗ | ◐ anchored position | ✅ pill + timeline + first unread | `extend` — auto-scroll to last read only | Pill with floor N/M, timeline sheet, first-unread shortcut | P1 |
| `thread.toc` | TOC panel / FAB | ✗ | ✗ | ✅ DiscoTOC, wide=panel | `new` | Panel ≥ threshold, FAB below; only at the first post | P2 |
| `thread.filters` | 筛选 (hot/author/other/top-level/activity) | ◐ 只看楼主 + 倒序 | ✗ | ✅ 6 filters | `extend` — 2 of 6 exist | Filter chip whose label reflects state | P1 |
| `thread.inTopicSearch` | 串内搜索 | ✗ | ✗ | ✅ with match nav | `new` | Search within loaded + fetch windows; next/prev match | P2 |
| `thread.aiSummary` | AI 总结 / 翻译 / 审阅 / topic chat | ✗ | ✗ | ✅ streaming + model picker | `new` (capability-gated) | Degrade to hidden when the plugin is absent | P2 |
| `thread.suggested` | 相关推荐 | ✗ | ✗ | ✅ `TopicMoreTopics` | `extend` — `TopicHubPage` is the closest thing | Suggested list at the stream tail; delete `TopicHubPage` as a destination | P2 |
| `thread.typing` | X 正在输入… | ✗ | ✗ | ✅ presence | `new` | Only with live transport; otherwise invisible | P2 |
| `thread.liveUpdate` | live new posts/reactions | ✗ | ✗ | ✅ MessageBus topic channels | `new` | New-posts pill instead of auto-insert (never shift the reader) | P2 |
| `thread.markUnread` | 标记未读 | ✗ | ✗ | ✅ reset timings | `new` | Per-topic action in the overflow | P2 |
| `thread.share` | 分享 / 复制链接 / 分享为图片 | ✅ share + copy link | ✅ share URL | ✅ link + image export | `extend` — `share` icon only | Share sheet: link, copy, share-as-image (where supported) | P1 |
| `thread.watch` | 关注级别 / bell | ✗ (bookmark only) | ✗ | ✅ level sheet per topic | `new` | Bell button with 4 levels; hidden when the source has only bookmark semantics | P2 |
| `thread.edit` | 编辑主题 (title/category/tags) | ✗ | ✗ | ✅ `EditTopicPage` | `new` (Thread only edits replies today) | Inline metadata editor, validation, dirty guard | P1 |
| `thread.delete` | 删除 / 确定删除本贴？ | ✅ own only, confirm | ✗ | ✅ delete + recover | `new` — `bawu/delpost`/`delthread` exist in `OfficialTiebaApi.kt:552-580` but no use case or UI | Confirm naming the exact target ("第 N 楼" / "本贴"); undo where the source allows | P1 |
| `thread.recover` | 恢复 | ✗ | ✗ | ✅ `PUT /posts/{id}/recover` | `new` | Undo snackbar after delete when supported | P2 |
| `thread.revisions` | 编辑记录 / 版本对比 | ✗ | ✗ | ✅ diff + revert + hide | `new` | Pencil + count → diff view; revert gated by capability | P2 |

### 2.5 Composer

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `composer.reply` | 回复 / 评论一番 | ✅ bottom sheet | ✅ sheet + fullscreen | ✅ `ReplySheet` | `extend` — `PostPage.kt:65` works as a route, not a docked composer | Dock the reply composer; send stays next to the IME | P0 |
| `composer.newThread` | 发贴 / 发串 / 新建主题 | ✗ FAB toasts 该功能尚未实现 | ✅ board+title+author | ✅ full editor | `extend` — `createThread` exists behind the same 6-arg `PostPage` | Separate full-screen new-topic mode with a visible title | P0 |
| `composer.quoteReply` | 回复 #(reply,…) / >>No.N / 引用 | ✅ prefix token | ✅ insert at caret | ✅ `reply_to_post_number` | `reuse` — `quotePostId` | Quote chip above the editor with a removable target | P1 |
| `composer.mention` | @ 用户 | ◐ typed only, no picker | ✗ | ✅ autocomplete + validate | `new` | Picker with recent users; validate before send when supported | P2 |
| `composer.hashtag` | # 标签 | ✗ | ✗ | ✅ autocomplete | `new` | Only when the source supports tags | P2 |
| `composer.emoji` | 表情 panel | ✅ `#(name)` grid 48 dp | ✅ 151 phrases | ✅ emoji + stickers + search | `extend` — text emoticon grid exists (`PostEmoticonPicker`); no image emoticons, no search | Grid insert at caret; cached image assets; search when the set is large | P1 |
| `composer.phrases` | 短语 / 自定义 | ✗ | ✅ add/edit/reorder/reset | ◐ quick prompts (AI) | `new` | Reorderable grid, insert at caret, long-press drag | P2 |
| `composer.dice` | 骰子 | ✗ | ✅ `[a,b]` / `[n]` | ✗ | `extend` — `PostDiceInputPanel` inserts `[start-end]`; no steppers, no single-value form | Range panel with steppers; syntax owned by the connector | P2 |
| `composer.image` | 图片 / + | ✅ ≤9, 原图 | ✅ 1 + 水印 | ✅ multi + crop | `reuse` — `AttachmentPicker` | Strip with remove; progress per file | P0 |
| `composer.multiImage` | N images with remove X | ✅ 9 | ✗ (single) | ✅ | `new` — `PostDraft.attachment` is singular | `List<PostAttachment>`; N from the capability | P0 |
| `composer.upload` | uploading spinner / % | ✅ 512 KB chunks | ◐ single multipart | ✅ multipart + S3 | `extend` — `TiebaImageUploader` | Chunked where required, progress + cancel + retry | P0 |
| `composer.watermark` | 添加水印 / 原图 | ✅ 3 modes | ✅ checkbox with image | ✗ | `reuse` — `PostDraft.water` | Per-post toggle, default from settings | P1 |
| `composer.voice` | 语音 | ✗ | ✗ | ✅ AAC + waveform | `new` | Record, preview, upload, insert a voice block | P2 |
| `composer.media` | 视频/音频附件 | ✗ | ✗ | ✅ `.xz` workaround | `new` | Attach + upload + embed; capability-gated | P2 |
| `composer.draw` | 画板 | ✗ | ✅ replaces attachment | ◐ image crop/annotate | `new` | Freehand editor over the picked image | P2 |
| `composer.titleField` | 标题 (hidden behind +) | ✅ | ✅ row | ✅ required | `extend` — hidden behind a `+` toggle | Always-visible labelled title for new topics; hidden for replies | P1 |
| `composer.authorField` | 作者 | ✗ | ✅ | ✗ | `new` (name field exists in `PostDraft`) | Only when the source supports an anonymous name | P2 |
| `composer.accountPicker` | 饼干 picker + (记忆) | ✗ (global account) | ✅ per post + per-thread memory | ✅ account switcher | `new` | Chip showing the posting identity; "remember for this thread" | P2 |
| `composer.boardPicker` | 版面 picker | ✗ | ✅ | ✅ category picker | `extend` — channelId is a route param | Inline picker when `channelId` is null | P1 |
| `composer.draft` | draft saved / 已保存 | ✅ 500 ms, deleted on send | ✗ | ✅ local + server + sequence | `extend` — `PostDraftRepositoryImpl` | Debounced save, explicit "saved at hh:mm", survives process death | P0 |
| `composer.draftList` | 草稿 | ✗ | ✗ | ✅ `DraftsPage` | `new` | Library → 草稿 tab with type badges and resume | P1 |
| `composer.preview` | 预览 | ✗ | ✗ | ✅ 1:1 cook | `new` | Preview tab using the same renderer as the reader | P1 |
| `composer.richText` | B I S code link quote list H1–4 | ✗ | ✗ | ✅ 20 tools + shortcuts | `new` | Toolbar gated by the source's markdown subset | P1 |
| `composer.richEditor` | 富文本 / 源码 | ✗ | ✗ | ✅ WYSIWYG ↔ source | `new` | Defer; only after `composer.preview` is exact | P2 |
| `composer.charCount` | counter / 字数 | ◐ shown, no max | ✗ | ✅ min-length plugins | `extend` — counter only | Enforce connector-declared min/max with inline reason | P1 |
| `composer.warning` | 建议使用官方途径回贴 | ✅ 3 choices, pref-gated | ✗ | ✗ | `new` | Once per session per source; "don't show again" persists | P1 |
| `composer.discardConfirm` | 放弃 / 保留草稿 | ✅ | ✗ | ✅ | `extend` — 5 overlays today | One sheet: 保存草稿 / 放弃 / 取消 | P0 |
| `composer.fullscreen` | 全屏 | ✗ | ✅ | ✅ | `new` | Expand/collapse without losing text or selection | P2 |
| `composer.imeSend` | send next to IME | ✗ (top bar) | ◐ tool row | ✅ Ctrl+Enter, chat Enter | `extend` — send is top-right only | Persistent send in the IME toolbar; document Enter behavior | P0 |
| `composer.pollBuilder` | 投票 | ✗ | ✗ | ✅ builder → BBCode | `new` | Builder gated by `supportsPollCreation` (Discourse only; `hasPoll` is reading) | P2 |
| `composer.template` | 模板 | ✗ | ✗ | ✅ | `new` | Only when the source lists templates | P2 |
| `composer.encrypt` | 加密块 | ✗ | ✗ | ✅ | `new` | Out of scope until a source needs it | P2 |
| `composer.blocks` | 表格/callout/details/日期 | ✗ | ✗ | ✅ | `new` | Source-markdown subset only | P2 |
| `composer.quickPanel` | Ctrl+Shift+P tool palette | ✗ | ✗ | ✅ | `new` | Reuse the shell command palette surface | P2 |
| `composer.uploadRetry` | retry / cancel per file | ◐ whole post retry | ✗ | ✅ `UploadTaskPanel` | `new` | Per-file cancel/retry in the strip | P1 |

### 2.6 Media

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `media.viewer` | 查看图片 / n / m | ✅ pager, tap closes | ✅ floating pill | ✅ hero gallery | `reuse` — `ImagePreviewPage.kt:64` | Keep palette HUD; add the missing gestures | P0 |
| `media.zoom` | pinch / 双击缩放 / +− | ✅ double-tap | ✅ double-tap at point | ✅ double-tap + pinch | `extend` — slider + +/− only | Double-tap toggles 1×↔2× at the tap point; pinch bounded | P0 |
| `media.pagerSwipe` | swipe between images | ✅ + chunk prefetch | ✅ disabled while zoomed | ✅ | `reuse` | Disable paging while zoomed; prefetch adjacent | P1 |
| `media.dismiss` | swipe down to close | ✗ | ✅ threshold 0.2 | ✅ | `new` | Drag-down dismiss when not zoomed; spring back otherwise | P1 |
| `media.peek` | long-press peek | ✅ spring preview | ✅ blur + haptic | ✅ | `new` | Hold → full-screen with blur; release → settle back | P2 |
| `media.save` | 保存 / download | ✅ to Pictures | ✅ gal | ✅ | `extend` — save button exists in the viewer top bar; no permission ladder or result feedback | Save with permission ladder + result snackbar | P1 |
| `media.share` | 分享 | ✅ temp file | ✅ | ✅ | `new` | Materialise then share; clean temp files | P1 |
| `media.grid` | 1 / 2–3 / 4+ grid with +N | ✅ | ✅ thumbs | ✅ | `extend` — fixed 280 dp single image | Aspect-ratio aware; 2/3/4/9 layouts; +N overflow | P1 |
| `media.video` | play / double-tap seek / scrub | ✅ ExoPlayer + gestures | ✗ | ✅ custom controls + volume/brightness | `new` (Thread has **no** video at all) | Player with controls, speed, fullscreen, seek gestures | P1 |
| `media.voice` | 语音播放 | ✅ stream + duration | ✗ | ✅ recorder + player | `new` | Inline player with duration and a single tap target | P2 |
| `media.rawMode` | 原图模式 | ◐ 原图 checkbox on upload | ✅ thread-level toggle | ◐ image insert size | `new` | Viewer always original; list respects the policy | P2 |
| `media.nightDim` | 夜间压暗缩略图 | ✅ mask | ✗ | ✗ | `new` | Mask on thumbnails in dark mode | P2 |
| `media.loadPolicy` | 图片加载设置 (4 modes) | ✅ | ✗ | ✅ per-context | `new` | 智能/无图/高质量/始终无图 + "load on scroll" | P1 |
| `media.avatar` | avatars 24/36/48/56/96 | ✅ | ✅ | ✅ smart + animated | `extend` — 4 image paths (audit P4.26) | One `AsyncImage` wrapper with placeholder/error/cache policy | P1 |
| `media.cache` | 清除图片缓存 (size) | ✅ | ✅ 长按 refresh caches | ✅ breakdown | `new` — caches exist (Sketch / SQLDelight) but no management UI | Show size per class, clear, confirm | P2 |

### 2.7 Reactions, votes, polls, solutions, boosts

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `react.upvote` | 点赞 / 赞 N / Like | ✅ optimistic + rollback | ✗ | ✅ `post_actions` | `reuse` — `ReactionConnector.upvote` | Keep optimistic toggle; add a retry snackbar on failure | P0 |
| `react.downvote` | 点踩 / ▼ | ◐ connector, thin UI | ✗ | ✅ Q&A voting | `extend` — topic hero only (`TopicHero.kt:219`); no per-reply downvote | Expose only when `hasDownvote`; symmetric confirm-free toggle on floors too | P1 |
| `react.custom` | 反应 picker + who reacted | ✗ | ✗ | ✅ drag/hover picker | `new` | Long-press the reaction button → palette; count → users sheet | P2 |
| `react.count` | 简短数字 (万/亿) | ✅ | ✗ | ✅ | `reuse` | One formatter shared by all surfaces | P1 |
| `poll.vote` | 投票 / 已结束 | ✅ 只读 | ✗ | ✅ bar/pie + unvote | `reuse` — Tieba `poll_info` 只读映射，Discourse 可投票 | Render options with percentages; vote/unvote; expired state | P1 |
| `vote.topic` | ▲ vote topic | ✗ | ✗ | ✅ | `new` | Capability-gated; voters sheet | P2 |
| `vote.postQA` | ▲▼ + score + comments | ✗ | ✗ | ✅ | `new` | Post-level vote with a comment sheet | P2 |
| `solution.accept` | 已解决 N 解决方案 | ✗ | ✗ | ✅ banner + stamp | `new` | Banner + jump to accepted; accept gated by permission | P2 |
| `boost.create` | 转发/boost + 弹幕 | ✗ | ✗ | ✅ bubbles + danmaku | `new` | Create boost; render danmaku only if the user enables it | P2 |
| `react.flag` | 举报反应/boost | ✗ | ✗ | ✅ | `new` | Same flag sheet as posts | P2 |

### 2.8 Search and suggestions

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `search.local` | 本地搜索 / 本地优先 | ✗ | ✗ | ✗ | `reuse` — `GlobalSearchPage` | Keep as the default entry; add "search in <source>" escape | P0 |
| `search.remote` | 搜索 / 全网 | ✅ | ✅ Google CSE (consent) | ✅ `/search.json` | `extend` — second surface `SearchPage` | One entry point, two scopes; never two competing pages | P0 |
| `search.inChannel` | 在{forum}吧内搜索 | ✅ sort + 仅主题贴 | ✗ | ✅ advanced filters | `reuse` — `SearchPage` channel mode | Scope chip "在 X 中搜索" + clear | P1 |
| `search.tabs` | 搜吧 / 搜贴 / 搜人 | ✅ | ✗ | ✅ type filter | `extend` — no tabs today | Tabs only when the source returns multiple types | P1 |
| `search.sort` | 新贴在前 / 旧贴在前 / 相关度 | ✅ | ✗ | ✅ | `extend` | Sort control next to the result count | P2 |
| `search.suggest` | searchSug dropdown | ✅ 500 ms debounce | ✗ | ✅ | `extend` — `GetSearchSuggestionsUseCase` | Debounced, cancel on new input, keyboard-navigable | P1 |
| `search.history` | 搜索历史 / 清空 | ✅ | ✗ | ✅ recent searches | `extend` — local history only? verify `GlobalSearchStateHolder` | Show before typing; per-item delete + clear-all | P1 |
| `search.highlight` | keyword highlight | ✅ | ✗ | ✅ | `new` | Highlight in title + snippet | P1 |
| `search.media` | result thumbnails / video badge | ✅ | ✅ image in snippet | ✅ | `new` | 1–3 thumbs + video badge | P2 |
| `search.users` | 搜人 | ✅ | ✗ | ✅ | `extend` — `searchUsers` default returns empty | Row with avatar, level, follow button | P2 |
| `search.jumpToFloor` | 跳转到No.x | ✗ | ✅ numeric-only action | ✅ Shift+3 | `extend` — `PageJumpDialog` | In the search field: numeric input offers "跳转到 N 楼" | P2 |
| `search.tags` | tag autocomplete | ✗ | ✗ | ✅ | `new` | Chip input with suggestions | P2 |
| `search.semantic` | AI 语义搜索 | ✗ | ✗ | ◐ plugin-gated | `new` | Toggle, hidden without the plugin | P2 |
| `search.advanced` | 高级筛选 panel | ✗ | ✗ | ✅ category/tags/status/date | `new` | Sheet with active-filter chips | P2 |
| `search.empty` | 没有结果 / 无法识别串号 | ◐ generic 这里什么都没有 | ✅ named failure | ✅ empty + retry | `extend` — empty copy does not name the query | "没有找到「X」的结果" + one actionable suggestion | P1 |
| `search.mentionValidate` | @ 校验 | ✗ | ✗ | ✅ pre-send check | `new` (with `composer.mention`) | Validate mentioned names before send; unknown → inline warning, not a hard block | P2 |

### 2.9 Library: bookmarks, read later, history

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `library.bookmark` | 收藏 / 取消收藏 | ✅ | ✅ `starHistory` | ✅ topic/post/chat | `reuse` — `BookmarkRepositoryImpl` | Toggle with optimistic state; snackbar with undo | P0 |
| `library.bookmarkFloor` | 收藏到此楼 / 取消收藏 | ✅ `markPid` | ✅ anchor reply | ✅ `bookmarkable_type=Post` | `new` (Thread bookmarks topics only) | Floor picker in the sheet; reopen at that floor | P1 |
| `library.bookmarkUpdate` | 更新收藏到 N 楼？ | ✅ dialog on back | ✗ | ◐ reminder edit | `new` | Offer on back when the read position advanced | P2 |
| `library.bookmarkMeta` | 名称 + 提醒 + 自动删除 | ✗ | ✗ | ✅ names, reminders, bulk clear | `new` | Name input with facet suggestions; reminder presets + custom | P2 |
| `library.bookmarkSync` | 同步订阅 / 配置订阅ID | ✅ pull/push | ✅ bidirectional diff + 不做删除 | ✗ (server-side) | `extend` — `SubscriptionPage` | Direction choice, dry-run summary, per-item retry | P1 |
| `library.bookmarkBulk` | 选择 / N selected / 删除 | ✗ | ✗ | ◐ multi-select in chat only | `reuse` — `BookmarkPage.kt:240-250` | Add Esc/back to exit selection; undo delete | P1 |
| `library.readLater` | 稍后读 bubble / overlay | ✗ | ✗ | ✅ 10-item floating bubble | `new` | Local queue with a collapsed bubble; no sync | P2 |
| `library.history` | 浏览记录 / 历史 | ✅ 主题贴/吧 tabs | ✅ LRU 5000 + PO history | ✅ `/read.json` + local | `reuse` — `HistoryPage.kt:52` | Merge with bookmarks into 资料库 (Saved / History) | P1 |
| `library.historyForum` | 最近逛的吧 row | ✅ collapsible chips | ✗ | ✅ recent categories | `reuse` — forum history chips | Keep on the forum root | P2 |
| `library.historyResume` | continue at saved floor | ✅ pid+seeLz | ✅ page+reply | ✅ | `reuse` | Restore page, floor, filter, and scroll offset | P0 |
| `library.historyClear` | 清空 / delete one | ✅ unconfirmed | ✅ dialog | ✅ | `extend` — clear-all has no confirm | Confirm with the count; per-item delete with undo | P0 |
| `library.historyExport` | 导出 / Notion | ✗ | ✗ | ✅ markdown/HTML/Notion | `new` | Export one topic or a range; progress + cancel | P2 |

### 2.10 Notifications / inbox

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `inbox.list` | 消息 / 通知 / 回复·提到 | ✅ 2 tabs | ✗ | ✅ 45 types, grouped by day | `reuse` — `InboxPage.kt:59` | One list with kind + source filters; rows not cards | P0 |
| `inbox.kinds` | 回复我的 / @我的 / 赞我的 | ✅ reply+at, agree ✗ | ✗ | ✅ | `extend` — `InboxKind` covers 6 kinds; Tieba syncs 3 | Map source kinds into the 6; unknown → SYSTEM | P1 |
| `inbox.unreadBadge` | badge on 消息 | ✅ poll + broadcast | ✗ | ✅ MessageBus + local alert | `reuse` | Badge clears on visit; never blocks the nav | P0 |
| `inbox.markRead` | 标为已读 / 全部已读 | ✗ | ✗ | ✅ per-item + all | `reuse` — inline actions + 全部已读 | Optimistic, with an undo toast | P1 |
| `inbox.mute` | 不再提示该来源 | ✗ | ✗ | ◐ DND | `reuse` — mute action per row | Muted events stay visible under "show muted" | P2 |
| `inbox.delete` | 删除 | ✗ | ✗ | ✗ | `reuse` — inline delete | Swipe or overflow, with undo | P2 |
| `inbox.poll` | 后台检查 (30 min) | ✅ persisted job | ✗ | ✅ foreground service | `new` | Interval setting + battery-friendly scheduling + "last checked" | P1 |
| `inbox.tasks` | 清除已完成 / 重试 / 取消 | ◐ snackbar 重试 only | ✗ | ✗ | `reuse` — `ActivityCenterPage.kt:71` | One queue with running/failed/done filters, retry, cancel, clear-finished | P1 |
| `inbox.quickPanel` | notification panel / sheet | ✗ | ✗ | ✅ desktop panel + mobile sheet | `new` | Bell opens a panel with the last N and 查看全部 | P1 |
| `inbox.deepRoute` | tap → target | ✅ thread/sub-posts | ✗ | ✅ 45-type router | `extend` — routes to topic only | Route to floor/PM/chat/user; fall back to the topic | P1 |
| `inbox.systemNotice` | source announcement banner | ✗ | ◐ dead `nmb-notice.json` | ✅ site notice | `extend` — `Notice` domain + use case, no surface | Dismissible banner with 不再提示 | P2 |
| `inbox.push` | push transport | ✗ | ✗ | ✗ | `new` (defer) | Do not promise parity; local notifications only | P2 |

### 2.11 PM and chat

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `pm.list` | 私信 / Inbox·Sent·Archive | ✗ | ✗ | ✅ 3 tabs | `new` (`SocialDetailPage` is the closest surface) | Three tabs, unread counts, master-detail on wide | P2 |
| `pm.compose` | 新建私信 | ✗ | ✗ | ✅ recipient chips (users + groups) | `new` | Recipient picker + title + body, draft-safe | P2 |
| `pm.archive` | 归档 / 移回收件箱 | ✗ | ✗ | ✅ | `new` | Per-thread toggle | P2 |
| `chat.channel` | 聊天 / Channels·Direct | ✗ | ✗ | ✅ unread/mention/mute/star | `new` — no chat anywhere (audit §1.1) | Channel list + unread + star; separate destination | P2 |
| `chat.message` | send / message window | ✗ | ✗ | ✅ windowed by last-read | `new` | Windowed fetch + jump to bottom + failed-message retry | P2 |
| `chat.editDelete` | 编辑 / 删除 / 恢复 | ✗ | ✗ | ✅ | `new` | Edit inline; delete with confirm; restore when allowed | P2 |
| `chat.react` | message reaction | ✗ | ✗ | ✅ | `new` | Reaction bar on long-press | P2 |
| `chat.thread` | 话题串 | ✗ | ✗ | ✅ | `new` | Thread panel + read state | P2 |
| `chat.pins` | 置顶消息 | ✗ | ✗ | ✅ | `new` | Pins sheet + mark read | P2 |
| `chat.typing` | typing indicator | ✗ | ✗ | ✅ | `new` | Only with live transport | P2 |
| `chat.upload` | attach | ✗ | ✗ | ✅ staged `upload_ids[]` | `new` | Staged preview → send with ids | P2 |
| `chat.draft` | per-chat draft | ✗ | ✗ | ✅ | `new` | Reuse `composer.draft` keyed by channel | P2 |
| `chat.mute` | mute / level | ✗ | ✗ | ✅ | `new` | Channel sheet | P2 |
| `chat.browse` | 浏览频道 / join | ✗ | ✗ | ✅ | `new` | Public channel search + join | P2 |
| `chat.members` | 成员 / 退出 / 改名 | ✗ | ✗ | ✅ | `new` | Member list, add/remove, leave, rename | P2 |
| `chat.search` | 聊天搜索 | ✗ | ✗ | ✅ global + in-channel | `new` | Reuse `search.remote` UI with a channel scope | P2 |
| `chat.summarize` | AI 总结 | ✗ | ✗ | ✅ | `new` | Capability-gated | P2 |
| `chat.flag` | 举报消息 | ✗ | ✗ | ✅ | `new` | Reuse `safety.flagReason` | P2 |
| `chat.bookmark` | 收藏消息 | ✗ | ✗ | ✅ | `new` | Appears in the bookmark list with a chat badge | P2 |

### 2.12 Profile, badges, trust, invites

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `profile.view` | 个人主页 / profile | ✅ header + chips | ◐ cookie list only | ✅ banner + 9 tabs | `reuse` — `UserDetailPage.kt:49` | Header with stats + one primary action always present | P0 |
| `profile.tabs` | 主题帖 / 回复 / 关注吧 | ✅ (回复 self only) | ✗ | ✅ 9 tabs | `extend` — 2 tabs | Tabs declared by the connector; wide = two-pane | P1 |
| `profile.edit` | 编辑资料 | ✅ nickname/sex/intro ≤500 | ✗ | ✅ | `extend` — `updateProfile` exists | Labelled fields + counter + save state; birthday only when supported | P1 |
| `profile.avatar` | 上传头像 (crop) | ✅ uCrop | ✗ | ✅ | `extend` — `uploadPortrait` exists | Crop to square, preview, upload with progress | P1 |
| `profile.follow` | 关注 / 取消关注 | ✅ | ✗ | ✅ | `reuse` — `TiebaUserRelationConnector` | Optimistic + revert on failure | P0 |
| `profile.block` | 加入黑名单 / 白名单 | ✅ | ✅ 屏蔽饼干 | ✅ ignore/mute | `reuse` — `ContentBlock` USER rules | Choose block scope (global vs this source) | P1 |
| `profile.copyId` | 贴吧ID: N + copy | ✅ | ✗ | ✅ | `new` | Copy with toast; never show internal ids as subtitles | P1 |
| `profile.badges` | 徽章 / 我的徽章 | ✗ | ✗ | ✅ grid + grantees | `new` | Badge chips in the header; page for grantees | P2 |
| `profile.trust` | 信任等级 | ✗ | ✗ | ✅ rings/quotas | `new` | Requirements page from the source | P2 |
| `profile.invites` | 邀请链接 | ✗ | ✗ | ✅ create/list/expiry | `new` | Create with max redemptions + expiry; copy | P2 |
| `profile.pending` | 待审核 | ✗ | ✗ | ✅ withdraw + edit | `new` | List own pending posts; withdraw | P2 |
| `profile.followList` | 关注/粉丝 列表 | ✗ (counts only) | ✗ | ✅ | `new` | Paged lists from the graph | P2 |
| `profile.activityExtra` | 赞/反应/boost/投票/解决 tabs | ✗ | ✗ | ✅ | `new` | Connector-declared activity filters | P2 |
| `profile.watch` | 追觅 (monitor users) | ✗ | ✗ | ✅ 10/30/60 s | `new` | Poll selected users; rate-limit aware; off by default | P2 |
| `profile.statsEdit` | 资料卡统计项 | ✗ | ✗ | ✅ reorder | `new` | Choose + reorder visible stats | P2 |

### 2.13 Safety: report, block, moderation

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `safety.reportPost` | 举报 | ✅ checkjubao → WebView | ✗ | ✅ reason sheet | `reuse` — `ReportConnector` + `ReportReasonDialog` | Reason → submit → "已提交" or open the official form | P1 |
| `safety.reportUser` | 举报用户 | ✗ | ✗ | ✅ | `new` | From the profile overflow | P2 |
| `safety.blockKeyword` | 添加黑名单 / 白名单 (keywords) | ✅ space-separated | ◐ per-thread/board | ✅ keyword filter | `reuse` — `ContentBlock.KEYWORD` (AND) | Multi-keyword input, list with delete, applies to lists + detail | P0 |
| `safety.blockUser` | 屏蔽用户 / 加入黑名单 | ✅ | ✅ 屏蔽饼干 | ✅ | `reuse` — `ContentBlock.USER` | Block from profile and from a post's overflow | P0 |
| `safety.blockScope` | 屏蔽该串 / 在时间线屏蔽该版面 | ✗ | ✅ 3 kinds | ✗ | `new` | Scope selector: 全局 / 本来源 / 本版块 / 本帖 | P2 |
| `safety.blockReveal` | 因 X 屏蔽 · 点击临时展开 | ✗ | ✅ + long-press to remove | ◐ hint bar | `new` | Tap reveals once; long-press removes the rule (with confirm) | P1 |
| `safety.blockHideMode` | 隐藏被屏蔽内容 / 显示提示 | ✅ pref | ✅ banner | ✅ hint | `extend` — tip vs hide is not configurable | Global setting: 显示提示 (default) / 完全隐藏 | P1 |
| `safety.flagReason` | 举报理由 list | ◐ fixed category=1 | ✗ | ✅ server list + note | `extend` — fixed reason list | Reasons from the source; free-text note when supported | P1 |
| `safety.assign` | 指派 | ✗ | ✗ | ✅ gated by `can_assign` | `new` | Hidden unless permitted | P2 |
| `safety.policy` | 接受帖子政策 | ✗ | ✗ | ✅ | `new` | Inline accept before reading gated posts | P2 |
| `safety.moderation` | 删帖/封禁/置顶/加精 | ✗ | ✗ | ◐ own pending only | `new` (out of scope) | Do not build; document as a non-goal | P2 |

### 2.14 Settings, theme, reading, navigation

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `settings.hub` | 设置 (searchable, sectioned) | ✅ 5 groups | ✅ 5 sections/31 rows | ✅ 9 sections + search | `del·merge` — `SyncSettingsPage.kt:44` is mislabelled 数据与同步 | Rewrite as sections + search; move accounts in; delete the eyebrow | P0 |
| `settings.theme` | 主题选择 / 夜间模式 | ✅ 9+AMOLED+custom+translucent | ✅ 5 presets + custom | ✅ 4 UI styles | `extend` — one indigo palette (`theme/Color.kt:11-70`) | Preset grid + custom seed + system follow; contrast-verified | P0 |
| `settings.amoled` | 纯黑 | ✅ | ✅ | ✅ | `new` | True-black surface ladder, not an alpha overlay | P1 |
| `settings.dynamicColor` | 动态取色 | ✅ (A12+) | ✅ wallpaper | ✅ hue-clamped | `new` | Optional, off by default, contrast-clamped | P2 |
| `settings.icon` | 应用图标 | ✅ 4 + themed | ✅ 6 aliases | ✅ icon pack | `new` (Android) | Alias switch with a restart hint | P2 |
| `settings.font` | 字体 | ✗ | ✗ | ✅ system/imported/recommended | `new` — `appFontFamily = null` (`theme/Font.kt:9`) | Bundled reading face + system UI face; no dynamic download in v1 | P1 |
| `settings.fontScale` | 字体大小 | ✅ slider + preview | ✅ per-view 0.7–1.3 | ✅ content scale | `reuse` — `fontScale 0.85..1.4` | Live preview; coordinate with density | P0 |
| `settings.density` | 紧凑/舒适/宽松 | ✗ | ✗ | ◐ card style | `extend` — two density systems (audit §2.1) | One density scale driving spacing **and** row height | P1 |
| `settings.content` | 分割线 / 精确时间 / 折叠长度 / 引用层数 / 表情列宽 | ✗ | ✅ 6 rows in 显示 | ✗ | `new` | A content-details group; each control affects list/thread rendering immediately | P2 |
| `settings.readerWidth` | 阅读宽度 | ✗ | ◐ column width | ✅ max 800 | `reuse` — `readerWidthDp 520..1080` | Slider with a live measure preview | P1 |
| `settings.readerLineHeight` | 行高 | ✗ | ✗ | ◐ | `reuse` — `readerLineHeight 1.2..2.2` | Slider, applied to all reading surfaces | P1 |
| `settings.pangu` | 中英混排间距 | ✗ | ✗ | ✅ | `new` | Toggle on reading surfaces only | P2 |
| `settings.navLayout` | 导航模式 | ✅ bottom/rail/drawer | ✅ 3 modes | ✅ rail/activity bar | `extend` — `WorkspaceNavigation` duplicates items in the overflow (audit §1.2) | Fix overflow duplication; persist drawer state per destination | P0 |
| `settings.navReorder` | 底部导航排序 | ✗ | ✗ | ✅ locked home/profile | `new` | Drag reorder with haptics; locked items pinned | P2 |
| `settings.shortcuts` | 快捷键设置 | ✗ | ✗ | ✅ rebind + reset | `new` | Editable table with conflict detection | P1 |
| `settings.shortcutHelp` | ? 快捷键帮助 | ✗ | ✗ | ✅ grouped sheet | `new` | `?` opens a sheet generated from the same table | P1 |
| `settings.language` | 语言 | ✗ | ✗ | ✅ 4 locales | `del·merge` — 529 hash keys (audit §0) | Re-key strings first; then i18n | P1 |
| `settings.storage` | 存储 / 缓存 | ✅ clear image cache | ✅ 清缓存 | ✅ 6 classes | `new` | Per-class size + clear + clear-on-exit | P1 |
| `settings.backup` | 备份 / 恢复 | ✗ | ✅ Hive file | ✅ export/import | `extend` — `UserDataBundle` + WebDAV | Local file + WebDAV; never export secrets in plaintext | P1 |
| `settings.reset` | 重置 App 配置 | ✗ | ✅ confirm, keeps data | ✅ per section | `new` | Two levels: reset settings / reset + keep account data | P2 |
| `settings.about` | 关于 | ✅ version/source/7-tap | ✅ author/repo/update | ✅ logs/perf/feedback | `new` | Version, licenses, source, diagnostics entry points | P1 |
| `settings.experimental` | 实验性功能 (7-tap) | ✅ | ✗ | ✅ developer mode | `new` | Hidden flag group behind 7 taps | P2 |
| `settings.behavior` | 吧默认排序 / FAB 功能 / 收藏偏好 / 显示昵称 | ✅ 10 prefs | ◐ | ✅ | `new` (only sort is partly modelled) | Per-source behavior group in settings | P2 |
| `settings.translucent` | 透明主题 (bg image, blur, alpha) | ✅ | ✗ | ✅ transparent surfaces | `new` | Image picker + blur/alpha sliders + contrast guard | P2 |
| `settings.bottomBar` | 固定底栏&顶栏 / 滚动隐藏 | ✗ | ✅ 1:1 hide | ◐ extendBody | `new` | Finger-following hide with settle | P2 |

### 2.15 Network

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `network.transport` | per-source HTTP stack | ✅ 9 clients + sign + `st` | ✅ 1 host trio | ✅ 6 Dio kinds | `reuse` — `TiebaCommonPlugins`, `StParamUtils`, Wire | Keep; expose a per-source transport kind in diagnostics | P0 |
| `network.cdn` | 图片 CDN | ◐ origin substitution | ✅ thumb/image + auto test | ✅ `ldstatic` | `extend` — `CdnManager` (weight from `getCdnPath`) | Per-source CDN list, health, manual override | P1 |
| `network.cdnCustom` | 默认/引用 CDN + 自定义 host | ✗ | ✅ presets + custom https + speed test | ◐ | `new` | Preset + custom with https validation and a test result | P2 |
| `network.doh` | DoH 服务器 | ✗ | ✗ | ✅ 7 presets + bootstrap IPs | `new` | Preset list + custom, bootstrap IPs, cache viewer | P2 |
| `network.ech` | ECH | ✗ | ✗ | ✅ key pool + rotation | `new` | Only with a native TLS stack; otherwise hide | P2 |
| `network.gateway` | 本地网关 / MITM | ✗ | ✗ | ✅ per-device CA | `new` (defer) | Opt-in, explicit CA install, off by default | P2 |
| `network.upstreamProxy` | HTTP/SOCKS5/SS 上游 | ✗ | ✗ | ✅ + test button | `new` | Protocol picker + credential fields + 测试 | P2 |
| `network.vpnGuard` | VPN 自动暂停 | ✗ | ✗ | ✅ detect + recheck | `new` | Detect and pause acceleration | P2 |
| `network.compat` | 兼容模式 | ✗ | ✗ | ✅ WebView adapter | `new` (defer) | Session-only fallback when a challenge cannot be solved | P2 |
| `network.rateLimit` | 限速 / 并发 | ✗ | ◐ interval runners | ✅ presets + reset | `new` | Concurrency + window controls, with a "safe" default | P2 |
| `network.timeout` | 拉取超时 | ◐ fixed 60 s | ✅ 3 s / 10 s | ◐ | `new` | Per-source timeout with validation ≥1 s | P2 |
| `network.redirectGuard` | redirect allowlist | ✗ | ✅ https + host list | ✅ manual redirects | `new` | Refuse cross-host cookie forwarding by default | P1 |
| `network.cfChallenge` | Cloudflare 验证 | ✗ | ✗ | ✅ classifier + 6-step recovery | `extend` — `CloudflareProtectionPlugin` + dialog | One round at a time; ledger per host; never loop | P1 |
| `network.cdnConsentGate` | 镜像需同意 | ✗ | ✅ official hosts until consent | ✗ | `new` | Mirrors hidden and unreachable until consented; auto-test never contacts them first | P1 |
| `network.edgeSelect` | CF 优选 IP / 自定义节点 | ✗ | ✗ | ✅ race + pin + re-race | `new` (defer) | Only with a native network strategy; never silently changes DNS for other sources | P2 |
| `network.diagnostics` | 网络日志 / DNS 记录 | ✗ | ✗ | ✅ logs + DNS cache + Eruda | `new` | Ring buffer with copy/share | P2 |
| `network.health` | 来源健康 / 诊断 JSON | ✗ | ✗ | ✗ | `reuse` — `SourceHealth`, `OperationsPage` | Keep as a Settings → Diagnostics section, not a rail destination | P0 |

### 2.16 Consent and update

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `consent.thirdParty` | 第三方服务说明 / 不同意·同意 | ✗ | ✅ blocking first run, asked≠consented | ◐ CF select privacy dialog | `new` (Thread has **no** consent flow) | Blocking page, stable ids, re-ask only new ids | P1 |
| `consent.transportGate` | request refused without consent | ✗ | ✅ throws before socket | ✗ | `new` | Enforce in the transport, not only the UI | P1 |
| `update.policy` | 更新策略 (自动/检查/从不) | ✗ | ✅ + platform downgrade | ◐ | `new` | Enum + migration + non-Android downgrade | P2 |
| `update.check` | 检查更新 | ◐ AppCenter self-build | ✅ GitHub releases | ✅ GitHub proxy | `new` | Manual check + optional launch check | P2 |
| `update.install` | 下载 / 取消 / 安装 | ◐ | ✅ progress + cancel | ◐ | `new` (Android) | Download with progress, cancel token, install intent | P2 |
| `update.changelog` | 更新说明 | ✗ | ✅ markdown dialog | ✅ | `new` | Rendered changelog + copy link | P2 |

### 2.17 Commerce, rewards, mini-apps

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `commerce.store` | 士多 / store | ✗ | ✗ | ✅ catalog + search + stock | `new` (external feature module) | Out of core; keep behind a module boundary | P2 |
| `commerce.checkout` | 结算 / 优惠券 | ✗ | ✗ | ✅ quote + submit + uncertain | `new` | Never claim success without a confirmed order | P2 |
| `commerce.orders` | 订单 | ✗ | ✗ | ✅ | `new` | Status list + detail | P2 |
| `commerce.cdk` | CDK 领取 | ✗ | ✗ | ✅ hCaptcha gate | `new` | Captcha handled in a WebView | P2 |
| `commerce.reward` | 打赏 / 余额 | ✗ | ✗ | ✅ quick amounts | `new` | Balance + amount sheet + confirm | P2 |
| `commerce.oauth` | Connect OAuth | ✗ | ✗ | ✅ token exchange | `new` | Reuse `auth.apiKey`-style OAuth plumbing | P2 |
| `miniapp.directory` | 小程序广场 | ✗ | ✗ | ✅ | `new` | Directory with favorites and sort | P2 |
| `miniapp.runtime` | 小程序容器 | ✗ | ✗ | ✅ WebView + install prompt | `new` | Sandboxed WebView; no cookie bleed | P2 |

### 2.18 Desktop

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `desktop.masterDetail` | list + detail pane | ✗ (tablet two-pane only) | ◐ wide drawer | ✅ stack-is-truth | `new` — requires ≥1600 dp today (audit §2.8.1) | Detail pane from 1000 dp; overlay 700–1000; push below | P0 |
| `desktop.panes` | drag divider | ✗ | ✗ | ✅ min 240 | `new` | Resizable with a persisted ratio per destination | P1 |
| `desktop.filmstrip` | pane transition | ✗ | ✗ | ✅ | `new` | Slide transition when projecting a pane | P2 |
| `desktop.hover` | hover actions | ✗ | ✗ | ✅ 300 ms reaction hover | `new` — 0 `hoverable` in Thread | Row actions appear on hover; no layout shift | P1 |
| `desktop.contextMenu` | 右键菜单 | ✗ | ✗ | ✅ pointer-anchored | `new` | Same action set as long-press, pointer-anchored | P1 |
| `desktop.middleClick` | middle-click → pane; button 4 → back | ✗ | ✗ | ✅ | `new` | Optional; document in the shortcut sheet | P2 |
| `desktop.keys` | J/K, Enter, /, ?, Alt+1/2, Ctrl+1..9 | ✗ | ✗ | ✅ 40+ bindings | `extend` — `R/G/K/B/Esc/Ctrl+1..9/Home` only (audit §4) | Full table + help sheet + platform-correct labels | P1 |
| `desktop.vscode` | activity bar + editor chrome | ✗ | ✗ | ✅ | `new` | Defer; a fourth theme is optional | P2 |
| `desktop.terminalReply` | docked reply pane | ✗ | ✗ | ✅ | `new` | Docked composer at the bottom of the detail pane | P2 |
| `desktop.webview` | WebView2 / WPE | ✗ | ✗ | ✅ | `new` | Required only for login/mini-apps on desktop | P2 |
| `desktop.windowState` | restore size/position | ✗ | ✗ | ◐ | `new` | Persist window bounds; clamp to visible area | P2 |
| `desktop.tray` | tray / background | ✗ | ✗ | ○ not implemented | `new` (defer) | Do not claim in v1 | P2 |

### 2.19 App-level / platform

| Capability | Feature / button label(s) | TiebaLite | lightdao | CFluxDo | Thread current status | Required behavior | Pri |
|---|---|---|---|---|---|---|---|
| `app.deepLinks` | `tblite://` / `/t/{id}` / `fluxdo://` | ✅ 6 routes + unidispatch | ✗ | ✅ 5 shapes | `new` (Thread route objects only) | `thread://` routes + http mapping; unknown → home with a toast | P1 |
| `app.pendingLink` | deferred link after login | ◐ | ✗ | ✅ | `new` | Hold the intent, resolve after session ready | P2 |
| `app.clipboardIntake` | 检测到串链接 | ✅ dedup per link | ✅ regex + 不再提示 | ✗ | `new` | Only on resume; per-link refusal; never on every keystroke | P2 |
| `app.linkPolicy` | 使用内置浏览器 / 使用 Custom Tabs / 外链确认 | ✅ 2 prefs + routing table | ✗ (url_launcher) | ✅ risk-tiered confirm sheet | `new` (Thread opens every link in `ArticleWebViewPage`, being removed) | Policy: in-app / custom tab / system; risky links need a confirm | P1 |
| `app.browser` | 浏览器 (地址栏/书签/历史/下载) | ◐ in-app WebView only | ✗ | ✅ dedicated browser destination | `new` — `ArticleWebViewPage` is a fallback viewer, not a browser | One browser surface with bookmarks/history/downloads, reusing `app.linkPolicy` | P2 |
| `app.shareTarget` | receive share | ✗ | ✗ | ✗ | `new` (defer) | Text/URL → compose; images → reply | P2 |
| `app.launcherShortcuts` | 长按图标 shortcuts | ✅ 4 | ✗ | ✗ | `new` (Android) | 4 shortcuts with static icons | P2 |
| `app.qsTile` | 快捷设置磁贴 | ✅ OK sign | ✗ | ✗ | `new` (Android) | Tile bound to a source action | P2 |
| `app.notifChannel` | 通知渠道 | ✅ one | ✗ | ✅ several | `new` | Channels: 消息 / 聊天 / 后台任务 / 失败 | P1 |
| `app.backgroundJob` | 定时任务 | ✅ 30 min JobScheduler | ✗ | ✅ foreground service | `extend` — refresh coordinator exists | WorkManager/JobScheduler with constraints + last-run record | P1 |
| `app.widget` | 桌面小组件 | ✗ | ✗ | ✗ | `new` (out of scope) | Do not build | P2 |
| `app.predictiveBack` | 预测性返回 | ✗ | ✅ | ✅ | `new` — 0 `BackHandler`, Voyager only | One `BackHandler` per destination; sheet → selection → stack | P0 |
| `app.edgeToEdge` | 全屏 + insets | ✅ | ✅ | ✅ | `extend` — only the composer handles IME (audit §3.5) | IME insets on every screen with an input | P0 |
| `app.multiWindow` | multi-window | ✅ | ◐ | ✅ | `extend` | State survives resize without refetch | P2 |
| `app.crashReport` | crash/render fallback | ✗ | ✗ | ✅ | `new` | Render-error card with 重试 + 复制诊断 | P2 |
| `app.perfGuards` | jank/frame diagnostics | ✗ | ✅ BenchFlags | ✅ | `new` | Debug-only overlay + a "slow frame" log | P2 |

---

## 3. Button inventory

Every visible label/icon found in the three references, with its placement and its
enabled/disabled + confirmation semantics. "Source" uses T/L/C; `Thread` marks whether the label
already exists. Icons are named as the reference names them (Material names).

### 3.1 Shell, navigation, account

| Label / icon | Screen | Action | Src | Placement | Enabled / disabled + confirm |
|---|---|---|---|---|---|
| 首页 (`Home`) | shell | switch to Home | T | bottom nav / rail item 1 | always; re-tap = refresh |
| 动态 (`Explore`) | shell | switch to Explore | T | nav item 2 (hidden by `hideExplore`) | always |
| 消息 (`Notifications`) + badge | shell | switch to Messages | T | nav item 3 | badge shows unread; clears on visit |
| 我 (`Profile`) | shell | switch to Me | T | nav item 4 | always |
| 版块 / Board | shell | open board feed | L | bottom nav 1 | always |
| 收藏 / Saved | shell | open local favorites | L | bottom nav 2 | always |
| 趋势 / Trend | shell | open trend board | L | bottom nav 3 | always |
| 更多 / More | shell | open hub | L | bottom nav 4 | always |
| `+` / 发串 (extended FAB) | feed / thread | open reply sheet in post mode | L | FAB (end-docked) or top bar ≥ small | disabled visually while a sheet is open |
| Accounts avatar (`AccountNavIcon`) | all top bars | open drawer or account sheet | T | leading, compact only | long-press = 切换账号 hint |
| Site logo / SiteSwitchButton | wide rail | switch linux.do ↔ idcflare | C | rail top | restarts the engine (confirm implied) |
| `☰` / edge swipe | feed | open category drawer | C, L | leading / left edge | `drawerEdgeDragWidth = width/3` |
| Notification bell + badge | shell | open quick panel | C | trailing | opens panel, not a route |
| `Ctrl/Cmd+Shift+N` | shell | notification panel | C | keyboard | — |
| Back arrow | any detail | pop | all | leading | root with an empty stack must **not** show it (Thread defect, audit §3.1) |
| Overflow `⋮` | any top bar | open the action menu | all | trailing | max 2 icons + menu (Thread must adopt) |
| 完成 / 取消 | theme editor, reorder mode | commit / discard | T, L | top bar text | commit requires a valid state |
| 保存 / 取消 | profile editor | commit / discard | T | top bar | save disabled when unchanged/invalid |
| 编辑 (`Edit`) | profile header | edit own profile | T | header action | self only |
| 关注 / 取消关注 | profile header, forum header | follow toggle | T, C | header primary | no confirm; optimistic |
| 编辑资料 | profile header | open editor | T | header action | self only |
| 关注按钮 (add icon) | profile header | follow user | T | header | not self |
| 屏蔽选项 `⋮` | other user's profile | 加入黑名单 / 加入白名单 | T | trailing | others only; toast on success |
| 贴吧ID: N + copy icon | profile chips | copy id | T | chip | always; toast |
| 当前登录 / 切换账号 | 账号管理 row | switch account | T | row | always; toast |
| 添加账号 | 账号管理 | open login | T | row | always |
| 退出登录 | 账号管理 | log out | T | row | **must confirm** (reference does not) |
| 添加饼干 | cookie page | 3-way add sheet | L | FAB / row | always |
| 扫描二维码 / 选择二维码图片 / 手动创建 | add-cookie sheet | pick entry | L | sheet rows | camera permission required for scan |
| `edit` / `delete` per cookie | cookie row | rename note / delete | L | row trailing | delete has index fix-up, no confirm |
| `cookie_rounded` | cookie row | marks the selected identity | L | leading | single-select |
| 同步订阅 (`sync`) | favorites | run cloud sync | L | app bar | requires a subscription id |
| 配置 (`manage_accounts`) | favorites | 订阅ID dialog | L | app bar | always |
| 从设备信息生成一个(长按) | subscription id dialog | derive UUID | L | field trailing | needs phone permission |
| 备份 / 恢复 | 设置→高级 | file picker | L | row | long-press variant for reset |

### 3.2 Feed and forum

| Label / icon | Screen | Action | Src | Placement | Enabled / disabled + confirm |
|---|---|---|---|---|---|
| Search box (fake) | Home | open search | T | below toolbar | always |
| `Search` | Explore / Forum / Messages | open search | T | toolbar trailing | forum search only when `forumId != null` |
| `oksign` | Home | one-key sign | T | toolbar trailing | always; toast or service |
| `ViewAgenda` | Home | grid ↔ single column | T | toolbar trailing | persists `listSingle` |
| 置顶 / 取消置顶 | forum grid item | pin | T | long-press / overflow | confirm for unfollow only |
| 取消关注 | forum grid item, forum overflow | unfollow | T | overflow | **confirm** 确定要取消关注%s吧吗？ |
| 分享 | forum overflow | share forum | T | overflow | always |
| 发送到桌面 | forum overflow | launcher shortcut | T | overflow | Android only |
| 关注 / 签到 / 已签N天 | forum header | follow or sign | T | header right | logged out → tap prompts login; sign → snackbar |
| 最新 ▾ | forum tabs | sort menu 回复时间/发贴时间 | T | tab | always |
| 精华 | forum tabs | essence list | T | tab | always |
| 全部 + classify chips | essence list | filter by class | T | chip row | `goodClassifyId=0` = all |
| 吧规 chip | list top | open rules | T | banner item | only when rules exist |
| 版规 (`info`) | board top bar | rules dialog | L | top bar | only when `forumInfo` non-empty |
| 搜索 (`search`) | board top bar | 搜索/跳转 dialog | L | top bar | always |
| 跳转到No.x | search dialog | jump to a post number | L | dialog left action | enabled only for `^[1-9]\d*$` |
| 搜索(需科学上网) | search dialog | run CSE search | L | dialog right action | consent required |
| 发串 (`edit`) | board | new thread | L | FAB / top bar | always |
| 更多 (`more_vert`) | feed card | share / favorite / comment (card view) | L | card action row | always |
| 分享 / 收藏 / 评论 (labels) | feed card | same, list view | L | 35-high row | always |
| 版面 chip (timeline only) | feed card | jump to that board | L | chip | timeline only |
| Filter name ▾ | feed header | filter menu | C | header | counts shown when known |
| `+` / refresh / drafts (morphing FAB) | feed | create / refresh / drafts | C | FAB | refresh mode when scrolled up |
| 新版提示 banner ("N new") | feed | merge new topics | C | top of list | appears only when new items exist |
| "N hidden" hint bar | feed | open keyword manager | C | above list | only when a filter hides items |
| Category dot / tag chips | topic card | filter by category/tag | C | card | tags may be removable |
| `☰` category drawer | feed | categories/tags/sidebar | C | leading | always |
| Pin / 置顶 icon | topic row | pinned marker | C, T | row leading | display-only |
| `Lock` icon | topic row | locked marker | C | row leading | display-only |

### 3.3 Thread / topic detail

| Label / icon | Screen | Action | Src | Placement | Enabled / disabled + confirm |
|---|---|---|---|---|---|
| `{name}吧` pill | thread top bar | go to forum | T | centered, appears on collapse | always |
| 评论一番 (fake field) | thread bottom bar | open reply sheet | T | bottom bar | hidden when `hideReply` or logged out |
| agree (thumb + count) | thread bottom bar | like the thread | T | bottom bar | optimistic; rollback on failure |
| `MoreVert` | thread bottom bar | open thread menu | T | bottom bar | always |
| 只看楼主 / 收藏 / 沉浸阅读 / 倒序浏览 | thread menu (2×2) | toggles; each reloads page 1 | T | sheet grid | 收藏 disabled while loading |
| 跳页 | thread menu | numeric prompt | T | sheet row | confirm disabled outside 1..total |
| 分享 / 复制链接 / 举报 / 删除 | thread menu | share / copy / report / delete | T | sheet rows | 删除 only when `isMyPost`; confirm |
| 加载上一页 | list top | prepend | T | row | `hasPrevious` only |
| 查看全部 N 条回复 | floor card | open sub-posts | T | floor footer | N > 0 |
| 回复 / 复制 / 举报 / 收藏到此楼·取消收藏 / 删除 | post long-press | floor actions | T | anchored menu | 删除 own only; collect label flips |
| 回复 / 复制 / 举报 / 删除 | sub-post long-press | sub-post actions | T | anchored menu | 删除 own only; confirm |
| 查看原贴 (`OpenInBrowser`) | sub-posts full page | open the topic | T | toolbar trailing | full-page mode only |
| `X` (close) | sub-posts sheet | dismiss | T | leading | sheet mode only |
| 分享 (`share`) | thread app bar | share `nmbxd1.com/t/<id>` | L | app bar | always |
| 原图模式 ✓ | thread overflow | toggle original images | L | checked menu item | persists per open only (defect) |
| 仅看Po ✓ | thread overflow | toggle PO-only | L | checked menu item | creates a separate page manager |
| 收藏 (favorite) | thread bottom bar | toggle favorite at the anchor reply | L | bottom bar | always |
| 页跳转 (`move_down`) | thread bottom bar | jump dialog | L | bottom bar | always |
| 字体大小 (`format_size`) | thread bottom bar | slider 0.7–1.3 | L | bottom bar | live-applied; 确定 to close |
| 刷新试试？ | thread tail | refetch the last page | L | tail row | only when the last page is not full |
| 加载前页的回复 | thread head | prepend previous page | L | head row | page > 1 |
| Filter chip | topic bottom bar | open the filter menu (hot/author/…) | C | bottom bar | label reflects state |
| Share menu (`share`) | topic bottom bar | link / image / browser | C | bottom bar | always |
| 在浏览器打开 | topic bottom bar / more | external open | C | menu | risk-tiered confirm for external |
| Progress capsule (`n/N`) | topic overlay | open timeline sheet | C | floating pill | always |
| Long-press progress capsule | topic overlay | radial menu (6 default / 21 available) | C | pill | 200 ms threshold, dead zone cancels |
| TOC FAB / panel | topic | toggle TOC | C | side panel or FAB | only at the first post |
| 已解决 N 解决方案 banner | topic | expand accepted answers | C | below header | only when solved |
| ▲ vote / ✓ voted | topic header | topic vote | C | header | plugin-gated |
| `bell` notification level | topic header | level sheet | C | header | always |
| Bookmark (`bookmark`) | post footer | bookmark post/topic | C | footer | opens the edit sheet |
| Reaction button | post footer | like / long-press palette | C | footer | long-press 200 ms, hover 300 ms |
| `more` | post footer | flag / edit / delete / revisions | C | footer | edit/delete own or staff only |
| `pencil` + count | post header | open revisions | C | header | only when revisions exist |
| Whisper `eye-off` | post header | staff-only marker | C | header | display-only |
| `reply` count | post footer | open replies sheet | C | footer | filtered mode |
| `quote` | post menu | insert quote into composer | C, L | menu | requires an open composer |
| `copy` | post menu | copy content/link | all | menu | — |
| `report` / flag | post menu | flag sheet | all | menu | reasons from the server |

### 3.4 Composer

| Label / icon | Screen | Action | Src | Placement | Enabled / disabled + confirm |
|---|---|---|---|---|---|
| send icon → spinner | reply sheet | upload then post | T, L, C | top-right / tool row | disabled when text empty **and** no image; disabled while sending |
| 表情 (`emoji`) | reply sheet | toggle the emoji grid | T | tool row | always |
| 图片 (`AddPhotoAlternate`) | reply sheet | open the picker | T | image strip | ≤9 images |
| 原图 checkbox | reply sheet | upload the original | T | image strip | only with images |
| 添加水印 | reply sheet | `water=1` | L | image row | only with an image |
| 标题 / 作者 | reply sheet | optional fields | L | under the top bar | hidden by default (更多编辑项) |
| 更多编辑项 | reply sheet | toggle title/author + thread cookie memory | L | top-left menu | checkbox state persists |
| 本串记住当选饼干 | reply sheet | remember the cookie for this thread | L | top-left menu | per-thread |
| fullscreen / fullscreen_exit | reply sheet | expand/collapse | L | top-right | keeps text |
| 骰子 (`casino`) | reply sheet | range dialog → `[a,b]` | L | tool row | always |
| 短语 (`emoji_emotions`) | reply sheet | phrase grid | L | tool row | hides the IME |
| 添加 (phrase) / 结束 / 自定义 | phrase grid | manage phrases | L | grid footer | reorder by long-press |
| 画板 (`draw`) | reply sheet | drawing board | L | tool row | replaces the attachment |
| 版面 picker / 饼干 picker (pills) | reply sheet | choose board / identity | L | tool row | posting only for the board; `(记忆)` suffix |
| `+` (options toggle) | Thread composer | reveal title/name | Thread | top bar | hidden by default (defect) |
| B / I / S / code / link / quote / list / H | composer | markdown formatting | C | toolbar | selection-aware |
| image / attachment / media | composer | upload flows | C | toolbar | per-file progress badges |
| poll / table / callout / details / template / encrypt / TOC / grid | composer | block inserters | C | toolbar grid | long-press for submenu |
| 预览 (eye) | composer | 1:1 cook preview | C | header | always |
| rich/source mode switch | composer | swap editor kernel | C | header | no coexistence |
| undo / redo / cut / copy / paste | composer (source) | content actions | C | header | platform-dependent |
| cursor pad arrows | composer | move the caret | C | floating | always |
| submit (circular send) | composer | post now | C | bottom-right | disabled while uploading |
| draft status (saved/unsaved) | composer | open draft menu | C | header | follows the save result |
| 发送 / 取消 (dialog) | Thread composer | confirm send / dismiss | Thread | dialog | send disabled on invalid state |

### 3.5 Search

| Label / icon | Screen | Action | Src | Placement | Enabled / disabled + confirm |
|---|---|---|---|---|---|
| back arrow / `X` | search box | clear text, then exit | T | leading / trailing | `X` only with text; first back clears |
| 搜索 (IME action) | search box | run the search | T, L, C | keyboard | disabled when blank |
| 搜吧 / 搜贴 / 搜人 | search results | switch result type | T | tabs | each tab pages independently |
| sort ▾ (新贴在前 / 旧贴在前 / 相关度) | 搜贴 tab | re-query | T | above list | thread tab only |
| 清空 | history header | clear all history | T | header text | immediate (must confirm) |
| history chip | idle state | re-run the search | T | list row | long-press deletes |
| suggestion row (search icon) | idle state | run the suggestion | T | list | debounce 500 ms |
| 搜索(需科学上网) | L dialog | CSE search | L | dialog | consent gate |
| filter / sort | C search | refine results | C | app bar | — |
| advanced filter chips | C search | open the filter panel | C | below field | active chips removable |
| AI semantic toggle | C search | semantic mode | C | field trailing | plugin-gated |

### 3.6 Library, notifications, settings

| Label / icon | Screen | Action | Src | Placement | Enabled / disabled + confirm |
|---|---|---|---|---|---|
| 全部已读 | inbox header | mark all read | Thread | header text | disabled when no unread |
| mark read / unread, mute, delete | inbox row | per-item actions | Thread | inline icons | destructive delete should confirm or undo |
| 标为已读 | C notifications | per item | C | row | optimistic |
| view all | C quick panel | open the notifications page | C | panel footer | always |
| 清除已完成 | activity | clear finished tasks | Thread | header text | confirm for failures |
| 重试 / 取消 | activity row | retry/cancel a task | Thread | inline | cancel only for running tasks |
| 收藏 / 发言 / 浏览 count tiles | 更多 (More) | open the matching list | L | stat card | counts are display-only; tap opens the list |
| 我的收藏 | user page | open bookmarks | T | menu row | always |
| 浏览记录 | user page | open history | T | menu row | always |
| 主题选择 | user page | open the theme page | T | menu row | always |
| 服务中心 | user page | open the help center | T | menu row | logged in only |
| 设置 / 关于 | user page | navigation | T | menu rows | always |
| 夜间 (Switch) | user page | toggle dark | T | row trailing | if following system → confirm dialog |
| 清空 / delete `X` | history | clear all / delete one | T | toolbar / row | must confirm (reference does not) |
| 取消收藏 | store long-press | remove the bookmark | T | menu | immediate + snackbar |
| 同步 (`sync`) / 配置 | favorites (L) | cloud sync / id | L | app bar | needs an id |
| 保持收藏 / 不再收藏 | unfavorite dialog | confirm | L | dialog | destructive → red confirm |
| 取消 / 删除 | delete-history dialogs | confirm | L | dialog | destructive |
| 编辑 (`edit`) image | viewer | open the drawing board | L | pill | only when `onEdit != null` |
| 分享 / 保存 / 关闭 (`share`/`save`/`close`) | viewer | act on the image | L, T | bottom pill | save needs the permission ladder |
| 复制内容 / 复制引用号 / 折叠引用 / 单独弹出 | ref long-press | ref actions | L | menu | 复制内容 only after load |
| 了解 | rules dialog (L) | dismiss | L | dialog button | always |
| 不同意 / 同意 | consent page | record the decision | L | fixed bottom row | 同意 required to leave on first run |
| 取消(本链接不再提示) / 取消 / 确认 | clipboard dialog | open or dismiss | L | dialog | per-link suppression |
| 重新登录 | Thread (to add) | re-auth | new | banner | appears only on expiry |
| 清除图片缓存 (size) | settings | clear | T | row | confirm + size shown |
| 检查更新 / 下载 / 下次再说 | update dialog | update flow | L, C | dialog | download cancellable |
| 打开 | download-complete | install | L | dialog | Android only |
| 复制下载链接 | update dialog | copy the URL | L | dialog | always |
| 7-tap version | about | unlock experimental | T | version text | no visual affordance |
| 源代码 / GitHub | about | open externally | T, C | button | always |
| 重置 App 配置 (long-press) | settings | confirm → reset | L | row | long-press + dialog |
| 重置自带表情 (long-press) | settings | restore defaults | L | row | long-press |
| 刷新时间线和板块缓存 (long-press) | settings | clear caches + refetch | L | row | long-press |
| 第三方服务 | settings | consent page | L | row | disabled tiles when not consented |
| 网络设置 (DoH/网关/MITM/代理) | settings | open cards | C | section | advanced items behind a warning |
| 自定义节点 add/edit/delete | network | manage ≤8 nodes | C | page | status chips: testing/ok/in use/failed/not CF/demoted |
| 测试 (proxy) | network | probe the proxy | C | card | shows success/failure inline |

---

## 4. Gesture and shortcut matrix

### 4.1 Touch gestures

| Gesture | Screens | Behavior | Src | Thread target |
|---|---|---|---|---|
| Tap card / row | feed, forum list, search, bookmarks, history | open the detail | all | Row with `Role.Button` + selected semantics (Thread's `ArticleItem` lacks it) |
| Long-press card | feed card (L), topic card (C), post card (T) | open the item context menu (share/block/quote) | all | One shared context menu for every list row |
| Long-press post | thread | 回复 / 复制 / 举报 / 收藏到此楼 / 删除 | T | Same menu on desktop via right-click; never the only path to copy/report |
| Long-press avatar | nested replies | radial user actions (profile/PM/mention/block) | C | Optional; behind a setting |
| Long-press reaction button | post footer | open the reaction palette; drag to select | C | 200 ms threshold, dead zone cancels |
| Hover reaction button | post footer (desktop) | open the palette after 300 ms | C | Hover actions; no layout shift |
| Long-press progress pill | topic | radial half-circle menu (configurable actions) | C | Optional; the plain tap opens the timeline |
| Swipe progress pill ←/→/↑ | topic | configurable actions (21 choices) | C | Defer |
| Long-press bookmark | bookmark list | context menu | T | Overflow menu must exist too |
| Long-press forum item | forum grid | 置顶 / 取消关注 | T | Same |
| Long-press source (sidebar) | reader sidebar | source menu (edit/delete) | Thread | Keep; add hover affordance |
| Long-press phrase | phrase grid | drag to reorder; hint 点击编辑，长按拖动 | L | Reorder handle always visible |
| Long-press 常用板块 row | drawer | enter reorder mode (handles + delete + 完成) | L | Same for channels and destinations |
| Long-press settings row | settings | hidden action (clear caches / reset) | L | Keep hidden actions discoverable via a subtitle |
| Drag reorder | account list, drawer boards, phrases, bottom nav, sidebar links | persist the new order | T, L, C | One `ReorderableList` contract, drag handle only (not the whole card) |
| Swipe left/right | — | **no** reference implements swipe-to-delete/archive | — | Thread target: swipe on Inbox/Bookmarks/History with undo (audit §4) |
| Pull to refresh | every list | refresh, 72 dp / 0.75 threshold | all | Every list, including Reader/Inbox/History/Search |
| Pull up / scroll to end | every list | load more after 70 dp + 500 ms dwell | T, L | Prefetch at 1–1.5 screens; footer states 加载中/松开/没有更多 |
| Scroll up | feed | hide bottom bar + FAB 1:1 | L, C | Only when the bar is not pinned |
| Overscroll | lists | platform stretch (no glow) | L | Native overscroll; no custom glow |
| Tap image | any image | open the viewer at that index | all | Shared-element open |
| Long-press image | feed/thread | peek overlay (blur + spring) | T, L | Optional setting |
| Peek + drag | image | no-op (logged) | T | Do not implement drag-to-zoom during peek |
| Double-tap image | viewer | zoom in/out at the point | all | Required (Thread has none) |
| Pinch / pan | viewer | zoom within bounds; >1 pointer disables paging | all | Required |
| Swipe horizontal | viewer | previous/next image | all | Disabled while zoomed |
| Drag down/up | viewer | dismiss with scale/opacity (threshold 0.2) | L, C | Required when not zoomed |
| Tap viewer | viewer | toggle the chrome | L, C | Required |
| Double-tap video | player | play/pause (C) or ±10 s left/right zones (T) | T, C | Pick one; document it |
| Drag horizontal | video | scrub with a 200 ms commit delay | T, C | Required |
| Drag vertical | video | volume (right) / brightness (left) | C | Required on touch |
| Long-press video | player | 2× speed while held | C | Required |
| Drag-down sheet | any sheet | dismiss | all | Keep the draft |
| Swipe snackbar | any | dismiss | all | Keep |
| Edge swipe from left | any page | back (optionally full-screen) | L, C | Only in the detail pane; must not fight horizontal scrollers |
| Edge swipe right | feed | open the category drawer frame-by-frame | C | Optional |
| Drag pane divider | wide layouts | resize, min 240, ratio clamp | C | Required for list-detail |
| Drag read-later bubble | anywhere | move + edge snap | C | Optional |
| Double-tap selected tab | shell | configurable scroll-top/refresh | C | Re-tap = scroll top |
| Middle-click card | desktop | open in the detail pane | C | Required |
| Mouse button 4 | desktop | back | C | Optional |
| Tap masked spoiler | thread | reveal/hide | L | Required |
| Tap blocked banner | feed/thread | temporary reveal; long-press removes the rule | L | Required |
| Tap "N new" banner | feed | merge new items | C | Required |
| Tap chevron on a long post | thread | expand/collapse truncated content | L | Required (Thread's `CollapsibleThreadBody`) |

### 4.2 Keyboard, IME, back

| Input | Screens | Behavior | Src | Thread target |
|---|---|---|---|---|
| `Esc` | global | close overlay → exit selection → pop | all | One layered handler; never a no-op on the Forum root |
| `Ctrl/Cmd+1..9` | global | switch destination | Thread, C | Keep; fix the rail semantics that advertises History |
| `Alt+1` / `Alt+2` | global | Home / Profile | C | Adopt |
| `Ctrl/Cmd+Shift+P` | global | command palette | Thread, C | Keep; add recents |
| `Ctrl/Cmd+,` | global | settings | C | Adopt |
| `/` | global | focus search | C | Adopt |
| `?` | global | shortcut help sheet | C | Required (Thread has none) |
| `F5` / `Ctrl/Cmd+R` | global | refresh the current surface | C, Thread (`R`) | Unify on one binding |
| `J` / `K` | list, thread | next/previous item or post | C | Required for desktop rows |
| `Enter` | list | open the focused item | C | Required |
| `` ` `` | wide | switch pane focus | C | Required with list-detail |
| `Ctrl/Cmd+N` | global | new topic | C | Adopt |
| `Ctrl/Cmd+Shift+N` | global | notification panel | C | Adopt |
| `Alt+[` / `Alt+]` | feed | previous/next category tab | C | Optional |
| `Ctrl/Cmd+L` | topic | toggle the AI panel | C | Only with `thread.aiSummary` |
| `Shift+3` | topic | jump to floor | C | Adopt |
| `Shift+L` | topic | first unread | C | Adopt |
| `Shift+R` / `Shift+S` / `F` | topic | reply / share / bookmark | C | Adopt |
| `R` / `Q` / `L` / `S` / `B` / `E` / `Shift+1` / `D` | post | reply / quote / like / share / bookmark / edit / flag / delete | C | Adopt with a visible focus ring |
| `Ctrl/Cmd+Enter` | composer, reply sheet | submit | C | Required |
| `Ctrl/Cmd+B / I / E / K / Shift+X` | composer | bold / italic / code / link / strike | C | With `composer.richText` |
| `Ctrl/Cmd+Shift+7/8/9` | composer | numbered / bullet / quote | C | Same |
| `Ctrl/Cmd+Alt+1..4` | composer | heading level | C | Same |
| `Enter` | composer (single-line fields) | submit or next field, never a silent newline in a title | all | Title field = next; body = newline |
| `Enter` | search box | run the search (IME action) | T, L, C | Required (Thread's global search ignores IME, audit §3.6) |
| `Enter` | chat composer | send; `Shift+Enter` newline | C | With `chat.message` |
| Numeric keypad | jump-page / dice dialogs | number entry | T, L | `KeyboardType.Number` |
| Back | global | sheet → selection mode → destination stack → root | all | One policy; Thread currently has 0 `BackHandler` |
| Predictive back | global | preview the pop | L, C | Adopt on Android 14+ |
| Back at root | shell | "press again to exit" (C) or finish (T) | T, C | Adopt the double-back guard |

### 4.3 Focus, hover, selection

| Behavior | Screens | Detail | Src | Thread target |
|---|---|---|---|---|
| Auto-focus | search, composer, palette | focus the primary field on open | all | Required (Thread's global search does not autofocus) |
| Focus ring | all interactive | visible ring from tokens | C, L | Required — `ThreadColors.focusRing` exists but is unused |
| Focus restoration | after pop | return focus to the invoking row | C | Required |
| Hover state | rows, buttons, rail | pointer affordance | C | Required on desktop |
| Text selection | article, diagnostics | `SelectionContainer` | T, L, C | Extend to topic/reply bodies for partial quoting (audit §4) |
| Free-copy page | thread, ref | full-screen selectable text | T, L | Adopt: one 自由复制 page for any long content |
| Multi-select | images, bookmark list, chat messages | checkbox mode with a count header | T, L, C | One selection mode contract |
| Coach marks | first use | spotlight overlay with a target key | C | Optional |

---

## 5. API / source inventory roll-up

### 5.1 Endpoint families by source

| Family | TiebaLite (Tieba) | lightdao (NMBXD) | CFluxDo (Discourse) | Thread connector today | Gap |
|---|---|---|---|---|---|
| Session / login | `wappass` WebView; `/c/s/login`, `/c/s/initNickname`, `/c/u/user/profile`, `getuserinfo` | none (cookie = identity) | `/session.json`, `/session/csrf`, `/user-api-key*`, `DELETE /session/{u}` | `TiebaLoginConnector`, `DiscourseLoginConnector` | WebView login (both), API-key OAuth, QR |
| Forum/category list | `forumrecommend` (JSON + proto `303011`), `/mg/o/getForumHome`, `getforumlist` | `/Api/getForumList`, `/Api/getTimelineList` | `/site.json`, `/categories`, `/c/{slug}/{id}/l/{filter}.json`, `/tag/{tag}/…` | `fetchChannels`, `observeChannels` (all three) | tag feeds, subcategory feeds, sidebar sections |
| Topic list | `frs/page` (`301001`), `frs/threadlist` (`301002`), `personalized` (`309264`), `concern/userlike` (`309474`), `hotThreadList` (`309661`), `topicList` (`309289`) | `/Api/showf`, `/Api/timeline` | `/latest.json`, `/new.json`, `/unread.json`, `/unseen.json`, `/top.json`, `/hot.json`, `?topic_ids[]` | Tieba + NMB + Discourse feeds | filter enum + counts, dismiss, subsets |
| Topic detail | `pb/page` (`302001`), JSON `/c/f/pb/page` | `/Api/thread`, `/Api/po` | `/t/{id}.json`, `/t/{id}/posts.json`, `/posts/by_number/{t}/{n}` | `getTopicDetail(page)` | windowed post fetch, nested tree |
| Sub-replies | `pb/floor` (`302002`), JSON `floor` | none (flat `>>No.` refs) | `/posts/{id}/replies`, `/n/topic/{id}` | `SubCommentConnector` | tree pagination + context |
| Posting | `c/c/post/add` (`309731` proto, JSON v11), web `apubpost` | `/Home/Forum/doPostThread.html`, `doReplyThread.html` (multipart + HTML result) | `POST /posts.json`, `PUT /posts/{id}.json`, `DELETE`, `/recover` | `createThread` / `createReply` | multi-attachment, edit, delete, recover |
| Upload | `/c/s/uploadPicture` (chunked), `/mo/q/cooluploadpic` (base64), `/c/c/img/portrait` | multipart `image` inside the post request | `/uploads.json`, `/uploads/lookup-urls`, S3 multipart ×4 | `TiebaImageUploader`, Discourse upload in posting connector | progress/cancel/retry, S3, voice, video |
| Reactions | `opAgree` (`obj_type` 1/3, `agree_type` 2/5) | favorite only | `/post_actions`, `discourse-reactions/*`, `/discourse-boosts/*` | `ReactionConnector` | custom reactions, boosts, flag |
| Polls / votes | none | none | `/polls/vote`, `/voting/*`, `/post_voting/*` | — | all of it |
| Solution | none | none | `/solution/accept`, `/unaccept`, `/shared_issue` | — | all |
| Bookmarks | `threadstore`, `addstore`, `rmstore` | `/Api/feed`, `addFeed`, `delFeed` | `/bookmarks.json` CRUD + bulk, `/u/{u}/bookmarks.json` | `BookmarkRepositoryImpl` (local + Tieba sync) | reminders, names, chat/post bookmarks |
| Read state / history | `gethistoryforum` (`309601`, unused), local LitePal | local LRU | `/read.json`, `/topics/timings`, `DELETE /t/{id}/timings?last=1` | `HistoryRepositoryImpl` (local) | server read state, mark unread |
| Notifications | `/c/s/msg`, `/c/u/feed/replyme`, `atme`, `agreeme` | none | `/notifications`, `/notifications/mark-read`, MessageBus `/notification/*` | `TiebaInboxSync` + `InboxRepository` | realtime, types, quick panel |
| PM / chat | none | none | `/topics/private-messages*`, `/chat/api/*`, MessageBus chat channels | — | all |
| Search | `searchSug` (`309438`), `search/forum`, `/thread`, `/user`, `searchpost` | Google CSE (third-party) | `/search.json`, `/tags/filter/search`, `/u/search/users`, `/hashtags/search.json`, AI semantic | `ForumSearchConnector` (Tieba + NMB), Discourse not wired | Discourse search, tags, users, in-topic |
| User / profile | `user/profile` (`303012`), `getuserinfo`, `profile/modify`, `img/portrait`, `follow`/`unfollow`, `userpost` | cookie list only | `/u/{u}.json`, `/card.json`, `/summary.json`, `/user_actions.json`, `/u/{u}/follow*`, `/user-badges/*` | `UserRelationConnector`, `UserContentConnector` | badges, trust, invites, follow lists |
| Moderation / flags | `checkjubao` → WebView, `bawu/delthread`, `bawu/delpost` | none | `/post_actions` flag, `/post_action_types.json`, `/review/*`, `/assign/*`, `/policy/*` | `ReportConnector` | reasons, assign, policy, pending |
| Uploads/media CDN | `tb.himg.baidu.com`, `static.tieba.baidu.com`, `imgsrc/imgsa.baidu.com` | `image.nmb.best/{thumb,image}/` | `ldstatic.com` family | `CdnManager`, `ImageUrlResolver` | per-source CDN policy, raw/thumbs |
| Realtime | none (30 min poll) | none | MessageBus long poll + presence + typing | none — no long-poll/stream transport exists | live topics/chat/notifications |
| Auth / network extras | `st` params, sign, `tbs`, Sofire `zid`, web cookie set | redirect allowlist, 429 retry, interval runners | CSRF, CF clearance ledger, DoH/ECH/gateway | Tieba plugins, CF plugin | DoH/ECH/proxy (out of scope unless asked) |

### 5.2 Transport / CDN / DoH / CF / proxy summary

| Concern | T | L | C | Thread |
|---|---|---|---|---|
| Transport | OkHttp + Retrofit, 9 clients, 2 converter stacks | `http` + `dio` (only for updates/APK) | Dio ×6 kinds + interceptors | Ktor + Ktorfit + Wire; `HttpEngineFactory` per platform |
| Signing | sorted `k=v` + `tiebaclient!!!` → MD5; multipart signs non-file parts | none | CSRF header before writes | `TiebaCommonPlugins`, `StParamUtils` |
| Anti-bot | `st` block + `stErrorNums` | none | CF challenge classifier + clearance | partial (st only) |
| CDN | origin substitution (`imgsrc`/`imgsa`) | base/ref CDN + custom + auto speed test | `ldstatic` + media Dio without cookies | `CdnManager` (weights only) |
| DoH | ✗ | ✗ | ✅ 7 presets + bootstrap IPs | ✗ |
| ECH | ✗ | ✗ | ✅ Rust `ech.rs` + key pool | ✗ |
| CF | ✗ | ✗ | ✅ 6-step recovery + ledger | dialog only |
| Proxy | ✗ | ✗ | ✅ HTTP/SOCKS5/SS + VPN guard | ✗ |
| Local gateway/MITM | ✗ | ✗ | ✅ per-device CA | ✗ |
| Redirect safety | none | ✅ allowlist + https | ✅ manual redirects | ✗ |
| Rate limit | none | ✅ interval runners | ✅ 3 concurrent / 6 per 3 s | ✗ |
| Timeout | 60 s fixed | ✅ 3/10 s configured | per-kind | ✗ |
| Cleartext | ✅ `usesCleartextTraffic` | ✅ | ✅ | per-platform engine config |

---

## 6. Implemented vs gap

§2 is the exhaustive per-row verdict table; this section groups the rows that drive decisions.
Verdicts are per capability, derived from the fresh Thread audit plus a read of
`core-domain/.../SourceCapabilities.kt`, `ConnectorRegistry.kt`, `core-data/.../source/**` and the
destination table in `composeApp/.../app/Destination.kt:52-118`.

### 6.1 `reuse` — ships and satisfies the row

| Capability | Evidence in Thread | Note |
|---|---|---|
| `thread.detail` / `thread.paging` / `thread.poOnly` | `TopicDetailScreen.kt:69`, `ListThreadPage`, `seeLz` | Keep the reducers; only the presentation changes |
| `thread.nestedPreview` / `thread.nestedSheet` | `SubCommentsSheet`, `TopicReplyItem.kt:82-177` | Good behavior; needs a hover/overflow entry |
| `feed.latest` / `feed.personalized` / `feed.following` / `feed.hot` | Tieba + NMB + Discourse sources, `AggregatedFeedPage` | Four feeds, one row grammar |
| `feed.loadMore` | `resolvePagingContentState` (`PagingStateLayout.kt:19-32`) | Keep the policy, delete the third layout |
| `forum.catalog` / `forum.follow` / `forum.sign` / `forum.rules` / `forum.subforum` | `ChannelPage`, `TiebaChannelMembership`, `TiebaChannelSign`, `ForumRulesDialog` | Parity with TiebaLite already reached |
| `react.upvote` / `react.count` | `ReactionConnector.upvote`, `getShortNumString` equivalent | Add failure retry |
| `search.local` / `search.inChannel` | `GlobalSearchPage`, `SearchPage` channel mode | Merge the two entries, keep both engines |
| `library.bookmark` / `library.bookmarkBulk` / `library.historyResume` | `BookmarkRepositoryImpl`, `BookmarkPage.kt:240-250`, `KeyedLazyListState` | Selection mode must exit on back |
| `library.history` / `library.historyForum` | `HistoryRepositoryImpl`, `HistoryPage.kt:52` | Merge destination into 资料库 |
| `inbox.list` / `inbox.unreadBadge` / `inbox.markRead` / `inbox.mute` / `inbox.delete` | `InboxPage.kt:59`, `TiebaInboxSync` | 6 kinds already modelled |
| `profile.view` / `profile.follow` / `profile.block` | `UserDetailPage.kt:49`, `TiebaUserRelationConnector`, `ContentBlock.USER` | Add the missing primary action |
| `safety.blockKeyword` / `safety.blockUser` / `safety.reportPost` | `ContentBlock`, `ReportConnector` | AND semantics already match TiebaLite |
| `settings.fontScale` / `settings.readerWidth` / `settings.readerLineHeight` | `AppearancePreferences` | Keep the bounds |
| `network.transport` / `network.health` | `TiebaCommonPlugins`, `StParamUtils`, `SourceHealth` | Health must move to Settings → Diagnostics |
| `media.viewer` / `media.pagerSwipe` | `ImagePreviewPage.kt:64` | Keep `PhotoPalette` |

### 6.2 `extend` — partial, must generalize

| Capability | Current gap | Required change |
|---|---|---|
| `auth.webview` / `auth.cookieManual` / `auth.apiKey` | Three auth surfaces (`LoginWebView`, `LoginScreen`, `ManualLoginDialog`), inconsistent errors | One `AuthFlow` with steps + one error model |
| `auth.accounts` / `auth.sessionExpiry` | Cookie list with drag on the whole card; expiry is a toast | Per-source accounts, verify-on-switch, one re-auth banner |
| `feed.filters` / `feed.sort` | Channel + source chips only; no unread/top/new | Source-declared filter set with counts |
| `feed.off screenRefresh` | `CacheStatusBanner` is always on (`CacheStatusBanner.kt:60-67`) | Conditional status strip; zero chrome when fresh |
| `feed.pullRefresh` | Only Forum/Feed/Subscription | Every list |
| `forum.detail` / `forum.classify` / `forum.sort` / `forum.pin` | Detail lacks moderators; classify = sub-forum chips; no pin | Add the missing controls; keep one chip row |
| `thread.jumpPage` / `thread.descending` / `thread.loadPrevious` | Dialog only; no reverse marker; no prepend anchor | Pager control + marker + anchored prepend |
| `thread.stickyHeader` / `thread.filters` | Sticky bar is a card row; 2 of 6 filters | Compressed sticky bar with the filter chip |
| `thread.share` | Icon only, no share sheet | Share sheet: link / copy / share-as-image |
| `composer.reply` / `composer.newThread` | `PostPage` with 6 nullable params, hidden title, single attachment | Two explicit modes (docked reply / full editor) |
| `composer.upload` | Single `PostAttachment`, no progress, no retry | Per-file task state (progress/cancel/retry) |
| `composer.draft` / `composer.discardConfirm` | Draft exists, no draft screen, five overlays | One draft status + one discard sheet |
| `composer.imeSend` | Send is top-right; Enter inserts a newline | Send in the IME toolbar |
| `media.zoom` / `media.grid` / `media.save` | No double-tap, fixed 280 dp single image, save on one path | Gestures + aspect-ratio grid + one save/share path |
| `react.downvote` | Connector implemented, surface incomplete | Expose behind `hasDownvote` |
| `search.remote` / `search.tabs` / `search.sort` / `search.suggest` / `search.history` / `search.users` | Two pages, no tabs, IME ignored, no highlight | One entry with scopes and tabs |
| `library.bookmarkSync` / `library.historyClear` | Pull/push exists; clear-all unconfirmed | Direction summary + confirm + undo |
| `inbox.kinds` / `inbox.deepRoute` / `inbox.systemNotice` | 6 kinds, routes to topic only, notice has no surface | Kind mapping + floor/PM routes + banner |
| `profile.tabs` / `profile.edit` / `profile.avatar` | 2 tabs; birthday unsupported in UI; upload exists | Connector-declared tabs; complete the edit form |
| `safety.blockHideMode` / `safety.flagReason` | Tip vs hide not configurable; fixed reason list | Setting + server reasons |
| `settings.theme` / `settings.density` / `settings.navLayout` | One indigo palette, two density systems, duplicated overflow items | One ramp, one density, fix the overflow |
| `network.cdn` / `network.cfChallenge` | CDN weight only; CF has a dialog but no ledger | Per-source CDN policy; one verification round |
| `desktop.keys` | 8 bindings, `⌘` labels on every platform | Full table + help + correct labels |
| `app.backgroundJob` / `app.edgeToEdge` / `app.multiWindow` | Refresh coordinator exists; IME only in the composer | Constraints + last-run + IME insets everywhere |

### 6.3 `new` — no implementation

| Capability | Why it is needed |
|---|---|
| `thread.quoteRef` / `thread.spoiler` / `thread.toc` / `thread.inTopicSearch` / `thread.delete` | Reference-verified reading/write affordances; Thread has none of them |
| `composer.multiImage` / `composer.phrases` / `composer.preview` / `composer.richText` / `composer.draftList` | Composer is the largest capability hole |
| `poll.vote` / `vote.topic` / `vote.postQA` / `solution.accept` / `boost.create` / `react.custom` | `poll_not_implemented` is literally rendered today |
| `media.video` / `media.voice` / `media.peek` / `media.dismiss` / `media.loadPolicy` | No player, no recorder, no peek, no image policy UI |
| `search.tags` / `search.semantic` / `search.advanced` / `search.highlight` | Discourse surface missing |
| `library.readLater` / `library.bookmarkFloor` / `library.bookmarkMeta` / `composer.draftList` | Queue + floor marks + reminders + a place to find drafts |
| `inbox.poll` / `inbox.quickPanel` | No background poll, no panel |
| `pm.*` / `chat.*` (18 capabilities) | Entire chat/PM surface absent |
| `profile.badges` / `profile.trust` / `profile.invites` / `profile.pending` / `profile.followList` / `profile.watch` | Discourse community layer |
| `forum.notifyLevel` / `forum.sidebar` / `forum.members` / `forum.batchSign` | Per-source forum controls |
| `settings.amoled` / `settings.font` / `settings.shortcuts` / `settings.shortcutHelp` / `settings.storage` / `settings.about` / `settings.content` / `settings.behavior` | Settings is currently one scroll column, mislabelled 数据与同步 |
| `consent.thirdParty` / `consent.transportGate` / `update.*` | No consent framework, no update path |
| `network.doh` / `network.ech` / `network.gateway` / `network.upstreamProxy` / `network.rateLimit` / `network.redirectGuard` / `network.diagnostics` | Only CF challenge + CDN weight exist |
| `desktop.masterDetail` / `desktop.panes` / `desktop.hover` / `desktop.contextMenu` / `desktop.terminalReply` | No desktop workspace today |
| `app.deepLinks` / `app.pendingLink` / `app.clipboardIntake` / `app.notifChannel` / `app.predictiveBack` | No `BackHandler` in the whole app (audit §4) |
| `commerce.*` / `miniapp.*` (8 capabilities) | Out of core; module boundary only |

### 6.4 `del·merge` — must be removed or folded

| Remove | Fold into | Reason |
|---|---|---|
| `TopicHubPage.kt` | `thread.suggested` at the stream tail | One caller (`TrendPage.kt:144`), duplicates `TopicCard` |
| `TrendPage.kt` as a destination | Forum empty state / 发现 section | Fallback only when no channel is selected |
| `ArticleWebViewPage.kt` | An action on `ArticleDetailPage` | Second rendering engine, no progress/dark-mode |
| `SourceInitScreen.kt` | Channel empty state | Only reachable as an inline branch, no back affordance |
| `LoginWebView` + `LoginScreen` + `ManualLoginDialog` | `auth.*` one flow | Three error models |
| `GlobalSearchPage` + `SearchPage` | `search.*` one entry with scopes | Nothing explains which answers what |
| `INBOX` + `ACTIVITY` + `OPERATIONS` | One Activity destination with 3 filters | Same failures in two places, both deep-link to the same repair |
| `HISTORY` + `BOOKMARKS` | 资料库 with Saved / History / Drafts tabs | Same list primitives, three chips |
| `SyncSettingsPage` as the settings hub | Settings → sections + search | Mislabelled, missing six sections, no search |
| `ContextHero` + 4-KPI rows | Compact page header (title + count + 1 action) | ~230–420 dp of chrome before content |
| `ThreadScreenScaffold` + `ThreadDetailScaffold` | One `ScreenScaffold` (root/detail/modal) | Two header grammars |
| `Dimens.kt`, `ThreadSemanticColors`, `ThreadTextStyles`, `SaniouButton`, `SaniouTextButton`, `widgets/ThreadFilterBar`, `widgets/ThreadSearchField`, `widgets/CommandSurface`, `widgets/ReliabilityStates`, `state/UiStateWrapper`, `state/PagingStateLayout`, `widgets/ModernLayout` | The single token/component/state set | Two of every primitive |
| `feed.cardListToggle` as a per-screen flag | One row grammar | Cards-in-cards (`ForumThreadCard.kt:127-147`) |
| Hash-key strings (`s_[0-9a-f]{10}`) alongside semantic keys | One semantic namespace | 529 of 908 keys block every copy change and cannot be reviewed |

---

## 7. Delivery slices

Each slice is independently shippable and testable. "AC" = acceptance criteria that can be checked
by a screenshot test, a UI test, or a repository/contract test. No slice depends on a later one.

### Slice 1 — Shell truth (P0)

Scope: `NavigationState` with per-destination stacks; one `BackHandler` policy; overflow sheet fix;
saved state (filter + scroll) per destination.
AC:
1. Forum → thread → author → Reader → back to Forum lands on the author, not the channel list.
2. `Esc`/back closes the topmost thing only (sheet → selection → stack); no no-op back arrow on a root.
3. The compact overflow sheet lists overflow items only (no duplicates of the 4 tabs).
4. Rail semantics advertise only shortcuts that exist.

### Slice 2 — One visual system (P0)

Scope: single token set (spacing/radius/border/elevation/type), contrast-corrected palette,
`ScreenScaffold` (root/detail/modal), `ContextHero` + KPI removal.
AC:
1. Adjacent surface levels are ≥1.15:1; borders ≥3:1; meta text ≥4.5:1 (contrast test table).
2. Exactly one scaffold type is used by all 10 roots (lint: no second `Scaffold` in feature modules).
3. No `Dimens.` reference remains; no raw `NN.dp` outside the token layer (lint).
4. Chrome above the first list item ≤96 dp on every root at Compact width.

### Slice 3 — Auth and accounts (P0)

Scope: one `AuthFlow` (webview → cookie/manual or API key), per-source account store,
verify-on-switch, expiry banner, logout confirm.
AC:
1. A cold install can sign in to Tieba (WebView) and Discourse (API key) without leaving the flow.
2. Switching accounts preserves the previous account's cache and does not restart the app.
3. An expired session shows one banner with 重新登录; reads still work.
4. Logout asks for confirmation and never clears other accounts.

### Slice 4 — Feed core (P0)

Scope: row grammar, source filter control, pull-to-refresh everywhere, conditional status strip,
unified footer states.
AC:
1. Every list surface refreshes by gesture and shows 加载中/没有更多/失败+重试 identically.
2. The status strip is 0 dp when fresh and appears within 1 frame when stale/offline.
3. Filter state is visible in the header and survives process death.
4. Feed rows show source badge + title + one meta line + time (no nested cards).

### Slice 5 — Forum/channel (P1)

Scope: forum header (follow/sign/sort), classify chips, rules, detail with moderators, pin, sub-forum.
AC:
1. Header shows 关注 → 签到 → 已签N天 and survives a reload.
2. 精华 chips load per `class_id` and the selected chip survives back-navigation.
3. Unfollow asks for confirmation with the forum name; follow does not.
4. Forum detail shows stats + a member preview with a "查看全部" affordance.

### Slice 6 — Thread reader (P1)

Scope: rows instead of cards, sticky compressed header, jump pager, PO/reverse markers, prepend
anchor, nested sheet, quote chips.
AC:
1. Jumping to page N then loading the previous page does not move the visible row by >1 px.
2. 只看楼主 and 倒序 survive rotation and re-entry from history.
3. Quote chips expand inline, cap at the configured depth, and pop out to a page.
4. Reply errors never remove the main post; main-post errors never remove replies.

### Slice 7 — Composer v1 (P0)

Scope: docked reply composer, full-screen new topic, IME send, multi-attachment with per-file
progress, draft + draft list, one discard sheet, char counter.
AC:
1. A reply with 3 images can be sent on Tieba (multi) and Discourse (multi), with per-file progress.
2. `Ctrl/Cmd+Enter` and the IME send button both submit; send is disabled only when empty.
3. Killing the app mid-draft restores text, attachments and the target.
4. 草稿 lists every draft with type + target and can resume or delete.

### Slice 8 — Media (P1)

Scope: viewer gestures (double-tap, swipe-dismiss, shared-element), aspect-ratio grid, save/share,
video player with controls.
AC:
1. Double-tap zooms at the tap point; swipe-down dismisses only when not zoomed.
2. Grid renders 1/2/3/4+ with `+N` and correct aspect ratio; no layout jump on load.
3. Save writes to the platform gallery and reports success/failure.
4. Video plays with scrub, play/pause, speed and fullscreen; gestures documented in the help sheet.

### Slice 9 — Library merge (P1)

Scope: 资料库 with Saved / History / Drafts, shared selection mode, undo, bulk delete.
AC:
1. One destination, three tabs, shared row grammar and empty states.
2. Selection mode exits on back/Esc; bulk delete shows an undo snackbar.
3. History clears only after confirmation and reports the count.
4. Bookmarks reopen at the saved floor when the source supports floor marks.

### Slice 10 — Inbox merge + realtime-lite (P1)

Scope: one Activity destination (Messages / Tasks / Source health), quick panel, background poll,
deep routes.
AC:
1. Inbox, Activity and Operations are filters of one destination; two rail entries removed.
2. A scheduled poll produces one OS notification per unread batch, respecting the interval setting.
3. Tapping a notification routes to the exact floor/PM/user, falling back to the topic.
4. Mark-all-read is optimistic and reversible.

### Slice 11 — Search unification (P0)

Scope: one entry (local first, remote escape), tabs, suggestions, history, highlight, jump-to-floor.
AC:
1. `Enter` in the search field always runs a search (IME action wired).
2. Typing ≥2 chars shows debounced suggestions; selecting one searches immediately.
3. Results can be filtered by type when the source returns more than one type.
4. A numeric query offers 跳转到 N 楼 beside the search action.

### Slice 12 — Settings re-founding (P0)

Scope: sections + search, Account / Appearance / Reading / Sources / Notifications / Storage / Sync /
About-Diagnostics, shortcut help sheet, string re-keying.
AC:
1. Settings opens with search; every setting is reachable in ≤2 taps and findable by name.
2. Account management lives in Settings → Account; `UserPage` no longer hosts login.
3. `?` opens a shortcut sheet generated from the same table; labels are Ctrl on Windows/Linux.
4. No new `s_[0-9a-f]{10}` key can be added (lint), and every visible string is translatable.

### Slice 13 — Interaction parity (P1)

Scope: poll render+vote, downvote surface, flag reasons sheet, custom reaction (gated), solution
banner, boost.
AC:
1. A Discourse poll renders options, percentages and vote state; voting updates without a reload.
2. Each feature is hidden when its capability flag is false (no dead buttons).
3. Flagging uses the source's reason list and reports success/failure inline.
4. `poll_not_implemented` no longer appears anywhere.

### Slice 14 — Desktop workspace (P0 for desktop)

Scope: list-detail from 1000 dp, resizable panes, hover actions, right-click menu, J/K/Enter,
shortcut table, docked reply pane.
AC:
1. At 1440 dp the detail opens in a second pane; the list keeps its selection and scroll.
2. Hover reveals row actions without shifting layout; right-click opens the same menu.
3. `J/K` moves selection, `Enter` opens, `Esc` returns focus to the list.
4. Pane ratio persists per destination.

### Slice 15 — Network, consent, update (P1)

Scope: per-source CDN policy + timeout + redirect allowlist, consent framework with transport gates,
update policy/check/install.
AC:
1. A cookie-bearing request never follows a redirect to a host outside the allowlist.
2. Third-party services (mirrors, external search, update) are refused at the transport when not
   consented; declining never re-asks the same ids.
3. CDN choice is per source, testable, and falls back to the official host.
4. Update check offers 下载 / 下次再说 and installs only on Android with a progress + cancel path.

### Slice 16 — Optional modules (P2, explicitly deferred)

Scope: `chat.*` / `pm.*` behind `ChatConnector`; `commerce.*` / `miniapp.*` behind an extension
boundary; `thread.liveUpdate` behind a transport capability.
AC:
1. With no chat-capable source, no chat destination, badge or shortcut exists.
2. Chat/PM compile behind a connector interface and a capability flag, with contract tests.
3. Commerce/mini-app code never enters `core-domain`.

---

## 8. Counts and top gaps

### 8.1 Coverage counts

| Metric | Count |
|---|---|
| Capability IDs defined in §1 | 304 |
| Feature/action rows in §2 (1:1 with the capability map) | 304 |
| Button rows in §3 | 177 |
| Gesture / shortcut / focus rows in §4 | 83 |
| Endpoint families rolled up in §5.1 | 20 |
| Transport/CDN/DoH/CF concerns in §5.2 | 13 |
| Delivery slices | 16 |
| Reference labels quoted verbatim | 210+ |
| Capabilities with no feature row | 0 |
| Feature rows with an undefined capability | 0 |
| Rows marked P0 | 48 |
| Rows marked P1 | 100 |
| Rows marked P2 | 156 |

### 8.2 Distribution by verdict

| Verdict | Rows | Share |
|---|---|---|
| `reuse` | 48 | 16 % |
| `extend` | 71 | 23 % |
| `new` | 182 | 60 % |
| `del·merge` | 3 | 1 % |

`new` dominates because four whole families have no Thread implementation at all: chat/PM (19),
commerce/mini-apps (8), the Discourse community layer (badges, trust, invites, pending, follow
lists, activity tabs, stats edit, watch — 8), and the network strategy layer (DoH, ECH, gateway,
upstream proxy, edge select, VPN guard, compat mode, rate limit, diagnostics — 9). Excluding those
44 rows the split is 48 reuse / 71 extend / 138 new / 3 merge, i.e. roughly 46 % of the
non-deferred capability set already exists in some form.

### 8.3 Top 10 gaps (ranked by user-visible cost)

1. **No desktop list-detail.** `supportsListDetail` requires `widthClass == Large` = 1600 dp
   (`AdaptiveLayout.kt:71-72`, `Dimens.kt:10`), so a 1440–1512 dp laptop never opens the second pane
   and the "workspace" claim is unbacked. Every desktop row in §2.18 is blocked by this.
2. **Composer cannot express the references' reply.** One `PostAttachment`
   (`core-domain/.../forum/PostDraft.kt:19`), a text-only emoticon grid (no image emoticons), no
   formatting, no preview, no draft list, send in the top bar away from the IME. TiebaLite ships
   9 images + image emoticons + `原图`; CFluxDo ships a 20-tool markdown editor with 1:1 preview.
3. **Vote/solution/boost interactions are absent.** Poll *results* do render now: v2 draws
   `PollBlockV2` from the real payload (Discourse can vote, Tieba is read-only) and the legacy
   hero lists the same options; solution/boost still have no affordance.
4. **No video and no voice at all.** TiebaLite has ExoPlayer with double-tap seek and drag scrub;
   CFluxDo has volume/brightness gestures and 2× long-press. Thread ships neither player nor recorder.
5. **Settings is not settings.** `SyncSettingsPage` is labelled 数据与同步 and holds appearance,
   collections, social sources, blocks, transfer, WebDAV, scheduler — but no account, notifications,
   storage, about or search. Account management is 5 taps deep at Forum → 用户中心.
6. **Two search surfaces, neither complete.** `GlobalSearchPage` ignores `ImeAction.Search`
   (`GlobalSearchPage.kt:193-198`), so Enter does nothing; `SearchPage` is a separate remote surface
   with no tabs and no highlight; nothing in the UI explains which one answers what.
7. **Inbox / Activity / Operations are three destinations for one concept.** Refresh failures appear
   in both Activity and Operations and both deep-link to the same repair commands
   (`ActivityCenterPage.kt:106-107`).
8. **No consent, no update, no shortcut help.** Thread has zero consent flow, zero update check and
   no `?` sheet; the command palette hard-codes `⌘1…⌘9` on Windows/Linux and the rail advertises a
   History shortcut that does not exist (`Destination.kt:77-82`).
9. **Network is a single CF dialog.** No per-source CDN policy UI, no redirect allowlist (CFluxDo
   refuses cross-host cookie forwarding), no timeout setting, no diagnostics — while three reference
   surfaces depend on those behaviors.
10. **The string and header systems block every change.** 529 of 908 keys are hash-obfuscated,
   5 pages carry redundant eyebrows, and two scaffolds disagree on height and back affordance
   (audit §0, §3.15) — so even a copy fix cannot be reviewed.

### 8.4 Non-goals (stated explicitly, not deferred silently)

`app.widget`, `inbox.push`, staff moderation queues, `desktop.tray`, `commerce.*` inside core,
`miniapp.runtime` inside core, and any DoH/ECH/MITM implementation without a separate network
decision. None of these appear in any reference as working software except CFluxDo's network stack,
which is a product in itself.
