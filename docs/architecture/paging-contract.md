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
| Tieba channel/comments | one-based `pn`, fixed `rn`; comments expose `total_page` | `TiebaSource.kt:128-140`, `:186-240` |
| NMB channel/comments | one-based page; no reliable total | `NmbSource.kt:177-205`, `:369-412` |
| Social / ActivityPub | `max_id` / `min_id` cursor over a local cache | `SocialRepositoryImpl` + `SocialStoreV2` |
| Library / Inbox / Reader | local `LIMIT/OFFSET` + total count | `LibraryStateV2`, `InboxReducerV2`, `ReaderStateV2` |

The UI layer currently mixes page numbers and cursors:

- `FeedQueryV2.page` is zero-based and `FeedReducerV2.kt:242-251` increments it.
- `DomainFeedDependenciesV2.kt:147` converts to one-based for the aggregate,
  while `:177-187` passes the zero-based value to a connector, and `:229-236`
  adds one for search.
- `ThreadReducerV2.kt:268-296` computes `page + 1` / `page - 1` even though
  Tieba comments are one-based and Discourse comments are one-based.
- `PagedResult` only has `prevCursor` / `nextCursor`; it has no `hasMore` or
  `total`. NMB and Tieba topic lists infer "more" from a non-empty page, so an
  exactly-full last page produces one extra request.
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
    val total: Long? = null,
    val pageIndex: Int? = null,
)
```

A token payload is source-private, for example:

```json
{"v":1,"source":"tieba","surface":"comments","query":"po:0;rev:0","kind":"page","page":2}
{"v":1,"source":"social","surface":"timeline","query":"all","kind":"max_id","value":"12345"}
{"v":1,"source":"discourse","surface":"topic","query":"t1","kind":"window","postIds":["..."],"highest":42}
```

The codec lives in `core-data`, not in UI. Decode failure is a stale token: the
surface resets to the first page and reports a retryable failure, never crashes.

## Per-surface adapters

### Feed (single source)

`FeedDependenciesV2` returns `Page<FeedItemV2>` with `nextToken`. `FeedStoreV2`
stores the token, appends, and stops when `next == null && hasMore == false`.
The reducer never sees a page integer.

Source mappings:

- Discourse: token page is zero-based internally; adapter adds/removes the
  zero base. `FeedRequest.page` remains zero-based for that connector.
- Tieba/NMB: token page is one-based internally; adapter maps to `pn`.
- Social: token is the repository's cache offset or connector `max_id`; keep
  them separate surfaces (`timeline` vs `older`).

### Feed (multi-source)

`FeedMergeCoordinator` owns, per source:

```kotlin
data class SourceCursorState(
    val sourceId: String,
    val next: PageToken?,
    val exhausted: Boolean,
    val buffer: List<FeedItemV2>,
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

`ChannelStateV2` already stores `nextCursor` (`ChannelStateV2.kt:96`); replace
it with `PageToken` and keep the source adapter as the only place that knows
Discourse's zero base or Tieba/NMB's one base. `hasMore` comes from the
adapter, not from `items.isNotEmpty()`.

### Thread comments

Two strategies, selected by capability, not by source id:

- `supportsTopicWindow` (Discourse today): `Window` strategy. Requests carry
  post ids or a post number; `next`/`previous` are window tokens. Keep the
  existing `ThreadWindowV2` merge and scroll anchor.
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
separate and are returned as `total`, not used to infer `hasMore`.

### Social

The timeline is a local cache read with an `offset` token; "load older" is a
connector `CursorDirection.OLDER` read (`max_id`), then a cache re-read. These
are two tokens, not one page counter. The current `hasMore = posts.size >=
limit` heuristic is acceptable only as a fallback; prefer an explicit
`nextOffset`/end marker when the cache can answer it.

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
  `hasMore`/`total`.
- Add a test per source that walks three pages and asserts no duplicates and
  no skipped ids.

### Wave 3: v2 surfaces

- Feed/Search/Channel/Thread states store `PageToken` and never do page
  arithmetic. `FeedMergeCoordinator` replaces the shared page fan-out.
- Thread page-slice uses bounded `ensureTopicComments(token)` and a page cache;
  window sources keep window tokens.
- Remove `FeedQueryV2.page` and `ThreadRequestV2.page` from the presentation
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
