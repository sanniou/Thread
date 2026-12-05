# API usage audit — consolidated result (Thread vs. three reference clients)

Three read-only audits, one per source family, each comparing **how** Thread calls every
production endpoint against how the reference client calls the same endpoint: method, path,
query/body/part names, page base and page size, headers/auth, and required-vs-optional response
fields. Feature gaps are out of scope; only request-shape divergence that changes behaviour counts.

| Source | Report | Reference | Endpoints checked | Verdicts |
|---|---|---|---|---|
| NMB | `api-audit-nmb.md` | `lightdao` | 15 live + 1 missing | 1 critical, 4 high, 4 medium |
| Tieba | `api-audit-tieba.md` | `TiebaLite-4.0-dev` | 38 bindings (protobuf 12, JSON 8, NewTieba 3, mini 10, hybrid 4, web 1) | 2 high, 8 medium, 5 low |
| Discourse | `api-audit-discourse.md` | `CFluxDo` | 97 `DiscourseApi` methods, connector-reachable subset | 2 high, 4 medium, 8 low |

## Why these were invisible to the test suite

Every one of the defects below sits at a seam a test replaced with a fake:

- **NMB multipart**: `NmbPostingConnectorTest` asserts on the fake API's captured `List<PartData>`,
  never on the serialized body. Ktorfit turned that list into a single empty-name text field, which
  no fake can observe.
- **NMB paging**: `NmbPagingAdapterTest` fixtures end a thread with `Replies: []`, not the real
  tips-only terminal page `[{id: 9999999}]`.
- **Tieba concern cursor**: the fake returns a fixed page list, so an opaque `pageTag` reused as a
  page number looks identical to a working cursor.
- **Tieba `pbFloor` has-more**: the UI heuristic `size >= 10` was only ever exercised with full
  pages from a fake.
- **Discourse notifications**: the contract test asserts the `page=` parameter Thread sends, not
  what the server reads (`offset`).
- **Discourse `POST /posts.json`**: the posting test drives a fake transport, so the field set never
  leaves the process.

Rule that follows: a contract test must assert on the **serialized request** (MockEngine body/path/
query), and an adapter test must feed the **real server terminal shape**, not a convenient one.

## Fix order across all three sources

Ordered by user-visible impact, not by severity label.

1. **NMB posting is text-only** — `@Part("") List<PartData>` → empty-name text field; images,
   title, name and watermark never reach the server. Fix: `@Body MultiPartFormDataContent`.
2. **NMB post success is never verified** — any 200 without `<p class="error">` reads as success,
   including proxy/login/502 pages; `getLastPost` is declared and never called.
3. **Tieba `forumRecommend` sends an all-zero request** — followed-forum channel list can render
   empty.
4. **Tieba concern feed reuses an opaque `pageTag` as a page number** — page 2+ can never advance.
5. **Tieba `forumRuleDetail` omits `common` and runs on the V11 client** — 吧规 page fails or
   reports login-required.
6. **Discourse `POST /posts.json` drops `reply_to_post_number`/`draft_key` and cannot decode
   `{action:"enqueued"}`** — floor replies post flat; moderated posts throw.
7. **Discourse notifications page by `page`, server reads `offset`** — page 2+ repeats page 1.
8. **NMB `addFeed`/`delFeed` accept any 200** — `该串不存在` is stored as a subscription.
9. **NMB comment `hasMore` ignores the tips-only terminal page** — load-more never terminates.
10. **NMB `timeline` ignores `max_page`** — server repeats the last page forever.
11. **Tieba `pbPage`/`pbFloor` miss `forum_id`/`spid`/`source_type`/`floor_sort_type`, and
    `pbFloor` fakes `hasMore` from list length** — sub-post pagination and forum-scoped payloads.
12. **Discourse feed plumbing drops `period`/`tags`/`categorySlug`** — category reads lose
    `l/{filter}` and collapse to the default view.
13. **Tieba trend constants** (`page_thread_count`, `tabCode`, `call_from`) and **search codes**
    (`st`, `tt`), **inbox `pn` base**.
14. **NMB page-count math** lacks `max(1, ceil(n/19))`; **blank `feed` body** becomes an error;
    DTOs require fields the server omits; `String` responses are blindly quote-stripped.
15. **Discourse `dismiss` endpoints cannot succeed** (latent, unreachable) and
    **`GET /bookmarks.json` has no server route** (dead on both sides).

## Accepted divergences (do not "fix" blindly)

- **Tieba `rn = 30`, `pn` zero-based**: matches the web floor layout; the reference's `rn = 15`
  would change every floor→page conversion. Documented in `docs/architecture/paging-contract.md`.
- **Tieba raw (unencoded) `kw`**: the reference percent-encodes it; Thread's field evidence shows
  raw works. Recorded as UNVERIFIED in `api-audit-tieba.md` §6.
- **NMB post host `www.nmbxd1.com`**: the reference posts to `www.nmbxd.com`; both appear in the
  CDN list and the official doc names `nmbxd1`.
- **Discourse `topics/timings`**: Thread keeps read state locally by design.

## Verification protocol for these fixes

1. Contract tests assert the serialized request through `MockEngine` (path, query, part names,
   body fields) — never a fake's captured arguments.
2. Adapter tests use the real terminal payload shape (tips-only page, `data.page`, `enqueued`).
3. A repository test proves the local DB is untouched when the server rejects the write.
4. Every fix lands with the test that would have caught it, in the same commit.

## Status of the 15 fixes

| # | Item | State | Regression test |
|---|---|---|---|
| 1 | NMB posting multipart | fixed — `postThread`/`postReply` take `@Body MultiPartFormDataContent`; `buildPartList` deleted | `NmbPostingContractTest.postThreadSendsEveryFieldUnderItsOwnNameAndTheImageWithAFilename` (asserts the serialized body: named parts, `filename="a.png"`, zero unnamed parts) |
| 2 | NMB post success verification | fixed — `.success` marker required, `getLastPost` fills the new id, its failure never fails a sent post | `NmbPostingConnectorTest` (12 cases) |
| 3 | Tieba `forumRecommend` all-zero | fixed — like/recommend sort + topic flags | `TiebaRequestShapeContractTest.fetchChannelsSendsLikeForumRecommendSortAndTopicFlags` |
| 4 | Tieba concern `pageTag` as page | fixed — opaque `(pageTag, requestUnix)` cursor, refresh vs. replay, malformed cursor restarts | `concernFeedRefreshesWithEmptyCursorThenReplaysTheReturnedPageTag`, `aMalformedConcernCursorRestartsFromRefreshInsteadOfGuessingAPage` |
| 5 | Tieba `forumRuleDetail` | fixed — `common` present, runs on V12 | `forumRuleDetailRunsOnV12WithCommonRequest` |
| 6 | Discourse `POST /posts.json` | fixed — `reply_to_post_number` + `draft_key`, `{action:"enqueued"}` decodes as pending moderation | `createPostSendsTheReplyFloorAndTheDraftKey`, `anEnqueuedPostDecodesAsPendingModeration` |
| 7 | Discourse notifications `offset` | fixed — `offset = page * limit`, next page from the server's load-more flag | `notificationsPageByOffsetAndReadTheServerLoadMoreFlag` |
| 8 | NMB `addFeed`/`delFeed` validation | fixed — only the server's success text writes/deletes; a rejected sync row keeps its flag | `SubscriptionRepositoryImplTest` (4 cases) |
| 9 | NMB comment `hasMore` | fixed — `nativePage * 19 < replyCount` from the same response, sentinel never counted | `aTipsOnlyTerminalPageEndsTheWalkInsteadOfLoopingForever` |
| 10 | NMB `timeline` `max_page` | fixed — clamped from the stored `TimeLine.maxPage`; `showf` detects a repeated page | `aTimelinePastItsMaxPageReturnsAnEmptyPageWithoutRequesting`, `aRepeatedShowfPageEndsTheWalkAndIsNotAppended` |
| 11 | Tieba `pbPage`/`pbFloor` fields + has-more | fixed — `forum_id`/`source_type`/`floor_sort_type`/`spid`, `hasMore` from `data.page` | `commentsPageSendsForumIdSourceTypeAndFloorSortType`, `subCommentsLastPageReportsNoMoreEvenWhenThePageIsFull` |
| 12 | Discourse feed `period`/`tags`/`categorySlug` | fixed — state + query + adapter path, slug from the cached channel tree | `queryCarriesPeriodTagsAndTheCategorySlug`, `theCategorySlugIsResolvedFromTheCachedChannelCatalog` |
| 13 | Tieba trend constants, search codes, inbox `pn` | fixed | `hotThreadListSendsAllTabCodeAndTabId`, `threadSearchSendsRelevanceSortAndOnlyThreadFilter`, `inboxSyncStartsAtPageZeroAndContinuesAtCurrentPlusOne` |
| 14 | NMB page count, blank `feed`, DTO defaults, quote stripping | fixed — one `nmbThreadPageCount` (`max(1, ceil(n/19))`), blank list body is an empty success, optional DTO fields, `unquoteJsonStringOrSelf` | `aTopicWithoutRepliesStillReportsOnePage`, `anEmptyFeedBodyIsAnEmptySuccessInsteadOfADeserializationError`, `SaniouResponseConverterStringTest` (7 cases) |
| 15 | Discourse dismiss shape, dead `GET /bookmarks.json` | fixed — `operation[type]=dismiss_posts`, `reset-new` flags, dead route removed | `dismissEndpointsSendTheServerOperationShape`, `bookmarksListTheUserScopeAndClampTheServerLimit` |

Verified after the fixes: full JVM suite 3290 tests green (composeApp 1603, core-data 550,
core-domain 240, core-network 55, core-ui 203, feature-forum 513, feature-reader 91,
feature-feed 35), desktop `--smoke-check` passing. No live server was reachable for any of the
three families, so every "the server really behaves this way" claim above rests on the reference
client source or the recorded probe in `api-probe-nmb-live.md`, not on a fresh response.
