# Feature matrix refresh — 2026-12-05 (HEAD `9c16cc19`)

> **Follow-up (same day, after this snapshot):** the three silent-failure defects in §2 and gaps 6–7 in §3 are
> closed, and a second wave closed gaps 3, 4, 8, 10 and 12 — see §5 and §6 at the end. The verdicts in §1 and the
> ranking in §3 are left as measured at `9c16cc19` on purpose, so the audit stays a dated record instead of drifting.

Re-verification of `docs/reference/feature-matrix.md` (written at `a6a787ca`) against the
current tree. The matrix is organised as 304 rows in 19 capability families (§1) plus a
per-row §2 detail table; this file works at family level and cites the line that proves
each verdict.

**Verdict rule** (stated so the tally is auditable):

| Verdict | Meaning |
|---|---|
| DONE | every row in the family has a real connector/repository/platform path *and* a v2 surface |
| PARTIAL | a real core path exists, but named rows are missing or documented as narrower |
| PREVIEW-ONLY | the v2 surface renders, but its data is a fixture/fake reachable from production wiring |
| MISSING | no path at all |

**Tally: DONE 0 · PARTIAL 17 · PREVIEW-ONLY 0 · MISSING 2.**
No family is 100 % covered. Two families have no implementation whatsoever
(consent/update, commerce/miniapp). PREVIEW-ONLY is genuinely zero: every v2 fixture is
test/preview-only (see the placeholder row in §2 below) — the earlier matrix's worry that v2
pages render demo data does not hold.

What changed since the matrix was written: v2 is the default desktop UI
(`composeApp/src/jvmMain/kotlin/ai/saniou/thread/main.kt:47`, legacy behind `--legacy-ui`),
every surface pages on opaque `PageToken`s (`docs/architecture/paging-contract.md`), and the
connector registry grew the optional interfaces the matrix listed as "new"
(`core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/source/ConnectorRegistry.kt`:
`TopicStreamConnector:187`, `TopicTrackingConnector:204`, `NotificationConnector:214`,
`BookmarkConnector:229`, `DraftConnector:302`, `PollVotingConnector:342`,
`PostReactionConnector:365`, `SolvedConnector:370`, `SubCommentConnector:376`,
`ProgressAwarePostingConnector:472`; chat/PM in
`core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/source/ChatConnector.kt:30,183`).

---

## 1. Family verdicts

| Family (rows) | Verdict | Proof of the real path | Rows still missing / narrower |
|---|---|---|---|
| 1.1 auth (11) | PARTIAL | `AccountRepositoryImpl` + v2 account sheet (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/account/AccountStoreV2.kt`, `AccountLoginHostV2.kt:57` reuses the real `feature-forum` `LoginScreen` for Manual/API/WebView) | no QR strategy (`core-domain/.../model/user/LoginStrategy.kt:3-17` has only Manual/WebView/Api), no onboarding, no credential copy, no session-expiry banner (only `closed = isExpired` at `v2/wiring/ThreadPresentationMappingV2.kt:225`) |
| 1.2 feed (20) | PARTIAL | `v2/wiring/DomainFeedDependenciesV2.kt:68` real token paging per source; filters/sorts from `FeedCapabilities` (`v2/feed/FeedStateV2.kt:152-156`); hidden-by-filter bar `v2/feed/FeedFilterBarV2.kt:121`; "N new" pill `v2/feed/FeedPageV2.kt:114` | `feed.notInterested` is a **silent no-op** — `ThreadV2App.kt:433-437` never passes `onNotInterested`, so it defaults to `{ Result.success(Unit) }` (`v2/wiring/DomainFeedDependenciesV2.kt:59`); no dismiss-new (`dismissNewTopics` exists only in `core-data/.../discourse/DiscourseFeedConnector.kt:56`); no tag chips in the bar, no multi-column, no scroll-top, no card/list toggle |
| 1.3 forum (14) | PARTIAL | channel tree + cursor topics (`v2/channels/ChannelStoreV2.kt`), forum profile sheet (`v2/channels/ChannelDetailV2.kt:12-33`), Tieba follow/unfollow (`v2/channels/ChannelFollowReducerV2.kt`), topic hub | `forum.sign`/`batchSign` not in v2 (`TiebaChannelSign` reachable only via legacy `feature-forum/.../topic/TopicActionStateHolder.kt:20`); no classify chips (`cid` only in `core-data/.../tieba/remote/MiniTiebaApi.kt:168`), no forum sort, no notify level (`setNotificationLevel` exists at `core-data/.../discourse/DiscourseTopicConnectors.kt:128`), no rules page (`ForumRuleDetail` is domain-only), no pin, no sidebar |
| 1.4 thread (30) | PARTIAL | real server windows (`DiscourseTopicStreamConnector`, `core-data/.../discourse/DiscourseTopicConnectors.kt:18`); Tieba/NMB numbered pages; 楼中楼 via `SubCommentConnector` + `SubCommentCursor` (`v2/wiring/DomainThreadDependenciesV2.kt:647-674`); quote reading `v2/wiring/ThreadPresentationMappingV2.kt:133`; floor rail, poOnly, descending, jump | `thread.aiSummary`, `thread.spoiler`, `thread.toc`, `thread.inTopicSearch`, `thread.markUnread` (`TopicTrackingConnector.markUnread:208` has **no caller**), `thread.watch`, `thread.revisions`, `thread.suggested` (`TopicWindow.suggestedTopics` is mapped at `core-data/.../dto/DiscourseCapabilityMapper.kt:121` and then dropped by wiring), `thread.liveUpdate`, `thread.typing`, `thread.readProgress`, `thread.stickyHeader` |
| 1.5 composer (35) | PARTIAL | real `createThread`/`createReply` (`v2/wiring/DomainComposeDependenciesV2.kt:95` submit → `:175` `postRepository.createThread`), multi-attachment with honest per-file chips (`v2/compose/ComposeAttachmentSectionV2.kt:71` retry), draft restore prompt, rendered preview, Discourse poll builder | emoji/emoticon button is wired to a **no-op**: `v2/thread/ComposerDockV2.kt:200-206` emits `OpenEmoji` → `openEmojiPicker()` → `onEmoji()` whose default is `{}` and which `ThreadV2App.kt:463-473` never supplies; no mention picker, no phrase/dice/draw, no rich editor, no draft list, no watermark/name fields in the v2 form |
| 1.6 media (15) | PARTIAL | viewer with real zoom (`core-ui/.../v2/primitives/ThreadImageViewerPageV2.kt:35,58`), image save/copy on desktop (`core-ui/.../platform/MediaFileService.kt:28,34` + `composeApp/src/jvmMain/.../media/DesktopMediaFileService.kt:41,53`), inline `<video>/<audio>` in JCEF after play (`composeApp/src/jvmMain/.../media/PlatformMediaV2.jvm.kt:26`) | no video/audio **save** (port is image-only), mobile returns null (`composeApp/src/androidMain/.../media/PlatformMediaV2.android.kt:17`, `composeApp/src/iosMain/.../media/PlatformMediaV2.ios.kt:16`), no voice-message player (Tieba `voice_md5` parsed at `core-data/.../tieba/model/ThreadContentBean.kt:185`, never played), no peek/quick-preview, no night-dim, no load policy, no cache UI |
| 1.7 react/poll/vote/boost (10) | PARTIAL | Discourse poll vote `PUT/DELETE /polls/vote` (`core-data/.../discourse/DiscoursePluginConnectors.kt:19`), `discourse-reactions` toggle (`:55`), `discourse-solved` accept (`:82`); Tieba poll **read-only** (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/tieba/TiebaSource.kt:75` `hasPoll = true` with no `pollVoting` connector, enforced by `core-domain/.../source/SourceConformance.kt:78`) | **boost: zero code** (`grep -ri boost` over `core-data/src`, `core-domain/src`, `composeApp/src` = 0 hits); **post-voting: zero code**; Tieba upvote/downvote not wired in v2 (see gap #6); no reaction-users list |
| 1.8 search (16) | PARTIAL | connector search with per-source tokens (`v2/wiring/DomainSearchDependenciesV2.kt:63`), 5 tabs (`v2/search/SearchStateV2.kt:9-15`), real recents/suggestions (`:191,234`), tag chips | no local/offline search (`GlobalSearchRepository` is bound at `core-data/.../data/di/Di.kt:376` but only the legacy `feature/search/GlobalSearchStateHolder.kt:189` consumes it), no highlight, no advanced filters/sort, no in-channel search, no media/semantic |
| 1.9 library (12) | PARTIAL | keyset bookmarks (`core-data/.../repository/BookmarkRepositoryImpl.kt:34`), type chips (`v2/library/LibraryStateV2.kt:17-24`), detail sheet, undo, Tieba thread-store sync (`BookmarkRepositoryImpl.kt:374` → `TiebaThreadStoreSync`) | **no read-later anywhere** (`grep -ri readLater` = 0), no history surface in v2 (`HistoryRepository` only feeds Home continue-reading, `v2/wiring/DomainWorkbenchHomeFeed.kt:40`), no bulk ops, no bookmark floor/meta |
| 1.10 inbox (12) | PARTIAL | keyset inbox + 4 real chips 全部/未读/提到我/系统 (`v2/inbox/InboxStateV2.kt:22-27`), per-source mute, `NotificationInboxSync` (Discourse), OS notification with 1 s coalescing | Tieba mail is not a `NotificationConnector` (documented, `absorption-status.md:49`); no quick panel, no tasks/poll rows, `push` absent, `systemNotice` absent (`NoticeRepository` has no v2 consumer) |
| 1.11 chat/pm (19) | PARTIAL | real channels/messages/threads/pins/members/search/drafts (`v2/wiring/DomainChatDependenciesV2.kt:118` loadChannels → real `ChatConnector`), uploads `POST uploads.json upload_type=chat` (`ChatConnector.kt:155`), presence (`:162`), PM participants (`v2/wiring/ThreadPmPortV2.kt:21-39`) | `chat.summarize` **absent** (no `summar*` hit in `v2/chat/`, no method on `ChatConnector`), `chat.flag` not exposed (`ChatConnector.kt:140` exists, v2 port has no method), no channel star row, no browse/join/leave UI (port methods exist at `v2/chat/ChatListDependenciesV2.kt:15-19` but no screen calls them) |
| 1.12 profile (15) | PARTIAL | profile/stats/tabs/follow/badges/catalog/followers/following/invites/edit/avatar (`v2/wiring/DomainProfileDependenciesV2.kt:206-315`), action filters 全部/点赞/已解决 | `profile.watch`, `profile.pending`, trust requirements (documented `absorption-status.md:37`), no user-search-to-profile from the reader |
| 1.13 safety (11) | PARTIAL | report post with real reason picker (`v2/wiring/DomainThreadDependenciesV2.kt:480`), block author → local `ContentBlockRepository` (`:560-565`), profile report | no block scope/keyword/reveal UI (`ContentBlockRepository` only used for author block + row filter, `DomainThreadDependenciesV2.kt:690-693`), no moderation/assign/policy surfaces |
| 1.14 settings (25) | PARTIAL | appearance/AMOLED/density/font/reader width+line-height/network/engine/about/sources/invites (`v2/settings/SettingsPageV2.kt:174-310`) | no language, no shortcuts/help sheet, no storage/cache, no backup (`SyncRepository` has **no v2 consumer** — `WebDavSyncTransport` exists, only the legacy `feature/settings/SyncSettingsPage` used it), no content-block section, no behaviour/nav-reorder/hub/icon/pangu/experimental |
| 1.15 network (17) | PARTIAL | DoH chain + proxy + CDN + CF challenge (`core-network/.../NetworkPolicy.kt:15-16`, `v2/settings/SettingsNetworkSectionV2.kt:102,140`, `SettingsNetworkProxySectionV2.kt`), diagnostics | ECH (documented impossible, `absorption-status.md:41`), gateway, VPN guard, edge-select, redirect guard, per-request rate limit (only persisted refresh backoff in `core-data/.../refresh/PersistentRefreshHistoryRepository.kt:56`), no upstream-proxy beyond HTTP/SOCKS5 |
| 1.16 consent/update (6) | **MISSING** | — | `grep -ri 'consent'` and `checkUpdate` over `core-data/core-domain/composeApp` = 0 hits; no update check, no changelog, no third-party consent gate |
| 1.17 commerce/miniapp (8) | **MISSING** | — | `grep -ri 'miniapp|commerce|cdk|checkout'` in v2 = 0 hits; no store/reward/mini-app runtime |
| 1.18 desktop (12) | PARTIAL | real master–detail above phone (`core-ui/.../theme/ThreadWindowGeometry.kt:94`), resizable panes + source column (`ThreadResizeHandle`, `v2/shell/WorkbenchSourceColumn.kt:137`), window restore (`DesktopWindowGeometryV2`), tray with click-through to `thread://inbox` (`composeApp/src/jvmMain/.../platform/DesktopSystemServices.kt:167,176`), hover affordances (`v2/feed/FeedRowV2.kt:140`) | no filmstrip, no vscode mode, no docked terminal composer, no middle-click; right-click exists on **feed rows only** (`v2/feed/FeedRowV2.kt:76-79` `isSecondaryPressed` → `ItemLongPressed`), a thread post still needs the ⋯ button (`v2/thread/ThreadPostV2.kt:368`); keys are Ctrl+1..5/K/,/\ /R/F5/Esc only (`v2/shell/WorkbenchShell.kt:1506-1590`) — no J/K/O/? |
| 1.19 app/platform (16) | PARTIAL | deep links incl. `thread://` + `http(s)` via `ContentLinkRepository` (`main.kt:100-120`), real background refresh bridge (15 min), OS notification, one-shot entry queue | no clipboard intake (`grep -ri clipboar` in v2 = 0 for launch), no launcher shortcuts, no QS tile, no multi-window, no crash report, no perf guards, no predictive back, no share-target receive, no in-app browser, link policy is bare `LocalUriHandler` |

---

## 2. The claims most likely to be stale — checked one by one

| Claim | Verdict | Evidence |
|---|---|---|
| Chat AI summaries (Discourse AI) — any capability probe or endpoint? | **NO, nothing at all** | `grep -ri 'discourse-ai|summariz|ai_summary'` over `core-data/src`, `core-domain/src`, `composeApp/src` = 0 hits. `ChatConnector` (`ChatConnector.kt:30-174`) has no `summarize`; `ChatConversationDependenciesV2` (22 port methods, `v2/chat/ChatConversationDependenciesV2.kt:22-105`) has none. Reference behaviour: `CFluxDo/lib/services/discourse/_chat.dart:320-334` `POST /discourse-ai/summarization/channels/{id}?since=`, plus `_topics.dart:546` for topics. Documented gap: `absorption-status.md:50` |
| Boost / post-voting plugins | **NO, zero code** | `grep -ri boost` = 0 hits in all Kotlin sources; no `post_voting` either. References: `CFluxDo/lib/services/discourse/_posts.dart:465-483` (`POST /discourse-boosts/posts/{id}/boosts`, `DELETE /discourse-boosts/boosts/{id}`), `CFluxDo/lib/services/discourse/_users.dart:206-213`; post-voting fields at `CFluxDo/lib/models/topic.dart:188,384` and `CFluxDo/lib/providers/topic_detail/_post_updates.dart:152`. Documented: `absorption-status.md:47` |
| Tieba mail as `NotificationConnector` | **NO — and it is deliberately not one** | No `NotificationConnector` implementation under `core-data/.../source/tieba/` or `.../nmb/` (only `DiscourseNotificationConnector`). The feed exists: `core-data/.../tieba/remote/NewTiebaApi.kt:92,107,121` (`c/u/feed/replyme|atme|agreeme`) + `:26` (`c/s/msg`, counts only). `TiebaInboxSync` (`core-data/.../tieba/TiebaInboxSync.kt:16-33`) writes rows directly with a `COMMENT` reference (`:100`). Routing through `NotificationInboxSync` would double-write and `notificationToInboxEvent` drops the post id (`core-data/.../data/inbox/DefaultNotificationInboxSync.kt:226-256`). `supportsNotifications` stays false (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/tieba/TiebaSource.kt:56-85`). Documented: `absorption-status.md:49` |
| Social interactions beyond like/repost/bookmark | **NO** | `ActivityPubSocialConnector.kt:38` advertises `LIKE, REPOST, BOOKMARK`; `:79` throws for `REPLY`/`SHARE` (`"requires a separate system/composer action"`), and `v2/social/SocialDependenciesV2.kt:23-27` mirrors exactly those three. No composer entry from a social post, no reply authoring. Descendant paging also absent (one `/context` read, 60-row cap, 4 levels) — `absorption-status.md:27` |
| Discourse nested-reply (reply-to) reading | **PARTIAL: flat reply-to yes, nested tree no** | `reply_to_post_number` is mapped to a real parent id: `core-data/.../discourse/remote/dto/DiscourseCapabilityMapper.kt:80,140` → `DiscourseMapper.kt:44` → quote block at `v2/wiring/ThreadPresentationMappingV2.kt:133`. There is no `/n/topic/{id}.json` client at all; reference tree API is `CFluxDo/lib/services/discourse/_nested.dart:7,26,46` (`n/topic/{id}.json`, `/context/{n}.json`, `/children/{n}.json`) |
| Composer upload progress for NMB | **NO — indeterminate by design** | `NmbPostingConnector` implements only `PostingConnector` (`core-data/.../nmb/NmbCapabilityConnectors.kt:21-23`), unlike Tieba (`TiebaCapabilityConnectors.kt:52` → `ProgressAwarePostingConnector`, chunk bytes from `TiebaImageUploader.kt:32-42`) and Discourse (`DiscourseCapabilityConnectors.kt:22`). Documented: `absorption-status.md:63` |
| Media: inline video/audio playback **and save** on desktop | **Playback yes, save no** | Playback: `PlatformMediaV2.jvm.kt:26-36` (JCEF `<video controls>` / `<audio controls>`, mounted only after play; HLS/DASH and codec errors fall back to 在浏览器中打开 — `core-ui/.../media/ThreadMediaSlotV2.kt:131-143`). Save: `MediaFileService` is image-only (`core-ui/.../platform/MediaFileService.kt:28,34`); no `saveVideo`/`canSaveVideo` anywhere. Mobile: both actuals return null (`PlatformMediaV2.android.kt:17`, `PlatformMediaV2.ios.kt:16`). Documented: `absorption-status.md:52` |
| Any v2 destination rendering placeholder data | **NO — fixtures are test-only** | `v2/WorkbenchPreview.kt:303` (`previewHomeState`) / `:378` (`PreviewWorkbenchHomeFeed`), `v2/preview/SampleV2.kt:27,123` (`PreviewTiebaCapabilities`, `PreviewFeedState`) and `core-data/.../social/FixtureSocialConnector.kt:14` are referenced only from `composeApp/src/jvmTest/...` and `@Preview` functions. Production wiring constructs the domain adapters: `ThreadV2App.kt:433` (feed), `:463` (thread), `:592` (chat per source); `SocialRepositoryImpl.kt:288-292` builds `ActivityPubSocialConnector`, never the fixture. Every `*.Empty` port (`ComposeDependenciesV2.kt:69`, `ChannelDependenciesV2.kt:58`, `TopicHubDependenciesV2.kt:15`, `ProfileDependenciesV2.kt:111`) is a default parameter the real app overrides — the page then shows an honest empty/unsupported state |

### Three silent-failure defects found while checking (not documented anywhere) — **all three fixed, see §5**

1. **Tieba like button always fails.** `core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/tieba/TiebaSource.kt:66` advertises `hasUpvote = true`, so the
   reader renders the like button (`v2/dialect/SourceDialectV2.kt:171` → `v2/thread/ThreadPostV2.kt:335`),
   but the Tieba registration has no `postActions` (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/di/Di.kt:301-314`), so
   `setPostLiked` fails with `"该来源未接入点赞"` (`v2/wiring/DomainThreadDependenciesV2.kt:369-370`).
   `core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/source/SourceConformance.kt:66` only demands a `reactions` connector (`Di.kt:309` supplies
   `TiebaReactionConnector`), never a `postActions` one, so the conformance check passes while the reader path fails. `TiebaReactionConnector.upvote/downvote` exist (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/tieba/TiebaReactionConnector.kt:29,47`)
   but `ReactionRepository` (bound at `Di.kt:391`) has **no v2 consumer**.
2. **Tieba/NMB save button always fails.** The 收藏 button is unconditional
   (`v2/thread/ThreadPostV2.kt:348-353`) and `setPostSaved` requires a `BookmarkConnector`
   (`v2/wiring/DomainThreadDependenciesV2.kt:385-386` returns `"该来源未接入收藏"`); only Discourse registers one
   (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/DiscourseSourceFactory.kt:97`). Tieba's local store path
   (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/repository/BookmarkRepositoryImpl.kt:374`) is never reached from the reader.
3. **Feed multi-select `M` / `S` are no-ops.** `v2/feed/FeedPageV2.kt:299-311` handles `M`
   (toggle read on every selected row) and `S` (toggle saved), but the port declares
   `setSaved(...) = Result.success(Unit)` and has no read method at all
   (`v2/feed/FeedDependenciesV2.kt:51`); `v2/wiring/DomainFeedDependenciesV2.kt` overrides neither.
   Both keys therefore report success while only local row state moves. Same file, same shape:
   `FeedEffectV2.ScrollToTop -> Unit` (`v2/feed/FeedStoreV2.kt:65`) drops the scroll that the
   "N new" merge requests (`v2/feed/FeedItemReducerV2.kt:148`).

---

## 3. Twelve highest-value remaining gaps (ranked)

| # | Gap | Reference to copy | Files to touch | Live server? |
|---|---|---|---|---|
| 1 | **Boost (`discourse-boosts`)** — create/delete/detail/flag, and the boost card in the reader | `CFluxDo/lib/services/discourse/_posts.dart:465-483`, `_users.dart:206`; models `CFluxDo/lib/models/seeking.dart:10` | new `core-data/.../discourse/DiscourseBoostConnector.kt` + `remote/DiscourseApi.kt`; `ConnectorRegistry.kt` (new optional iface); `SourceCapabilities.kt` (`supportsBoost`); `v2/thread/ThreadPostV2.kt`, `v2/wiring/DomainThreadDependenciesV2.kt` | Yes — plugin presence and payload shape unverified; needs a Discourse with the plugin |
| 2 | **Post-voting (Q&A) topics** — vote count, up/down, activity sort, comment model | `CFluxDo/lib/providers/topic_detail/_post_updates.dart:152`, `CFluxDo/lib/models/topic.dart:154-190,384`, `topic_view_mode.dart:13` | `core-domain/.../model/forum/Topic.kt` (+ `isQa`, `voteCount`), `PollVotingConnector` or new `PostVotingConnector`, `v2/thread/ThreadStateV2.kt` + `ThreadPostV2.kt`, `v2/dialect/SourceDialectV2.kt` | Yes |
| 3 | **Chat AI summaries** — the one chat feature with zero code; needs a *probe*, not a blind button | `CFluxDo/lib/services/discourse/_chat.dart:320-334` (`since` ∈ {1,3,6,12,24,72,168}, 120 s timeout, server rate-limits 6/5 min); topic variant `_topics.dart:546` | `core-domain/.../source/ChatConnector.kt` (`summarizeChannel`), `core-data/.../discourse/DiscourseChatConnector.kt`, `SourceCapabilities.kt` (`supportsChatSummary`), `v2/chat/ChatConversationDependenciesV2.kt`, `ChatConversationSheetsV2.kt` | Yes — the capability probe itself is the open question |
| 4 | **Social authoring + descendant paging** — reply/quote/share from a post, more than one `/context` page | `CFluxDo` has no equivalent (it is Discourse-only); use the Mastodon contract already in `ActivityPubSocialConnector.kt:79` | `core-domain/.../source/SocialConnector.kt` (`reply()`, `conversation(cursor)`), `ActivityPubSocialConnector.kt`, `core-data/.../repository/SocialRepositoryImpl.kt:254`, `v2/social/SocialDependenciesV2.kt:23` (`SocialExecutableInteractionsV2`), `SocialPostPageV2.kt` | Yes (Mastodon/Akkoma instance) |
| 5 | **Discourse nested tree reader** — real `/n/topic` roots/context/children instead of a flat quote | `CFluxDo/lib/services/discourse/_nested.dart:7-60` | `core-data/.../discourse/remote/DiscourseApi.kt`, new `DiscourseNestedConnector.kt`, `TopicStreamConnector` extension or new `NestedThreadConnector`, `v2/thread/ThreadStateV2.kt` (`nestedTree`), `ThreadPostV2.kt` | Yes |
| 6 | ~~**Tieba/NMB like + save wiring**~~ — **closed, see §5** (was: silent failure, see §2) | `TiebaLite-4.0-dev/app/src/main/java/com/huanchengfly/tieba/post/ui/page/subposts/SubPostsPage.kt` shows the agree/downvote flow; Thread's own `TiebaReactionConnector.kt:29,47` is already correct | `core-data/.../data/di/Di.kt:301-314` (register `postActions`/`bookmarks` for Tieba, `ReactionConnector` for NMB), `v2/wiring/DomainThreadDependenciesV2.kt:365,377`, `v2/thread/ThreadPostV2.kt:335,348` (gate on capability) | Tieba: yes (BDUSS). NMB: yes |
| 7 | ~~**`feed.notInterested` wired to the real endpoint**~~ — **closed, see §5** (was: a no-op that pretended success) | `TiebaLite-4.0-dev` reason grid (`ui/widgets/...`); Thread's own `ReactionRepositoryImpl.submitNotInterested` (`core-data/.../repository/ReactionRepositoryImpl.kt:21`) | `composeApp/.../v2/app/ThreadV2App.kt:433` (pass `onNotInterested`), `v2/wiring/DomainFeedDependenciesV2.kt:59`, `v2/feed/FeedRowV2.kt:201` (reason sheet) | Yes |
| 8 | **Composer emoji / mention / phrases** — the 😀 button is a dead end today | `TiebaLite-4.0-dev/app/src/main/java/com/huanchengfly/tieba/post/components/ImageUploader.kt` (sibling asset pipeline); phrase store `lightdao/lib/data/phrase.dart` | `v2/app/ThreadV2App.kt:463` (supply `onEmoji`), `v2/thread/ComposerDockV2.kt:200`, new `v2/thread/EmojiSheetV2.kt`, `core-data/.../discourse/remote/DiscourseApi.kt` (`/emojis.json`, `/u/search/users`) | Partly — emoji list needs the server |
| 9 | **Mobile media: inline player + MediaStore save** — desktop-only today | Desktop path already proven: `composeApp/src/jvmMain/.../media/PlatformMediaV2.jvm.kt:26` | `composeApp/src/androidMain/.../media/PlatformMediaV2.android.kt:17`, `.../iosMain/.../PlatformMediaV2.ios.kt:16`, extend `core-ui/.../platform/MediaFileService.kt` with `saveMedia`/`canSaveMedia` | No (device verification only) |
| 10 | **v2 History + read-later surface** — `HistoryRepository` reaches only Home; read-later does not exist | `CFluxDo/lib/providers/read_later_provider.dart` (10-item cap, SharedPreferences, overlay `lib/widgets/read_later/read_later_overlay.dart`) | `core-domain/.../repository/` new `ReadLaterRepository` + SQLDelight table, `v2/shell/WorkbenchState.kt:43-63` (new route), `v2/library/LibraryStateV2.kt:17` (chip), `v2/wiring/DomainLibraryDependenciesV2.kt` | No (local-first) |
| 11 | **In-thread search / TOC / spoiler** — reading-power rows still absent | `CFluxDo/lib/services/discourse/_search.dart` (in-topic search); spoiler rendering in `CFluxDo` post body | `v2/thread/ThreadPageHeaderV2.kt` (search + TOC entry), `core-ui/.../v2/content/BodyHtmlV2.kt` (`details`/`summary` currently flattened, `:50,142`), `v2/thread/ThreadStateV2.kt` | Yes for search |
| 12 | **Backup/WebDAV + storage + shortcut help** — `SyncRepository` has no v2 consumer at all | Legacy `composeApp/.../feature/settings/SyncSettingsPage.kt`; `core-data/.../data/sync/webdav/WebDavSyncTransport.kt` | `v2/settings/SettingsPageV2.kt:174-310` (new sections), `v2/settings/SettingsDependenciesV2.kt`, `v2/shell/WorkbenchShell.kt:1506` (`?` help sheet) | Yes for WebDAV |

### Why these twelve and not others

- Ranked by *user-visible wrongness first*: #6 and #7 are buttons that lie (they render, then fail or
  silently succeed), which is worse than a feature that is simply absent.
- #1–#5 are the only remaining rows where the reference clients do something Thread cannot express at
  all; each needs a plugin/capability probe, so each is also a data-model change.
- #8–#12 are surface gaps over data Thread already has.
- Deliberately excluded: consent/update and commerce/mini-apps (matrix rows 1.16/1.17). They are
  entirely absent, but they are product decisions, not absorption debt — nothing in TiebaLite,
  lightdao or CFluxDo establishes a contract worth copying.

### Method notes

- Evidence is `file:line` from the current tree, not test counts. The absorption ledger's
  "3318 tests green" (`absorption-status.md:9`) is deliberately not used as proof of anything.
- Where a gap is already documented, the row cites `absorption-status.md` instead of re-deriving it;
  where the ledger and the tree disagree, the tree wins and the disagreement is called out (§2
  silent-failure defects).
- Row counts per family come from the matrix's own §1.1–1.19 tables (11/20/14/30/35/15/10/16/12/12/19/15/11/25/17/6/8/12/16 = 304).

---

## 5. Closed after this snapshot

Full JVM suite after these changes: **3336 tests green**; desktop `--smoke-check` passed `discourse, nmb, tieba`.
Ledger: `absorption-status.md` "Post actions" row and the 3336 baseline.

| Defect (§2) | Fix | Regression test that would have caught it |
|---|---|---|
| Tieba like always failed (`hasUpvote` with no `postActions`) | new `core-data/.../data/source/tieba/TiebaPostActionConnector.kt` calls `opAgree` with `obj_type = 3` for the thread / `1` for a floor and `op_type = 0|1` for agree/cancel, failing on non-zero `error_code`; registered in `core-data/.../data/di/Di.kt` (`tiebaDescriptor.postActions`). `SourceConformance` now rejects "upvote advertised without post actions" | `core-data/src/jvmTest/.../contract/TiebaPostActionContractTest.kt` (4 tests: floor obj_type 1, cancel op_type 1, thread obj_type 3, error → failure) and `SourceConformanceTest` (`rejectsAdvertisedVoteWithoutPostActions`, `acceptsAVoteBackedByPostActions`) |
| Tieba/NMB 收藏 always failed (no `BookmarkConnector`, local store unreachable) | new `composeApp/.../v2/wiring/PostBookmarkWriterV2.kt` is the single writer for reader + feed: server connector when the source has one, else the local `BookmarkRepository` with the legacy `<sourceId>.<Topic|Comment>.<id>` id, and an honest failure when neither exists; `ThreadDialectV2.supportsSave` hides the button. New `SourceCapabilities.supportsBookmarks`/`supportsNotInterested`/`supportsPostDeletion`/`supportsPostEditing` and `SourceConformance.localBookmarks` | `SourceConformanceTest` (`rejectsAdvertisedBookmarksWithoutAnyStore`, `acceptsAdvertisedBookmarksWithTheLocalStore`, `rejectsRegisteredBookmarksThatAreNotAdvertised`) |
| Feed `M`/`S` no-ops, dropped `ScrollToTop`, lying `notInterested` | `FeedDependenciesV2` gained item-carrying `setSaved(item, saved)`/`setRead(item, read)`; `DomainFeedDependenciesV2` persists a bookmark through `PostBookmarkWriterV2` and the read marker through `TopicRepository.updateTopicLastAccessTime` (+ `TopicTrackingConnector`), failing on an unparseable row id; `FeedEventV2.ReadFailed` rolls the dot back with a toast; `FeedStateV2.scrollToTopSignal` (a counter, not a flag) drives `FeedListV2`'s `rememberLazyListState`; `onNotInterested` is wired to `ReactionRepository.submitNotInterested` in `ThreadV2App.kt` | `composeApp/src/jvmTest/.../wiring/DomainFeedDependenciesV2SaveReadTest.kt` (8 tests: local id shape, unsave, server path, no-store failure, read marker, unread clears, no-store read failure, unparseable id) and `FeedReducerV2Test` (`scrollToTopSignal` 1→2, failed read rolls back) |

Also fixed while testing: `ThreadReportDialogV2` dead-ended every source without a reason list (`missingReason = requiresReason && reasons.isNotEmpty() && selectedId == null`), and Tieba report now returns `ReportOutcomeV2.OpenExternal(url)` from `checkjubao` instead of pretending an in-app submit.

## 6. Second wave closed the same day (full suite 3515 tests green)

| Gap (§3) | What shipped | Honest limit |
|---|---|---|
| 3 Chat AI summaries | `ChatConnector.supportsAiSummary` + `summarizeChannel`; `DiscourseChatAiApi` calls `POST discourse-ai/summarization/channels/{id}?since=` through `SaniouResult` so `{"errors":[…]}` cannot decode as an empty success; 403/404 → 该站点未启用 discourse-ai 总结; 120 s bound; v2 sheet with idle/running/ready/error and a window that cannot switch mid-run | No live plugin site; shape pinned by `DiscourseChatAiContractTest` (MockEngine) |
| 4 Social authoring | `SocialConnector.reply` (form-encoded `POST /api/v1/statuses`, visibility from `accounts/verify_credentials`), `SocialRepository.reply` persisting post + `REPLY_TO` edge in one transaction, reply composer on posts and reply rows, `REPLY` advertised only where implemented | Descendant paging still does not exist in ActivityPub: the pane renders the one `/context` read and now says 这里只列出 N 条，原站还有 M 条回复未显示 with 打开原帖 |
| 8 Composer emoji/mention + edit | emoji panel is reducer state (`emojiOpen`), 颜文字 for every source and `#(name)` only where `supportsEmoticonTokens` (flag fixed, was `supportsAttachments`), shared dataset in `core-ui/v2/content/ThreadEmoticonDataV2.kt`; real 编辑 via `PostActionConnector.editPost` → `PUT posts/{id}.json` `post[raw]`, gated on `supportsPostEditing` | Mention insertion still relies on typing `@`; edit prefill is plain text, so rich formatting is lost on save (deliberate) |
| 10 v2 History + read-later | History keyset list (`keysetAll`/`keysetByType`, `LocalKeysetTokens(surface = HISTORY)`), remove-one + clear, day buckets, type chips as SQL predicates; new `ReadLater` table (migration `8.sqm` → schema 9) with `ReadLaterWriterV2`; Library owns `[收藏][历史][稍后读]`; routes + deep links inside the Library stack | No scroll-position resume, no multi-select delete, 稍后读 entry only on History rows |
| 12 Backup/WebDAV + storage + shortcut help | real export/import, WebDAV `PUT`/`GET` with Basic auth surfacing the server's text, desktop file save + clipboard fallback, measured database/cache sizes with real freed bytes, history/draft clears, and `WorkbenchShortcutsV2` as the single registry the shell dispatches through and the help sheet renders | No live WebDAV server; Android/iOS storage port is null (shows 无法读取) |

Also fixed: `discourseCall` rethrows `CancellationException` (a disposed store kept its request alive and `withTimeoutOrNull` could never report a timeout), and `WorkbenchShortcutsV2.shiftAgnosticMatch` no longer required a modifier, so Esc/F5/`/` fire while one is held.

Still open from §3: boost, post-voting/Q&A, Discourse nested tree reader, mobile media save, in-thread search/TOC/spoiler, mention autocomplete.
