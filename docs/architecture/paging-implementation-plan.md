# Paging + jump implementation plan

Companion to `paging-contract.md`. Contract first, adapters second, UI last.

Goal: every source keeps its native paging, but the presentation layer only
stores opaque `PageToken`s and never computes page numbers. Jumping is part of
the same contract: a source declares what it can resolve exactly, and the UI
never derives a page from a floor.

## Baseline truths

- Discourse channel/feed pages are zero-based (`DiscourseSource.kt:130-152`);
  Discourse search is one-based; Discourse topics use post-number windows.
- Tieba channel uses one-based `pn`; Tieba comments use zero-based `pn`, `rn=30`, and `total_page`
  (`TiebaSource.kt:128-140`, `:186-240`).
- NMB uses one-based pages, `commentPageSize=19`, and no reliable total
  (`NmbSource.kt:177-205`, `:369-412`).
- Social uses `max_id`/`min_id` over a local cache; Library/Inbox/Reader use
  local offset + count.
- UI page arithmetic currently lives in `FeedReducer.kt:242-251`,
  `ThreadReducer.kt:268-296` (and jump at `:351-362`), and
  `DomainFeedDependencies.kt:147/177/229`.

## Wave 1 — contract and conformance (no UI behavior change)

Deliverables:

1. `core-domain/.../paging/PagingContract.kt`:
   - `PageToken(value)`, `PagingKind`, `PageDirection`, `PageAnchor`,
     `PageRequest`, `Page<T>`, `PagingProfile`, `JumpTarget`, `JumpAccuracy`,
     `JumpRequest`, `JumpCapability`.
   - Pure validation: `PageRequest` requires a positive limit and a
     non-blank query fingerprint; `Page` defaults `hasMore` to `next != null`.
2. `core-data/.../paging/PageTokenCodec.kt`:
   - Encode/decode tokens as a JSON object carrying `source`, `surface`,
     `query`, `kind`, and source-private payload.
   - Validation is total: unknown version/shape/source/surface mismatch throws
     `InvalidPageToken`, which the surface converts to a reset-and-retry.
   - Query mismatch is `StalePageToken`; the surface restarts at `Start`.
3. `core-data/.../paging/PagingProfileRegistry.kt`:
   - Declared profiles for `feed`, `channel`, `comments`, `topic`, `search`,
     `social`, `local` per source family (Discourse, Tieba, NMB, ActivityPub,
     local DB). Include page base, page size, total support, backward support,
     stable-order support, and jump capability.
4. Tests:
   - Pure contract tests for anchors, limits, fingerprints, `Page` defaults.
   - Codec round-trip, version/shape rejection, source/surface mismatch,
     query mismatch, tampered payload.
   - Registry conformance tests asserting the profile contract: Tieba
     comments declare `NEAREST_PAGE` jump and total support; NMB comments
     declare no total and no post-number jump; Discourse topic declares
     `POST_NUMBER` exact jump; local surfaces declare `UNSUPPORTED` jump.

Exit criteria: `:core-domain:jvmTest` and `:core-data:jvmTest` green; no UI
type or state changed.

## Wave 2 — source adapters own the tokens

Deliverables:

1. Add default `Page`-returning methods to `Source` that delegate to the
   existing `PagedResult` methods and are the only place that knows a source's
   page base:
   - `getChannelTopicsPage(...): Result<Page<Topic>>`
   - `getTopicCommentsPage(...): Result<Page<Comment>>`
   - `getFeedPage(...): Result<Page<Topic>>`
   - `getSearchPage(...): Result<Page<Topic>>`
   - `jump(...): Result<Page<Comment>?>` for topic surfaces.
2. Sources keep their native calls but return normalized `Page<T>`:
   - Discourse maps zero/one-based pages inside the adapter, sets
     `previous`, `totalItems`/`totalPages`, `pageIndex`, and exact
     `POST_NUMBER` jump.
   - Tieba channel uses one-based `pn`; comments use zero-based `pn`; both report `total_page` as `totalPages`, and mark
     `NEAREST_PAGE` for floor jumps.
   - NMB uses one-based page, reports `hasMore` only when the source says so
     (full page is a fallback), and fails a page past the end rather than
     clamping.
   - Social maps connector `max_id` to a cursor token and cache offset to a
     local token; jump is unsupported.
   - Local DB surfaces add keyset `PageToken` helpers
     (`Library`, `Inbox`, `Reader`) with `totalItems`.
3. Tests:
   - Per-source conformance walks three pages and asserts no duplicate or
     skipped ids.
   - Exactly-full last page does not fabricate a next token.
   - Backward/reverse tokens do not cross into the forward stream.
   - Jump tests: Discourse exact post id; Tieba nearest page and the
     `poOnly` honest-missing case; NMB out-of-range empty-page failure.

Exit criteria: adapter tests green; UI still uses existing `PagedResult`
methods, so no behavior change on screens.

## Wave 3 — every surface stores tokens only

Deliverables:

1. `FeedState`/`FeedDependencies`/`FeedStore`: replace `page: Int`
   with `nextToken: PageToken?`, `previousToken`, `hasMore`,
   `totalItems`/`totalPages`. The
   reducer never increments a page.
2. `DomainFeedDependencies`: per-source paging, and a
   `FeedMergeCoordinator` for multi-source reads with per-source buffers,
   dedupe by `sourceId:itemId`, and `hasMore = any source has token or buffer`.
3. `SearchState`/`DomainSearchDependencies`: token-based pages; search
   page bases stay adapter-local.
4. `ChannelState`/`DomainChannelDependencies`: token-based
   `nextToken`; no `items.isNotEmpty()` inference for `hasMore`.
5. `ThreadState`/`ThreadReducer`/`DomainThreadDependencies`:
   - window sources use window tokens (`postIds`/`postNumber`);
   - page-slice sources use a bounded `ensureTopicComments(token)` plus
     `getTopicCommentsPage(token)`;
   - `buildPage` no longer slices an unbounded in-memory list;
   - jump uses `JumpRequest` + `JumpCapability`: exact resolves focus id,
     nearest page sets a scroll target and an honest not-in-this-page notice.
   - remove `totalFloors = replyCount + 1` as a source of truth; use
     `Page.totalPages`/`Page.totalItems` or leave the range open-ended.
6. Local surfaces: Library/Inbox/Reader switch to keyset tokens, keep total
   separate, and keep `hasMore = nextToken != null && served < total`.

Exit criteria: no `page + 1`, `page - 1`, or `cursor.toInt()` in
`composeApp/.../feature` outside adapter mapping; full suite green; per-surface
scroll tests prove append keeps the anchor and jump replaces the window.

## Wave 4 — legacy Pager and cleanup

Deliverables:

1. `GenericRemoteMediator`/`RemoteKeyStrategy`: remote key type includes the
   query fingerprint (filter/sort/po/reverse/source), so a filter change never
   reuses stale keys.
2. Convert legacy repositories to token-based fetches where they still feed
   the old UI (`feature-forum`, `feature-feed`, `feature-reader`).
3. Remove the now-dead `page` fields and `ThreadRequest.page`.
4. Add a repo-wide grep guard test/CI check: `page + 1`, `page - 1`,
   `cursor.toIntOrNull` are only allowed in source adapters and their tests.

Exit criteria: full suite green; a repo-wide contract test fails if page
arithmetic returns outside the allow-list.

## Verification ledger

Each wave records:

- commands run (`JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew ...`),
- test counts by module and failures,
- files changed,
- real vs residual (e.g. "Tieba `poOnly` jump is nearest page, confirmed by
  contract test; live server not exercised").

No claim that a source works without a contract test or a real/mocked
transport run.

## Progress log

### Wave 1 — done (commit `f713d07d`)

- `core-domain/.../paging/PagingContract.kt`: `PageToken`, `PagingKind`,
  `PageAnchor`, `PageRequest`, `Page<T>`, `PagingProfile`, `JumpTarget`,
  `JumpAccuracy`, `JumpCapability`, `JumpRequest`. `PagingProfile.supportsJump`
  is derived from `jump`, so the two can never disagree.
- `core-data/.../paging/PageTokenCodec.kt`: strict JSON envelope
  (`v`, `source`, `surface`, `query`, `kind`, `payload`); unknown version /
  shape / missing field / wrong source or surface / malformed payload →
  `InvalidPageToken`; query mismatch → `StalePageToken`.
- `core-data/.../paging/PagingProfileRegistry.kt`: declared profiles per
  source family × surface, with a deterministic conservative fallback.
- Tests: `PagingContractTest` 20, `PageTokenCodecTest` 13,
  `PagingProfileRegistryTest` 13. `:core-domain:jvmTest` 239 and
  `:core-data:jvmTest` 389 green.

Decisions taken during Wave 1:

- Discourse `comments` declare **no jump** (only `topic` has exact post-number
  jump). The contract does not claim a comments jump that the source does not
  demonstrate.
- Discourse search is **1-based 30**; feed/channel stay 0-based 30.
- Tieba `frsPage` reports `page.has_more` (used by the reference client), not
  `total_page`; Tieba topic/comments do expose `total_page`. The registry keeps
  `supportsTotal = true` only for the surfaces that really return it.
- NMB has no total; a page past the end must be reported, never clamped.
- `PageDirection` was dropped from the contract: direction is already carried
  by `PageAnchor` (`After`/`Before`); an unused enum is a second source of
  truth.

Residual at Wave 1:

- Tokens/profiles are declared but not consumed by any surface yet.
- `PagingProfileRegistry` keys on the canonical family (`discourse`), not a
  user-configured Discourse instance id; Wave 2 must resolve the family.
- The registry declares an `EXACT` `PAGE` jump for the Discourse
  `feed`/`channel` surfaces, but `Source.jump` is thread-scoped and returns
  `Page<Comment>`, so channel page jumps are not wired in Wave 2 (a channel
  jump would return `Page<Topic>`; Wave 3 should route it through
  `getChannelTopicsPage(PageAnchor.Index(page))` instead of adding a second
  jump method).
- Only JVM tests run (no native targets).

### Wave 2 — done (source adapters own tokens, not committed by the implementer)

Scope kept to Wave 2: no UI/state/reducer touched, every existing
`PagedResult` method keeps its old behavior, and the new token methods sit
next to them.

- `core-data/.../paging/PagingSurfaces.kt`: `feed`/`channel`/`comments`/
  `topic`/`search` constants, shared by registry keys and token surfaces.
- `core-data/.../paging/PagingFamily.kt`: `PagingFamily(sourceId, family)`
  with `of(sourceId, SourceType)`. The registry keys
  on the canonical family; the token envelope carries the instance id, so two
  user-configured Discourse sites cannot accept each other's tokens. The
  family comes from `SourceDescriptor.type`, never from the id string.
- `core-data/.../paging/PagingQueryFingerprint.kt`:
  `pagingQueryFingerprint(vararg Pair<String, Any?>)` — components sorted by
  key, `null`/blank omitted, Boolean → `1`/`0`, iterables joined in caller
  order, `% & = , space` escaped, empty → `all`. The overload
  `pagingQueryFingerprint(request: PageRequest, vararg scope)` folds the
  surface instance into the caller fingerprint; the agreed instance keys are
  `channel`, `thread`, `po`, `reverse`, `keyword`, `type`, `filter`. Without
  it a token for channel 7 would be accepted as channel 8's page.
- `core-data/.../paging/NumberedPageTokens.kt`: the only place that knows a
  page base. `nativePageOf(request)` validates `limit == profile.pageSize`,
  maps `Start`/`Index` to a native page, decodes `After`/`Before` tokens;
  `page(items, nativePage, hasMore, total)` emits `next` only when the
  adapter reports more and `previous` only when a previous page exists. The
  token payload is the next request's native page.
- `Source` (core-domain): `getChannelTopicsPage`, `getTopicCommentsPage`,
  `getFeedPage`, `getSearchPage`, `jump` with honest
  `UnsupportedOperationException` defaults.
- Discourse: channel/feed are zero-based (converted in the adapter), comments
  and search one-based. `more_topics_url` / `more_full_page_results` /
  `more_posts` are the explicit "more" signals; comments use
  `posts_count` for `totalItems` and `posts_count / 20` for `totalPages`, so an
  exactly-full last page has no next.
  `jump` sends only `postNumber` (no `page`) and is exact. `poOnly` filters by
  `details.created_by` with a floor-1 fallback.
- Tieba channel: one-based `pn`; comments: zero-based `pn`; `rn = 30`; channel `hasMore` comes from
  `data.page.has_more == 1` only (per the reference client), both totals stay
  null; comments use `page.total_page` for `totalPages`/`hasMore`. Floor jump maps
  `floor` to zero-based `pn = (floor - 1) / 30` and is declared `NEAREST_PAGE`; the
  `poOnly` case computes the same page and honestly reports that the landing
  page may not contain the requested floor.
- NMB: one-based page, no total; `hasMore` is the fallback signal (a page
  with no replies ends the walk), and a page past the end returns an empty
  page with `next = null` instead of clamping.
- `DiscourseConnectionConfig` gained `sourceType` (default
  `SourceType.DISCOURSE`) so `DiscourseSourceFactory` can pass
  `descriptor.type` into `PagingFamily`.

Tests added (JVM, MockEngine/protobuf fixtures only, no real network):

- `paging/PagingFamilyTest` 5, `paging/PagingQueryFingerprintTest` 8,
  `paging/NumberedPageTokensTest` 7.
- `source/discourse/DiscoursePagingAdapterTest` 10,
  `source/tieba/TiebaPagingAdapterTest` 7,
  `source/nmb/NmbPagingAdapterTest` 7.
- Coverage: three-page walks with disjoint/ordered ids, exactly-full last page
  without a fabricated next token (Discourse `posts_count`, Tieba
  `total_page`, NMB empty page), stale-token rejection on a fingerprint
  mismatch, cross-instance tokens (another channel / thread / poOnly mode) as
  `StalePageToken`, Discourse exact post-number jump, Tieba floor jump at page
  size 30 plus the honest poOnly case, NMB out-of-range page, custom Discourse
  id → discourse profile.

Commands run: `JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew
:core-domain:jvmTest :core-data:jvmTest` (239 and 433 tests, 0 failures) and
`:composeApp:compileKotlinJvm` (BUILD SUCCESSFUL).

Decisions taken during Wave 2:

- New methods are additive; `getChannelTopics`/`getTopicComments`/
  `getFeedPageByCursor` keep their legacy cursors so the legacy UI cannot
  regress. The token-paged feed entry point took the unversioned name
  `getFeedPage(request, feedRequest)` once it accepted the `FeedRequest`
  (Wave 3); the legacy cursor path is the one that carries the `ByCursor`
  suffix.
- `getFeedPage(request: PageRequest, feedRequest: FeedRequest)` serves the
  filtered feed: `feedRequest` participates in the token fingerprint, so a
  filter change cannot reuse a token.
- Adapters never infer "more" from a full page when the source has an explicit
  signal; a full page is only the last-resort fallback for sources without one
  (NMB).
- Jump is a window replacement: the returned `Page` has no `next`/`previous`,
  because a landing page is not a resumable stream position.
- Tieba's legacy channel cursor keeps "non-empty page ⇒ more" while the token
  method requires `data.page.has_more`; the legacy UI therefore sees exactly
  the behavior it had before Wave 2.

Residual at Wave 2:

- `social`, `local` (library/inbox/reader) surfaces still use
  `PagedResult`; only the three network forum sources were in scope.
- Tieba/NMB live servers are not exercised (contract tests use protobuf/JSON
  fixtures); the NMB exactly-full last page costs one extra empty request,
  which never fabricates a next token or duplicates data.
- The registry declares an `EXACT` `PAGE` jump for the Discourse
  `feed`/`channel` surfaces, but `Source.jump` is thread-scoped and returns
  `Page<Comment>`, so channel page jumps are not wired in Wave 2 (a channel
  jump would return `Page<Topic>`; Wave 3 should route it through
  `getChannelTopicsPage(PageAnchor.Index(page))` instead of adding a second
  jump method).
- Only JVM tests run (no native targets).

### Wave 2 review fix — totals are unit-typed, not a single number

Found while reviewing the Wave 2 diff, before committing it:

- `Page.total: Long?` carried two different units. Discourse filled it with a
  page count derived from `posts_count`, Tieba filled it with the server's
  `total_page`, and the contract doc described it as coming from
  `total_page` / `reply_count` — i.e. both pages and rows. A jump dialog
  reading it would divide or print the wrong unit depending on the source.
  Replaced with `totalItems` (rows) and `totalPages` (pages); `PagingProfile`
  now declares `supportsTotalItems` / `supportsTotalPages` separately.
- Discourse `poOnly` is a **client-side** filter: `/t/{id}.json` has no
  author filter, so the adapter drops non-OP posts after fetching a full
  page. `posts_count` therefore no longer describes the filtered result, and
  the page now reports **no** total under `poOnly` instead of a number that
  contradicts the pane. Same reasoning applies to the exact post-number jump
  window.
- NMB has no `total_page`, but its thread payload does declare `ReplyCount`,
  so `comments`/`topic` now declare `supportsTotalItems = true` and report
  `thread.replyCount` when not filtering by OP.
- Tests updated/added: `PagingContractTest.rowCountAndPageCountAreSeparateFacts`,
  `DiscoursePagingAdapterTest.poOnlyDoesNotClaimAServerTotalBecauseTheFilterIsClientSide`,
  and the Tieba/NMB/registry assertions now check the specific unit field.

Residual: no surface consumed these fields yet at that point (Wave 3), so the fix is
contract-level only.

### Wave 3 — done (surfaces pass tokens only)

- **Channel**: `ChannelState.nextToken: PageToken?`, `hasMore/totalItems/totalPages`
  come from the adapter page; `DomainChannelDependencies` builds one
  `PageRequest` (fingerprint `channel`, `timeline`) and never derives a page
  number from the list.
- **Feed**: `FeedState.sourceTokens: Map<sourceId, PageToken>`; a new
  `FeedMergeCoordinator` owns per-source buffers, dedupes by `sourceId:itemId`
  and emits one bounded UI page. Filter/sort/keyword changes clear tokens
  (`FeedQuery(emptyMap())`) so the next read restarts every source. A failed
  source keeps its token for retry.
- **Search**: `SearchState.sourceTokens`; the 1-based search base stays in
  `NumberedPageTokens`. A source without `getSearchPage` keeps only its grouped
  first page and reports `SearchSourceIssueKind.Unsupported`; on continuation
  it is skipped instead of silently re-fetching page one.
- **Thread**: page-slice sources send `ThreadRequest.token` and read exactly
  one `Page<Comment>`; `buildTokenPage` no longer slices an in-memory list.
  `totalFloors` is `totalItems + 1` only when the adapter declared a row count,
  otherwise the jump dialog is open-ended. Jump goes through
  `JumpRequest`/`JumpCapability`: EXACT focuses the returned row, NEAREST_PAGE
  focuses it when present and otherwise reports the floor is not on that page.
- **Guard**: `PagingArithmeticGuardTest` strips comments/strings and fails on
  `page±1`, `cursor.toInt*`, `page.toIntOrNull` in `composeApp/.../feature`, with an
  allow-list of exactly profile follow/activity and chat PM (outside Wave 3).

`FeedDependencies.load(query, append)` carries the append/restart decision
explicitly. It must not be inferred from an empty token map: an exhausted
source (`next == null`) can still hold buffered rows, and treating that as a
restart refetched page one and stalled the "load more" loop.

### Wave 3 item 6 — done (local Library/Inbox/Reader use keyset tokens)

- `core-data/.../paging/LocalKeysetTokens.kt`: `LocalKeysetCursor(sortKeys, id)`
  and `LocalKeysetTokens`. The token payload is the **position of the last row**
  (`keys`, `id`) inside the existing `PageTokenCodec` envelope with
  `PagingKind.LOCAL_KEYSET`; decode validates source/surface/query/kind and throws
  `InvalidPageToken`/`StalePageToken` like `NumberedPageTokens`. `page()` always
  sets `previous = null` (forward-only; `Before`/`Index` anchors are rejected,
  not faked) and `hasMore == next != null`.
- `core-data/.../paging/LocalPagingQueries.kt`: the one place that builds the
  query fingerprint for each local surface. Adapter and repository both call it,
  so a token cannot be bound to a different filter and still be accepted.
- SQL (new queries only, existing offset queries untouched):
  - `Bookmark.sq` `keysetAll/ByQuery/ByTags/ByQueryAndTags`:
    `(createdAt < :cursorSortKey OR (createdAt = :cursorSortKey AND id > :cursorId))`
    over `ORDER BY createdAt DESC, id ASC` (the Library's existing tie-break).
  - `InboxEvent.sq` `getInboxPagingKeyset`: three-branch predicate over
    `priority, occurredAt, id` matching `ORDER BY priority DESC, occurredAt DESC,
    id ASC`; priority is part of the cursor because it is part of the order.
  - `Article.sq` `getArticlesPageWithSourceKeyset`:
    `(publishDate < :cursorSortKey OR (publishDate = :cursorSortKey AND id > :cursorId))`
    over `ORDER BY publishDate DESC, id ASC`.
  Every repository reads `limit + 1` rows, so `next` exists only when another row
  really does; `totalItems` stays the separate count query.
- Core-domain ports: `BookmarkQueryRepository.getBookmarksPage(..., request)`,
  `InboxPagingRepository.getInboxPage(filter, request)`,
  `ReaderRepository.getArticlesPage(..., request)` return `Result<Page<T>>` with
  `totalItems`. The Reader page returns `Page<ArticleWithSource>` because the row
  needs the joined source name.
- Local surfaces: `LibraryQuery.offset` → `anchor: PageAnchor`,
  `LibraryState/InboxState/ReaderState` carry `nextToken` + `hasMore` +
  total, events/effects carry `PageAnchor`, load-more uses
  `PageAnchor.After(previous.nextToken)`, retry reuses the same token, and a
  filter/query/search change clears the token and reloads from `Start`. A
  `StalePageToken` failure restarts the surface instead of being reused.
- `ReaderArticleStore` was split out of `ReaderRepositoryImpl` so both files stay
  under 450 lines; it owns article reads, marks and the two page shapes.
- `PagingArithmeticGuardTest.localKeysetSurfacesDoNotUseOffsets` fails if any
  identifier containing `offset` reappears under `feature/{library,inbox,reader}`.

Residual: no backward paging (forward-only, `previousToken` is always null); the
local surfaces have no jump. Legacy `PagedResult` and the offset repository
methods are untouched for the old UI. Profile follow/activity, chat PM and the
social cache still page by connector number/offset and are outside this item.

### Wave 3 item 7 — done (social timeline uses cursor keyset tokens)

The last surface whose UI owned a page/offset number is migrated. `SocialState`
now stores `nextToken: PageToken?` + `hasMore`; `SocialQuery.offset` became
`anchor: PageAnchor`. The connector `max_id`/`min_id` cursor was **not** exposed:
it stays inside `SocialRepository.refresh`, and the UI token is the local cache
position.

- Core port: `SocialRepository.getCachedPostsPage(sourceIds: Set<String>?,
  query: String, request: PageRequest): Result<Page<SocialPost>>`. The default
  (fakes without cache paging) is a real `UnsupportedOperationException`, not a
  fabricated page. Legacy `getCachedPosts(limit, offset)` and
  `getTimeline(...): Flow<PagingData<SocialPost>>` are untouched.
- `core-data/.../paging/SocialCursorTokens.kt`: `PagingKind.CURSOR` token whose
  payload is `(createdAt, sourceId, id)` of the last loaded row. The envelope
  source is `social` and the surface is `timeline` (`PagingSurfaces.SOCIAL`) —
  the registry's existing family × surface key and the contract example, not a
  second spelling of the source family. Decode validates source/surface/query/
  kind (`InvalidPageToken`/`StalePageToken`); `Before`/`Index` anchors are
  rejected; `previous` is always null.
- The `social`/`timeline` registry profile now declares `supportsBackward =
  false`: the cache token stream is forward-only, while the connector still
  syncs newer/older directions internally.
- `LocalPagingQueries.social(sourceId, query)`: null source = all enabled,
  trimmed query; the adapter and repository both call it, so a token cannot be
  bound to a different scope and still be accepted. The repository rejects a
  multi-source set (no single token identity) instead of folding it into a
  colliding fingerprint.
- SQL `Social.sq getSocialTimelineKeyset` (new query; `getSocialTimelinePaging`
  untouched): nullable `(cursorCreatedAt, cursorSourceId, cursorId)` over
  `ORDER BY createdAt DESC, sourceId ASC, id DESC`, with the exact predicate
  `createdAt < cursor OR (createdAt = cursor AND sourceId > cursorSourceId) OR
  (createdAt = cursor AND sourceId = cursorSourceId AND id < cursorId)`,
  `LIMIT :limit`. The repository reads `limit + 1`, so `next` exists only when
  another row really does; `totalItems` comes from `countSocialTimeline`.
- Social: `SocialPageData` carries `nextToken`/`hasMore`/`totalItems`;
  `SocialState` derives `hasMore` from the token only. Refresh, filter and
  source changes clear the token and load from `Start`; load-more uses
  `Sync(query(PageAnchor.After(token)), older = true, append = true)` so the
  older connector page is synced **and then** the cache is read at the same
  anchor (no page-one reset, no re-emitted rows). An append failure keeps the
  token for retry; a stale append token restarts once and cannot loop because
  the restart is a non-append request.
- Guard: `PagingArithmeticGuardTest` now includes `social` in the surfaces that
  must not name an `offset` identifier (comments/strings stripped).
- Tests: `SocialKeysetPagingTest` 9 (real in-memory SQLite three-page walk,
  source/id tie-breaks, newer insert, deleted row, exactly-full last page, stale
  source/query token, adapter fingerprint equality, scoped totals, empty scope),
  `SocialCursorTokensTest` 4 (round-trip, wrong surface/kind, stale query,
  forward-only anchors);
  `SocialReducerTest` 30 (token append, append retry, stale restart, token-only
  `hasMore`), `SocialStoreTest` 2 (a load-more `Sync` failure is routed as an
  append failure, so a stale anchor restarts and a transient one keeps the
  token); `DomainSocialDependenciesTest` 24 and
  `SocialTimelineWiringIntegrationTest` 8 (real adapter + real repository token
  continuation and older sync). Commands run:
  `JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :composeApp:jvmTest
  :core-domain:jvmTest :core-data:jvmTest` → 1572 / 240 / 479 tests, 0 failures;
  `./gradlew jvmTest` green; `:composeApp:run --args="--smoke-check"` printed
  `Thread Desktop offline startup probe passed: discourse, nmb, tieba`.

Residual for this item: forward-only (no previous token, no jump); no search
text is exposed by the social surface yet, so it always passes an empty query
(the fingerprint still binds it); the connector cursor direction is unchanged.

### Wave 3 item 8 — done (profile lists and chat PM use connector tokens)

The last two integer-page paths. Neither the profile sections nor the PM mailbox name a
connector page/offset any more; the connector signatures are unchanged.

- Registry (`core-data/.../paging/PagingProfileRegistry.kt`): new families `profile`
  (`topics`, `actions`, `followers`) and `chat` (`pm`), all `PagingKind.NUMBERED`,
  page base 0, page size 30, `supportsBackward = false`, no jump, and
  `supportsTotalItems = false` — the connectors do not declare a count or a definitive
  end. `PagingSurfaces` gained `PROFILE_TOPICS/PROFILE_ACTIONS/PROFILE_FOLLOWERS/CHAT_PM`;
  the family keys live in `ConnectorPageTokens.kt` (`PROFILE_CONNECTOR_FAMILY`,
  `CHAT_CONNECTOR_FAMILY`) so the registry and the adapter cannot spell them differently.
- `core-data/.../paging/ConnectorPageTokens.kt`: the public NUMBERED helper for connector
  surfaces. Same envelope as `NumberedPageTokens` (`PageTokenCodec`, `InvalidPageToken`,
  `StalePageToken`, limit == profile size) with connector-surface anchor rules:
  `Before` and `Index` are rejected instead of faked, `previous` is always null, and
  `page(..., hasMore = false)` never emits a next token. `nativePageOf` also rejects a
  request whose fingerprint differs from the surface query. `NumberedPageTokens` is
  untouched.
- `core-data/.../paging/LocalPagingQueries.kt`: `profileTopics(sourceId, userId)`,
  `profileActions(sourceId, userId, tab, filter)`, `profileFollowers(sourceId, userId,
  kind)`, `chatPm(sourceId, folder)`. `composeApp/.../wiring/ConnectorPagingTokens.kt`
  is the only place that builds `ConnectorPageTokens`, so the adapter fingerprint is the
  canonical function by construction (the token's `source` is the instance id; the
  family is only the profile key).
- Profile/chat state: `ProfileTopicPage/ProfileActionPage/ProfileFollowPage` and
  `ProfileTopicList/ProfileActionList/ProfileFollowList` carry `nextToken: PageToken?`
  with `hasMore` derived; `ChatPrivateMessagePage` likewise; `ChatListState.pmPage`
  became `pmNextToken` with `pmHasMore` derived. Effects
  (`ProfileEffect.LoadTopics/LoadActions/LoadFollowList`, `ChatListEffect.LoadPrivateMessages`)
  carry `anchor: PageAnchor`; events no longer carry page/offset numbers and failures carry
  `staleToken`.
- Reducers/stores: load-more uses `PageAnchor.After(nextToken)`, an append failure keeps
  the token (footer retry reuses the same anchor), a stale append restarts once from
  `Start` (non-append, so it cannot loop), and a filter/tab/folder change clears the token
  and reloads. The stores map `StalePageToken` to the failure event.
- Adapters: `DomainProfileDependencies.topics/actions/followers/following` and
  `DomainChatDependencies.loadPrivateMessages` take `PageAnchor`; the token → native page
  conversion stays inside the adapter (`actions`: `(nativePage - pageBase) * pageSize` for
  the connector's `offset`; PM/topics: `page`). `DomainProfileDependencies` was split:
  the mapping extensions now live in `DomainProfileMapping.kt`.
- `PagingArithmeticGuardTest`: the three allow-list entries are gone (the guard now fails
  on any `page ± 1` / cursor `toInt*` in `composeApp/.../feature`), and a new
  `connectorSurfacesDoNotOwnPageOrOffsetNumbers` test fails if `pmPage`, `nextPage` or
  `nextOffset` reappears under `feature/profile` or `feature/chat`.

Honest "no more signal" cases (documented, not guessed from a full page):

- `UserProfileConnector.getActions` returns a bare list — no total, no more flag. The
  adapter reports a single page and no token, so the Replies/Activity footer stops after
  the connector's first page (previously it fabricated `offset + size`, costing one empty
  request at the end).
- `UserProfileConnector.getFollowers/getFollowing` on Discourse return the whole list on
  page 0 with `more = false`; the adapter passes the connector's `more` through, so page 0
  is the whole list and there is no token. A connector that really reports `more = true`
  gets a page-1 token through the same mapping.

Tests added/updated:

- `core-data`: `ConnectorPageTokensTest` 11 (pages 0/1/2, no-next on a full page, an empty
  page never gets a token, real-more next, stale query/source/surface, wrong kind on
  decode and on an anchor, forward-only anchors, fingerprint equality, PM family); `PagingProfileRegistryTest.connectorSurfacesAreZeroBasedNumberedWithoutMoreOrJumpPromises`.
- `composeApp`: `ConnectorPageTokenPagingTest` 10 — store-driven walks for topics
  (0→1→2, page 0 not refetched), PM mailbox (0→1→2), honest single-page actions and the
  whole-list follow sheet; adapter page/offset mapping 0/1/2 for all four surfaces; stale
  user/folder tokens; canonical fingerprint equality.
  `ProfileReducerTest` 50 (token append, append-failure keeps token, stale restart once,
  token-only `hasMore`, filter change resets, actions stale/keep),
  `ChatListReducerTest` 14 (token append, append-failure keeps token, stale restart,
  folder reset) and `ChatListStoreTest` 6 (a `StalePageToken` append restarts once
  from `Start` and does not loop).

Verification: `JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :composeApp:jvmTest
:core-domain:jvmTest :core-data:jvmTest` → 1588 / 240 / 491 tests, 0 failures;
`./gradlew jvmTest` green (core-network 48, core-ui 203, feature-feed 35,
feature-forum 512, feature-reader 91); `:composeApp:run --args="--smoke-check"` printed
`Thread Desktop offline startup probe passed: discourse, nmb, tieba`.

Residual for this item: forward-only (no previous token, no jump). Live Discourse/PM
servers are not exercised — contract tests use fakes. The activity stream is one page
because the connector exposes no more signal; the follow list is one page because
Discourse returns the whole list. Neither fabricates a token to hide that.

### Wave 3 item 9 — done (API-shape corrections that change paging behaviour)

The API audit (`docs/reference/api-audit-summary.md`) found paging defects that
were only visible against a real request, so they are recorded here too:

- **NMB comments**: `hasMore` is `nativePage * 19 < replyCount` from the same
  response. Every page carries the Tips sentinel (`id = 9999999`) and a
  past-the-end page is sentinel-only, so the old "list is non-empty" signal never
  terminated. The sentinel is filtered before display and never counts.
- **NMB channels**: `timeline` is clamped by the stored `TimeLine.maxPage`; `showf`
  has no upper bound and repeats its last page, so the adapter compares the first
  row id with the previous page's and ends the walk (live probe: pages 20/21/22
  of `timeline` and 100/101/102 of `showf` are byte-identical).
- **NMB page count**: one `nmbThreadPageCount = max(1, ceil(replyCount / 19))`
  replaces four copies that reported 0 pages for a reply-less thread.
- **Tieba sub-comments**: `hasMore` comes from `data.page` (`current_page <
  total_page`), not `size >= 10`; `SubCommentPage` carries it, so the UI cannot
  invent it again.
- **Tieba concern feed**: the cursor is the server's opaque `(pageTag,
  requestUnix)` pair, replayed verbatim; a malformed cursor restarts the feed
  instead of being read as a page number.
- **Discourse notifications**: page by `offset`; the next page exists only when
  the server's own load-more flag says so.

Verified: full JVM suite 3290 tests green; desktop `--smoke-check` passing.

### Wave 4 — done (legacy Pager namespaces, one cursor conversion, guards)

The legacy `--legacy-ui` Pager (`GenericRemoteMediator` + `DefaultRemoteKeyStrategy`)
cannot own tokens yet, so Wave 4 narrowed it to the two things it can do safely and
made the remaining debt impossible to grow silently.

1. **RemoteKey namespaces carry the query, not just the instance.** `RemoteKeys.type`
   used to be `thread_<source>_<topic>_<viewMode>_p<startPage>` / `channel_<source>_<channel>_<timeline>`
   / `trend_<source>_<tab>_<date>`. Every one of them omitted at least one input that
   changes the server page: `thread` omitted nothing but spelled the filter set
   positionally (so a new filter meant editing the string), `channel` omitted the
   timeline flag on one path, and `trend` had no guard against a refresh id. The new
   `pagingRemoteKeyType(surface, vararg scope)` folds `pagingQueryFingerprint` in, so
   the namespace is derived from the same sorted-key fingerprint the token contract
   uses. A changed filter is a *different namespace*: no key means REFRESH from the
   start, and the old key stays isolated instead of being resumed by the new query.
   - `core-data/src/commonMain/kotlin/ai/saniou/thread/data/paging/RemoteKeyTypes.kt`
   - `TopicRepositoryImpl` (`thread` + source/thread/po/reverse/start),
     `ChannelRepositoryImpl` (`channel` + source/channel/timeline),
     `TrendRepositoryImpl` (`trend` + source/tab/date), `SubscriptionRemoteMediator`
     (`subscription` + key).
2. **`RemoteKey.sq` `deleteBySource` matches a component, not a prefix.** Removing a
   source must drop every namespace that names it. The old statement only knew the
   `thread_`/`channel_` prefixes; the new namespaces embed `source=<id>` as a
   `&`-separated component, so the statement now matches `*source=<id>&*` and
   `*source=<id>` (trailing component). Namespaces with no source component — the
   subscription key — are deliberately preserved. Regression:
   `RemoteKeyTypesTest.removingASourceDropsEveryNamespaceThatNamesIt`.
3. **One cursor→page conversion.** `cursor?.toIntOrNull()` appeared in the topic
   comment cache checker and the trend feed. Each copy re-decides what a cursor means,
   which is exactly the assumption the token contract exists to remove. Both now call
   `legacyPagerCursorPage` / `legacyPagerNextPageCursor` in
   `core-data/src/commonMain/kotlin/ai/saniou/thread/data/paging/LegacyPagerCursor.kt`,
   documented as legacy-only so new code cannot adopt it by imitation.
4. **`ensureTopicComments` deleted.** It was the Wave-3 migration shim (fetch one page
   then read the cache flow); `getTopicCommentsPage` replaced every caller, so the
   method survived only as production code with a test of its own. Removed from
   `TopicRepository`, `TopicRepositoryImpl` and the test fake, and its test replaced
   by two tests against the method that actually runs:
   `TopicRepositoryImplTest.tokenCommentPagesAreCachedUnderThePageIndexTheAdapterReported`
   (the adapter's `pageIndex`, not the anchor, selects the cache slot and `startOrder`)
   and `aTokenCommentPageUsesTheFilterViewModeSoPoAndReversedPagesDoNotOverwriteEachOther`
   (po/倒序 pages land in `po_desc`, not `all`).
5. **Two guards, both able to fail.**
   - `core-data/src/jvmTest/kotlin/ai/saniou/thread/data/paging/PageArithmeticGuardTest.kt`
     fails on `page|pn|pageIndex|nativePage ± 1`, `(page - 1) *`, and
     `cursor/page.toIntOrNull()` anywhere under `core-data/src/commonMain` except
     `data/source/` (adapters own their base) and `data/paging/` (token primitives).
     The legacy Pager's remaining arithmetic lives in an explicit
     `legacyPagerDebt = setOf("data/repository/FeedRepositoryImpl.kt")`, and a second
     test pins the list size so it can only shrink.
   - The pre-existing `composeApp/.../feature/PagingArithmeticGuardTest.kt` keeps the
     surfaces, keyset surfaces (offset ban) and connector surfaces honest.
6. **`TiebaConcernPagingSource` deleted.** Dead code (zero references) that still sent
   `pageTag = page.toString()`, i.e. it would have reintroduced the opaque-cursor bug
   the Tieba audit fixed.

Verification: full JVM suite **3296 tests, 0 failures** (composeApp 1603, core-data 556,
core-domain 240, core-network 55, core-ui 203, feature-forum 513, feature-reader 91,
feature-feed 35); desktop `:composeApp:run --args="--smoke-check"` printed
`Thread Desktop offline startup probe passed: discourse, nmb, tieba`.

Residual: `FeedRepositoryImpl.TimelinePagingSource` still mixes three surfaces under one
page number (`getAggregatedFeed(page)`, reader `offset = (page-1)*30`, social
`offset = (page-1)*30`), so it is the single entry in `legacyPagerDebt`; it is reachable
only through `--legacy-ui`, and deleting the legacy shell removes it. The Pager still
consumes `PagedResult`, not `Page`, by design.

### 楼中楼 (sub-comment) pages — done

The thread page's "查看全部 N 条回复" used to expand the ≤4 `floor_rn` preview and never
asked the server, so every 楼中楼 beyond the preview was unreachable. The fix follows the
same rule as the rest of the contract: the page stores a token, never a page number.

- `core-domain/.../domain/paging/SubCommentCursor.kt` owns the only native page number on
  the presentation side: `FIRST_PAGE = 1` (Tieba `pbFloor.pn`), `encode`/`decode`
  (`subcomment:page:N`, unreadable input restarts at page 1 rather than failing), and
  `next(requestedPage, SubCommentPage)` which returns `null` when the connector reports
  `hasMore = false` and otherwise continues from the server's `current_page` when present.
  A full page is never evidence of a next page.
- `ThreadDependencies.loadNestedReplies(topicId, postId, cursor)` defaults to an honest
  failure; `DomainThreadDependencies` resolves the connector through
  `ConnectorRegistry.subComments(sourceId)` and maps `Comment` → `ThreadNestedReply`
  with `depth = 0` (a server page carries no tree shape; inventing an indent from row
  order would draw a hierarchy the server never claimed).
- `ThreadReducer` handles `LoadNestedReplies` / `NestedRepliesLoaded` /
  `NestedRepliesFailed`: the first request has no cursor, a second request while one is in
  flight is ignored, a loaded page replaces the preview, appends dedupe by sub-comment id,
  and a failure keeps the rows already read (and the preview) with an explicit retry.
- `NestedReplies` renders loading, error+retry, "查看全部 N 条回复" (server page),
  "展开 N 条回复" (preview only) and "收起回复" as distinct states.

Verification: full JVM suite **3318 tests, 0 failures** (composeApp 1618, core-data 556,
core-domain 247, core-network 55, core-ui 203, feature-forum 513, feature-reader 91,
feature-feed 35); desktop `--smoke-check` passed. New tests:
`core-domain/.../paging/SubCommentCursorTest` (7), the eight `ThreadReducerTest`
nested-reply cases, `DomainThreadDependenciesTest.nestedRepliesComeFromTheConnectorAndCarryAnOpaqueCursor`
plus `aSourceWithoutSubCommentsReportsHonestlyInsteadOfEmpty` (the adapter → connector seam
the earlier preview-only code never touched), and `NestedRepliesSmokeTest` (5 Compose tests
asserting the button emits `LoadNestedReplies`, the server page replaces the preview, no
next cursor hides "加载更多", a failure keeps the preview with retry, and a source without
楼中楼 renders neither).

Residual: only Tieba registers a `SubCommentConnector`; Discourse reads nested replies as
a flat post stream (its own tree lives in the window), and NMB replies are flat by
construction, so both fall back to the inline preview with no server page. No live Tieba
server was exercised — the request shape (`pn`, `spid = 0`, `needSToken = false`) is pinned
by `TiebaRequestShapeContractTest` instead.
