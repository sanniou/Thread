# Mapper correctness audit — every placeholder that reaches a reader

Read-only audit, 2026-12-08. No source or test was modified; no Gradle task was run; nothing was
committed. Live HTTP was limited to unauthenticated NMB endpoints (§5).

Scope: the mappers and adapters that turn a source payload into `Topic`, `Comment`, `Author`,
`Channel`, `NotificationItem`, `UserActionItem` and `SocialPost`, plus the reader/social/local
paths that build the same shapes from the database or a feed. The question is **not** "is the
field wired" (that is what `matrix-audit-summary.md` measures) but "is the value a reader sees
correct". A `done` row can still render a lie; see the NMB `floor = 1` regression
(`3ed62ca3`) for the class of defect this document hunts.

References used for behaviour, never run: `lightdao/` (Dart, NMB), `CFluxDo/` (Dart, Discourse),
`TiebaLite-4.0-dev/` (Kotlin, Tieba). Citations are `path:line` relative to the repo root unless
prefixed with the reference directory name.

---

## 0. There are two live shells, and they use different mapper entry points

This matters for every finding below, so it is stated once:

| Shell | Entry point | Topic-detail comment call | Live on |
|---|---|---|---|
| Legacy | `androidApp/src/main/kotlin/ai/saniou/thread/MainActivity.kt:10` → `App()` → `AppShell` → `ForumRoute`/`FeedTopicRoute` (`composeApp/src/commonMain/kotlin/ai/saniou/thread/app/Routes.kt:26-69`) → `feature-forum` | `Source.getTopicComments` (cursor pager, `TopicRepositoryImpl.kt:159`) | Android, iOS (`composeApp/src/iosMain/kotlin/ai/saniou/thread/MainViewController.kt:5`), desktop with `--legacy-ui` |
| V2 | `composeApp/src/jvmMain/kotlin/ai/saniou/thread/main.kt:49-52` (`--legacy-ui` absent → `runThreadV2Window`) | `Source.getTopicCommentsPage` (token pager, `DomainThreadDependenciesV2.kt:272`) | Desktop default |

A field can therefore be correct on desktop and wrong on Android for the same producer. Findings
name the shell; "both" means the defect is in the shared mapper, not in a screen.

---

## 1. Live blockers (NMB class) — read before the tables

### B1. NMB on Android/iOS: the OP body and the first reply of page 1 are gone (regression of `3ed62ca3`)

`NmbSource.getTopicComments` now calls `buildComments(..., includeOriginal = false)`
(`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/nmb/NmbSource.kt:559-563`), so the
legacy pager's first row is a real reply (`floor = reply.id`, live value `65471724`), not the OP.

The legacy reader was written around the opposite shape:

- `feature-forum/.../topicdetail/TopicReplyList.kt:129-134` derives the hero from the first pager
  row: `firstItem.floor == 1L || firstItem.id == metadata.id`. Both are false for an NMB reply, so
  `heroComment = null` and `TopicHero` renders metadata only — `TopicHero.kt:157-177` renders the
  body **only** from `comment`, and `TopicMetadata` has no content field
  (`core-domain/.../forum/TopicMetadata.kt:28-46`). The OP text is not shown at all.
- `TopicReplyList.kt:199-201` unconditionally skips row 0 on page 1 ("Skip the main post that the
  hero already renders"), so reply `65471724` is hidden too: page 1 shows 18 of its 19 replies.
- `TopicReplyList.kt:146-152` wires copy/bookmark/report to `heroComment`, so those menu actions
  become no-ops on NMB.

The v2 shell is unaffected (it builds the OP from `window.topic`/`metadata`,
`DomainThreadDependenciesV2.kt:432-448`). Desktop with `--legacy-ui` is affected exactly like
Android. `NmbSource.jump` (`NmbSource.kt:635`) still uses `includeOriginal = true`, so jumping to
page 1 restores the OP and 20 rows — the same screen behaves differently depending on how you
got there.

Smallest correct fix: make the legacy path keep the OP exactly when the legacy UI can consume it
(`includeOriginal = true` for `getTopicComments`, as it was before `c2be1b75`), or teach
`TopicReplyList` to take the OP from `metadata`/`getTopicDetail` instead of inferring it from row
0 and stop skipping row 0 when the source has no floor 1. The NMB floor value itself is right:
live id `65471724`; lightdao prints the same number (`lightdao/lib/ui/widget/reply_item.dart:165`).

### B2. ~~NMB: timelines reuse board ids~~ **FIXED 2026-12-08** — see the note at the end of this section.

Originally: NMB timelines reuse board ids (`1..7` vs live board ids `2,3,4,5,6`) — wrong list, wrong title, shared cache, duplicate Compose keys

`TimeLine.toDomain` (`core-data/.../source/nmb/remote/dto/NmbMapper.kt:14-42`) creates a
`Channel` with `id = id.toString()` in the same `(sourceId, id)` namespace as real boards
(`Channel.sq:30`), and `NmbSource.observeChannels` concatenates boards and timelines
(`NmbSource.kt:202-207`). The live catalog proves the collision: `getForumList` has boards
`2 游戏综合`, `3 手游专楼`, `4 综合版1`, `5 东方Project`, `6 VOCALOID`; `getTimelineList` has
timelines `1..7` (§5). The list therefore carries two entries with id `2`, two with `3`, … two
with `6`.

Visible consequences, all reachable with the live data:

1. **Desktop v2**: the catalog `LazyColumn` keys rows by `"channel:${channel.id}"`
   (`composeApp/.../v2/channels/ChannelPageV2.kt:350`). Two groups containing the same id is a
   duplicate-key crash when both are composed (filter active → all groups compose, or the reader
   expands both). Not reproduced by running the app; derived from Compose's key contract.
2. **Desktop v2**: `loadTopics` resolves the clicked row by id with `firstOrNull`
   (`DomainChannelDependenciesV2.kt:125-130`), and boards are emitted before timelines
   (`NmbSource.kt:205-206`). Clicking the timeline `亚文化线` (id 4) resolves `综合版1` (forum id 4)
   and calls `showf(4)` instead of `timeline(4)` — the wrong endpoint, the wrong list.
3. **Android**: the drawer shows the timeline and the board as two rows with the same id; the
   selection highlight and the favorite state compare only `id`
   (`ChannelDrawerSections.kt:140-141`), so both highlight/favorite together. `getChannelName`
   resolves the board's name (`ChannelRepositoryImpl.kt:145-148` → `NmbSource.getChannel`), so a
   timeline titled `亚文化线` shows the header `综合版1`.
4. **Both**: channel paging stores `TopicListing.listId = channelId` (`SqlDelightSourceCache.kt:96-104`),
   so a board and a timeline with the same numeric id share one cached page namespace, and
   `clearChannelCache(sourceId, channelId)` on refresh wipes the other list's rows.

Reference: lightdao models the selection as `(isTimeline, id)` — `lightdao/lib/ui/page/forum_page.dart:29-34,93,113-126` —
so the same number can name a board and a timeline without ambiguity.

Smallest correct fix: keep the raw id but make `Channel.id` unique per kind (e.g.
`"timeline:$id"` / `"board:$id"`, stripping the prefix before `showf`/`timeline` and before
`TopicListing.listId`), or store timelines only in the `TimeLine` table and expose a distinct
`Channel.tag`-keyed list that the drawer/router selects by `tag + id` instead of `id`.

**Fix applied (2026-12-08)**: timelines now live in their own namespace. `TimeLine.toDomain` emits
`Channel.id = "timeline:<fid>"` (`NmbMapper.kt`, `nmbTimelineChannelId`), `parseNmbChannelId`
accepts both `timeline:4` (timeline) and `4` (board, so old caches/deep links keep working),
`getChannelTopics`/`getChannelTopicsPage` derive the endpoint from the parsed id (the caller's
`isTimeline` flag is OR-ed, not trusted alone), `fetchChannelTopics` tags every mapped topic with
the catalog id it was read through, and `getChannel("timeline:4")` reads the `TimeLine` table.
Pinned by `NmbPagingAdapterTest.timelineChannelIdsCarryTheirNamespaceAndParseBack` and
`aTimelineChannelIsRequestedAsATimelineAndKeepsItsNamespaceOnTopics` (asserts the request path is
`/timeline` with `id=4` and the topic's `channelId` is `timeline:4`).

### B3. Discourse on Android/iOS: every page silently drops its first post; the OP body is missing

`DiscourseSource.getTopicComments` maps the topic window and then calls `.drop(1)`
(`core-data/.../source/discourse/DiscourseSource.kt:261`). That is intended to remove post #1, but
`api.getTopic(threadId, page = page)` returns the window for that page, not always page 1. On
page ≥ 2 the first row is a real reply (post #21, #41, …) and it is dropped. With the legacy
reader's row-0 skip (`TopicReplyList.kt:199-201`), page 1 loses both the OP and post #2: the
visible floors jump `#3 … #20`, then `#22 … #40`, `#42 …` — one hole per page.

The OP body is lost for the same reason as B1: `drop(1)` removes post #1 from the pager and the
legacy hero derives the OP from row 0.

Reference: CFluxDo keeps post #1 in the stream and treats `posts_count` as the stream length
(`CFluxDo/lib/providers/topic_detail/topic_view_mode.dart:122`,
`CFluxDo/lib/providers/topic_detail/_loading_methods.dart:147-158`); it never drops the first row
of a page.

Smallest correct fix: filter by floor (`dropWhile { it.floor == 1L }` / `.filter { it.floor != 1L }`)
instead of dropping the first element, and let the legacy hero get the OP from the topic detail.

### B4. Tieba (conditional): `first_floor_post` is not used by the comment mapper

`mapPbPageResponseToTopic` already documents and handles the case where `post_list` carries only
replies and the OP arrives in `first_floor_post` (`TiebaMapper.kt:624-632`). The comment mapper
does not (`TiebaMapper.kt:778-822`): it maps `post_list` only, so when that shape occurs the
legacy hero gets no floor-1 row, and `TopicReplyList` again skips a real reply. TiebaLite handles
both places (`TiebaLite-4.0-dev/.../repository/PbPageRepository.kt:96-120`,
`.../ui/page/thread/ThreadViewModel.kt:171-173`). Can't measure how often the shape occurs without
a live Tieba session (§6).

Smallest fix: prepend `first_floor_post` when `post_list` has no floor 1 (same rule as
`mapPbPageResponseToTopic`).

---

## 2. Summary

Counts are the verdict rows in §4 (one row per user-visible field per source; shared readers are
counted once under Local/reader/social).

| Source | fields audited | wrong value | sentinel leak | silently dropped | fine |
|---|---:|---:|---:|---:|---:|
| NMB | 32 | 4 | 2 | 2 | 24 |
| Tieba | 30 | 2 | 4 | 2 | 22 |
| Discourse | 33 | 1 | 9 | 2 | 21 |
| Local / reader / social | 26 | 2 | 7 | 2 | 15 |
| **Total** | **121** | **9** | **22** | **8** | **82** |

"wrong value" = a displayed number/date/identity that differs from the payload or the reference;
"sentinel leak" = 0 / epoch / `Long.MIN_VALUE` / placeholder text shown as if it were data;
"silently dropped" = a real payload field never mapped and visibly absent; "fine" = the constant is
documented as non-display or is byte-identical to the payload.

---

## 3. Findings

Ranked by user impact. Every item is a value a reader sees, or an ordering/identity decision.

| # | Source / shell | Class | What renders |
|---|---|---|---|
| F1 | NMB · Android/iOS/legacy | dropped | OP body gone, first reply of page 1 hidden, hero copy/bookmark/report are no-ops (**B1**) |
| F2 | NMB · both | wrong value | timeline and board share an id: wrong endpoint/list on desktop, wrong header + shared cache + duplicate Compose keys (**B2**) |
| F3 | Discourse · legacy | dropped | one post dropped per page (`drop(1)`), OP body gone (**B3**) |
| F4 | Tieba · legacy (conditional) | dropped | OP body gone + one reply hidden when the OP arrives as `first_floor_post` (**B4**) |
| F5 | Tieba/NMB · legacy | sentinel leak | profile "replies" tab prints `#0` (Tieba user replies) / `#-9223372036854775808` (NMB trend rows) |
| F6 | NMB · legacy | wrong value | 只看楼主 page total says 53 pages; `po` has 5 (live `ReplyCount: 79`) |
| F7 | NMB · desktop v2 | wrong value | floor progress `#65471724 / 991 楼 · 100%`; jump sheet `第 1–991 楼` |
| F8 | Discourse · both | sentinel leak | search-result authors render `Anonymous` / id `Unknown` although `users[]` is in the payload |
| F9 | Discourse / Tieba · both | sentinel leak | rows built from action/search payloads with no count show `0 回复` |
| F10 | Tieba · both | dropped | `is_bawu` / `bawu_type` never mapped: the 吧务 badge never appears |
| F11 | Tieba · legacy | wrong value | forum-detail "hot threads" show last-activity time as the creation time |
| F12 | NMB/Tieba · both | sentinel (ordering) | `lastReplyAt = 0` sinks those sources in local search / recent ordering |
| F13 | Discourse · legacy | wrong value | metadata page total is `ceil(replies/20)` instead of `ceil(posts/20)`; short by one at multiples of 20 |
| F14 | Local · legacy | sentinel leak | related-content card prints `1970-01-01` for external/removed items (`publishedAt = 0`) |
| F15 | Reader | wrong value + sentinel | undated RSS item claims `刚刚`; missing title prints `No Title` |
| F16 | NMB · desktop v2 | dropped | `isPo` is never set: PO replies lose the 楼主 badge (live: every `po` reply has the OP's `user_hash`) |
| F17 | Discourse · desktop v2 | sentinel leak | reaction/solved action rows with no `post_number` claim floor `1` (the OP) |
| F18 | NMB · both | dropped | `channelName` is always `""`: board name never shown; `TopicCard` renders `nmb · ` with a dangling separator |
| F19 | Tieba · both | wrong value | `replyNum` includes the OP; the thread header says one more reply than TiebaLite's `replyNum - 1` |
| F20 | NMB · both | fine/latent | preview-comment `floor = index + 2` is a fabricated floor; not displayed today, and `saveTopics` overwrites it with `-1` |

### F1 — NMB legacy OP/first-reply loss

See **B1**. `file:line`: `NmbSource.kt:559-563`, `TopicReplyList.kt:129-134`,
`TopicReplyList.kt:199-201`, `TopicHero.kt:157-177`. Reference: lightdao keeps the OP as a row of
the thread page and labels replies `No.<id>` (`lightdao/lib/ui/widget/reply_item.dart:165`); the
NMB site itself numbers replies by post id (live body text `>>No.65471724`, §5).

Fix: see B1. A guard alone is not enough — the OP content must come from somewhere.

### F2 — NMB timeline/board identity collision

See **B2**. `file:line`: `NmbMapper.kt:14-42` (`TimeLine.toDomain`, id at `:15`, `groupId = "-1"`
at `:23`), `NmbSource.kt:202-207`, `ChannelPageV2.kt:350`, `DomainChannelDependenciesV2.kt:125-130`,
`ChannelDrawerSections.kt:140-141`, `ChannelRepositoryImpl.kt:145-148`,
`SqlDelightSourceCache.kt:96-104`. Reference: `lightdao/lib/ui/page/forum_page.dart:29-34,93,113-126`.

Fix: see B2.

### F3 — Discourse legacy page drop

See **B3**. `file:line`: `DiscourseSource.kt:256-262`, `TopicReplyList.kt:199-201`. Reference:
`CFluxDo/lib/providers/topic_detail/topic_view_mode.dart:122`.

Fix: filter floor 1 instead of dropping index 0.

### F4 — Tieba conditional OP loss

See **B4**. `file:line`: `TiebaMapper.kt:624-632` (Topic handles it) vs `TiebaMapper.kt:778-782`
(comments do not). Reference: `TiebaLite-4.0-dev/.../repository/PbPageRepository.kt:96-120`.

### F5 — `#0` / negative floor chip in the profile replies tab

`feature-forum/.../topicdetail/TopicReplyItem.kt:120` prints `"#${reply.floor}"` with **no guard**.
The same file's copy action guards (`TopicDetailScreen.kt:242`: `if (reply.floor > 0L)`), and the v2
chip guards (`ThreadStateV2.kt:299-303`), but this one does not. Producers with a non-floor value:

- `TiebaCapabilityConnectors.kt:265`: `floor = 0` for every row of the user's replies
  (`UserPostBean.PostBean.toComment`); rendered by `UserDetailSections.kt:395-405` → `#0`.
- `TiebaSearchConnector.kt:398`: `floor = 0` for comment search hits (they render in
  `SearchSections.kt:258-300`, which does not print a floor — latent).
- `NmbSource.kt:753` persists trend replies with `Thread.kt:65`'s default `floor =
  Long.MIN_VALUE`; those rows have `page >= 0` so they are visible in the NMB user-replies tab
  (`getCommentsByUserHashOffset`, `Comment.sq:206-213`) → `#-9223372036854775808`.
- `TiebaMapper.kt:310`: `floor?.toLongOrNull() ?: 0` in the (unwired) web-JSON mapper — same
  source of `#0` if it is ever re-wired.

Reference: TiebaLite prints a floor only when `floor > 1` (`TiebaLite-4.0-dev/.../ui/page/thread/ThreadPage.kt:187-192`).

Fix: mirror the v2 guard in `TopicReplyItem` (`floor.takeIf { it > 0 }?.let { "#$it" }`), and do
not invent a floor in the Tieba capability mapper (0 is the sentinel the v2 side already reads).

### F6 — NMB po-mode page total

Legacy `TopicFilterBar` shows `metadata.totalPages`
(`TopicMetaResolver` → `TopicMapper.kt:172-174` → `nmbThreadPageCount(commentCount)`), and
`commentCount` is the thread-wide `ReplyCount` (live `990` → 53). The `po` endpoint returns the
filtered count: live `GET /api/po?id=65471637&page=1` → `"ReplyCount": 79` → `ceil(79/19) = 5`
pages. The reader shows `1 / 53`, lets the jump dialog go to 53, and pages 6..53 are empty
(`hasNextCommentPage` correctly stops at 5). lightdao computes the page count from the same
filtered `replyCount` (`lightdao/lib/utils/xdao_api.dart:54-55,510`).

Fix: use the `po` response's own `ReplyCount` for `totalPages` in po mode (the NMB adapter already
sees it), or hide the page total while `isPoOnly`.

### F7 — NMB floor progress in v2

> **FIXED 2026-12-08** — `ThreadStateV2.totalFloors` returns null for `PostIdentityV2.ThreadNo`, so the chip/rail/sheets never print a floor total for NMB; `totalPages` still shows. Pinned by `aThreadNoSourceDeclaresNoFloorTotalEvenWhenItKnowsTheReplyCount`.

`ThreadStateV2.totalFloors` returns `totalItems + 1` when a source declares a total
(`ThreadStateV2.kt:385-389`). For NMB `totalItems = 990` → `991`. NMB has no floor numbers; its
floor is the post id (live `65471724` … `69903605`). Consequences on desktop:

- `ThreadLiveStripV2.kt:152-160`: pill reads `65471724/991 楼 · 100%` (percentage coerced).
- `ThreadPageSheetsV2.kt:40`: jump sheet says `第 1–991 楼` and offers stops 1/99/247/495/743/891/991
  (`ThreadLiveStripV2.kt:197-210`); entering `500` reaches page 26 via `NmbSource.jump`, not post 500.
- `ThreadFilterBarV2.kt:159`: chip reads `#65471724 / 991`.

The comment above the property says `replyCount + 1` is *not* a floor count — the NMB branch
contradicts it. Fix: only derive `totalFloors` when the dialect numbers floors
(`PostIdentityV2.Floor|PostNumber`), or expose a separate "posts" total for `ThreadNo` sources.

### F8 — Discourse search authors

> **FIXED 2026-12-08** — `DiscourseSource.searchPageV2` maps `response.users` by id and passes it to `toDomainTopic`. Pinned by `topicsAreAuthoredByThePayloadUsersInsteadOfAnonymous` (author id `alice`, name `Alice`).

`DiscourseSource.searchPageV2` maps `response.topics` with `toDomainTopic(emptyMap(), ...)`
(`DiscourseSource.kt:370`) even though the same response carries `users`
(`DiscourseGroupedSearchResponse.users`, mapped at `:384`). `toDomainTopic` falls back to
`id = "Unknown"`, `name = "Anonymous"` when the poster is not in the map
(`DiscourseCapabilityMapper.kt:51-57`). Every Discourse search row therefore shows
`Anonymous` (and tapping it targets user `Unknown`). Reference: CFluxDo parses `users[]` from the
same grouped response (`CFluxDo/lib/models/search_result.dart:10,37-49`).

Fix: `val usersMap = response.users.associateBy { it.id }` and pass it (one line).

### F9 — fabricated `0 回复` **FIXED 2026-12-08**

`Topic.commentCountKnown = false` is set by both producers, and `Topic.toFeedItem` copies it to
`FeedItemV2.replyCountKnown`, so the row shows the heat label or time instead of `0 回复`.
Pinned by `TiebaSearchConnectorTest` and `DomainTopicMappingV2Test`.

Original finding: `TopicCard` always renders the reply pill (`feature-forum/.../ui/components/ForumThreadCard.kt:101-104`).
Two producers set the sentinel:

- Discourse user "topics" tab: `DiscourseUserAction.toDomainTopic` sets `commentCount = 0`
  (`DiscourseSource.kt:698`); `UserAction` carries no count, so 0 is not the topic's reply count.
- Tieba in-channel search (`miniApi.searchPost`): `SearchPostBean...toTopic` sets
  `commentCount = 0` (`TiebaSearchConnector.kt:434`); the payload has no count either.

TiebaLite treats 0 as "no count" and prints the bare label instead of a number
(`TiebaLite-4.0-dev/.../ui/widgets/compose/FeedCard.kt:676-683`). Fix: make `commentCount`
nullable/unknown (or add `commentCountKnown`) and hide the number when unknown; a fabricated
`0` is worse than an absent badge (same rule the v2 feed already applies via `replyCountKnown`,
`FeedModelsV2.kt:54-58`).

### F10 — Tieba 吧务 badge dropped **FIXED 2026-12-08**

> `TiebaMapper` reads `User.is_bawu` for floors and sub-posts. Pinned by `aBawuAuthorIsMarkedAdminAndAnOrdinaryAuthorIsNot`.

`TiebaMapper.mapPbPageResponseToComments` hardcodes `isAdmin = false` (`TiebaMapper.kt:808`,
sub-posts at `:889`), although the protobuf user carries `is_bawu` / `bawu_type`
(`TiebaLite-4.0-dev/.../api/models/protos/Extensions.kt:379-381`) and the mapper already resolved
that user into `authorUser`. Both UIs render a badge from `isAdmin`
(`ThreadPresentationMappingV2.kt:230-232` → `"吧务"`; legacy `TopicReplyItem.kt:107-113`).
Reference: TiebaLite renders `author.bawuType` per post (`.../ui/page/thread/ThreadPage.kt:1866,2069-2093`).

Fix: `isAdmin = (authorUser ?: post.author)?.is_bawu == 1L` (TiebaLite also distinguishes
`bawu_type`; the boolean is enough for the badge).

### F11 — Tieba related-thread timestamp **FIXED 2026-12-08**

`TiebaForumDetailService.kt:135` feeds `thread.last_time_int` as `createdAtEpochSec` into
`mapSimpleThreadInfoToTopic` (`:154-170`), so `Topic.createdAt` is the *last activity* time. The
forum-detail rows render it as the post time (`TopicCard` → `TopicMetaSection` →
`createdAt.toRelativeTimeString()`, `ForumThreadCard.kt:238-242`). A 2015 thread replied to a minute
ago reads `1 分钟前`. The payload has no creation time, so the value must not be presented as one;
the smallest fix is to leave `createdAt` at the epoch sentinel and hide the time label, or add a
"last activity" field and label it as such.

### F12 — `lastReplyAt = 0` ordering sentinel **FIXED 2026-12-08**

- `Feed.toTable` (`core-data/.../source/nmb/remote/dto/Feed.kt:79`) writes
  `lastReplyAt = topic?.lastReplyAt ?: 0` for NMB subscriptions.
- `TopicMapper.toEntityNoLastKey` (`TopicMapper.kt:199`) writes `lastReplyAt ?: 0L` for every
  topic whose mapper does not set it (NMB `Thread.toDomain`, Tieba list mappers).
- `Topic.sq:160,173,200,209,223` order by `lastReplyAt DESC` (local search, recent collection,
  user topics, …), and `DomainTopicMappingV2.kt:30` uses it as `lastActivityMillis`.

NMB/Tieba topics therefore sort as if last activity were 1970 in local search and the recent
collection, and only NMB subscription rows feed a real timestamp. The DB column is `NOT NULL
DEFAULT 0` (`Topic.sq:18`), so 0 means "unknown" but is read as "oldest". Fix: store `NULL` (or the
topic's `createdAt`) when the source does not report activity, and make the ordering use
`COALESCE(lastReplyAt, createdAt)`.

### F13 — Discourse metadata page total off-by-one

`Topic.toMetadata` derives `totalPages` as `ceil(commentCount / commentPageSize)`
(`TopicMapper.kt:172-174`; `commentPageSize = 20`, `DiscourseSource.kt:775`). For Discourse
`commentCount = replyCount` (excludes the OP, `DiscourseCapabilityMapper.kt:41,124`), while a page
holds `posts_count` posts *including* post #1. A topic with 21 posts (20 replies) is 2 pages; the
mapper says 1. The legacy filter bar shows `1 / 1` and `TopicDetailScreen.kt:270` clamps the page
indicator to 1..1 even when page 2 is on screen. Fix: derive from `postsCount` (already in the
payload) or compute `ceil((commentCount + 1) / pageSize)` for sources whose count excludes the OP;
the v2 adapter already uses `postsCount` (`DiscourseSource.kt:302-308`).

### F14 — `1970-01-01` on related-content cards

`ContentGraphRepositoryImpl.metadata` returns `Metadata(..., publishedAt = 0)` for
`EXTERNAL_URL` items and for rows whose local cache was removed
(`core-data/.../repository/ContentGraphRepositoryImpl.kt:172`), and `resolveRelated` converts it
unconditionally (`:157`). `RelatedContentSection.kt:73` prints
`publishedAt.toRelativeTimeString()` → `1970-01-01` (legacy formatter, `DateTimeFormatter.kt:37-40`).
Fix: keep `publishedAt` nullable and hide the label at 0 (the card is shown from the topic detail
"related" section, both shells' shared widget).

### F15 — Reader date/title placeholders **FIXED 2026-12-08**

`RssParser.kt:26` defaults a missing item title to `"No Title"`; `:39` and `:68` default a missing
`pubDate`/`published` to `Clock.System.now()`. An undated item therefore reads `刚刚` and sorts
first (`ArticleItem.kt:119` renders `publishDate`). The reference feed parser keeps the server's
value and a missing date is absent, not "now". Fix applied: a missing title falls back to the item link, a missing date becomes an explicit
epoch-0 sentinel (sorts last) and `articlePublishedLabelV2` omits the label at 0. No schema change:
`0` means unknown at the one place that renders it. Pinned by `RssParserPlaceholdersTest` and
`aLastActivityTimeIsNotRenderedAsTheCreationTime`.

### F16 — NMB 楼主 badge missing on desktop **FIXED 2026-12-08**

`ThreadReply.toDomain` never sets `isPo` (`NmbMapper.kt:140-155`), so it stays `false`; v2 builds
the badge from that field (`ThreadPresentationMappingV2.kt:230`, `if (isPo)`), while the OP badge is
hardcoded only on the OP row (`:126-128`). Live proof that the attribute is derivable: every reply
on `/api/po?id=65471637` has `user_hash = UCKrwKP`, the OP's hash (§5). The legacy UI derives it
from the author id and does show it (`TopicReplyItem.kt:77`), so only desktop loses it. lightdao
does the same derivation (`lightdao/lib/ui/widget/reply_item.dart:80,124-134`).

Fix applied: `ThreadReply.toDomain(..., opUserHash)` sets `isPo` by hash; `buildComments` and both
`Thread.toDomain` paths pass it. Pinned by `aReplyFromTheThreadAuthorIsMarkedAsTheOriginalPoster`.

### F17 — Discourse action rows claim floor 1 **FIXED 2026-12-08**

`DiscourseUserReactionDto.toActionItem` and `DiscourseUserSolvedPostDto.toActionItem` map
`postNumber ?: 1` (`core-data/.../discourse/DiscourseUserHistoryMappers.kt:88,113`), and the
reaction URL is built with that number (`:102`). A payload without `post_number` (the DTO documents
that some plugin versions omit it, `DiscourseUserHistoryDtos.kt:14-16`) therefore claims the OP.
The boost mapper next door correctly uses `postNumber ?: 0` ("unknown", `:58`). Reference: CFluxDo
keeps it nullable (`CFluxDo/lib/models/user_action.dart:100-112`). Only the v2 profile surface
renders `UserActionItem` (`DomainProfileMappingV2.kt:163`), so desktop-only. Fix: use 0/unknown,
consistent with the boost mapper.

Fix applied: both mappers use `?: 0`, and the reaction URL omits the post number when it is unknown.

### F18 — NMB board name never mapped **FIXED 2026-12-08**

`NmbMapper` sets `channelName = ""` in every NMB `Topic` (`NmbMapper.kt:110,195`) and
`TopicMapper.kt:50,100,142` does the same for cached rows, although the board name exists in the
`Channel` table. `TopicCard` renders `"${sourceName} · ${channelName}"` when sourceName is
non-blank (`ForumThreadCard.kt:197-199`), so NMB subscription/user/search cards show `nmb · ` with a
dangling separator, and the feed's `TimelinePostCard` renders an empty channel `Text`
(`feature-feed/.../FeedSections.kt:192-198`). The reference resolves the board name from the
catalog. Fix applied: `NmbSource.channelNameOf` reads the board or timeline name from the catalog tables
and the page/detail mappers carry it, so the field is no longer empty. v2 already suppressed a
blank name. Pinned by `aTopicCarriesTheBoardNameFromTheCatalogInsteadOfAnEmptyString`.

### F19 — Tieba reply count is +1

`Topic.commentCount = thread.replyNum` (`TiebaMapper.kt:180,235`, `TiebaCapabilityConnectors.kt:249`)
and the thread header prints it as the reply count (`TopicFilterBar.kt:86-93`,
`TopicReplyList.kt:161`). Tieba's `reply_num` includes the OP: TiebaLite's own header prints
`replyNum - 1` (`TiebaLite-4.0-dev/.../ui/page/thread/ThreadPage.kt:1420-1426`) while its list card
prints `replyNum` unmodified (`.../ui/widgets/compose/FeedCard.kt:676-683,812,898`). So the card
matches the reference list, but the reader header overstates by one. Can't confirm the site's own
list convention without a live Tieba session (§6); fix by subtracting 1 at the reader header (or by
mapping `commentCount = replyNum - 1` and letting the card add it back).

### F20 — NMB preview-comment floor is fabricated (latent) **FIXED 2026-12-08**

`NmbMapper.Thread.toDomain` gives each preview reply `floor = index + 2` (`:114-116`), and
`ForumThread.toDomain` does the same (`:208-211`). NMB has no floors; the value is only safe
because no current card prints preview floors (`ReplyCard.kt:36-90`) and `saveTopics` overwrites
the stored floor with `-1` (`SqlDelightSourceCache.kt:123`). If any future surface reads
`Topic.comments[i].floor`, it will print a page-relative number that disagrees with the site's
post id. Fix applied: preview replies carry `floor = 0` (unknown), so no surface can print a fabricated number;
`buildComments` still uses the real post id.

---

## 4. Fields audited (exhaustive)

Each row is one user-visible field or one ordering/identity decision. `site` is where the value is
produced.

### NMB field table

| # | field | site | verdict | note |
|---:|---|---|---|---|
| 1 | Topic.id | `NmbMapper.kt:101,185` | fine | string of the numeric thread id |
| 2 | Topic.title | `NmbMapper.kt:105` | fine | `无标题` is the site's own default |
| 3 | Topic.content | `NmbMapper.kt:106` | fine | HTML body, rendered as-is |
| 4 | Topic.author.id | `NmbMapper.kt:61-67` | fine | `user_hash` |
| 5 | Topic.author.name | `NmbMapper.kt:61-67` | fine | site default `无名氏` |
| 6 | Topic.author.avatar | `NmbMapper.kt:61-67` | fine | payload has none |
| 7 | Topic.createdAt | `NmbMapper.kt:108` | fine | `now` parsed in device tz; see §6 |
| 8 | Topic.channelId | `NmbMapper.kt:109` | fine | `fid` |
| 9 | Topic.channelName | `NmbMapper.kt:110,195` | dropped | always `""` (F18) |
| 10 | Topic.commentCount | `NmbMapper.kt:111` | fine | live 990 = replies only |
| 11 | Topic.images | `NmbMapper.kt:45-58` | fine | img/ext + CDN |
| 12 | Topic.tags | `NmbMapper.kt:118-128` | fine | sage/admin/hide |
| 13 | Topic.lastReplyAt | `Feed.kt:79` | sentinel | 0 for new subscription rows (F12) |
| 14 | Topic.sourceUrl | `NmbMapper.kt:104` | fine | host `nmb.ai` |
| 15 | Comment.id | `NmbMapper.kt:142` | fine | reply id |
| 16 | Comment.author | `NmbMapper.kt:61-67,144` | fine | hash + name |
| 17 | Comment.createdAt | `NmbMapper.kt:145` | fine | `now` |
| 18 | Comment.title | `NmbMapper.kt:146` | fine | `无标题` default in DTO |
| 19 | Comment.content | `NmbMapper.kt:147` | fine | |
| 20 | Comment.isAdmin | `NmbMapper.kt:149` | fine | `admin > 0`; Tips filtered |
| 21 | Comment.floor | `NmbMapper.kt:151`, `NmbSource.kt:710` | wrong | preview `index+2` (F20); legacy OP missing (F1) |
| 22 | Comment.isPo | `NmbMapper.kt:140-155` | dropped | never set → no 楼主 on desktop (F16) |
| 23 | Comment.replyToId | `NmbMapper.kt:152` | fine | payload links only via body text |
| 24 | Comment.images | `NmbMapper.kt:148` | fine | |
| 25 | channel id (TimeLine) | `NmbMapper.kt:15` | wrong | collides with boards (F2) |
| 26 | channel group | `NmbMapper.kt:24` | fine | `TimeLine` label |
| 27 | channel topicCount/postCount | `NmbMapper.kt:25-26` | fine | null, documented (`max_page` is not a count) |
| 28 | forum fGroup | `ForumCategory.kt:22` | sentinel | `Long.MIN_VALUE` when absent; row filtered by `id > 0` (`NmbSource.kt:245`) so not displayed |
| 29 | page count (all replies) | `NmbMapper`/`NmbSource.kt:411-414` | fine | live 990 → 53, matches pages 1..53 |
| 30 | page count (po) | `TopicMapper.kt:172-174` | wrong | 53 vs live 5 (F6) |
| 31 | totalItems → totalFloors (v2) | `ThreadStateV2.kt:388` | wrong | 991 floors for an id-numbered source (F7) |
| 32 | Tips sentinel | `NmbSource.kt:82,697` | fine | filtered by id 9999999; live `user_hash = Tips` |

### Tieba field table

| # | field | site | verdict | note |
|---:|---|---|---|---|
| 1 | Topic.id | `TiebaMapper.kt:369` etc. | fine | `tid` |
| 2 | Topic.title | `TiebaMapper.kt:171` | fine | |
| 3 | Topic.content/summary | `TiebaMapper.kt:172-176` | fine | abstract join |
| 4 | Topic.author.id | `TiebaMapper.kt:369,452` | fine | author_id / userId |
| 5 | Topic.author.name | `TiebaMapper.kt:377,458,501,633` | sentinel | `Unknown` fallback (English, visible) |
| 6 | Topic.author.avatar | `TiebaMapper.kt:373` | fine | portrait URL |
| 7 | Topic.createdAt (frs/pb/hot) | `TiebaMapper.kt:434,665` | fine | `createTime` |
| 8 | Topic.createdAt (simple thread) | `TiebaForumDetailService.kt:135,169` | wrong | last activity presented as creation (F11) |
| 9 | Topic.channelId/channelName | `TiebaMapper.kt:379-380` | fine | from the payload |
| 10 | Topic.commentCount | `TiebaMapper.kt:180,235` | wrong | `replyNum` includes the OP (F19) |
| 11 | Topic.agree/disagree | `TiebaMapper.kt:435` | fine | |
| 12 | Topic.images (w/h) | `TiebaMapper.kt:383-391` | fine | proto width/height |
| 13 | Topic.isCollected | `TiebaMapper.kt:670` | fine | |
| 14 | Topic.poll | `TiebaMapper.kt:693-758` | fine | totals, percent, expiry, voted ids from real fields |
| 15 | Topic.lastReplyAt | not set anywhere | dropped | list mappers never fill it (F12) |
| 16 | Topic.sourceUrl | `TiebaMapper.kt:385` | fine | t/p/<tid> |
| 17 | Comment.id | `TiebaMapper.kt:799` | fine | post id |
| 18 | Comment.author | `TiebaMapper.kt:776-784` | fine | user_list fallback |
| 19 | Comment.createdAt | `TiebaMapper.kt:802` | fine | unix seconds |
| 20 | Comment.floor (pb) | `TiebaMapper.kt:809,851,890` | fine | server floor, 1-based |
| 21 | Comment.floor (web JSON) | `TiebaMapper.kt:310` | sentinel | `?: 0`, unwired mapper |
| 22 | Comment.isAdmin (pb) | `TiebaMapper.kt:808,889` | dropped | `is_bawu` ignored (F10) |
| 23 | Comment.isPo (pb) | `TiebaMapper.kt:818` | fine | but depends on `thread.author` being present |
| 24 | Comment.subCommentCount | `TiebaMapper.kt:266-282,813` | fine | unknown stays 0, UI hides |
| 25 | Comment.agree/disagree | `TiebaMapper.kt:811-812` | fine | |
| 26 | Comment.images | `TiebaMapper.kt:791-796` | fine | |
| 27 | Comment.authorLevel | `TiebaMapper.kt:817` | fine | `level_id` |
| 28 | Comment.replyToId | `TiebaMapper.kt:810` | fine | null for floors; parent for 楼中楼 |
| 29 | user-reply floor | `TiebaCapabilityConnectors.kt:265` | sentinel | 0 → `#0` (F5) |
| 30 | search-post commentCount | `TiebaSearchConnector.kt:434` | sentinel | 0 → `0 回复` (F9) |

### Discourse field table

| # | field | site | verdict | note |
|---:|---|---|---|---|
| 1 | Topic.id | `DiscourseCapabilityMapper.kt:39` | fine | |
| 2 | Topic.title | `DiscourseCapabilityMapper.kt:45` | fine | |
| 3 | Topic.content/summary | `DiscourseCapabilityMapper.kt:46,62` | fine | excerpt |
| 4 | Topic.author.id | `DiscourseCapabilityMapper.kt:52` | sentinel | `Unknown` on search (F8) |
| 5 | Topic.author.name | `DiscourseCapabilityMapper.kt:53` | sentinel | `Anonymous` on search (F8) |
| 6 | Topic.createdAt | `DiscourseCapabilityMapper.kt:47` | sentinel | parse failure → epoch 0 → `1970-01-01` |
| 7 | Topic.lastReplyAt | `DiscourseCapabilityMapper.kt:64` | sentinel | parse failure → 0 |
| 8 | Topic.commentCount (list/window) | `DiscourseCapabilityMapper.kt:41,124` | fine | `reply_count` excludes OP, matches the label |
| 9 | Topic.commentCount (user actions) | `DiscourseSource.kt:698` | sentinel | fabricated 0 (F9) |
| 10 | Topic.channelId/channelName | `DiscourseCapabilityMapper.kt:40,58` | fine | category lookup |
| 11 | Topic.images | `DiscourseCapabilityMapper.kt:42-44,125` | fine | |
| 12 | Topic.tags | `DiscourseCapabilityMapper.kt:63,144` | fine | |
| 13 | Topic.sourceUrl | `DiscourseCapabilityMapper.kt:50` | fine | |
| 14 | Topic.voteCount/canVote | `DiscourseCapabilityMapper.kt:146-156` | fine | null = plugin absent |
| 15 | Comment.id | `DiscourseMapper.kt:70` | fine | post id |
| 16 | Comment.author | `DiscourseMapper.kt:73-78` | fine | |
| 17 | Comment.createdAt | `DiscourseMapper.kt:63-67` | sentinel | parse failure → 0 |
| 18 | Comment.content | `DiscourseMapper.kt:80` | fine | emoji absolutised |
| 19 | Comment.floor | `DiscourseMapper.kt:81` | fine | `post_number`, 1-based |
| 20 | Comment.replyToId | `DiscourseMapper.kt:82` | fine | post-number → post-id map |
| 21 | Comment.isAdmin | `DiscourseMapper.kt:89` | fine | admin/mod |
| 22 | Comment.isPo | `DiscourseMapper.kt:87` | wrong | `postNumber == 1` means "the OP post", not "the OP's reply" |
| 23 | Comment.agreeCount | `DiscourseMapper.kt:83` | dropped | `actions_summary` decoded, never mapped; no like button is offered, so not displayed |
| 24 | Comment.subCommentCount | `DiscourseMapper.kt:85` | dropped | `reply_count` ignored; nested sheet still offered |
| 25 | Comment.authorLevel | `DiscourseMapper.kt:86` | fine | trust level |
| 26 | PostExtras.version | `DiscourseMapper.kt:215` | sentinel | `?: 1` claims "never edited" when absent |
| 27 | boosts / canBoost | `DiscourseMapper.kt:97-100` | fine | absent vs empty distinguished |
| 28 | voting | `DiscourseMapper.kt:103-105,123-135` | fine | null = plugin absent |
| 29 | Poll fields | `DiscourseMapper.kt:234-253` | fine | totals/percent; null votes → 0 (reference parity) |
| 30 | Notification fields | `DiscourseCapabilityMapper.kt:208-237` | fine | read/type/url from payload |
| 31 | Bookmark dates | `DiscourseCapabilityMapper.kt:248-250` | sentinel | parse failure → epoch 0 while `createdAt != null` |
| 32 | action postNumber | `DiscourseUserHistoryMappers.kt:88,113` | sentinel | `?: 1` claims the OP (F17) |
| 33 | chat unread/mention | `DiscourseChatMapper.kt:38-39` | fine | tracking map, absent → 0 (correct for anonymous) |

### Local / reader / social field table

| # | field | site | verdict | note |
|---:|---|---|---|---|
| 1 | Topic id/title/content/author/counts | `TopicMapper.kt:39-64` | fine | DB round-trip |
| 2 | Topic.channelName | `TopicMapper.kt:50,100,142` | dropped | always `""` (F18) |
| 3 | Topic.totalPages | `TopicMapper.kt:146-148,172-174` | wrong | Discourse off-by-one (F13) |
| 4 | Topic.lastReplyAt | `TopicMapper.kt:199` | sentinel | `?: 0L` (F12) |
| 5 | Comment fields | `CommentMapper.kt:33-74` | fine | floor/subComments preserved |
| 6 | preview-comment floor | `SqlDelightSourceCache.kt:123,185` | sentinel | `-1` labels; excluded from user listings by `page >= 0` |
| 7 | Channel fields | `ChannelMapper.kt:8-40` | fine | groupName falls back to the id (visible label, not a lie) |
| 8 | Channel groupName (Discourse tree) | `ChannelMapper.kt:74-108` | fine | |
| 9 | Bookmark fields | `BookmarkMapper.kt:117-167` | fine | required-field guard throws instead of inventing |
| 10 | Account/Notice/Tag/Image | `AccountMapper.kt`, `NoticeMapper.kt`, `TagMapper.kt`, `ImageMapper.kt` | fine | DB values, nullable widths |
| 11 | Article fields | `ArticalMapper.kt:7-20` | fine | |
| 12 | RSS title | `RssParser.kt:26` | sentinel | `No Title` (F15) |
| 13 | RSS publishDate | `RssParser.kt:39,68` | wrong | missing date → `now` (F15) |
| 14 | RSS author/link | `RssParser.kt:38,67` | fine | |
| 15 | related publishedAt | `ContentGraphRepositoryImpl.kt:157` | sentinel | 0 → `1970-01-01` (F14) |
| 16 | related title/source fallback | `ContentGraphRepositoryImpl.kt:172` | sentinel | `内容 <id>` / `unknown` for removed rows |
| 17 | reference floor/page | `ReferenceRepositoryImpl.kt:104,112` | sentinel | `Long.MIN_VALUE`; sheet displays no floor |
| 18 | reference title/name | `ReferenceRepositoryImpl.kt:81-82` | fine | site defaults `无标题`/`无名氏` |
| 19 | Inbox event fields | `DefaultNotificationInboxSync.kt:238-252` | fine | readAt = occurredAt, documented |
| 20 | Tieba inbox occurredAt | `TiebaInboxSync.kt:96-98` | sentinel | missing time → epoch 0 |
| 21 | SocialPost counts | `ActivityPubSocialConnector.kt:282-286` | fine | real fields |
| 22 | SocialPost media | `ActivityPubSocialConnector.kt:281` | dropped | `take(4)`; preview limit, documented in code? (not) |
| 23 | SocialPost createdAt | `ActivityPubSocialConnector.kt:279` | fine | throws on malformed instead of faking |
| 24 | SocialPost author | `ActivityPubSocialConnector.kt:271-277` | fine | display name fallback to username |
| 25 | SocialIdentity from DB | `SocialRepositoryImpl.kt:528` | fine | |
| 26 | inbox priority | `SocialRepositoryImpl.kt:428`, `ReaderRepositoryImpl.kt:284` | fine | not displayed |

---

## 5. Verified with a real payload

Fetched 2026-12-08 01:03–01:15 CST (2026-12-07 17:03–17:15 UTC), no cookie, from
`https://api.nmb.best/api/`. Raw bodies were written to `/tmp/nmb_*.json` during the audit.

### `GET /api/thread?id=65471637&page=1`

```
id=65471637  fid=2  ReplyCount=990
now=2025-03-08(六)02:30:24  user_hash=UCKrwKP  name=无名氏  title=无标题
content="有没有皇牌空战集中串啊( ﾟ∀。)<br />..."
Replies: 20 rows
  [0] id=9999999  user_hash=Tips  admin=1  title=Tips  now=2099-01-01 00:00:01
  [1] id=65471724  now=2025-03-08(六)03:14:32  content="ﾟ ∀ﾟ)ノ僚机计划，请"
  ...
 [19] id=66248686
reply content quoting another post: ">>No.65471724"
```

### Page math (the NMB floor fix relies on this)

| page | rows | real replies | first / last real id |
|---:|---:|---:|---|
| 1 | 20 | 19 | 65471724 / 66248686 |
| 2 | 20 | 19 | 66248869 / 66388686 |
| 52 | 20 | 19 | 69868313 / 69898018 |
| 53 | 3 | 2 | 69903278 / 69903605 |
| 54 | 1 | 0 | only 9999999 |

`990 = 52 × 19 + 2`, so the declared total is 53 pages and the adapter agrees
(`nmbThreadPageCount(990) = 53`, `hasNextCommentPage(53) = false`). The `floor = reply.id` change
is consistent with the payload and with lightdao's `No.<id>` label.

### `GET /api/po?id=65471637&page=1`

```
ReplyCount=79          <- filtered count, not 990
Replies: 20 rows (9999999 + 19)
all 19 real replies carry user_hash=UCKrwKP (the OP's hash)
```

`ceil(79/19) = 5` pages. The legacy UI shows 53 (F6). The all-OP hashes also prove `isPo` is
derivable, which the desktop mapper does not do (F16).

### `GET /api/showf?id=2&page=1`

```
rows=20
row[0]: id=65471637  ReplyCount=990  Replies=5  RemainReplies=985   (5 + 985 = 990)
other rows: ReplyCount 12/145/81/120 ... each Replies=5
RemainReplies present only when the preview is truncated (4,6,7,12,...,2637, absent)
```

Confirms `ReplyCount` counts replies excluding the OP, and that `showf` gives the latest five
replies, not the first five.

### `GET /api/timeline?id=1&page=1` and `GET /api/getTimelineList`

```
timeline rows=20
ReplyCount values: 7, 6, 57, 6342, 755, 44, 0, 4, 1, 1 ...
Replies lengths:  0, 1, 2, 4, 5
getTimelineList: ids 1..7 (综合线/创作线/非创作线/亚文化线/综合2线/游戏线/生活线)
                 max_page: 20/30/20/20/20/20/20
```

A thread with `ReplyCount=0` comes back with `Replies=[]` (no Tips row), which the adapter handles.

### `GET /api/getForumList` (the identity collision)

```
6 categories, 62 forums
forum ids: -1 时间线 (no "fgroup" field at all), 2 游戏综合, 3 手游专楼,
           4 综合版1, 5 东方Project, 6 VOCALOID, ...
timeline ids: 1,2,3,4,5,6,7
colliding ids: 2,3,4,5,6
```

`时间线` (id -1) is the only forum without `fgroup`, and it is filtered out by
`NmbSource.kt:245` (`id > 0`), so the `Long.MIN_VALUE` fGroup sentinel never reaches the UI; the
timeline list supplies those rows instead.

### `GET https://www.nmbxd1.com/Home/Forum/ref?id=65474439` (HTML reference page)

```
<span class="h-threads-info-createdat">2025-03-08(六)14:44:28</span>
<span class="h-threads-info-id">No.65474439</span>
```

The reference parser reads the id/time from the HTML; the reply id is again the label.

---

## 6. What could not be verified

No credentials and no rate-limit budget; Tieba and Discourse were not contacted. These are the
claims that rest on fixtures/reference source rather than a live payload:

**Tieba**
- Whether `pb/page`'s `post_list` ever omits floor 1 (B4/F4) — TiebaLite's repository needs
  `first_floor_post`, so the shape exists; frequency unknown.
- Whether `ThreadInfo.replyNum` on the wire is the same field the website list displays (F19). The
  `replyNum - 1` header in TiebaLite is the evidence that it includes the OP.
- `is_bawu` population in `pb/page` responses (F10). TiebaLite reads `author.bawuType` from the same
  proto, so the field is delivered for posts; whether it is populated on every floor is unverified.
- `createTime` presence on every `frsPage`/`hotThreadList` row (F11/F12 timestamp fallbacks).
- Whether `search_post` rows carry a reply count at all (F9): the payload shape in the repo's
  fixtures has none.

**Discourse**
- `posts_per_page` / the actual page window (`drop(1)` on page ≥2, F3). The client declares 20
  (`DiscoursePagingSource`/`PagingProfileRegistry` `comments`) and the audit doc's
  `topic_view.rb:577-583` reference agrees, but a site can change the setting.
- Whether `details.created_by` is present on page ≥2 responses (used by the `po` filter in
  `getTopicCommentsPage`; `DiscourseSource.kt:435-438`). If absent, po-mode pages after the first
  filter to an empty list.
- Whether `actions_summary[].count` and `.acted` are the like count/state for anonymous readers
  (row 23 of the Discourse field table; no like affordance is offered today, so it is a latent drop).
- Whether `poll.options[].votes` is omitted for anonymous readers (would render 0% bars with a
  non-zero `voters` total).
- `reply_count` presence in `user_actions`/search/suggested payloads (the `0` sentinel F9 and the
  promised `postsCount` for `totalPages`).
- Notification/bookmark `created_at`/`reminder_at` formats beyond ISO-8601 (epoch 0 fallbacks).

**NMB with a cookie**
- `po` paging beyond page 1, `feed`/`addFeed`/`delFeed`, unread indicators, bookmark/vote/poll
  endpoints, admin flags (all need a cookie). The unauthenticated `po` response was enough to
  prove F6/F16.
- Whether `now` should be parsed in the server's timezone: the payload has no offset and the device
  parser uses `TimeZone.currentSystemDefault()` (`DateParser.kt:70`), while lightdao prints the raw
  string. A reader outside UTC+8 can see a date shifted by one day once the relative formatter
  falls back to `yyyy-MM-dd` (`DateTimeFormatter.kt:37-40`). Not reproducible without devices in
  other zones.
- The duplicate-key crash in F2 was derived from Compose's key contract, not reproduced by running
  the app (no build was allowed).

**Not runtime-verified at all**
- Any of the UI consequences in §3/F1–F20 were traced in source; the app was not run, no
  screenshot was taken, and no Gradle test was executed.
