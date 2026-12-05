# Discourse API-usage audit — Thread vs CFluxDo

Read-only audit. No production file was modified; this report is the only artifact.

## 0. Path legend (full paths, referenced below as `Name:line`)

- `DiscourseApi.kt` = `core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/remote/DiscourseApi.kt`
- `DiscourseSource.kt` = `core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/DiscourseSource.kt`
- `DiscourseFeedConnector.kt`, `DiscourseTopicConnectors.kt`, `DiscourseNotificationConnector.kt`,
  `DiscourseBookmarkConnector.kt`, `DiscourseCapabilityConnectors.kt`, `DiscourseChatConnector.kt`,
  `DiscoursePrivateMessageConnector.kt`, `DiscourseUserProfileConnector.kt`,
  `DiscoursePostActionConnector.kt`, `DiscourseDraftConnector.kt` = same
  `core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/` directory
- `dto/DiscourseX.kt` = that directory's `remote/dto/`
- `CFluxDo/lib/services/discourse/_topics.dart` etc. = `/home/jichang/workspace/github/0-saniou/CFluxDo`
  (checked-out revision `1.3.4+2026111712`); cited as `_topics.dart:186`
- Discourse server truth cited from `discourse/discourse` `main` controllers/routes where a param or
  method mattered (fetched during the audit, not vendored): `topics_controller.rb:17-24,1523-1575`,
  `notifications_controller.rb:8-95`, `posts_controller.rb:168-196,835-850,959-975`,
  `config/routes.rb`, `lib/topic_view.rb:160,511-521,577-583`, `uploads_controller.rb:27-120`,
  `users_controller.rb:2129-2155`, `bookmarks_controller.rb`.

## 1. Scope and method

Checked: every method in `DiscourseApi.kt` (97 `suspend fun`s across 96 declared `@VERB("path")`
literals) that the connector layer actually invokes, plus the DTOs each response is decoded into. Both sides were read at the call site,
not from the inventory doc: request method/path, query keys, body encoding, headers, page base/page
size, and required-vs-optional response fields. Thread's production path = `DiscourseSourceFactory`
registrations consumed by `composeApp/.../v2/wiring/*`; call sites that no v2 dependency reaches are
marked `unreachable` and judged as such.

Excluded (out of parity scope, not defects): MessageBus long-poll, `/session.json` login,
`topics/timings` (Thread does not call it at all — it keeps read state locally), S3 multipart upload
(CFluxDo `uploads/create-multipart.json` family; Thread only uses `uploads.json`), chat endpoints
Thread never models (channel create/rename, thread create/read, channel read receipts, DM channel
creation, `/chat/{id}/quote`, bulk delete, AI summarize, `post_voting`/`voting`/`policy`/`assign`/
`nested`/`boost` plugins), and `read.json`/`hashtags/search.json`.

## 2. Endpoint table

Verdict: ✅ parity · ⚠️ harmless / low severity · ❌ behavioral mismatch · ⛔ route or shape
cannot work · ➖ unreachable from production (dead path) · ❓ cannot be decided without a live server.

| Thread API | CFluxDo call | Verdict | Severity | Evidence (Thread / CFluxDo) |
|---|---|---|---|---|
| `GET latest.json?page&order&ascending&topic_ids` | `/latest.json`, `page` only when >0 | ⚠️ | Low | `DiscourseApi.kt:87` sends `page=0` on first load / `_topics.dart:31` |
| `GET new.json` (+subset) | same | ✅ | — | `DiscourseApi.kt:95` / `_topics.dart:120` |
| `GET unread.json`, `unseen.json`, `hot.json` | same | ✅ | — | `DiscourseApi.kt:103-121` / `_topics.dart:137,155,169` |
| `GET top.json?page&period&order&ascending` | `/top.json` (no params) | ⚠️ | Low | `DiscourseApi.kt:124`; `period` never filled (see §3.2) |
| `GET c/{slug}/{id}/l/{filter}.json` | same path | ➖ | Med (latent) | `DiscourseApi.kt:146`, `DiscourseFeedConnector.kt:80-93`; no caller sets `categorySlug` (`DomainFeedDependenciesV2.kt:207-215`) |
| `GET c/{parent}/{slug}/{id}/l/{filter}.json` | same | ➖ | Med (latent) | `DiscourseApi.kt:160`; `parentCategorySlug` never set |
| `GET tag/{tag}/l/{filter}.json` (+`tags[]`,`match_all_tags`) | first tag in path, rest in `tags[]`, `match_all_tags=true` | ➖ | Med (latent) | `DiscourseApi.kt:177`, `DiscourseFeedConnector.kt:113-122`; `FeedQueryV2.tags` never populated (`FeedStateV2.kt:212-219`) / `_topics.dart:96-105` |
| `GET c/{id}.json?page` | `/c/{slug}.json` | ✅ path | Low | `DiscourseApi.kt:190`; server accepts numeric id (`categories_controller.rb:834`) |
| `GET {filter}.json` | `/{filter}.json` | ➖ | Low | `DiscourseApi.kt:133`; `filterPath` never set outside tests |
| `PUT topics/reset-new.json` (`category_id` only) | +`dismiss_topics`, `dismiss_posts` | ❌ | Med | `DiscourseApi.kt:197-202` / `_topics.dart:367-380` |
| `PUT topics/bulk.json` (`topic_ids[]`, `operation=dismiss`) | JSON `{filter:"unread", operation:{type:"dismiss_posts"}}` | ❌ | Med | `DiscourseApi.kt:204-210`, `ConnectorRegistry.kt:173` / `_topics.dart:387-395`; server requires `operation` hash (`topics_controller.rb` bulk) |
| `GET t/{id}.json?page&track_visit&filter&username_filters&filter_top_level_replies` | `/t/{id}.json` or `/t/{id}/{post_number}.json`, same filters | ✅ | — | `DiscourseApi.kt:219`, `DiscourseTopicConnectors.kt:77-100` / `_topics.dart:186-217` |
| `GET t/{slug}.json?post_number&track_visit` | same | ✅ | — | `DiscourseApi.kt:231` / `_topics.dart:220-240` |
| `GET t/{id}/{post_number}.json` | same | ✅ | — | `DiscourseApi.kt:239` / `_topics.dart:188` |
| `GET t/{id}/posts.json?post_ids[]&post_number&asc&include_suggested` | same, `asc` always sent | ✅ | — | `DiscourseApi.kt:250-258`; server `topics_controller.rb` posts / `_topics.dart:246-270` |
| `GET posts/by_number/{topic}/{floor}.json` | same | ✅ | — | `DiscourseApi.kt:260` / `_posts.dart:137` |
| `GET posts/{id}.json` | same | ✅ | — | `DiscourseApi.kt:267` / `_posts.dart:151-168` |
| `PUT polls/vote` (`options[]` repeated) | same (loop overwrites → single option) | ✅ Thread correct | — | `DiscourseApi.kt:283-292` / `_voting.dart:6-58` |
| `DELETE polls/vote` (query params) | same (form body) | ✅ | Low | `DiscourseApi.kt:298` / `_voting.dart:41` |
| `PUT discourse-reactions/.../toggle.json` | same | ✅ | — | `DiscourseApi.kt:312` / `_posts.dart:105` |
| `POST solution/accept|unaccept` (`id`) | same | ✅ | — | `DiscourseApi.kt:319-330` / `_posts.dart:358-379` |
| `GET t/{id}.json` + header `Discourse-Track-View: 1` | +`Discourse-Track-View-Topic-Id` | ⚠️ | Low (analytics only) | `DiscourseApi.kt:337-342` / `_topics.dart:199-212`; read state is `track_visit` (`topics_controller.rb:1573`), headers feed pageview stats |
| `DELETE t/{id}/timings.json?last=1` | same | ✅ | — | `DiscourseApi.kt:345` / `_topics.dart:405` |
| `POST t/{id}/notifications` (`notification_level`) | same | ✅ | — | `DiscourseApi.kt:351` / `_topics.dart:412` |
| `POST post_actions` (`id`,`post_action_type_id`,`message`,`flag_topic`) | same | ✅ | — | `DiscourseApi.kt:359-367` / `_posts.dart:75-103,316` |
| `DELETE post_actions/{id}?post_action_type_id=2` | same | ✅ | — | `DiscourseApi.kt:369` / `_posts.dart:88` |
| `GET post_action_types.json` | same | ✅ | — | `DiscourseApi.kt:376` / `_posts.dart:339` |
| `DELETE posts/{id}.json`, `PUT posts/{id}/recover.json` | same | ✅ | — | `DiscourseApi.kt:379-383` / `_posts.dart:401-418` |
| `GET search.json?q&page&type_filter` (1-based) | `page` only when >1 | ⚠️ | Low | `DiscourseApi.kt:389-393`; test asserts `page=2` (`DiscourseCapabilityContractTest.kt:261`) / `_search.dart:9-22` |
| `GET|DELETE u/recent-searches.json` | same | ✅ | — | `DiscourseApi.kt:396-400` / `_search.dart:36-53` |
| `GET tags/filter/search?q&categoryId&selected_tags[]&limit&filterForInput` | `selected_tags` (no brackets) | ✅ | Low | `DiscourseApi.kt:402-409`; Rack parses both to an array / `_search.dart:55-90` |
| `GET u/search/users?term&topic_id&category_id&include_groups&include_messageable_groups&limit` | +`topic_allowed_users=false` when messageable | ✅ | Low | `DiscourseApi.kt:411-419`; Thread always sends `include_messageable_groups=false` / `_search.dart:92-140` |
| `GET composer/mentions?names[]` | same | ✅ | — | `DiscourseApi.kt:421` / `_search.dart:166` |
| `GET notifications?page&limit&recent&silent` | `offset` (+`limit`), `recent`, `silent`/`bump_last_seen_reviewable` | ❌ | High (path not wired yet) | `DiscourseApi.kt:430-438`, `DiscourseNotificationConnector.kt:15-23` / `_notifications.dart:10-40`; server ignores `page` (`notifications_controller.rb:83-84,92-95`) |
| `PUT notifications/mark-read` (`id`) | same | ✅ | — | `DiscourseApi.kt:441` / `_notifications.dart:42-50` |
| `GET bookmarks.json?page` | same path | ⛔ | Low (dead both sides) | `DiscourseApi.kt:452` / `_categories.dart:177`; no GET route (`config/routes.rb:1422`), CFluxDo method has no caller |
| `GET u/{username}/bookmarks.json?page&limit` | same (+clamp≤20) | ⚠️ | Low | `DiscourseApi.kt:457-462`; `limit` unclamped (server `BOOKMARKS_LIMIT=20`) / `_users.dart:371-379` |
| `POST bookmarks.json` (JSON body) | same params, form body | ✅ | — | `DiscourseApi.kt:464`, `dto/DiscourseBookmarkDtos.kt:66-75` / `_posts.dart:200-263` |
| `PUT bookmarks/{id}.json` (JSON) | JSON | ✅ | — | `DiscourseApi.kt:469` / `_posts.dart:266` |
| `PUT bookmarks/bulk.json` (`bookmark_ids`,`operation.type`) | same JSON | ✅ | — | `DiscourseApi.kt:475` / `_posts.dart:291` |
| `DELETE bookmarks/{id}.json` | same | ✅ | — | `DiscourseApi.kt:480` / `_posts.dart:307` |
| `GET u/{username}.json`, `/card.json?include_post_count_for`, `/summary.json` | same | ✅ | — | `DiscourseApi.kt:487-501` / `_users.dart:47-165` |
| `GET user_actions.json?username&filter&offset` | same | ✅ | — | `DiscourseApi.kt:503-508`; offset step 30 (`DiscourseSource.kt:473,486`) / `_users.dart:167-185` |
| `GET topics/created-by/{username}.json?page` | same | ✅ | — | `DiscourseApi.kt:510` / `_users.dart:383` |
| `GET user-badges/{username}.json?grouped=true` | same, username lower-cased | ✅ | — | `DiscourseApi.kt:517`; connector passes `grouped=true` / `_users.dart:397` |
| `GET badges.json` | `/badges/{id}.json`, `/user_badges.json` | ✅ route exists | Low | `DiscourseApi.kt:524`; different reference endpoints, both valid |
| `GET u/{u}/follow/followers|following` (plain array) | same | ✅ | — | `DiscourseApi.kt:528-537` / `_users.dart:247-260` |
| `GET u/{username}/invited/pending` | same | ✅ | — | `DiscourseApi.kt:548` / `_users.dart:431` |
| `POST invites.json` (JSON `email`,`max_redemptions_allowed`,`expires_at`) | `/invites` same keys | ✅ | — | `DiscourseApi.kt:554` / `_users.dart:488-505` |
| `DELETE invites/{id}.json` | — (no revoke in reference) | ❓ | Low | `DiscourseApi.kt:560`; `resources :invites, only: [:create,:update,:destroy]` |
| `GET drafts.json?offset&limit`, `GET drafts/{key}.json`, `POST drafts.json` (form), `DELETE drafts/{key}.json?sequence` | same | ✅ | — | `DiscourseApi.kt:569-593` / `_drafts.dart:13-103` |
| `GET categories.json?include_subcategories=true` | `/site.json` | ✅ | Low | `DiscourseApi.kt:599`; different endpoint, same purpose (reference needs site limits too) |
| `POST posts.json` (raw,title,category,topic_id,archetype,target_recipients) | +`reply_to_post_number`,`draft_key`,`tags[]`,`featured_link`; `{post}`/`enqueued` unwrap | ❌ | High | `DiscourseApi.kt:604-614`; `DiscourseCapabilityConnectors.kt:55,69` / `_posts.dart:11-80`, `_utils.dart:54-100`, `_topics.dart:289-360` |
| `POST uploads.json` (`upload_type`,`synchronous`,`file`) | +`client_id` query | ⚠️ | Low | `DiscourseApi.kt:616-623`, `DiscourseStreamingUploader.kt:41-60` / `_uploads.dart:320-336` |
| `POST uploads/lookup-urls` (JSON `short_urls`) | same | ✅ | — | `DiscourseApi.kt:625`, `dto/DiscourseActionDtos.kt:51-54` / `_uploads.dart:506-530` |
| `GET chat/api/me/channels` | same | ✅ | — | `DiscourseApi.kt:635` / `_chat.dart:10-25` |
| `GET chat/api/channels/{id}/messages?page_size&direction&target_message_id&fetch_from_last_read` | same | ✅ | — | `DiscourseApi.kt:642-650` / `_chat.dart:70-98` |
| `POST chat/{id}` (`message`,`thread_id`,`upload_ids`) | +`staged_id`,`in_reply_to_id` | ⚠️ | Low | `DiscourseApi.kt:652`, `dto/DiscourseChatDtos.kt:379-387` / `_chat.dart:100-128` |
| `PUT chat/api/channels/{id}/messages/{mid}`, `DELETE`, `PUT .../restore` | same | ✅ | — | `DiscourseApi.kt:658-676` / `_chat.dart:388-426` |
| `PUT chat/{id}/react/{mid}` (`emoji`,`react_action`) | same | ✅ | — | `DiscourseApi.kt:678`; `ChatReactionAction.Add("add")/Remove("remove")` / `_chat.dart:501-520` |
| `GET chat/api/channels/{id}/threads`, `.../pins`, pin/unpin, `pins/read` | same | ✅ | — | `DiscourseApi.kt:685-710` / `_chat.dart:428-480` |
| `POST chat/api/channels/{id}/drafts` (+thread variant), `PUT .../notifications-settings/me` | same (`data` is a JSON string) | ✅ | — | `DiscourseApi.kt:712-730`, `DiscourseChatMapper.kt:131` / `_chat.dart:367-386,344` |
| `GET chat/api/channels?filter&offset&limit&status=open` | same | ✅ | — | `DiscourseApi.kt:732-738` / `_chat.dart:188-210` |
| `GET chat/api/channels/{id}/memberships?offset&limit&username` | same | ✅ | — | `DiscourseApi.kt:740` / `_chat.dart:540` |
| `POST .../memberships/me`; `DELETE .../memberships/me/follows` | same | ✅ | — | `DiscourseApi.kt:748-757` / `_chat.dart:214,586-590` |
| `GET chat/api/search?query&channel_id&offset&limit` | same (server cap 40) | ✅ | — | `DiscourseApi.kt:759-765` / `_chat.dart:275-300` |
| `POST .../messages/{mid}/flags` (`flag_type_id`,`message`) | same | ✅ | — | `DiscourseApi.kt:767` / `_chat.dart:223-240` |
| `POST presence/update` (`client_id`,`present_channels[]`,`leave_channels[]`) | same | ✅ | — | `DiscourseApi.kt:778-785` / `_presence.dart:70-100` |
| `GET presence/get?channels[]` | same (`/chat-reply/{id}`) | ✅ / ❓ | Low | `DiscourseApi.kt:787`; thread variant `/chat-reply/{id}/thread/{tid}` unverified (`DiscourseChatConnector.kt:330-336`) / `chat_typing_provider.dart:31` |
| `GET topics/private-messages[-sent|-archive]/{username}.json?page` | same | ✅ | — | `DiscourseApi.kt:796-812` / `_users.dart:296-330` |
| `PUT t/{id}/archive-message.json`, `/move-to-inbox.json` | same | ✅ | — | `DiscourseApi.kt:814-822` / `_topics.dart:492-508` |
| `POST t/{id}/invite.json` (`user`) | same, reads `{user}` | ⚠️ | Low | `DiscourseApi.kt:825-831`; DTO is flat, server roots `user` (`topics_controller.rb` invite) / `_topics.dart:454-480` |
| `PUT t/{id}/remove-allowed-user.json` (`username`) | same | ✅ | — | `DiscourseApi.kt:833` / `_topics.dart:421-440` |
| `GET session/current.json` | same | ✅ | — | `DiscourseApi.kt:841` / `_auth.dart:372-420` |

## 3. Detailed mismatches

### 3.1 `POST /posts.json` loses threading, the draft key, and the queued-for-review response (High)

Thread request (`DiscourseApi.kt:604-614`, form encoded):
`raw`, `title?`, `category?`, `topic_id?`, `archetype?`, `target_recipients?`.
CFluxDo request (`_posts.dart:11-45`, `_utils.dart:54-100`, `_topics.dart:289-355`):
`raw`, `topic_id`, **`reply_to_post_number`**, **`draft_key`**, `title`, `category`, `archetype`,
**`tags[]`**, `featured_link`, `create_as_post_voting`.

1. The floor being replied to is dropped. `PostDraft.quotePostId` is set by the v2 composer
   (`ThreadReducerComposerV2.kt:95`, mapped at `DomainThreadDependenciesV2.kt:454`) but
   `DiscoursePostingConnector.createReply` (`DiscourseCapabilityConnectors.kt:63-70`) calls
   `createPost(raw, topicId)` only. Discourse's `create_params` permits `reply_to_post_number`
   (`posts_controller.rb:959-975`), so every floor reply is stored as a flat, non-threaded post.
   Impact: reply trees / `reply_to_user` notification chain are lost; Discourse UI shows the reply
   as top-level.
   Minimal fix: add `@Field("reply_to_post_number") replyToPostNumber: Int?` and pass the quoted
   floor (domain `Comment.floor`, not `quotePostId`, which is a post id).
2. No `draft_key`, so the server never advances `DraftSequence` (`posts_controller.rb:973`); the
   composer's saved draft can resurrect after publishing and later saves hit 409. CFluxDo threads
   `draft_key` through and reads back `target.draft_sequence` (`_posts.dart:8-9,26,55-60`).
3. Response shape. On success Discourse returns the post serializer at the **top level**
   (`posts_controller.rb:835-850`: `json_obj = json_obj[:post]`), which `DiscourseCreatePostResponse`
   (`dto/DiscourseCapabilityResponses.kt:40-44`, `id`/`topic_id`/`post_number` required, no defaults)
   happens to match — but for a moderated site it returns `{action:"enqueued", pending_count,
   pending_post}` and Thread's DTO throws a deserialization error instead of reporting "awaiting
   review". CFluxDo catches exactly this (`_posts.dart:38-44`, `PostEnqueuedException`).
   Minimal fix: decode a wrapper (`post` optional, `action`, `pending_count`) and surface a typed
   "pending moderation" result.
4. `tags[]` on new topics is unreachable: `PostDraft` has no tag field and the connector sends none,
   while the capability bundle advertises topic creation. A category with
   `minimum_required_tags` therefore rejects every topic Thread creates, and thread creation has no
   way to supply the tags that would satisfy it.

### 3.2 Feed capability flags are advertised but never populated (Med, latent)

`FeedRequest` carries `period`/`tags`/`categorySlug`/`subset`/`filterPath`
(`FeedRequest.kt:33-47`) and `DiscourseFeedConnector.kt:66-140` formats them correctly, but the only
production caller builds the request from `FeedQueryV2` and passes only `filter`, `sort`,
`keyword`, tokens (`DomainFeedDependenciesV2.kt:207-215`) while `FeedStateV2.query()` never fills
`period`, `tags`, or `categoryId` (`FeedStateV2.kt:212-219`). Consequences when wired:
`top.json` keeps the site default period; `tags[]` filtering disappears; every category read falls
into `getCategoryTopics(id)` → `GET /c/{numericId}.json` (`DiscourseFeedConnector.kt:99-102`), which
is the category **default** view, so `l/{filter}` and `period`/`tags`/`subset` are lost. CFluxDo
always builds `/c/{slug}/{id}/l/{filter}.json` and sends `period`/`tags[]`/`subset`
(`_topics.dart:46-118`).
Minimal fix: carry `period`/`tags`/`categorySlug` in `FeedQueryV2`/`FeedStateV2`, and in
`DomainFeedDependenciesV2` resolve the slug from the cached `Channel.slug`
(`ChannelMapper.kt:103`). No connector change needed.

### 3.3 `dismiss` endpoints cannot succeed (Med — currently unreachable)

- `PUT /topics/bulk.json` (`DiscourseApi.kt:204-210`) sends form `topic_ids[]` + `operation=dismiss`.
  The server requires `params.require(:operation).permit(:type)` — a hash — and either `topic_ids`
  or `filter=unread` (`topics_controller.rb` `bulk`). A String `operation` reaches `.permit` and
  raises. `ConnectorRegistry.kt:173` makes `"dismiss"` the default value, which is not a valid
  `operation.type` at all (`lib/topics_bulk_action.rb` operations: `dismiss_posts`,
  `dismiss_topics`, …).
  Fix: `@Field("operation[type]") type: String = "dismiss_posts"`, or a JSON body matching
  CFluxDo's `{filter:"unread", operation:{type:"dismiss_posts"}}` (`_topics.dart:387-395`).
- `PUT /topics/reset-new.json` (`DiscourseApi.kt:197-202`) sends only `category_id`; CFluxDo sends
  `dismiss_topics=true` + `dismiss_posts=false` (`_topics.dart:367-380`). Without either flag the
  server has nothing to dismiss.
Both are unreachable today (`DiscourseFeedConnector.dismiss*` has no caller; `ConnectorRegistry`
defaults are the only reference), so this is a latent 500/no-op rather than a live outage.

### 3.4 Notifications page by `page`, which the server ignores (High when used)

`DiscourseNotificationConnector.getNotifications` (`:15-23`) sends `page=N&limit=30`; the server's
paged branch reads `offset = params[:offset].to_i` and `limit` only
(`notifications_controller.rb:83-84,92-95`) — `page` is not a parameter, so page 2+ returns the same first
`limit` rows and `nextPage` (`:22`) loops forever over duplicates. CFluxDo pages by
`offset = currentList.length` (`_notifications.dart:28-31`,
`lib/providers/notification_list_provider.dart:50-53`).
Minimal fix: replace the `page` query with `offset = page * limit`, and prefer the server's
`load_more_notifications` / `total_rows_notifications` over a "full page ⇒ more" guess.
The `recent` slice is correct: `silent=true` suppresses the seen-bump and the non-silent call omits
`silent`, which makes the controller bump `seen_notification_id` automatically
(`notifications_controller.rb:39-52`); only the reviewable badge bump is missing
(`bump_last_seen_reviewable`).

### 3.5 `GET /bookmarks.json` has no server route (Low — dead on both sides)

`DiscourseApi.kt:452` and `_categories.dart:177` both call `GET /bookmarks.json`; `config/routes.rb`
declares only `resources :bookmarks, only: %i[create destroy update]` plus `put "bookmarks/bulk"`
(`:1374,1422`). CFluxDo's `getBookmarks` has zero callers, and Thread's `getBookmarkedTopics` is only
referenced by the connector interface. The bookmarks surface must page
`GET /u/{username}/bookmarks.json` (`users_controller.rb:2129-2154`).
Minimal fix: delete `getBookmarks`/`getBookmarkedTopics` or re-point it at the user bookmark list.

### 3.6 Topic windows: `getTopicDetail` mixes `page` and `post_number` (Med, latent)

`DiscourseSource.getTopicDetail` (`:363-366`) sends `page=N` **and** `post_number=N` for `N>1`.
Discourse's `TopicView#filter_posts` checks `post_number` first (`lib/topic_view.rb:511-521`), so
`/t/{id}.json?page=3&post_number=3` returns the window *around floor 3* (floors ~1-20), not floors
41-60. Production only calls `getTopicDetail(id, 1)` (`TopicRepositoryImpl.kt:61,102`), so nothing
breaks today; any future `page>1` call silently duplicates page 1.
The comments path is correct: `getTopicCommentsPage` sends `page` only
(`DiscourseSource.kt:268`) → `filter_posts_paged` → 20-post chunks (`topic_view.rb:577-583`), which
matches `PagingProfileRegistry` `comments` `pageSize=20, pageBase=1`.

### 3.7 Smaller parity items

- `page=0` on the first `latest.json`/`c/…`/`bookmarks.json` request (`DiscourseApi.kt:87,190,452`);
  harmless (`to_i` → 0) but it defeats any URL-level caching and is pinned by a test.
- `trackTopicVisit` omits `Discourse-Track-View-Topic-Id` (`DiscourseApi.kt:337-342` vs
  `_topics.dart:203-204`). These headers are pageview analytics only — read state comes from
  `track_visit` (`topics_controller.rb:1573-1575`) — so this is cosmetic.
- `getUserBookmarks` does not clamp `limit` to the server cap of 20
  (`users_controller.rb:2127`); the domain default is already 20 (`ConnectorRegistry.kt:225`).
- `POST t/{id}/invite.json` response is flattened in `DiscourseInviteParticipantResponse`
  (`dto/DiscourseChatDtos.kt:442-448`) whereas the server roots it as `user`
  (`topics_controller.rb` `invite`); the connector discards the body, so no impact.
- Chat uploads use `upload_type=chat` with no `channel_id` (`DiscourseChatConnector.kt:274,320`);
  CFluxDo uploads chat attachments through the ordinary composer path (`upload_type=composer`,
  `_uploads.dart:324`) and only sends `upload_ids[]` when posting. Core accepts any `upload_type`
  string, so this only matters for secure/chat upload authorization — verify on the live site.
- `getNotifications` `limit=60` matches the server `INDEX_LIMIT` (`notifications_controller.rb:8`);
  `recent` default 60 vs reference 30 is not a defect.

## 4. Tests that pin the wrong behavior

- `core-data/src/jvmTest/.../contract/DiscourseHttpContractTest.kt:34`
  `replaysSuccessAndRecordsRequestContract` — asserts `page=0` on the first `latest.json` request.
- `core-data/src/jvmTest/.../source/discourse/DiscourseCapabilityContractTest.kt:290-334`
  `notificationsCoverListRecentReadAndUnreadCount` — asserts `page=1&limit=30` for the paged
  notification call, i.e. codifies the ignored parameter.
- `DiscourseCapabilityContractTest.kt:38-140` `feedFiltersUseDiscoursePathsAndQueryContract` —
  asserts `page` on every feed request and never exercises `period`/`tags`/category feeds.
- `DiscourseCapabilityContractTest.kt:338-399` `bookmarksCoverListCreateUpdateBulkAndDelete` —
  mocks `GET /bookmarks.json`, a route that does not exist.
- `DiscoursePostingConnectorTest.kt` (all cases) — drives a fake `DiscoursePostTransport`, so no test
  pins the `POST /posts.json` field set; the missing `reply_to_post_number`/`draft_key` and the
  `enqueued` response are untested. No test exists for `dismissNewTopics`/`dismissUnreadTopics`.
- `DiscourseChatContractTest.kt` pins chat paths/params and is consistent with the reference.

## 5. High-confidence fixes, by impact

1. `POST /posts.json`: send `reply_to_post_number` (from the quoted floor), send `draft_key`, and
   decode `{action:"enqueued"}` (`DiscourseCapabilityConnectors.kt:63-70`,
   `DiscourseApi.kt:604-614`, `dto/DiscourseCapabilityResponses.kt:40-44`).
2. Notifications: `offset = page * limit` instead of `page` (`DiscourseNotificationConnector.kt:15-23`,
   `DiscourseApi.kt:430-438`), and derive `nextPage` from `load_more_notifications`/`total_rows`.
3. Feed request plumbing: fill `period`/`tags`/`categorySlug` and resolve the slug from
   `Channel.slug` so category reads use `/c/{slug}/{id}/l/{filter}.json`
   (`DomainFeedDependenciesV2.kt:207-215`, `FeedStateV2.kt:212-219`, `ChannelMapper.kt:103`).
4. `topics/bulk.json`: `operation[type]=dismiss_posts` (+`filter=unread`) and
   `topics/reset-new.json`: `dismiss_topics=true&dismiss_posts=false`
   (`DiscourseApi.kt:197-210`, `ConnectorRegistry.kt:169-174`).
5. Drop or re-point `GET /bookmarks.json`; clamp `getUserBookmarks(limit)` to 20
   (`DiscourseApi.kt:452-462`, `DiscourseBookmarkConnector.kt:21,45-50`).
6. Fix the misleading tests in §4 so the contract harness stops blessing `page=0`/`page=N` and the
   non-existent bookmark list.

## 6. UNVERIFIED (no live server was used)

- Whether the deployed forum (linux.do / idcflare.com) still uses `offset` for notifications or the
  newer cursor pagination (`discourse/discourse` commit `60dd076`, 2026-11-21); the reference and the
  server version read here both use `offset`, Thread uses neither.
- `GET /c/{numericId}.json` resolution and which list view it renders for a category whose
  `default_view` is not `latest` (`categories_controller.rb:834` resolves id, but the served list
  comes from `list#category_default`).
- Chat thread presence channel format `/chat-reply/{id}/thread/{threadId}`
  (`DiscourseChatConnector.kt:330-336`); the reference only ever uses `/chat-reply/{channelId}`.
- `upload_type=chat` authorization without `channel_id` (see §3.7).
- `DELETE /invites/{id}.json` (Thread only; no reference call site) and `GET /badges.json`
  (reference uses `/badges/{id}.json`) — routes exist in `config/routes.rb`, live behaviour not
  exercised.
- Whether `DiscourseLatestPostsResponse` (`dto/DiscourseLatestPostsResponse.kt`, `users` and
  `topic_list` required, no defaults) ever sees a payload without `users`; the reference treats both
  as optional (`CFluxDo/lib/models/topic.dart:2577-2589`). Same question for
  `DiscourseCategory.description`/`descriptionText` (`dto/DiscourseCategory.kt:23-25`, nullable
  but without a default, so the key must be present) and `DiscourseUploadResponse.id`/`url` (`dto/DiscourseCapabilityResponses.kt:47-49`).
- Plugin endpoints (`polls/vote`, `solution/accept`, `discourse-reactions`, `presence`,
  `discourse-follow`) were checked against the reference implementation, not against plugin source.
