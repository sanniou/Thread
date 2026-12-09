# Thread paging contract

Status: target design, 2026-12-04. This document is the source of truth for
pagination. It replaces implicit "page number" assumptions with a source-owned
opaque cursor contract.

## Why this exists

The app currently has five real paging styles:

| Surface / source | Native paging | Current path |
|---|---|---|
| Discourse channel topics | zero-based `page` query | `DiscourseSource.kt:130-152` |
| Discourse feed/search | zero-based feed page; one-based search page | `DiscourseSource.kt:162-163`, `:210+` |
| Discourse topic | post-id stream windows | `TopicStreamConnector` / `loadWindow` |
| Tieba channel | one-based `pn`, fixed `rn=30`; `page.has_more` only | `TiebaSource.kt:fetchForumTopicsPage` |
| Tieba comments | zero-based `pn`, fixed `rn=30`; `total_page` | `TiebaSource.kt:fetchTopicCommentsPage` |
| NMB channel/comments | one-based page; `ReplyCount` for comments, nothing for `showf`/`timeline` | `NmbSource.kt:177-205`, `:369-412` |
| Social / ActivityPub | `max_id` / `min_id` cursor over a local cache | `SocialRepositoryImpl` + `SocialStore` |
| Library / Inbox / Reader | local `LIMIT/OFFSET` + total count | `LibraryState`, `InboxReducer`, `ReaderState` |

The UI layer used to mix page numbers and cursors; that is the motivation for
this contract, and it is recorded here as history because the token migration
(Waves 3–4) removed every case below. A `page` field on a presentation state is
now a regression, not a description:

- `FeedQuery.page` was zero-based and `FeedReducer.kt` incremented it; today
  `FeedQuery.tokens: Map<String, PageToken>` replaces it and the reducer never
  does page arithmetic.
- `DomainFeedDependencies` converted to one-based for the aggregate and added
  one for search; the conversion now happens inside each source adapter.
- `ThreadReducer.kt` computed `page + 1` / `page - 1` even though Tieba
  comments are zero-based (`pn=0` is the first request) and Discourse comments
  are one-based.
- `PagedResult` only has `prevCursor` / `nextCursor`; it has no `hasMore` or
  `total`. NMB and Tieba topic lists infer "more" from a non-empty page, so an
  exactly-full last page produces one extra request. For NMB this is worse than
  an extra request: `showf` and `timeline` past the end return the **same** last
  page again (verified live, see `docs/reference/api-probe-nmb-live.md`), so the
  walk never terminates and duplicates accumulate.
  *Fixed for Discourse in the legacy path*: `DiscourseSource.getChannelTopics`
  now requires `more_topics_url`, and `getTopicComments` derives the page count
  from the server's `posts_count` with the adapter's own page size instead of
  "this page is non-empty". Both are pinned by
  `DiscoursePagingAdapterTest.theLegacyChannelCursorDoesNotTreatAFullPageAsMore`
  and `theLegacyCommentCursorUsesTheServerReplyTotalNotThePageLength`. Tieba and
  NMB still carry the old heuristic on the legacy path; their token adapters already
  use the server's own more-signal.
- The multi-source feed asks every source for the same page number and ORs
  `hasMore`; this cannot preserve a global order across different page sizes.
- Thread page-slice reads currently keep every loaded comment in memory and
  slice again per page; there is no bounded page cache.

These are not cosmetic: a full-page heuristic and a shared page counter can
duplicate or skip rows when sources have different page sizes, when a filter
changes, or when the server inserts a row between requests.

## Non-negotiable rules

1. **The page token is opaque.** UI/state stores `nextToken`/`previousToken`
   strings exactly as returned. It never parses a page number, adds one, or
   compares tokens.
2. **The source owns the meaning.** A source adapter maps its native page,
   offset, `max_id`, post-id window, or floor jump to a token. Page bases
   (zero/one) never leave the adapter.
3. **A token is scoped to a query.** It carries source id, surface, query
   fingerprint (filter/sort/search/po/reverse), and strategy. A token from a
   different query is stale and must restart, not be reused.
4. **`hasMore` is explicit.** `nextToken != null` is the default, but a source
   may return `hasMore` separately when the native API gives a total or a
   definitive end. A full page alone is not proof.
5. **One page request produces one bounded page.** No surface loads "all
   comments" or relies on an in-memory list that grows without bound.
6. **No global-sort promise without a global cursor.** Multiple independent
   sources cannot be globally ordered by asking each for page N. Either:
   - use a server aggregate endpoint that provides a global order, or
   - keep per-source cursors and merge a bounded buffer, documenting that the
     order is a merge of per-source pages, not a total order.
7. **Failures are per source.** A failed source keeps its own token and retry
   state; successful sources keep their rows and cursors.

## Target types

Put these in `core-domain/.../paging/PagingContract.kt` (or extend
`ThreadPaging.kt`):

```kotlin
@JvmInline
value class PageToken(val value: String) // opaque, source-encoded

enum class PagingKind { NUMBERED, CURSOR, WINDOW, LOCAL_OFFSET }

enum class PageDirection { FORWARD, BACKWARD }

data class PagingProfile(
    val kind: PagingKind,
    val pageSize: Int,
    val supportsTotal: Boolean = false,
    val supportsBackward: Boolean = false,
    val supportsJump: Boolean = false,
    val stableOrder: Boolean = true,
)

sealed interface PageAnchor {
    data object Start : PageAnchor
    data class After(val token: PageToken) : PageAnchor
    data class Before(val token: PageToken) : PageAnchor
    /** User-facing 1-based page/floor; adapter validates the capability. */
    data class Index(val page: Int) : PageAnchor
}

data class PageRequest(
    val anchor: PageAnchor = PageAnchor.Start,
    val limit: Int,
    val queryFingerprint: String,
)

data class Page<T>(
    val items: List<T>,
    val next: PageToken? = null,
    val previous: PageToken? = null,
    val hasMore: Boolean = next != null,
    /** Rows the source declares. Never divided by a page size outside the adapter. */
    val totalItems: Long? = null,
    /** Pages the source declares (or the adapter derives from its own page size). */
    val totalPages: Long? = null,
    val pageIndex: Int? = null,
)
```

A token payload is source-private, for example:

```json
{"v":1,"source":"tieba","surface":"comments","query":"po:0;rev:0","kind":"page","page":2}
{"v":1,"source":"social","surface":"timeline","query":"all","kind":"CURSOR","payload":{"createdAt":1700000000000,"sourceId":"mastodon","id":"1138"}}
{"v":1,"source":"discourse","surface":"topic","query":"t1","kind":"window","postIds":["..."],"highest":42}
```

The codec lives in `core-data`, not in UI. Decode failure is a stale token: the
surface resets to the first page and reports a retryable failure, never crashes.

## Per-surface adapters

### Feed (single source)

`FeedDependencies` returns `Page<FeedItem>` with `nextToken`. `FeedStore`
stores the token, appends, and stops when `next == null && hasMore == false`.
The reducer never sees a page integer.

Source mappings:

- Discourse: token page is zero-based internally; adapter adds/removes the
  zero base. `FeedRequest.page` remains zero-based for that connector.
- Tieba channel/NMB: token page is one-based internally; adapter maps to `pn`.
- Tieba comments: token page is zero-based internally; adapter maps to the official `pn` (0, 1, 2 …).
- Social: the token is the local cache keyset position `(createdAt, sourceId,
  id)` with `PagingKind.CURSOR`, not the connector `max_id`. The connector cursor
  is internal to `SocialRepository.refresh`; the UI never sees it.

### Feed (multi-source)

`FeedMergeCoordinator` owns, per source:

```kotlin
data class SourceCursorState(
    val sourceId: String,
    val next: PageToken?,
    val exhausted: Boolean,
    val buffer: List<FeedItem>,
)
```

On `loadMore`:

1. Pull one page for every source that has an empty buffer and a non-null token.
2. Merge buffered rows by the selected comparator; dedupe by
   `sourceId:itemId`.
3. Emit at most the UI page size; keep leftovers in the per-source buffers.
4. Repeat one pull round only if the emitted page is still short and some
   source can advance.
5. `hasMore` is true iff any source has a token or buffered rows.

If the comparator needs a total order but a source does not declare
`stableOrder`, the surface must either disable the cross-source sort or show
source groups. Do not silently present a per-page merge as globally sorted.

### Channel topics

`ChannelState` already stores `nextCursor` (`ChannelState.kt:96`); replace
it with `PageToken` and keep the source adapter as the only place that knows
Discourse's zero base or Tieba/NMB's one base. `hasMore` comes from the
adapter, not from `items.isNotEmpty()`.

### Tieba page sizes are a deliberate divergence

The reference client (`TiebaLite-4.0-dev`) requests `rn = 15` for `frs/page` and
`pb/page`. Thread sends `rn = 30` and keeps it: the floor→page jump
(`(floor - 1) / pageSize` in `TiebaSource.jump`) and every persisted page token
are computed against 30, so changing the page size would silently shift every
stored jump target and invalidate tokens. `TIEBA_PAGE_SIZE = 30` in
`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/tieba/TiebaSource.kt`
is the single source of truth, and `PagingProfileRegistry` declares the same 30.

Two related divergences are also accepted (recorded in
`docs/reference/api-audit-tieba.md` §6):

- `frsPage.kw` is sent as raw UTF-8; the reference percent-encodes it. Raw works
  in the field and is asserted by the contract test.
- `frsPage.load_type` is now sent (`1` for the first page, `2` for continuation)
  instead of a constant `0`; it is derived from the request anchor, never from a
  new caller parameter.

### Thread comments

Two strategies, selected by capability, not by source id:

- `supportsTopicWindow` (Discourse today): `Window` strategy. Requests carry
  post ids or a post number; `next`/`previous` are window tokens. Keep the
  existing `ThreadWindow` merge and scroll anchor.
- Page-slice (Tieba/NMB today): `NUMBERED` strategy. `PageRequest` carries the
  source token; `TopicRepository.ensureTopicComments(token)` fetches exactly one
  page into the cache and `getTopicCommentsPage(token)` returns a bounded page.
  `buildPage` must never re-slice an unbounded in-memory list.
- `PageAnchor.Index` for the floor/page jump is allowed only when
  `supportsJump`; the adapter maps it to Tieba `pn`, NMB page, or Discourse
  post number. The UI's floor jump is `Index(page = floor)` for page sources
  and `PageAnchor.Index(page = postNumber)` for window sources, but the label
  and capability decide which is shown.

### Local surfaces (Library, Inbox, Reader, social cache)

Use a **keyset** token, not raw offset:

```text
token = (sortKey, id)
WHERE (sortKey, id) < token ORDER BY sortKey DESC, id DESC LIMIT n
```

Offset is acceptable only for a snapshot that cannot change; Library/Inbox
mutate on read/mute/delete, so offset can skip or duplicate. Count queries stay
separate and are returned as `totalItems`, not used to infer `hasMore`.

### Social

The timeline is a local cache read in the stable order `createdAt DESC,
sourceId ASC, id DESC`. Its token is a `PagingKind.CURSOR` keyset position
`(createdAt, sourceId, id)` of the last loaded row, bound to the surface
`social`/`timeline` and the fingerprint `LocalPagingQueries.social(sourceId,
query)`. The SQL predicate matches the order exactly:

```sql
WHERE createdAt < :cursorCreatedAt
   OR (createdAt = :cursorCreatedAt AND sourceId > :cursorSourceId)
   OR (createdAt = :cursorCreatedAt AND sourceId = :cursorSourceId AND id < :cursorId)
ORDER BY createdAt DESC, sourceId ASC, id DESC LIMIT :limit
```

The repository reads `limit + 1` rows, so `next` exists only when another row
really does; `hasMore` is exactly `next != null` and a full page is not proof.
`previous` is null (forward-only older timeline), and `totalItems` comes from
the separate count query.

"Load older" is two steps, not one page counter: a connector
`CursorDirection.OLDER` read (`max_id`) fills the cache, then the cache is read
at the **same** token so already loaded rows are not re-emitted. The connector
`max_id`/`min_id` cursor stays inside `SocialRepository.refresh`; the UI token
is always the local cache position.

## Migration waves

### Wave 1: contract and conformance (no UI behavior change)

- Add `PagingContract.kt`, token codec, and profile declarations.
- Add a shared `PagingContractTest` suite: first page, next page, last page,
  exactly-full page, empty page, stale token, duplicate boundary, total,
  backward, failure.
- Add profiles to source registrations. Do not change source method signatures
  yet; adapt legacy `PagedResult` at the boundary.

### Wave 2: source adapters

- Normalize all source `nextCursor` values into opaque tokens. Fix the
  zero/one bases inside Discourse/Tieba/NMB adapters and set explicit
  `hasMore`/`totalItems`/`totalPages`.
- Add a test per source that walks three pages and asserts no duplicates and
  no skipped ids.

### Wave 3: token surfaces

- Feed/Search/Channel/Thread states store `PageToken` and never do page
  arithmetic. `FeedMergeCoordinator` replaces the shared page fan-out.
- Thread page-slice uses bounded `ensureTopicComments(token)` and a page cache;
  window sources keep window tokens.
- Remove `FeedQuery.page` and `ThreadRequest.page` from the presentation
  contract; keep them only as adapter-local values.

### Wave 4: local keyset and legacy Pager

- Convert Library/Inbox/Reader to keyset tokens; keep total counts separate.
- Make `GenericRemoteMediator` accept a token fetcher and stop treating the
  cursor as a page number. Include the query fingerprint in the remote key
  type so a filter change cannot reuse stale keys.

## Acceptance criteria

- No `page + 1`, `page - 1`, or `cursor.toInt()` outside a source adapter.
- Every append request carries the previous response's token, never a
  recomputed page number.
- A source contract test proves: page 1 + page 2 + page 3 have disjoint ids;
  an exactly-full last page does not produce a phantom page; a stale token is
  rejected; a failed source keeps its token.
- Multi-source merge has tests for unequal page sizes, one exhausted source,
  one failed source, and duplicate boundary rows.
- Thread page-slice memory is bounded by `pageSize * maxCachedPages`, and the
  UI can jump only when the capability says so.

## Explicit non-goals

- A universal total order across independent sources without a server
  aggregate. That is not implementable from per-source pages; the UI must
  either use an aggregate endpoint or declare a merge order.
- Teaching the UI each source's page base. That is the bug this contract is
  designed to remove.

## Jump (跳页 / 跳楼) — part of the same contract

Jumping is **not** a separate feature bolted onto paging: a jump is a
`PageAnchor.Index` request whose accuracy the source declares. Keeping the two
apart is what produced the current `page = ((floor - 1) / pageSize) + 1`
arithmetic in `ThreadReducer.kt:351-362`.

### What each source can actually do

| Surface | Jump input | Native mechanism | Real accuracy |
|---|---|---|---|
| Discourse topic | post number (floor) | `GET /t/{id}/{post_number}.json` | **Exact**: server resolves the post |
| Discourse channel/feed | page index | `page` query | Exact page, not a row id |
| Tieba topic | floor → page | `pn` only (`c/f/pb/page`) | **Nearest page**; the floor is then located inside that page. `poOnly=1` makes floors non-contiguous, so the floor cannot be derived from the page |
| Tieba channel | page index | `pn` | Exact page |
| NMB topic/channel | page index | page query | Exact page; no total. A too-large page must be reported, not silently clamped — but the live behaviour is that `showf`/`timeline` repeat their last page instead of returning empty, so the adapter detects the repeat and ends the walk |
| Social / Library / Inbox / Reader | none | keyset/offset | **No jump**; only "load more" (a jump to an unknown token is not supported) |

`hasJumpPage` on `SourceCapabilities` is a boolean that conflates "can jump to a
page" with "can jump to a floor". It must become a declared target set.

### Types

```kotlin
enum class JumpTarget { PAGE, POST_NUMBER, POST_ID }

enum class JumpAccuracy {
    EXACT,          // the surface lands on the requested row
    NEAREST_PAGE,   // the surface lands on the page that should contain it
    UNSUPPORTED,
}

data class JumpCapability(
    val target: JumpTarget,
    val accuracy: JumpAccuracy,
    val requiresTotal: Boolean = false,
)

data class JumpRequest(
    val target: JumpTarget,
    val value: Long,          // page index (1-based) or post number
    val postId: String? = null, // POST_ID target
)
```

`PagingProfile` carries the declared jump capabilities for its surface.

### Resolution rules

1. **The adapter resolves a jump to a token.** `JumpRequest` never reaches a
   connector as a page computed by the UI. `ThreadDependencies.jumpTo(request)`
   returns a `Page<T>` plus `focusItemId` (or `focusMissing = true`).
2. **Exact targets win.** A `POST_NUMBER` jump for Discourse is one window
   request; the returned page carries the focus post. No page arithmetic.
3. **`NEAREST_PAGE` is stated in the UI.** Tieba's jump lands on the page the
   source computed; the pane then scrolls to the floor if it is present and
   says `已定位到第 N 页，楼层 #M 不在本页` when it is not. It must not pretend
   the jump was exact.
4. **Filters change the meaning of a jump.** With `poOnly`, floors are not
   contiguous, so a floor→page mapping is only valid against the server's own
   `pn` semantics. A filter change drops `pendingFocusFloor` and the jump token
   (query fingerprint mismatch), rather than carrying it into an unrelated page.
5. **A jump is a replace, not an append.** It resets the loaded window, sets the
   anchor to the focus row, and records a scroll request. It never merges into
   the previous page list.
6. **Totals are optional, source-reported, and unit-typed.** Rows and pages are
   different facts and live in different fields: `Page.totalItems` (Discourse
   `posts_count`, NMB `ReplyCount`) and `Page.totalPages` (Tieba `total_page`).
   A row count must never be divided by a page size outside the adapter, and a
   page count must never be shown as a reply count. When both are absent the
   jump dialog must not claim `第 1–N 楼`; it offers an open-ended input
   (`ThreadJumpDialog` currently renders `第 1–${state.totalFloors} 楼` for
   every source, which is a lie when the total is unknown).
7. **A client-side filter invalidates the server total.** Discourse `poOnly`
   fetches a full page and drops non-OP posts in the adapter, so `posts_count`
   no longer describes the filtered result: the page reports no total at all
   rather than a number that contradicts what the pane shows.
7. **Out-of-range is a source failure, not a silent clamp.** NMB has no total;
   a page far past the end returns an empty page and the pane reports
   `没有该页` with the current range, instead of showing an empty thread.

### Where the current implementation breaks

- `ThreadState.totalFloors` falls back to `replyCount + 1`; for Tieba that
  number is a reply count, not a floor number, so the dialog's range and the
  validation at `ThreadReducer.kt:337` are both unsound.
- `jumpToFloor` divides by `dialect.commentPageSize` while the connector pages
  by its own size (Tieba 30, NMB 19, Discourse 20). Any mismatch is a silent
  off-by-one page.
- `ThreadEvent.JumpToFloor(String)` carries a raw string into the reducer,
  which parses it; parsing belongs in one place with the capability check.
- The floor rail samples ticks and jumps by floor even for sources whose
  identity is `No.` (`ThreadDialect.identity`), so the affordance can appear
  where the concept does not exist.

### Acceptance criteria for jump

- No floor→page arithmetic outside a source adapter (`grep -n "pageSize"` in
  `feature/thread` must not appear in jump code).
- A jump request carries `JumpTarget` + declared accuracy; the UI renders
  "精确 / 最近页" from that declaration, never from the source id.
- Tests per source:
  - Discourse: `POST_NUMBER` jump resolves the exact post id.
  - Tieba: floor→page uses the adapter's page size; `poOnly` jump either
    resolves through the server or reports `NEAREST_PAGE` honestly.
  - NMB: page jump past the end reports an empty range; no clamp.
  - A surface without jump capability hides the affordance (already true for
    the dialog, not for the rail).
- A stale jump (filter changed while in flight) is dropped by the query
  fingerprint, not applied to the new page.
