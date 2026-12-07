# NMB HTTP API usage audit — Thread vs lightdao

Read-only audit. Scope: **production call sites only**, comparing *how* each endpoint is called
(method, path, query/body/part, page base, headers, response fields) — not feature gaps. No app was
run and no live request was made; every claim is source evidence. "How lightdao does it" is taken
from the Dart tree (`lightdao-inventory.md` was itself derived from it; where they differ the Dart
line wins).

Citations: `T:` = repo-relative path in `Thread`; `L:` = path in
`/home/jichang/workspace/github/0-saniou/lightdao`. `_NmbXdApiImpl.kt` is **generated** by Ktorfit
KSP (rebuilt on every compile) and is quoted because it is the only place that shows the real
request that leaves the device.

---

## 1. Scope and method

Thread's NMB client is `T:core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/nmb/remote/NmbXdApi.kt`
(Ktorfit interface, 24 methods), base URL `https://api.nmb.best/api/`
(`T:core-data/src/commonMain/kotlin/ai/saniou/thread/data/di/Di.kt:181`), cookie injected per request
by `installCookieAuth` (`T:core-data/src/commonMain/kotlin/ai/saniou/thread/data/di/Di.kt:190-195`,
`T:core-network/src/commonMain/kotlin/ai/saniou/thread/network/NetworkUtils.kt:10-18`,
`T:core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/nmb/NmbCookieProvider.kt:9-15`).
Checked: 15 endpoint calls reachable from production + 1 call lightdao makes and Thread does not.

| # | Thread call | Reachable from |
|---|---|---|
| 1 | `GET getCDNPath` | `T:core-data/.../data/manager/CdnManager.kt:43` ← `feature-forum/.../initializer/AppInitializer.kt:38` |
| 2 | `GET getForumList` | `T:core-data/.../source/nmb/NmbSource.kt:162` |
| 3 | `GET getTimelineList` | `T:core-data/.../source/nmb/NmbSource.kt:179` |
| 4 | `GET showf` | `T:core-data/.../source/nmb/NmbSource.kt:252` |
| 5 | `GET timeline` | `T:core-data/.../source/nmb/NmbSource.kt:250` |
| 6 | `GET thread` | `T:core-data/.../source/nmb/NmbSource.kt:269, 501` |
| 7 | `GET po` | `T:core-data/.../source/nmb/NmbSource.kt:499` |
| 8 | `GET thread` (trend, `id=50248044`) | `T:core-data/.../source/nmb/NmbSource.kt:116-121, 524` |
| 9 | `GET https://www.nmbxd1.com/Home/Forum/ref` | `T:core-data/.../data/repository/ReferenceRepositoryImpl.kt:35` |
| 10 | `POST …/doPostThread.html` (multipart) | `T:core-data/.../source/nmb/NmbCapabilityConnectors.kt:26` |
| 11 | `POST …/doReplyThread.html` (multipart) | `T:core-data/.../source/nmb/NmbCapabilityConnectors.kt:33` |
| 12 | `GET feed` | `T:core-data/.../source/nmb/SubscriptionRemoteMediator.kt:44` |
| 13 | `POST addFeed` | `T:core-data/.../data/repository/SubscriptionRepositoryImpl.kt:84, 114` |
| 14 | `POST delFeed` | `T:core-data/.../data/repository/SubscriptionRepositoryImpl.kt:94` |
| 15 | `GET https://nmb.ovear.info/nmb-notice.json` | `T:core-data/.../data/repository/NoticeRepositoryImpl.kt:38` |
| — | *(missing)* `GET getLastPost` | declared at `NmbXdApi.kt:250`, **no caller** |

Excluded, no Thread production caller: `ref` JSON (`NmbXdApi.kt:126`; only `NmbSource.kt:381`
`getReference()`, itself uncalled — lightdao also marks this endpoint dead), `login` (`:277`),
`getCookiesList` (`:285`), `applyNewCookie` (`:291`), `register` (`:297`), `resetPassword` (`:309`),
`getVerifyImage` (`:271`), `greetImage` (`:265`), `backupUrl` (`:40`). Also excluded: the image CDN
hosts themselves (only URL construction is compared) and all Tieba / Discourse / Google / GitHub
endpoints.

---

## 2. Endpoint-by-endpoint table

| Thread API | lightdao call | Verdict | Severity | Evidence (Thread / lightdao) |
|---|---|---|---|---|
| `GET {base}getCDNPath` | none — CDN list hardcoded | **EXTRA** (Thread-only) | Low | `T:…/CdnManager.kt:43-53` / `L:lib/utils/xdao_cdn.dart:16-27`, `L:lib/ui/widget/previewable_image.dart:240-241` |
| `GET {base}getForumList` | same path, no cookie | Match | — | `T:_NmbXdApiImpl.kt:70-77` / `L:lib/utils/xdao_api.dart:337-353` |
| `GET {base}getTimelineList` | same path, no cookie | Match | — | `T:_NmbXdApiImpl.kt:79-86` / `L:lib/utils/xdao_api.dart:360-377` |
| `GET {base}showf?id&page` | `id`,`page` 1-based, cookie optional | Match | — | `T:_NmbXdApiImpl.kt:88-97`, `T:…/NmbSource.kt:236-240` / `L:lib/utils/xdao_api.dart:381-402` |
| `GET {base}timeline?id&page` | same + `page > maxPage → []` | **MISMATCH** — no `max_page` clamp | High | `T:…/NmbSource.kt:240, 249-250` / `L:lib/utils/page_manager.dart:653` |
| `GET {base}thread?id&page` | same path; refetches the last cached page | Match (request) | — | `T:_NmbXdApiImpl.kt:99-108` / `L:lib/utils/xdao_api.dart:485-540` |
| `GET {base}po?id&page` | same | Match | — | `T:_NmbXdApiImpl.kt:110-119` / `L:lib/utils/xdao_api.dart:560-575` |
| `GET {base}thread?id=50248044&page` | same id; page from `ceil(replyCount/19)` | Match (request) | Low (page math duplicated ×3) | `T:…/NmbSource.kt:116-121, 636, 680` / `L:lib/utils/xdao_api.dart:965-987` |
| `GET …nmbxd1.com/Home/Forum/ref?id` | `$refCdn/Home/Forum/ref?id`, 429 retry, `.error` → throw | Match path; **body truncated** | Medium | `T:_NmbXdApiImpl.kt:162-170`, `T:core-network/…/SaniouResponseConverterFactory.kt:62-63` / `L:lib/utils/xdao_api.dart:676-725` |
| `POST …nmbxd1.com/home/forum/doPostThread.html` | `POST www.nmbxd.com/Home/Forum/doPostThread.html`, fields `content,fid,name,title,water=1\|0` + file part `image` | **MISMATCH — extra parts become empty-name text fields** | **Critical** | `T:NmbXdApi.kt:189-197`, `T:_NmbXdApiImpl.kt:181-186` / `L:lib/utils/xdao_api.dart:768-776, 810-830` |
| `POST …nmbxd1.com/home/forum/doReplyThread.html` | same with `resto` | **MISMATCH** (same cause) | **Critical** | `T:NmbXdApi.kt:200-208`, `T:_NmbXdApiImpl.kt:202-207` / `L:lib/utils/xdao_api.dart:793-808` |
| `GET {base}feed?uuid&page` | blank body → `[]` | **MISMATCH** — blank body becomes an error | Medium | `T:…/SubscriptionRemoteMediator.kt:44-50` / `L:lib/utils/xdao_api.dart:893-910` |
| `POST {base}addFeed?uuid&tid` | validates body `订阅大成功→_→` (quoted or bare) | **MISMATCH** — any 200 is success | High | `T:…/SubscriptionRepositoryImpl.kt:84-97` / `L:lib/utils/xdao_api.dart:918-944` |
| `POST {base}delFeed?uuid&tid` | validates body `取消订阅成功!` | **MISMATCH** (same) | High | `T:…/SubscriptionRepositoryImpl.kt:94-97` / `L:lib/utils/xdao_api.dart:946-963` |
| `GET nmb.ovear.info/nmb-notice.json` | declared there, unused | Match | — | `T:…/NoticeRepositoryImpl.kt:38` / `L:lib/utils/xdao_api.dart:995-1011` |
| *(none)* | `GET {lastPostHost}Api/getLastPost` right after posting | **MISSING** | Medium | `T:NmbXdApi.kt:250` (no caller) / `L:lib/utils/xdao_api.dart:873-890, 776, 795` |

Page bases: **1-based on both sides** for `showf`/`timeline`/`thread`/`po`/`feed`. Neither client
sends `sort`, `forumId`, `threadId` or `pageSize` on these routes, so Thread is not missing any
query parameter lightdao sends.

---

## 3. Detailed mismatches

### 3.1 Posting: every extra multipart part is serialized as a `""` text field (Critical)

`NmbXdApi.kt:194` declares `@Part("") parts: List<PartData>`; Ktorfit therefore generates a **string**
form field with an empty name, not a part: `parts?.filterNotNull()?.forEach { append("", "${it}") }`
— `"${it}"` is `PartData.toString()` (`T:_NmbXdApiImpl.kt:181-185`; reply at `:202-206`). So
`name`, `title`, `water` and the `image` file built in `T:…/NmbCapabilityConnectors.kt:43-57` never
reach the server as parts. Text-only posts still succeed, which is why this is invisible in manual
testing; any post with an image, name, title or watermark silently loses them. lightdao sends real
multipart: `request.fields.addAll({content, fid|resto, name, title, water})` plus
`request.files.add(MultipartFile.fromPath('image', path))` (`L:lib/utils/xdao_api.dart:810-824`).

Fix: drop the name from the annotation (`@Part parts: List<PartData>`, generated code then becomes
`parts.forEach { append(it) }`) or use named `@Part`s for each field; add a MockEngine assertion that
the body contains a part named `image` with a `filename=`.

Also on this route: Thread posts to `www.nmbxd1.com` with lowercase `/home/forum/` (`T:NmbXdApi.kt:189`),
lightdao posts to `www.nmbxd.com/Home/Forum/` and reserves `nmbxd1` for `getLastPost`/ref
(`L:lib/utils/xdao_api.dart:249-256`). One of the two hosts is redundant — see §6.

### 3.2 Posting: success is never verified and no `getLastPost` follow-up (High)

`extractNmbError` (`T:…/NmbCapabilityConnectors.kt:90-95`) only looks for the literal
`<p class="error">`; when absent the result is `PostResult(message = null)`, i.e. success. lightdao
requires a `.success` element and throws `未知错误` otherwise (`L:lib/utils/xdao_api.dart:852-864`),
then fetches the created post via `getLastPost` (`:776`, `:795`). Consequence: a proxy 502 page, a
login page, or any HTML without that exact markup reports a successful post; a truncated body (§3.9)
or an HTTP 4xx/5xx reads as success too, because the `String` converter returns `throwable.message`
on `KtorfitResult.Failure` (`T:core-network/…/SaniouResponseConverterFactory.kt:66-68`).

Fix: require `.success` (or `发串成功`/`回复成功`) and treat "neither marker" as an error; optionally
call `getLastPost()` and return the new id.

### 3.3 `addFeed` / `delFeed`: no response validation (High)

Thread returns the body verbatim and treats the call as successful
(`T:…/SubscriptionRepositoryImpl.kt:84-92`), so the documented `"该串不存在"` answer — HTTP 200, see
`T:NmbXdApi.kt:225` — is stored as a local subscription the server never accepted. lightdao compares
against the exact success strings, accepting both the JSON-quoted and the bare form, and throws on
anything else (`L:lib/utils/xdao_api.dart:918-925, 927-944, 946-963`). Two secondary problems in the
same path: `String` responses are unquoted by blindly dropping the first and last character
(`T:core-network/…/SaniouResponseConverterFactory.kt:57-70`), which corrupts the bare-text variant
lightdao explicitly supports (and every HTML response, §3.9); and `delFeed` deletes the local row on
**any** 200 (`T:…/SubscriptionRepositoryImpl.kt:94-95`).

Fix: a `responseSaysSuccess(body, expected)` equivalent applied before the DB write; strip quotes only
when the body really is a JSON string literal.

### 3.4 Thread comments: the terminal "Tips-only" page is treated as “has more” (High)

lightdao folds a page whose only reply is the Tips sentinel to empty, because that is how the server
expresses "past the end":
`if (pageThread.replies.length == 1 && pageThread.replies[0].id == 9999999) return [];`
(`L:lib/utils/page_manager.dart:433-435`, reproduced in `L:test/audit/page_manager_audit_test.dart:100`).
Thread filters the sentinel out of the items but derives `hasMore` from the **unfiltered** list:
`hasMore = thread.replies.isNotEmpty()` (`T:…/NmbSource.kt:463`; items filtered at `:517`). A tips-only
page therefore yields zero comments **and** a `next` token: "load more" never terminates and each tap
re-issues the same request. The legacy cursor path is correct by construction
(`nextCursor = if (comments.isNotEmpty())`, `T:…/NmbSource.kt:429`), and `jump()` sidesteps the bug by
hardcoding `hasMore = false` (`:491`) — the intended semantics were already known.

Fix: `hasMore = comments.isNotEmpty()` (post-filter), or the reply-count form
`page < max(1, ceil(replyCount / 19))` as lightdao does (`L:lib/utils/xdao_api.dart:48-55`).

### 3.5 Paging totals: `totalPages` collapses to 0, and page 1 is one row over the declared size (Medium)

Thread computes the page count three times as `(n / size) + (if (n % size > 0) 1 else 0)`, without
lightdao's floor of 1: `T:…/NmbSource.kt:283` (dead copy), `T:…/data/mapper/TopicMapper.kt:144` and
`:170` (live copies), plus a fourth, arithmetically equivalent copy at `T:…/NmbSource.kt:636` (`((replyCount - 1) / 19) + 1`).
lightdao: `int threadPageCount(int replyCount) => max(1, (replyCount / 19).ceil());`
(`L:lib/utils/xdao_api.dart:54-55`, pinned by `L:test/audit/page_manager_audit_test.dart:88-93`).
A thread with `ReplyCount: 0` therefore reports `totalPages = 0` in Thread (live flow:
`T:…/data/repository/TopicRepositoryImpl.kt:87-90` → `TopicMetadata.totalPages`), so the jump UI has no
page 1 to land on. Separately, page 1 returns the PO **plus** the page's replies
(`T:…/NmbSource.kt:511-515`) — 20 rows while `commentPageSize = 19` (`:76`) and
`T:…/data/paging/PagingProfileRegistry.kt:145-160` declare 19. lightdao keeps the PO in a separate
`header`/`headerReply` (`L:lib/utils/page_manager.dart:429`) and pages only replies, so Thread's
`pageSize`-derived row/floor arithmetic (`T:…/TopicRepositoryImpl.kt:350-358, 393-400`) is off by one
on page 1.

Fix: one shared `nmbThreadPageCount(replyCount)` with `max(1, ceil(n/19))`; decide explicitly whether
the PO counts as a row (if yes, page 1's `totalItems` must be `replyCount + 1`).

### Fixed after this audit (2026-12-08, commit `c2be1b75`)

- **Every reply was treated as the OP.** `ThreadReply.toDomain` hardcoded `floor = 1`; the
  reader drops `floor == 1` as the pinned original, so an NMB thread with 990 replies rendered
  zero of them, the list stayed one row tall, and the footer kept asking for the next page.
  NMB has **no floor**: lightdao labels a reply with its id (`No.<id>`, `reply_item.dart:165`,
  `thread.dart:782`) and Thread's `ThreadDialectV2` renders `No.<floor>` for this source, so
  `Comment.floor` now carries the reply id. The OP is no longer mixed into the comment page
  (page 1 used to be 20 rows against the declared 19, shifting later pages).
- **The next page fired without being visible.** `ThreadFooterV2` asked on every load instead
  of when the footer reached the viewport; it now gates on the footer's visibility.
- **A page that appended nothing still claimed a next page.** The reducer now ends the walk,
  which is what stops a stale `ReplyCount` from walking to the end of the thread.
- **Still open:** opening a topic reads page 1 twice — `getTopicMetadata` refreshes through
  `getTopicDetail(id, 1)` and `getTopicCommentsPage` then fetches the same page. Two requests,
  not a loop; collapsing them needs the metadata refresh to accept the comment page's own
  response.

### 3.6 `timeline` ignores the server's `max_page` (High)

`TimeLine.maxPage` is fetched and stored (`T:…/remote/dto/TimeLine.kt:15-16, 19-25`) but never read for
paging, while the field's own doc says a page beyond the limit **repeats the last page**. lightdao
clamps before the request: `if (page > maxPage) return [];` (`L:lib/utils/page_manager.dart:653`,
constructor `:641-644`). Thread requests `maxPage + 1`, receives the last page again, and
`hasMore = topics.isNotEmpty()` stays true (`T:…/NmbSource.kt:240`) — duplicates accumulate and
"load more" never ends. This is `timeline` only; `showf` has no such limit and its empty-page
convention is already correct.

Fix: read `maxPage` from `timeLineQueries` for the channel and return an empty page (no `next`) when
`page > maxPage`.

### 3.7 `feed` with a blank body (Medium)

lightdao special-cases `response.body.trim() == ''` → `[]` (`L:lib/utils/xdao_api.dart:902-904`).
Thread feeds the body straight into `SaniouResult<List<Feed>>` (`T:…/SubscriptionRemoteMediator.kt:44-50`);
a blank 200 body fails deserialization and becomes `SaniouResult.Error`
(`T:core-network/…/SaniouResponseConverterFactory.kt:28-47`), so a fresh subscription key shows an
error instead of an empty list. Whether the server really returns a blank body is UNVERIFIED (§6), but
the guard is one line.

Fix: treat a blank body as `[]` in the mediator's fetcher (or in the converter for `List<T>`).

### 3.8 Response models: fields lightdao treats as optional that Thread requires (Medium)

| Field | Thread | lightdao |
|---|---|---|
| reply `title` | required (`T:…/remote/dto/Thread.kt:42`) | `json['title'] as String? ?? '无标题'` (`L:lib/data/xdao/reply.dart:54`) |
| feed `admin` | required `Long` (`T:…/remote/dto/Feed.kt:40`) | `json['admin'] ?? '0'` (`L:lib/data/xdao/feed_info.dart:68`) |
| `Hide` on thread | required (`T:…/remote/dto/Thread.kt:29-30`, `ForumThread.kt:32-33`) | `?? 0` on replies (`L:lib/data/xdao/reply.dart:58`); key-checked on threads |
| reply `sage` | **not modelled** (`T:…/remote/dto/Thread.kt:37-48`) | parsed, drives the SAGE tag (`L:lib/data/xdao/reply.dart:56`) |

One reply missing `title` fails the whole page in Thread (kotlinx throws → `SaniouResult.Error`), where
lightdao substitutes a default; the absent `sage` is silent data loss. Fix:
`val title: String = "无标题"` on `ThreadReply`, `val admin: Long = 0` on `Feed`, `val hide: Long = 0`
on `Thread`/`ForumThread`, and add `sage: Long = 0` to `ThreadReply` (map it to the existing `SAGE` tag
in `T:…/remote/dto/NmbMapper.kt:124-138`).

### 3.9 Smaller findings

- **`getCDNPath` has no lightdao counterpart.** Thread picks `maxByOrNull { it.rate }`
  (`T:…/CdnManager.kt:50-52`); lightdao hardcodes `https://image.nmb.best/{thumb,image}/<img><ext>` and
  never asks for a CDN list. Thread's default matches (`CdnManager.kt:18`), so this is an extra startup
  request whose payload is trusted blindly (§6). The `thumb/`+`image/` shape itself matches
  (`T:…/CdnManager.kt:111-115` / `L:lib/ui/widget/previewable_image.dart:240-241`).
- **Every `String` response is truncated at both ends** by `drop(1).dropLast(1)`, including `refHtml`,
  `postThread`, `postReply` (`T:core-network/…/SaniouResponseConverterFactory.kt:62-63`). HTML loses its
  first `<` and last `>`; the ref regexes survive (`T:…/ReferenceRepositoryImpl.kt:63-69`), anything
  anchored at document boundaries would not.
- **Cookie is sent on every NMB request**, including `getForumList`/`feed`/`addFeed` where lightdao
  sends none (`L:lib/utils/xdao_api.dart:340, 894, 929, 948`). Harmless; no CSRF/Referer/UA either side.
- **Redirect handling differs.** lightdao disables auto-redirect and re-follows manually, refusing to
  forward `Cookie` outside a host allowlist (`L:lib/utils/xdao_api.dart:85-156`); Thread uses Ktor's
  default, which copies request headers to the redirect target, so `userhash` follows any 30x (§6).
- **`timeLine.toDomain()` fabricates `topicCount = maxPage * 20`**
  (`T:…/remote/dto/NmbMapper.kt:25`), turning a page limit into a thread count; lightdao uses `maxPage`
  only to clamp paging.

---

## 4. Tests that codify the current (wrong) behaviour

- `T:core-data/src/jvmTest/kotlin/ai/saniou/thread/data/source/nmb/NmbPagingAdapterTest.kt:123-200`
  `commentPagesAreOneBasedAndTokenCarriesTheNextPage` — asserts page 1 = PO + 5 replies = 6 items with
  `totalItems = 5`, pinning the +1 row (§3.5); no tips-only page is exercised.
- `…/NmbPagingAdapterTest.kt:212-250` `aPagePastTheEndIsEmptyWithNoNextTokenInsteadOfClamping` — the
  end-page fixture is `"Replies":[]`, not `[{id:9999999}]`, so the real end-of-thread shape (§3.4) is
  untested and the wrong `hasMore` passes.
- `…/NmbPostingConnectorTest.kt:36-52` `oneLegacyAttachmentStillPostsAsTheSingleImagePart` — asserts
  `api.lastPostParts.size == 1` on the fake, which never serializes the body, so the empty-name part
  bug (§3.1) and the fake's non-NMB success body `"订阅成功"` (§3.2) both pass.
- `T:core-data/src/jvmTest/kotlin/ai/saniou/thread/data/repository/SubscriptionRepositoryImplTest.kt:32-52`
  `toggleSubscriptionUpdatesRemoteAndLocalStateForBothDirections` — asserts the raw fake string
  `"订阅大成功 key/2001"` is returned as the message and the local row is written: "any 200 = subscribed"
  (§3.3).
- `…/SubscriptionRepositoryImplTest.kt:53-66` `remoteFailureLeavesLocalSubscriptionUntouched` — covers
  only the thrown-exception case; the `"该串不存在"` 200 response is untested.
- `T:core-data/src/jvmTest/kotlin/ai/saniou/thread/data/repository/TopicRepositoryImplTest.kt:34-60`
  — asserts `totalPages = 3` for 61 replies / size 20; the `commentCount = 0` case (§3.5) is absent.
- Keep as-is: `…/contract/NmbXdContractTest.kt:24-87` pins the exact query strings
  (`id=4&page=2`, `uuid=sub-1&page=3`); `NmbPagingAdapterTest` pins the 1-based base and no-clamp jump.

---

## 5. High-confidence fixes, ordered by impact

1. **Fix the multipart parts** (`T:NmbXdApi.kt:194, 205`): raw `@Part` list or named `@Part`s, plus a
   body-shape assertion. Until then NMB posting is text-only in production. (§3.1)
2. **Verify post success**, treating "no marker" as failure; optionally call `getLastPost`
   (`T:…/NmbCapabilityConnectors.kt:37-41, 90-95`). (§3.2, missing call in §2)
3. **Validate `addFeed`/`delFeed` bodies** before touching the local subscription row
   (`T:…/SubscriptionRepositoryImpl.kt:84-97`). (§3.3)
4. **Fix comment `hasMore`** to use the filtered list or the reply-count page math
   (`T:…/NmbSource.kt:463`). (§3.4)
5. **Clamp `timeline` to `max_page`** (`T:…/NmbSource.kt:244-262`, needs the `TimeLine` row). (§3.6)
6. **One `nmbThreadPageCount()` with `max(1, ceil(n/19))`** used by `TopicMapper` ×2,
   `NmbSource.getTopicMetadata` and the trend prediction. (§3.5)
7. **Blank `feed` body → `[]`** (`T:…/SubscriptionRemoteMediator.kt:44-50`). (§3.7)
8. **Loosen the four DTO fields and add `ThreadReply.sage`**
   (`T:…/remote/dto/Thread.kt:37-48`, `T:…/remote/dto/Feed.kt:40`). (§3.8)
9. **Stop blindly stripping the first/last character** of `String` responses; strip only when the body
   is a JSON string literal (`T:core-network/…/SaniouResponseConverterFactory.kt:57-70`). (§3.3, §3.9)
10. Consistency: reconcile the post host (`nmbxd1` vs `nmbxd.com`), justify or drop `getCDNPath`, and
    stop deriving `topicCount` from `maxPage` (`T:…/NmbMapper.kt:25`).

---

## 6. UNVERIFIED

- **`getCDNPath` contract.** No lightdao reference and no Thread fixture: whether
  `GET https://api.nmb.best/api/getCDNPath` returns a bare `[{url, rate}]` array (as
  `T:…/remote/dto/CdnPath.kt:5-9` assumes), whether `rate` is always a JSON number, and whether the
  returned hosts can be third-party mirrors — Thread would then load images from them without the
  consent gate lightdao applies (`L:lib/utils/xdao_cdn.dart:46-57`).
- **Which host accepts posting.** Thread uses `www.nmbxd1.com`, lightdao `www.nmbxd.com`; both are in
  lightdao's CDN list and the official doc quoted in `T:NmbXdApi.kt:183-185` names `nmbxd1`. Not
  verified against a live server.
- **Tips-only terminal page (§3.4).** The rule comes from lightdao's code comment plus two of its
  tests; no Thread fixture or capture confirms the server still emits `Replies:[{id:9999999}]` for
  out-of-range thread pages.
- **Blank `feed` body (§3.7).** lightdao guards for it; no recorded response shows it.
- **Optional fields (§3.8).** That the server ever omits reply `title` or feed `admin` is inferred from
  lightdao's defensive defaults, not observed; Thread's fixtures always include them.
- **Multipart `Content-Type` on non-OkHttp engines.** `installSaniouDefaults` sets
  `Content-Type: application/json` on every request (`T:core-network/…/SaniouKtorfit.kt:94-96`),
  including the multipart posts and HTML GETs (lightdao sends `application/x-www-form-urlencoded` on
  GETs). OkHttp's `BridgeInterceptor` overwrites it from the body, so Android/JVM is fine; the Darwin
  engine was not verified.
- **Cookie on cross-host redirects.** Thread relies on Ktor's automatic redirect; whether the header is
  forwarded and whether the server redirects `thread`/`ref` cross-host today was not verified.
- **Trend page prediction** (`replies.size < 19`, `T:…/NmbSource.kt:680`) assumes a full page has
  exactly 19 replies; a page carrying the Tips sentinel may have 20 entries. Not verified live.
