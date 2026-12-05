# NMB live probe — 2026-12-05 (no cookie, public API)

Read-only probes against `https://api.nmb.best/api/` and `https://www.nmbxd1.com/`, run to resolve
the items `api-audit-nmb.md` §6 marked UNVERIFIED. Raw `curl --compressed`; no account used.

## 1. Tips-only terminal page is REAL (audit §3.4 → confirmed)

Thread `69890393` (`ReplyCount: 21`):

```
page=1   ReplyCount=21  len=20  ids [9999999, 69890426, 69890427, …]
page=2   ReplyCount=21  len=3   ids [9999999, 69891147, 69891152]
page=30  ReplyCount=21  len=1   ids [9999999]
page=31  ReplyCount=21  len=1   ids [9999999]
```

Conclusions:

- A page past the end returns **exactly** `Replies:[{"id":9999999,…}]` — one Tips sentinel, no real
  replies. It is a real server shape, not a defensive guess.
- The sentinel is **also prepended to every normal page**, including page 1. `9999999` is always the
  first element of `Replies`, and it counts toward the 20-element page.
- `Replies` never contains the OP: the thread id `69890393` does not appear in the list.

Therefore:

- Real replies per page = **19** (20 items minus the sentinel). `commentPageSize = 19` is correct.
- `totalPages = max(1, ceil(replyCount / 19))` — 21 replies → 2 pages, which is what the server
  serves. The `max(1, …)` floor is required: a 0-reply thread still has page 1 (the OP page).
- `hasMore` must be `nativePage * 19 < replyCount` using the `ReplyCount` from **the same response**.
  Deriving it from "the page list is non-empty" is wrong twice over: the sentinel keeps the list
  non-empty forever, and a short last page (2 replies) is still non-empty.
- Do **not** special-case the sentinel as "only terminal pages have it" — filter `id == 9999999`
  unconditionally, and never let it influence `hasMore`.

## 2. `timeline` beyond `max_page` repeats the last page (audit §3.6 → confirmed)

`getTimelineList` reports `max_page` per timeline (`综合线` = 20, `创作线` = 30, others = 20).
Requesting `timeline?id=1&page=20,21,22` returns the **identical** 20 rows (same ids, same order).
The response carries no page metadata, so the client cannot detect the repetition — it must clamp
with the `max_page` it already stores in `TimeLine.sq`.

## 3. `showf` past the end also repeats, with no metadata (extends audit §3.6)

`showf?id=4&page=100,101,102` return identical row sets. `showf` has no `max_page` field, so the
only safe end-of-list signal is the existing "page came back empty" convention — which the server
does **not** provide here. Practical rule: keep the token only while the page is non-empty **and**
new rows were observed; a repeated page must terminate the walk instead of appending duplicates.

## 4. `feed` with an unknown uuid returns `[]`, not blank (audit §3.7 narrowed)

`feed?uuid=test-probe-uuid&page=1` → `[]` with HTTP 200. The blank-body guard is still cheap
insurance, but the observed shape is a valid empty JSON array.

## 5. `addFeed` with a non-existent thread returns HTTP 200 + a quoted error (audit §3.3 → confirmed)

```
POST addFeed?uuid=test-probe-uuid&tid=999999999
→ 200  "该串不存在"
```

The body is a **JSON string literal** (quoted, unicode-escaped), so the current
`drop(1).dropLast(1)` accidentally produces the readable text — but it also corrupts every HTML
response. Quote-stripping must be conditional on the body really being a JSON string literal.

## 6. `getCDNPath` payload is a bare array with duplicate hosts (audit §6 narrowed)

```json
[{"url":"https://image.nmb.best/","rate":0.05},{"url":"https://image.nmb.best/","rate":0.95}]
```

The DTO shape is right; the list contains the same host twice with different `rate`, so
`maxByOrNull { it.rate }` picks the same URL either way. Third-party mirrors were not observed.

## 7. `ref` HTML is returned whole (audit §3.9 → confirmed as a real corruption)

`GET https://www.nmbxd1.com/Home/Forum/ref?id=69890393` → 786-byte HTML starting with
`<div class="h-threads-item">` and ending with `</div>`. The current `String` converter drops the
first and last character, so the markup loses its opening `<` and closing `>`. The ref regexes
happen to survive; any document-boundary-anchored parse would not.

## 8. Still UNVERIFIED

- Which post host accepts writes (`www.nmbxd1.com` vs `www.nmbxd.com`) — needs a logged-in post.
- Whether `po` returns the same sentinel shape (no public thread accepted it without a cookie).
- Multipart `Content-Type` behaviour on the Darwin engine.
- Cookie forwarding on cross-host redirects.
