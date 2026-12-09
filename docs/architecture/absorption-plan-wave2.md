# Absorption plan — wave 2 (the five gaps that need a data-model change)

Source of truth for *what is missing* is `docs/reference/feature-matrix-refresh.md` §3. This file
records only the contracts I am about to hand to implementation slices, so two agents cannot invent
two different shapes for the same feature.

Wave 1 (running) closes: chat AI summaries (gap 3), social reply authoring (gap 4), composer
emoji + post edit (gap 8), settings backup/storage/shortcut help (gap 12), History + read-later
(gap 10). Wave 2 is what is left after those land.

## Order and why

| # | Gap | Why it is wave 2 and not now |
|---|---|---|
| 1 | Boost (`discourse-boosts`) | Needs `ConnectorRegistry` + `SourceCapabilities`, both owned by the running composer slice. |
| 2 | Post-voting (Q&A) | Same two files, plus a new `Topic` field — must not race the composer slice's `SourceCapabilities` edit. |
| 3 | Discourse nested tree | Needs `DiscourseApi`, owned by the composer slice (post edit). |
| 4 | In-thread search / TOC / spoiler | Needs `composeApp/.../feature/thread/**` (composer slice) and `core-ui/src/commonMain/kotlin/ai/saniou/coreui/components/content/BodyHtml.kt`. |
| 5 | Mobile media player + save | Desktop-only by user decision; needs device verification that is out of scope. |

## 1. Boost

**Contract** (new file `core-domain/.../source/BoostConnector.kt`, one interface, no defaults that lie):

```kotlin
interface BoostConnector : SourceConnector {
    suspend fun createBoost(postId: String, raw: String): Result<PostBoost>
    suspend fun deleteBoost(boostId: String): Result<Unit>
    suspend fun getBoost(boostId: String): Result<PostBoost>
    suspend fun flagBoost(boostId: String, flagTypeId: Int, message: String? = null): Result<Unit>
}

data class PostBoost(
    val id: String,
    val cooked: String,
    val authorId: String,
    val authorName: String,
    val canDelete: Boolean,
    val canFlag: Boolean,
)
```

**Endpoints** (form-encoded, `CFluxDo/lib/services/discourse/_posts.dart:465-483`,
`_users.dart:206-213`): `POST /discourse-boosts/posts/{post_id}/boosts` (`raw`),
`DELETE /discourse-boosts/boosts/{id}`, `GET /discourse-boosts/boosts/{id}`,
`POST /discourse-boosts/boosts/{id}/flags` (`flag_type_id`, `message`),
`GET /discourse-boosts/users/{username}/boosts-given.json` (`before_boost_id`, cursor page of 20).

**Carrier**: the reader needs `boosts` on a post and `can_boost` on it — add both to
`core-domain/.../model/forum/Comment.kt` (`boosts: List<PostBoost> = emptyList()`,
`canBoost: Boolean = false`), mapped in `DiscourseMapper` from the post payload
(`CFluxDo/lib/models/topic.dart:867,1114-1118`).

**Capability**: `SourceCapabilities.supportsBoost` (default false) + conformance rule
"boost advertised without a boost connector". A plugin is either there or it is not; the reader shows
the entry point only when the capability is declared *and* the post says `can_boost`.

**UI**: a boost block under the post (rendered with `BodyMarkupV2`, same as the body), a compose
sheet (`raw`, 600-char cap enforced by the server, so show its error verbatim), delete for
`canDelete`, flag for `canFlag` reusing the existing report reason picker shape.

**Test gate**: `DiscourseBoostContractTest` asserting path + form fields for all four calls, plus
"no connector → capability false → no UI entry point".

## 2. Post-voting (Q&A topics)

**Model**: `Topic.isQa: Boolean = false`, `Topic.postVotes: Int? = null`; per-post
`Comment.voteCount: Long = 0`, `Comment.voteDirection: Int? = null` (`1` up, `-1` down, null none)
(`CFluxDo/lib/models/topic.dart:154-190,384`, `providers/topic_detail/_post_updates.dart:152`).

**Endpoint**: `PUT /post_voting/vote` / `DELETE /post_voting/vote` — **verify the exact shape against a
live plugin before writing the adapter**; the reference only shows the model, not the request
(`grep -rn "post_voting" CFluxDo/lib` returns model fields only). If the request shape cannot be
established from a live site, do **not** guess: ship the read side (counts + sort) and keep the
write side behind a capability that stays false, with the reason written in the ledger.

**Sort**: the Q&A topic's activity/vote sort is a `TopicStreamConnector` window option, not a new
endpoint.

**UI**: vote count badge on the post header, up/down control only when `voteDirection` is not null
(i.e. the server says this user may vote), 已回答 badge from the accepted-answer path that already
exists, and the sort switch in `ThreadFilterBar`.

## 3. Discourse nested tree

**Endpoints** (`CFluxDo/lib/services/discourse/_nested.dart:7-60`):
`GET /n/topic/{id}.json` (`sort=old`, `page=0`, `track_visit`),
`GET /n/topic/{id}/context/{postNumber}.json`, `GET /n/topic/{id}/children/{postNumber}.json`
(`sort=old`, `page`, `depth=1`).

**Contract**: new `NestedThreadConnector` with `getNestedRoots(topicId, sort, page)`,
`getNestedContext(topicId, postNumber)`, `getNestedChildren(topicId, postNumber, page, depth)`.
Paging is the same opaque-token rule as everywhere else: `page` stays inside the adapter,
`NumberedPageTokens` emits the token, `PagingProfileRegistry` gains a `nested` surface for the
discourse family.

**UI**: a tree mode in the reader, entered only when the source declares
`SourceCapabilities.supportsNestedTree`; each node renders `depth` indentation and lazily loads its
children through the same `ThreadDependenciesV2.loadNestedReplies` seam the 楼中楼 work already
established (one seam, two protocols).

**Risk**: `/n/topic` is a plugin route. A 404 must surface as "该站点未启用嵌套视图", never as an
empty tree.

## 4. In-thread search / TOC / spoiler

- Search: `GET /search.json?q=topic:{id}+{term}` (`CFluxDo/lib/services/discourse/_search.dart`),
  results rendered as jump rows that reuse the existing `JumpRequest` path (no second jump
  implementation).
- TOC: derived from the loaded post stream's headers — no endpoint, so it must say "基于已加载楼层"
  when the stream is windowed.
- Spoiler: `BodyHtml` currently flattens `details`/`summary` (`core-ui/src/commonMain/kotlin/ai/saniou/coreui/components/content/BodyHtml.kt:50,154`);
  render them as a collapsed block whose expansion is local UI state, and keep the plain-text
  projection (`BodyMarkup.toPlainText`) hiding the content until expanded so search and
  previews do not leak a spoiler.

## 5. Mobile media

Out of scope by user decision (m08042): desktop-first, no Android/iOS verification. The desktop
JCEF player and the image save path stay as they are; `MediaFileService` gains no `saveVideo` until a
device round can actually verify the file lands in the gallery.

## Status — contracts landed, three slices running

`847e28a4` landed the shared contracts so three parallel slices cannot invent three shapes for
the same feature. What exists now (no source declares any of it yet, so behaviour is unchanged):

| Contract | File | Landed shape |
|---|---|---|
| Boost | `core-domain/.../model/forum/PostBoost.kt`, `source/PluginConnectors.kt` | `PostBoost(id, cooked, authorId, authorName, authorAvatarUrl, canDelete, canFlag, userFlagStatus)`; `BoostMutation.Confirmed/Accepted` so `{success:"OK"}` never becomes a fabricated row; `BoostConnector` with `getUserBoosts(username, PageRequest)` (the `before_boost_id` cursor stays inside the adapter) |
| Boost carrier | `core-domain/.../model/forum/Comment.kt` | `Comment.boosts`, `Comment.canBoost` — "the server sent no boosts" and "this post cannot be boosted" are separate facts |
| Post voting | `core-domain/.../model/forum/PostVoting.kt` | `PostVoting(voteCount, voteDirection, canVote)` **nullable** on `Comment.voting`: null = plugin off, not "0 votes and votable"; `TopicVoting(isQa, voteCount, userVotedDirection)` on `Topic.voting` |
| Post voting write | `source/PluginConnectors.kt` | `PostVotingConnector.vote(postId, "up"|"down")` / `removeVote(postId)`; the plugin answers `{success:"OK"}` with no counts, so the adapter must re-read or leave the numbers alone — never compute them |
| Nested tree | `source/PluginConnectors.kt` | `NestedThreadConnector.getNestedRoots/getNestedContext/getNestedChildren` + `NestedNode(..., depth, childCount)`; `depth` is the server-reported depth and `childCount` stays null when unreported |
| Capabilities | `model/SourceCapabilities.kt` | `supportsBoost`, `supportsPostVoting`, `supportsNestedTree`, each with a `SourceConformance` rule so a promise without a connector fails the build |
| Registry plumbing | `ConnectorRegistry`, `DefaultConnectorRegistry`, `RuntimeSourceRegistration`, `DefaultSourceCatalog` | `boosts()`, `postVoting()`, `nestedThread()` lookups (nullable by design: a site either has the plugin or it does not) |
| Paging | `core-data/.../paging/PagingSurfaces.kt`, `PagingProfileRegistry.kt` | `NESTED` surface with a zero-based discourse profile |

Three slices are implementing the adapters and UI against these contracts: boost (Discourse
`discourse-boosts` + reader block + compose sheet), post voting (Discourse `post_voting` + vote
control), and the nested-tree/topic-search data layer plus the `details`/`summary` spoiler renderer.
Read-side fields arrive on the post payload, so a reader can show counts even where the write
capability stays false.

## Definition of done for every row

1. Capability declared by the connector that can really serve it, and `SourceConformance` fails when
   the promise has no connector.
2. Request shape pinned by a MockEngine contract test (`file:line` in the report).
3. Failure paths surface the server's own message; nothing reports success without a write.
4. Reducer tests for the UI slice; one Compose smoke test proving the entry point is absent when the
   capability is false.
5. Ledger (`docs/reference/absorption-status.md`) and `feature-matrix-refresh.md` §5 updated with the
   new test count.
