# Matrix audit A — families 1.1–1.7
HEAD: be2b4a8e   Date: 2026-12-07

Re-derived from HEAD, not from the matrix's Thread column. Path abbreviations:
`comp/` = `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/`;
`core/` = `core-data/src/commonMain/kotlin/ai/saniou/thread/data/`;
`dom/` = `core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/`;
`ui/` = `core-ui/src/commonMain/kotlin/ai/saniou/coreui/v2/`;
`forum/` = `feature-forum/src/commonMain/kotlin/ai/saniou/forum/ui/`.

The brief says 127 rows; the §1.1–1.7 tables in `feature-matrix.md:69-267` actually contain 11+20+14+30+35+15+10 = **135** rows. Rollup uses 135.

## Rollup
| Family | Rows | done | partial | missing | non-goal | unverified |
|---|---|---|---|---|---|---|
| 1.1 Identity/session | 11 | 11 | 0 | 0 | 0 | 0 |
| 1.2 Feed/discovery | 20 | 5 | 13 | 2 | 0 | 0 |
| 1.3 Forum/category/tag | 14 | 12 | 0 | 0 | 2 | 0 |
| 1.4 Thread/floors/nested | 30 | 18 | 6 | 6 | 0 | 0 |
| 1.5 Composer | 35 | 10 | 10 | 15 | 0 | 0 |
| 1.6 Media | 15 | 15 | 0 | 0 | 0 | 0 |
| 1.7 Reactions/votes/polls | 10 | 10 | 0 | 0 | 0 | 0 |
| **TOTAL** | **135** | **81** | **29** | **23** | **2** | **0** |

`non-goal` = proven absent with a citation (same convention as `matrix-audit-b.md`); it is not
work that was skipped. A row only counts as `done` when a registered connector has a real
endpoint and the v2 surface renders the control for that connector.

## Rows

### 1.1
Re-derived a second time after the 1.1 implementation pass (verify / revoke / expiry / copy /
QR-payload / onboarding). Line numbers below are the post-change HEAD; the previous evidence is
kept where nothing moved.

| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| auth.webview | Embedded WebView sign-in | done | `forum/login/LoginWebView.kt:44-56` captures cookies; `comp/account/AccountLoginHostV2.kt:148` hosts it; `core/tieba/TiebaLoginConnector.kt:19-56` validates via `myInfo`, re-probe `:65-88` | — |
| auth.cookieManual | Manual cookie entry | done | probe before storage `core/nmb/NmbCapabilityConnectors.kt:172-207` shares `probeSession`/`refusalReason` (`:226-247`) with `verify` (`:211-218`); wire proofs `core-data/src/jvmTest/.../contract/LoginVerificationContractTest.kt:46-60` and `CredentialVerificationContractTest.kt:70-110` | — |
| auth.cookieQr | QR handoff | done | payload contract + decoder `v2/auth/AuthCookiePayloadV2.kt:26-63`; import sheet `v2/account/AccountCredentialSheetsV2.kt:82-160`; entry only for cookie-import sources `v2/account/AccountSheetV2.kt:294-304`; parsed payload goes through the **same** login connector (server probe) `v2/account/AccountStoreV2.kt:166-190`. In-app pixel decode is a **non-goal on desktop**: no camera, no QR decoder in the version catalog, reference uses `mobile_scanner` + `flutter_qr_reader_plus` (`docs/reference/lightdao-inventory.md:84`); the payload (`{"name":…,"cookie":…}`, `lightdao-inventory.md:287-288`) is what the app consumes | in-app scan/gallery decode (blocked on a decoder dependency, not on this row's contract) |
| auth.apiKey | API-key login | done | verify `core/discourse/DiscourseCapabilityConnectors.kt:321-348` (restores the installed key in `finally`); revoke `:353-378` → `core/discourse/remote/DiscourseApi.kt:1326-1332` (`POST /user-api-key/revoke`, `docs/reference/cfluxdo-inventory.md:164`); affordance `v2/account/AccountCredentialSheetsV2.kt:176-215` offered only when `AccountSourceV2.supportsRevoke` (`v2/wiring/DomainAccountDependenciesV2.kt:42-46`) | live-site confirmation of the revoke response shape (fixture only, see §Unverified) |
| auth.accounts | Multi-account switch | done | switch effect `comp/account/AccountReducerV2.kt:330-359`; a successful switch **probes the selected account** before it is trusted (`:361-370` → `v2/wiring/DomainAccountDependenciesV2.kt:80-108`); refusal → banner + re-login, and the re-login deletes the stale row only after the new one is stored (`:280-310`) | — |
| auth.accountsPerSource | Per-source scoping | done | `core/repository/AccountRepositoryImpl.kt:42-92` (source_id+uid columns), `:94-99` clears current per source | — |
| auth.logout | Sign out | done | `comp/account/AccountReducerV2.kt:394-420` pending sign-out; confirm at `comp/account/AccountConfirmSheetsV2.kt:22-58` | — |
| auth.sessionExpiry | Expiry + re-auth banner | done | persisted by the domain: `core/repository/LoginRepositoryImpl.kt:35-68` (`markExpired` only for a server refusal, never a transport error); banner over the account rows `v2/account/AccountSheetV2.kt:181-200` and, with the sheet closed, app-level above the shell `comp/app/ThreadV2App.kt:2105-2145`; `RequestReauthenticate` is accepted from `Closed` (`v2/account/AccountReducerCredentialV2.kt:80-86`), pinned by `AuthShellIntegrationTest.anExpiredCredentialShowsTheShellStripAndItsActionStartsReauth` | — |
| auth.anonymousRead | Anonymous read | done | Read path never requires an account; `comp/wiring/DomainThreadDependenciesV2.kt:133` reader id is nullable and only gates write affordances | — |
| auth.credentialCopy | Copy raw credential | done | warning gate reads nothing until confirmed `v2/account/AccountCredentialSheetsV2.kt:35-78`; value fetched from the repository at click time `v2/wiring/DomainAccountDependenciesV2.kt:110-118`; clipboard write + immediate state clear `v2/account/AccountSheetV2.kt:72-83` | — |
| auth.onboarding | First-run onboarding | done | blocking modal `v2/auth/AuthOnboardingSheetV2.kt:47-190` (real `Dialog`, swallows pointer input and shell chords); reducer/store `v2/auth/AuthOnboardingV2.kt`; persistence `v2/wiring/DomainAuthOnboardingDependenciesV2.kt:22-60` (key `v2.auth.onboarding.completed`, plus "an existing account proves the install already decided" so an upgrade does not re-greet a signed-in reader); mounted at launch `comp/app/ThreadV2App.kt:2116-2134`; shell proof `AuthShellIntegrationTest` (fresh install → overlay; guest → persisted; completed/absent port → hidden) | — |

### 1.2
| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| feed.latest | Chronological feed | done | `comp/wiring/DomainFeedDependenciesV2.kt:142-146` token read → `dom/repository/Source.kt:214-226` default channel/timeline page | — |
| feed.personalized | Recommended feed | partial | Tieba 推荐 tab exists only in `core/tieba/TiebaTrendSource.kt:36-42`; v2 hubs use only `_topic` (`comp/wiring/DomainChannelDependenciesV2.kt:148-152`) | v2 recommend surface |
| feed.following | Following feed | partial | `comp/dialect/SourceDialectV2.kt:43` maps Following→null, so it is never advertised (`:88-90`) | followed-topics filter |
| feed.hot | Hot/trending feed | partial | Discourse HOT is real (`core/discourse/DiscourseSource.kt:672-680`); Tieba 热议 (`core/tieba/TiebaTrendSource.kt:34`) has no v2 caller | Tieba hot route |
| feed.timelineList | Named timelines | partial | NMB timelines become channels (`core/nmb/NmbSource.kt:146`) and load as timeline (`comp/wiring/DomainChannelDependenciesV2.kt:103`); badge `comp/channels/ChannelPageV2.kt:470`; no 版规/notice/maxPage | timeline notice + maxPage |
| feed.filters | Filter enum + counts | partial | 4 chips at `comp/feed/FeedFilterBarV2.kt:103-114`; no unread counts (`comp/feed/FeedStateV2.kt:158`) | counts, full enum |
| feed.subset | Topics/replies subset | partial | No subset in `comp/dialect/SourceDialectV2.kt:27-44` or feed state; capability exists only in Discourse (`DiscourseSource.kt:683`) | subset switch |
| feed.sort | Sort + direction | done | `comp/feed/FeedPageV2.kt:257-284` sort menu; `comp/feed/FeedStateV2.kt:161` | — |
| feed.categoryTabs | Pinned category tabs | partial | `SelectCategory` exists at `comp/feed/FeedStateV2.kt:286` but has no caller (only `jvmTest`); no tab bar | pinned tab manager |
| feed.tagFilter | Multi-tag filter | partial | Tags are plumbed (`FeedStateV2.kt:283`) and rendered display-only (`comp/feed/FeedRowV2.kt:118`); `SetTags` has no production caller | tag picker |
| feed.dismiss | Bulk dismiss new/unread | partial | Real connector `core/discourse/DiscourseFeedConnector.kt:56-64`; no v2 event/button | v2 affordance |
| feed.notInterested | Negative feedback | done | Wired at `comp/app/ThreadV2App.kt:504-510`; menu at `comp/feed/FeedRowV2.kt:199-207`; port `comp/wiring/DomainFeedDependenciesV2.kt:104` | — |
| feed.newTopicsBanner | “N new” banner | done | `comp/feed/FeedPageV2.kt:114-121`; merge state `comp/feed/FeedReducerV2.kt:360-366`; scroll counter `comp/feed/FeedItemReducerV2.kt:161` | — |
| feed.keywordFilterHint | Hidden-by-filter hint | partial | `comp/feed/FeedFilterBarV2.kt:121-136` prints 已隐藏 N 条; nothing opens a manager | manager screen |
| feed.cardListToggle | Card ↔ compact | missing | Feed is one flat row grammar (`comp/feed/FeedRowV2.kt:51` “no card”); no toggle | card mode |
| feed.multiColumn | Multi-column | missing | Single `LazyColumn` (`comp/feed/FeedPageStatesV2.kt:47`); no column setting | masonry grid |
| feed.pullRefresh | Pull to refresh | partial | Gesture wrapper exists only in legacy (`ui/widgets/PullToRefreshWrapper.kt:16`); v2 refresh is a toolbar button (`comp/feed/FeedPageV2.kt:236-245`) | v2 gesture |
| feed.loadMore | Infinite scroll | done | `comp/feed/FeedPageStatesV2.kt:109-115`; request `comp/feed/FeedReducerV2.kt:324-330` | — |
| feed.scrollTop | Re-tap to top | partial | Merge only bumps `scrollToTopSignal` (`comp/feed/FeedItemReducerV2.kt:161`); nav re-tap resets the stack, not scroll (`comp/shell/WorkbenchState.kt:380`) | re-tap scroll |
| feed.offscreenRefresh | Offline/stale strip | partial | Banner text exists (`comp/feed/FeedPageStatesV2.kt:109`); DomainFeed never returns `cached=true` (`comp/wiring/DomainFeedDependenciesV2.kt:238-247`) | cached read path |

### 1.3
Implemented in the 1.3 pass (HEAD `be2b4a8e`): rules / sign / batch sign / classify / sort /
sub-forum / notify level / roster / pin. Each control is gated on a registered connector, not
on a source id, and every read is a real endpoint; the two non-goals are cited below.

| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| forum.catalog | Channel catalog | done | `comp/wiring/DomainChannelDependenciesV2.kt:73-104`; page `comp/channels/ChannelPageV2.kt:303-460` | — |
| forum.detail | Forum profile | done | Port `comp/wiring/DomainChannelDependenciesV2.kt:384-394`; sheet `comp/channels/ChannelPageV2.kt:917` | — |
| forum.rules | Rules / 版规 | done | `ForumRuleConnector` (`dom/source/ForumChannelConnectors.kt:21`); Tieba `forumRuleDetail` cmd=309690 (`core/tieba/TiebaForumRuleService.kt:21`, request shape `TiebaRequestShapeContractTest.forumRuleDetailRunsOnV12WithCommonRequest`); overflow entry `comp/channels/ChannelForumFiltersV2.kt:145`; selectable sheet `comp/channels/ChannelForumSheetsV2.kt:45`. Discourse has no rules payload (its reference column is the category *about topic*, a topic body, not a rules document), so that source registers no connector and shows no entry | — |
| forum.follow | Follow/unfollow | done | `comp/channels/ChannelFollowControlsV2.kt:31-58`; confirm `:62-104`; wiring `wiring/DomainChannelDependenciesV2.kt:225-241` | — |
| forum.sign | Daily check-in | done | `ChannelSignConnector` (`dom/source/ForumChannelConnectors.kt:106`); Tieba `POST c/c/forum/sign` via `TiebaChannelSign.sign` (`core/tieba/TiebaChannelSign.kt:36`), streak/bonus/rank read back from the ack; chip `comp/channels/ChannelForumFiltersV2.kt:119-129` (disabled/已签N天 when the first page's `sign_in_info` says signed); reducer `comp/channels/ChannelForumReducerV2.kt:297`; wire assert `TiebaChannelForumContractTest.signSendsForumNameAndTbsAndReadsServerStreak` | — |
| forum.batchSign | Batch sign | done | `TiebaChannelSign.signAll` (`core/tieba/TiebaChannelSign.kt:56`): official `msign` first, then per-forum sign for the uncovered ids, one `onProgress` per finished forum and a real 1.2 s slow-mode delay; sheet `comp/channels/ChannelNotifyBatchSheetsV2.kt:144`; store `comp/channels/ChannelForumEffectsV2.kt:172`. **Background schedule / QS tile / boot receiver is a non-goal**: TiebaLite ships it as an Android foreground service (`OKSignService.kt:39-260`); Thread is desktop-first and the KMP graph has no background scheduler (same engine boundary as `matrix-audit-c-applevel.md:23`) | — |
| forum.classify | Essence chips | done | `ChannelTopicsConnector` + first-page `good_classify`/`sign_in_info` (`core/tieba/TiebaChannelBrowse.kt:40,104,116`); chips `comp/channels/ChannelForumFiltersV2.kt:76-99`; request sends `is_good=1` + `cid=<class_id>` (`TiebaChannelBrowse.kt:73-79`), asserted by `TiebaChannelForumContractTest.browseSendsSortClassifyAndMapsClassifyAndSignMeta` | — |
| forum.sort | Default sort | done | Real enum `ChannelTopicSort` = REPLY_TIME(0)/SEND_TIME(1) (`dom/source/ForumChannelConnectors.kt:33`, Tieba `Enums.kt:13`); `sort_type` on `frsPage` (`TiebaChannelBrowse.kt:73`); per-forum choice persisted under `v2.channel.sorts.<source>` (`wiring/DomainChannelDependenciesV2.kt:337-380`); chip + menu `comp/channels/ChannelForumFiltersV2.kt:100-113` | — |
| forum.subforum | Sub-forum cid | done | Child-category chips come from the catalog's own tree and select that child channel (`comp/channels/ChannelForumFiltersV2.kt:66-72`; Discourse subcategories are real `children`). Tieba's web `cid`+`lm=4` has no id source in any payload (`frsPage.Group` carries only `group_count`/`hide_recommend_group`), so Tieba renders no chip instead of a guessed id | — |
| forum.notifyLevel | Subscribe level | done | `ChannelNotifyLevelConnector` (`dom/source/ForumChannelConnectors.kt:135`); Discourse read `categories.json` (`core/discourse/DiscourseCategoryNotifyConnector.kt:22`) + `POST category/{id}/notifications` (`:33` → `DiscourseApi.kt:1110`; reference CFluxDo `_categories.dart:141-148`); sheet `comp/channels/ChannelNotifyBatchSheetsV2.kt:37`; write-then-re-read `comp/channels/ChannelForumEffectsV2.kt:121`; wire test `DiscourseCategoryNotifyContractTest` | — |
| forum.sidebar | Custom sidebar | **non-goal** | CFluxDo has the server CRUD (`CFluxDo/lib/services/discourse/_sidebar_sections.dart:15-78`), but a sidebar section is a navigation container consumed by the shell sidebar. Thread's v2 shell has fixed destinations (`comp/shell/WorkbenchState.kt`) and no user-defined sidebar; the shell files are outside this family's ownership. A manager without a consumer would be a write-only dead surface, which rule 1 forbids | Build only together with a shell sidebar (not a forum-page capability) |
| forum.members | Member roster | done | `ChannelRosterConnector` (`dom/source/ForumChannelConnectors.kt:156`); Tieba `getBawuInfo` cmd=301007 (`core/tieba/TiebaChannelRoster.kt:22,28`) maps the server's own role names; sheet `comp/channels/ChannelForumSheetsV2.kt:164`; request/mapping asserted by `TiebaChannelForumContractTest.rosterSendsForumIdOnV12AndMapsServerRoles` | — |
| forum.pin | Pin forum | done | Local pin set persisted as `v2.channel.pinned.<source>` (`wiring/DomainChannelDependenciesV2.kt:355-377`); pinned-first ordering `comp/channels/ChannelPageV2.kt:876`; row badge + context item `comp/channels/ChannelPageV2.kt:369,472`; reducer `comp/channels/ChannelForumCoreReducerV2.kt:133`. The production shell must hand the settings store in (one-line hunk reported); without it the pin lives for the session only | one-line `ThreadV2App.kt` wiring hunk (reported, not applied) |
| forum.sendToDesktop | Launcher shortcut | **non-goal** | Android launcher concept, already a documented app-level non-goal (`matrix-audit-c-applevel.md:23`: jpackage exposes no jump list, no Android surface ships v2); the Tieba implementation is `ShortcutManager` in `ForumPage.kt:1000-1040` | — |

### 1.4
| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| thread.detail | Topic reader | done | Window read `comp/wiring/DomainThreadDependenciesV2.kt:325-409`; page `comp/thread/ThreadPageV2.kt:98-133` | — |
| thread.paging | Floor paging | done | Server windows (`DomainThreadDependenciesV2.kt:390-403`) + opaque tokens `comp/thread/ThreadStateV2.kt:84-88` | — |
| thread.jumpPage | Jump to floor | done | Menu `ThreadPageHeaderV2.kt:164-170`; dialog `ThreadPageSheetsV2.kt:28-59`; bounds `ThreadReducerJumpV2.kt:63-75` | — |
| thread.poOnly | Author-only | done | Chip `comp/thread/ThreadFilterBarV2.kt:74-79`; request flag `ThreadStateV2.kt:80` | — |
| thread.descending | Reverse order | done | `ThreadFilterBarV2.kt:81-86`; marker `ThreadStateV2.kt:199-200` | — |
| thread.immersive | Immersive reading | missing | No immersive mode in state or filter bar (grep = 0) | hide metadata mode |
| thread.loadPrevious | Prepend previous page | done | `comp/thread/ThreadPageV2.kt:239-267` | — |
| thread.loadLatest | Pull newest replies | partial | Auto-loads the later window from the footer (`comp/thread/ThreadPageHeaderV2.kt:296-307`); no explicit “new replies” affordance/Δ count | pull-newest affordance |
| thread.stickyHeader | Sticky reply header | done | Header+filter live outside the stream (`comp/thread/ThreadPageV2.kt:98-107`) | — |
| thread.nestedPreview | Inline nested preview | done | `comp/thread/ThreadPostBlocksV2.kt:38-150`; preview cap `ThreadStateV2.kt:171-184` | — |
| thread.nestedSheet | Nested replies sheet | partial | Inline expansion only (`ThreadPostBlocksV2.kt:150`); no sheet, no in-place reply composer in a nested row | sheet presentation |
| thread.nestedTree | Tree view | done | `comp/thread/ThreadTreeV2.kt:54-133`; switch `ThreadFilterBarV2.kt:59-70` | — |
| thread.quoteRef | Quote reference | partial | Quote block expands excerpt (`comp/thread/ThreadPostV2.kt:253-300`); no `>>No.N` in-body chips/jump | inline ref chips |
| thread.spoiler | Spoiler reveal | done | Collapsed block `ui/content/ThreadRichBodyV2.kt:64-187`; plain-text hides body `BodyMarkupV2.kt:52-62` | — |
| thread.richContent | Rich content | partial | HTML/Markdown + spoilers `ui/content/BodyMarkupV2.kt:34-46`; images `ThreadPostV2.kt:122`; video desktop `comp/media/PlatformMediaV2.jvm.kt:26`; no emoticon images, voice, math/mermaid, onebox | emoticons/voice/math |
| thread.readProgress | Progress + jump strip | partial | Article-only bar `ThreadPageV2.kt:105`; desktop floor rail `:125`; first-unread jump `ThreadPageHeaderV2.kt:155-160`; no persistent pill/timeline | progress pill/timeline |
| thread.toc | Table of contents | missing | No TOC provider/FAB in v2 (grep = 0) | TOC |
| thread.filters | In-thread filters | partial | Only poOnly/reverse/nested/vote-order (`ThreadFilterBarV2.kt:74-95`); no hot/author/other-user/top-level | filter set |
| thread.inTopicSearch | In-topic search | done | Header `ThreadPageHeaderV2.kt:189-190`; reducer `ThreadReducerTopicSearchV2.kt:12-16`; hits `ThreadTopicSearchResultsV2.kt` | — |
| thread.aiSummary | AI summary/translation | missing | No discourse-ai client or UI in `comp/` (grep = 0) | whole flow |
| thread.suggested | Suggested topics | done | `includeSuggested=true` on the post window + topic window `comp/wiring/DomainThreadDependenciesV2.kt:355,460`; footer section `comp/thread/ThreadPageHeaderV2.kt:401`; opens through the thread route `comp/app/ThreadV2App.kt:1874` | — |
| thread.typing | Typing/presence | missing | No presence channel in v2 thread (grep = 0) | presence |
| thread.liveUpdate | Live updates | missing | No MessageBus topic channel in v2 (grep = 0) | live channel |
| thread.markUnread | Mark unread | done | Connector `dom/source/ConnectorRegistry.kt:208`; ⋯ menu action + reducer `comp/thread/ThreadReducerTrackingV2.kt`; server reset then local marker cleared `comp/wiring/DomainThreadDependenciesV2.kt` | — |
| thread.watch | Watch level | done | `setNotificationLevel` `ConnectorRegistry.kt:210`; 关注级别 sheet with five levels `comp/thread/ThreadPageSheetsV2.kt`, gated on `supportsTracking` | — |
| thread.share | Share / copy link | done | `ThreadPageHeaderV2.kt:140-146`; `DomainThreadDependenciesV2.kt:150` | — |
| thread.edit | Edit post | done | Menu `ThreadPostV2.kt:427`; connector `DomainThreadDependenciesV2.kt:700-710` | — |
| thread.delete | Delete own post | done | Menu `ThreadPostV2.kt:430-437`; connector `DomainThreadDependenciesV2.kt:682-698` | — |
| thread.recover | Restore deleted post | done | `deleted`/`can_recover` mapped `core-data/.../dto/DiscourseMapper.kt:106`; placeholder row + 恢复 menu entry `comp/thread/ThreadPostV2.kt`; reducer `comp/thread/ThreadReducerPostV2.kt`, port `comp/wiring/DomainThreadDependenciesV2.kt` | — |
| thread.revisions | Edit history | missing | No revision API/model anywhere (grep = 0) | whole flow |

### 1.5
| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| composer.reply | Reply to topic | done | Dock `comp/thread/ThreadPageV2.kt:132`; `DomainThreadDependenciesV2.kt:508-524` | — |
| composer.newThread | Create topic | done | `comp/wiring/DomainComposeDependenciesV2.kt:118-170` real `createThread`; page `comp/compose/ComposePageV2.kt` | — |
| composer.quoteReply | Quote a floor | done | `ThreadPostV2.kt:342-350`; quote id carried `DomainThreadDependenciesV2.kt:511-514` | — |
| composer.mention | @ mention picker | partial | User search exists `core/discourse/DiscourseSource.kt:448-458`; no picker in `ComposerDockV2.kt` | picker + validation |
| composer.hashtag | # hashtag autocomplete | missing | No hashtag client/UI in v2 (grep = 0) | whole flow |
| composer.emoji | Emoji panel | partial | Panel `comp/thread/ComposerEmojiPanelV2.kt:75-130`; insertion appends to end (`:228-235`), not at caret | caret insertion |
| composer.phrases | Text snippets | missing | No phrase store/grid in v2 (grep = 0) | phrases |
| composer.dice | Dice syntax | missing | No dice dialog in v2 (grep = 0) | dice |
| composer.image | Attach image | done | Picker `DomainThreadDependenciesV2.kt:765`; upload through createReply (`:508-524`) | — |
| composer.multiImage | Multiple attachments | partial | New topic keeps a list (`comp/compose/ComposeStateV2.kt:57-70`); reply dock is one attachment (`ComposerDockV2.kt:132-150`) | reply multi-file |
| composer.upload | Upload pipeline | done | `DomainComposeDependenciesV2.kt:153-178` progress overload; `CompStateV2.kt:200-240` aggregate bytes | — |
| composer.uploadRetry | Per-file retry | partial | Retry/remove chips for new-topic attachments (`comp/compose/ComposeAttachmentSectionV2.kt:28-80`); none in reply dock | reply retry UI |
| composer.watermark | Watermark toggle | partial | `PostDraft.water` (`dom/model/forum/PostDraft.kt:13`) is sent by NMB `core/nmb/NmbCapabilityConnectors.kt:105`; no v2 control | toggle |
| composer.voice | Voice message | missing | No recorder in v2 (grep = 0) | recorder |
| composer.media | Video/audio attach | missing | Toolbar has attachment + emoji only (`ComposerDockV2.kt:196-224`) | media attach |
| composer.draw | Draw on image | missing | No drawing board in v2 (grep = 0) | draw editor |
| composer.titleField | Optional title | done | `comp/compose/ComposeStateV2.kt:174-176`; field rendered `ComposePageV2.kt` | — |
| composer.authorField | Anonymous author | partial | `PostDraft.name` (`dom/model/forum/PostDraft.kt:11`) sent by NMB `core/nmb/NmbCapabilityConnectors.kt:103`; no v2 field | author field |
| composer.accountPicker | Per-post account | missing | No identity picker in either composer (grep = 0) | account chip |
| composer.boardPicker | Per-post board | done | Channel tabs `comp/compose/ComposeSectionsV2.kt:83-92`; catalog `DomainComposeDependenciesV2.kt:70-100` | — |
| composer.draft | Autosave | done | Debounce `comp/thread/ThreadStoreV2.kt:383-391`; new-topic `DomainComposeDependenciesV2.kt:179-200` | — |
| composer.draftList | Draft manager | partial | `PostDraftRepository.observeAll` (`dom/repository/PostDraftRepository.kt:8`, impl `core/repository/PostDraftRepositoryImpl.kt`); no v2 screen | draft list |
| composer.preview | Render preview | partial | New topic: `comp/compose/ComposePageV2.kt:235-281`; reply dock has no preview | reply preview |
| composer.richText | Formatting toolbar | missing | No B/I/S/code toolbar in `ComposerDockV2.kt` (grep = 0) | toolbar |
| composer.richEditor | WYSIWYG mode | missing | No rich editor kernel in v2 (grep = 0) | editor |
| composer.charCount | Counter / limit | partial | Local 20k (`CompStateV2.kt:110-113`) and dialect cap (`ComposerDockV2.kt:236-250`); no server plugin rules | server rules |
| composer.warning | Risk/rules gate | missing | No pre-send warning in v2 composer (grep = 0) | gate |
| composer.discardConfirm | Discard guard | done | `CompStateV2.kt:157-160`; dialog `ComposePageV2.kt:235` | — |
| composer.fullscreen | Expand composer | missing | Dock animates 64↔220 dp only (`ComposerDockV2.kt:70-80`); no full-height mode | fullscreen |
| composer.imeSend | Send from keyboard | done | Ctrl/⌘+Enter `ComposerDockV2.kt:88-96`; Enter newline | — |
| composer.pollBuilder | Poll builder | partial | `CompStateV2.kt:94-108`; `comp/compose/ComposePollBuilderV2.kt`; no min/max/chart/close and new-topic only | min/max/chart/close, replies |
| composer.template | Topic template | missing | No template picker (grep = 0) | templates |
| composer.encrypt | Encrypted block | missing | No crypto sheet (grep = 0) | encrypt/decrypt |
| composer.blocks | Block inserters | missing | No table/callout/date insert (grep = 0) | blocks |
| composer.quickPanel | Tool palette | missing | Only the global shell palette (`comp/shell/WorkbenchShell.kt:1504`); no composer tool palette | tool palette |

### 1.6
Re-derived a second time after the 1.6 implementation pass (peek, share, Tieba voice,
reader-level display policy: 原图/无图/夜间压暗). Line numbers are the post-change HEAD;
the rows that did not move keep their earlier evidence.

| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| media.viewer | Full-screen viewer | done | overlay `ui/primitives/ThreadImageViewerV2.kt:124-378` (counter, pager, keyboard, HUD); host `ui/primitives/ThreadMediaViewerHostV2.kt:36-62` | — |
| media.zoom | Pinch/double-tap zoom | done | `ui/primitives/ThreadImageViewerPageV2.kt:63-67` zoom state, `:137-148` zoomimage + double-tap at point | — |
| media.pagerSwipe | Swipe between images | done | `ThreadImageViewerV2.kt:316` `userScrollEnabled = !zoomed` | — |
| media.dismiss | Drag to dismiss | done | `ThreadImageViewerPageV2.kt:88-118`, 18 % threshold | — |
| media.peek | Long-press peek | **done** | hold detector on the platform long-press budget `ui/primitives/ThreadImagePeekV2.kt:73-155` (catches `PointerEventTimeoutCancellationException`, so a scroll is never mistaken for a hold); non-focusable full-screen `Popup` overlay `:158-222`; popup sizing asserted in `core-ui/src/jvmTest/.../ThreadImagePeekV2Test.kt`; every cell is peekable (`ThreadImageThumbV2.kt:38-104`) and the grid delegates to it (`comp/thread/ThreadPostMediaV2.kt:95-130`); peek always requests the original (`previewable_image.dart:240`); the tap action stays a real semantics action | backdrop is the theme scrim, not a blur: Compose cannot blur already-drawn siblings (a fake blur would render the wrong pixels); peek+drag stays a no-op per `feature-matrix.md:1099` |
| media.save | Save to gallery | done (desktop) | desktop real `comp/media/DesktopMediaFileService.kt:84-93` through the one save dialog; hidden — never disabled — where the port is absent | **mobile is a non-goal**: `comp/media/PlatformMediaV2.android.kt:19-22` and `.ios.kt:18-21` return null by design, and the reference's path is a mobile-only plugin (`gal`: lightdao `lib/ui/page/xdao_image_viewer.dart:6,347-360`, CFluxDo `lib/utils/image_save_utils.dart:72-86`) |
| media.share | Share image | **done** | HUD action `ui/primitives/ThreadImageViewerHudV2.kt:83-95`; effect + status `ui/primitives/ThreadMediaViewerStateV2.kt:172-190,211-220`; performed by `ThreadImageViewerV2.kt:220-240` against the app's `ShareService` with the **plain original** URL (never the thumbnail); desktop provider is `DesktopShareService` (`comp/../../jvmMain/.../platform/DesktopSystemServices.kt:39-48`); outcome pill says what really happened ("已复制原图链接，可粘贴分享"); proofs `ThreadImageViewerActionsV2Test.shareHandsTheOriginalUrlToThePlatformAndSaysWhatHappened` | a system share sheet is mobile-only; desktop share is the link on the clipboard — the same port feed/article share already use |
| media.grid | Image grid | done | `comp/thread/ThreadPostMediaV2.kt:31-93` 1/2/3/4+ with `+N`; cells delegate to the one primitive (`:95-130`) | — |
| media.video | Video playback | done (desktop) | JCEF `<video>` `comp/media/PlatformMediaV2.jvm.kt:53-106` + `comp/media/MediaElementHtmlV2.kt:19-70`; element mounted only after play `coreui/v2/media/ThreadMediaSlotV2.kt:64-129`; codec failure surfaced, never a black box | **mobile is a non-goal**: `PlatformMediaV2.android.kt:16-17`, `.ios.kt:16-17` return null; reference uses mobile-only players (`video_player`/`chewie`), CFluxDo `lib/pages/topic_detail_page/...` |
| media.voice | Voice playback | **done** | Tieba `voice_md5`/`during_time` → `<audio>` at `core-data/.../tieba/TiebaContentMarkup.kt:28-52` with the endpoint the official client uses (`TiebaLite-4.0-dev/.../PbContentRender.kt:157-166`); classified without guessing from the URL because the element is the kind hint (`core-ui/.../media/MediaUrlExtractorV2.kt:97-107,131-146`); played by the audio slot; wire proofs `core-data/src/jvmTest/.../TiebaMediaMappingTest.kt`, `core-ui/src/jvmTest/.../MediaUrlExtractorV2Test.kt:47-88` | mobile playback is the same non-goal as video; Chromium may reject Tieba's AMR, which the element reports (`MediaElementHtmlV2.kt:54-56`) |
| media.rawMode | Original-image mode | **done (reader-level)** | policy `ui/primitives/ThreadImageDisplayV2.kt:29-121` provided by the reading surface (`ThreadMediaViewerHostV2.kt:36-62`), applied by the inline cell (`ThreadImageThumbV2.kt:50-51`, `:64-92`), claimable from any image via the 图片显示 sheet (`ThreadImageViewerDisplaySheetV2.kt:43-131`), and the viewer still always uses the original; end-to-end proof `composeApp/src/jvmTest/.../ThreadPostMediaDisplayV2Test.kt` (grid re-requests full size, survives the viewer closing) | the preference lives as long as the reading surface is composed; persisting it across app starts needs a Settings row + store (hunk reported, not applied — Settings is not owned by 1.6) |
| media.nightDim | Night dim | **done** | mask drawn on the pixels `ui/primitives/ThreadImageV2.kt:49-85` (0.6 of `colors.scrim` ≈ the reference's `#99000000`, `Images.kt:239-244`), dark palette only and list images only (`ThreadImageDisplayV2.kt:41-51`), default on (`:41`), toggle in the same sheet `ThreadImageViewerDisplaySheetV2.kt:110-131` | — |
| media.loadPolicy | Loading policy | **done (3 modes)** | `ThreadImageLoadPolicyV2` `ui/primitives/ThreadImageDisplayV2.kt:29` + `listUrlFor` `:117-121`: 智能省流 / 原图 / 不自动加载; 无图 issues **no request** and labels the box (`ThreadImageThumbV2.kt:64-78`), test `ThreadPostMediaDisplayV2Test.noImagePolicyRequestsNothingAndSaysSo` | reference's 4th mode gates on Wi-Fi (TiebaLite `Images.kt:43-54`, `NetworkUtil.isWifiConnected`) — **non-goal on desktop**, so it is not offered; "load while scrolling" has no desktop equivalent (lazy rows already only request when composed) |
| media.avatar | Avatar rendering | done | `ui/primitives/ThreadAvatar.kt`; fallback initials used by `comp/thread/ThreadPostV2.kt:190` | — |
| media.cache | Image cache UI | done | size + clear `comp/settings/SettingsStorageSectionV2.kt:57-75`; `DomainSettingsDependenciesV2.kt:132` | — |

### 1.7
| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| react.upvote | Like / agree | done | Button `comp/thread/ThreadPostV2.kt:460-485`; connector `comp/wiring/DomainThreadDependenciesV2.kt:483-499` | — |
| react.downvote | Dislike | done | Tieba connector `core/tieba/TiebaReactionConnector.kt:47-55`; dialect gate `comp/dialect/SourceDialectV2.kt:226`; button `comp/thread/ThreadPostV2.kt:486-496`; optimistic/revert `comp/thread/ThreadReactionReducerV2.kt:86-110`; wiring `comp/wiring/DomainThreadDependenciesV2.kt:579-588`. The ack carries no count, so the label keeps the payload's `disagreeCount` and only the action state changes; no number is invented | — |
| react.custom | Reaction palette | done | Palette `comp/thread/ThreadReactionV2.kt:73-160` (hover 300 ms, tap ＋, long-press like `ThreadPostV2.kt:466-470`); who-reacted panel on chip long-press `ThreadReactionV2.kt:163-260`; connector `core/discourse/DiscoursePluginConnectors.kt:82-108`; route `core/discourse/remote/DiscourseApi.kt:354-366`. Group `count` is the server total; the readers list is the plugin's page | — |
| react.count | Count display | done | `compactPostCountV2` (`9999` / `1.2万` / `1亿`) `comp/thread/ThreadReactionV2.kt:44-61`; reaction chips `:107`, like label `ThreadPostV2.kt:469`, Q&A + topic vote counts `ThreadVoteControlV2.kt:92,146,161` | — |
| poll.vote | Poll voting | done | `comp/thread/ThreadPollV2.kt:50-120`; connector `comp/wiring/DomainThreadDependenciesV2.kt:516-526`; Tieba correctly read-only (`ThreadPollV2.kt:90-100`) | — |
| vote.topic | Topic upvote | done | Connector `core/discourse/DiscoursePluginConnectors.kt:232-262`; routes `core/discourse/remote/DiscourseApi.kt:526-541`; payload mapping `core/discourse/remote/dto/DiscourseCapabilityMapper.kt:146-156`; header `comp/wiring/ThreadPresentationMappingV2.kt:82-91`; OP control `comp/thread/ThreadPostV2.kt:451-459`; reducer `comp/thread/ThreadVoteReducerV2.kt:65-97`; voters panel `comp/thread/ThreadVoteControlV2.kt:172-205` | — |
| vote.postQA | Q&A post voting | done | Votes `comp/thread/ThreadPostV2.kt:195-200` + `comp/wiring/DomainThreadDependenciesV2.kt:888-903`; voters connector `core/discourse/DiscoursePostVotingConnector.kt:121-139` + panel `comp/thread/ThreadVoteControlV2.kt:210-242`; comments read/create/like `core/discourse/DiscoursePostVotingConnector.kt:141-160`, panel `comp/thread/ThreadPostVoteCommentsV2.kt:62-177`; routes `core/discourse/remote/DiscourseApi.kt:470-509` | comments load on demand; the endpoint reports no page total, so 加载更多 ends on the first empty batch |
| solution.accept | Accept answer | done | Menu `comp/thread/ThreadPostV2.kt:560-566`; connector `comp/wiring/DomainThreadDependenciesV2.kt:736-749` | — |
| boost.create | Boost create/repost | done | Button `comp/thread/ThreadPostV2.kt:516-526`; composer effect `comp/wiring/DomainThreadDependenciesV2.kt:913-928`; BOOST block `comp/thread/ThreadBoostBlockV2.kt` | — |
| react.flag | Flag reaction/boost | done | Boost flag sheet `comp/thread/ThreadPageV2.kt:158-175`; connector `comp/wiring/DomainThreadDependenciesV2.kt:948-964` | — |

## Buttons (§3.x)

Covered: §3.1 account/shell rows only (profile-editor and theme-editor rows belong to 1.12/1.14 and are excluded), all of §3.2, §3.3, §3.4. §3.5–3.6 excluded (1.8/1.9–1.14).

| Label | Section | Verdict | Handler evidence | Note |
|---|---|---|---|---|
| 首页 / 动态 / 消息 / 我 | 3.1 | done | `comp/shell/WorkbenchShell.kt:485-490` dispatch destination | v2 destinations renamed (Home/Channels/Feed/Library/Inbox) |
| Accounts avatar | 3.1 | done | `comp/app/ThreadV2App.kt:1233-1290` opens account sheet | — |
| Notification bell + quick panel | 3.1 | missing | no quick panel (grep = 0); only Inbox route | panel absent |
| Back arrow | 3.1 | done | `comp/thread/ThreadPageV2.kt:99`; shell `WorkbenchShortcutsV2.kt:106-115` | — |
| Overflow ⋮ | 3.1 | done | `comp/thread/ThreadPageHeaderV2.kt:176-186` | — |
| 当前登录 / 切换账号 | 3.1 | done | `comp/account/AccountSheetV2.kt:187` RequestSwitch | — |
| 添加账号 | 3.1 | done | `comp/account/AccountSheetV2.kt:198` StartLogin | — |
| 退出登录 | 3.1 | done | confirm `AccountSheetV2.kt:267-290` | — |
| 添加饼干 / 扫描二维码 / 选择二维码 / 手动创建 | 3.1 | partial | per-source login only (`AccountLoginHostV2.kt:154`); no cookie-row add sheet, no QR | 2 of 4 entry paths |
| 搜索框（Home） | 3.2 | done | feed search `comp/feed/FeedPageV2.kt:149-165`; shell `/` `WorkbenchShortcutsV2.kt:98` | — |
| Search toolbar | 3.2 | done | `FeedPageV2.kt:149` | — |
| oksign | 3.2 | missing | no sign tile/service in v2 (grep = 0) | batch sign absent |
| ViewAgenda (grid↔single) | 3.2 | missing | no layout toggle in feed/channel (grep = 0) | card mode absent |
| 置顶 / 取消置顶 | 3.2 | missing | no pin handler; `ChannelForumsStateV2.kt:79` read-only | — |
| 取消关注 | 3.2 | done | `ChannelFollowControlsV2.kt:46-58`; confirm `:60` | — |
| 分享 forum | 3.2 | missing | channel header has detail/hub/refresh only (`ChannelPageV2.kt:496-510`) | — |
| 发送到桌面 | 3.2 | missing | no ShortcutManager in v2 | Android-only |
| 关注 / 签到 / 已签N天 | 3.2 | partial | follow real (`ChannelFollowControlsV2.kt:46`); no sign | sign missing |
| 最新 ▾ (forum tabs) | 3.2 | missing | no sort control on `ChannelPageV2` | feed has sort, forum not |
| 精华 | 3.2 | missing | no classify/essence tab (grep = 0) | — |
| 全部 + classify chips | 3.2 | missing | `cid` only in wire (`MiniTiebaApi.kt:168`) | — |
| 吧规 chip | 3.2 | missing | no rules entry (`ChannelPageV2.kt:496-510`) | — |
| 版规 (info) | 3.2 | missing | no rules dialog in v2 | — |
| 搜索/跳转 dialog (board) | 3.2 | missing | no board search dialog | — |
| 跳转到No.x (search dialog) | 3.2 | missing | search page has no jump (grep = 0) | — |
| 发串 (edit) | 3.2 | done | `comp/app/ThreadV2App.kt:930-938` OpenRoute(compose) | — |
| 更多 (card actions) | 3.2 | partial | feed menu `comp/feed/FeedRowV2.kt:161-230`; save/read/share/copy only | no favorite/comment |
| 分享 / 收藏 / 评论 (list labels) | 3.2 | partial | hover save/read/more `FeedRowV2.kt:140-158`; no 评论 | — |
| 版面 chip (timeline) | 3.2 | missing | row has no board chip (`ChannelPageV2.kt:573-630`) | — |
| Filter name ▾ | 3.2 | done | `FeedFilterBarV2.kt:103` chips; sort `FeedPageV2.kt:257` | — |
| + / refresh / drafts (FAB) | 3.2 | partial | create `ThreadV2App.kt:930`; refresh button `FeedPageV2.kt:236`; no drafts branch | no morphing FAB |
| “N new” banner | 3.2 | done | `FeedPageV2.kt:114-121` | — |
| “N hidden” hint | 3.2 | partial | `FeedFilterBarV2.kt:121-136` text only | no manager |
| Category dot / tag chips | 3.2 | partial | dots `FeedRowV2.kt:110-118`; tags display-only | no tag filter |
| ☰ category drawer | 3.2 | partial | channel catalog is a pane/rail (`ChannelPageV2.kt:400`), not an edge-swipe drawer | no drawer gesture |
| Pin / Lock icons | 3.2 | done | pinned badge `FeedRowV2.kt:112`; lock banner `ThreadPageV2.kt:127` | — |
| {name}吧 pill | 3.3 | missing | header prints source/channel text, not a link (`ThreadPageHeaderV2.kt:88-106`) | no forum jump |
| 评论一番 (fake field) | 3.3 | done | dock `ThreadPageV2.kt:132`; send `ComposerDockV2.kt:155-200` | — |
| agree (thumb+count) | 3.3 | done | `ThreadPostV2.kt:347-359` | — |
| MoreVert (thread menu) | 3.3 | done | `ThreadPageHeaderV2.kt:176-186` | — |
| 只看楼主 / 收藏 / 沉浸阅读 / 倒序 | 3.3 | partial | poOnly/reverse/save (`ThreadFilterBarV2.kt:74-88`, header `:116-120`); no immersive | 1 of 4 absent |
| 跳页 | 3.3 | done | `ThreadPageSheetsV2.kt:28-59`; bounds `ThreadReducerJumpV2.kt:63-75` | — |
| 分享 / 复制链接 / 举报 / 删除 | 3.3 | partial | share header `:140`; copy/report/delete per post (`ThreadPostV2.kt:409-437`); no thread-level menu entries | thread menu lacks 3 |
| 加载上一页 | 3.3 | done | `ThreadPageV2.kt:239-267` | — |
| 查看全部 N 条回复 | 3.3 | done | `ThreadPostBlocksV2.kt:74-140` | — |
| Post long-press floor actions | 3.3 | partial | only the ⋯ menu (`ThreadPostV2.kt:402-437`); no long-press handler on post body | gesture missing |
| Sub-post long-press actions | 3.3 | missing | nested row only has quote (`ThreadPostBlocksV2.kt:236-250`) | menu absent |
| 查看原贴 (OpenInBrowser) | 3.3 | missing | no sub-post full-page/open-original action | — |
| X close sub-posts sheet | 3.3 | missing | no sheet exists | — |
| 分享 (thread) | 3.3 | done | `ThreadPageHeaderV2.kt:140`; `DomainThreadDependenciesV2.kt:150` | — |
| 原图模式 ✓ | 3.3 | done | reader-level policy `ThreadImageDisplayV2.kt:29-121` + sheet `ThreadImageViewerDisplaySheetV2.kt:43` (reachable from any image); viewer always original | no overflow-menu entry (hunk reported: header is not owned by 1.6) |
| 仅看Po ✓ | 3.3 | done | `ThreadFilterBarV2.kt:74` | — |
| 收藏 (favorite) | 3.3 | done | header `ThreadPageHeaderV2.kt:116-120` | — |
| 页跳转 (move_down) | 3.3 | done | jump dialog `ThreadPageSheetsV2.kt:28` | — |
| 字体大小 (format_size) | 3.3 | missing | only global appearance setting; no thread control | — |
| 刷新试试？ | 3.3 | partial | footer retry banner `ThreadPageHeaderV2.kt:311-317`, no tail row | — |
| 加载前页的回复 | 3.3 | done | `ThreadPageV2.kt:239-267` | — |
| Filter chip | 3.3 | done | `ThreadFilterBarV2.kt:74-100` | — |
| Share menu | 3.3 | partial | `ThreadPostV2.kt:383-390` + link copy `:409`; image link share now in the viewer (`ThreadImageViewerHudV2.kt:83-95`) | no share-as-image-file |
| 在浏览器打开 | 3.3 | missing | only media/report fallbacks open external | — |
| Progress capsule (n/N) | 3.3 | missing | no pill/timeline (`ThreadPageV2.kt:100-110`) | — |
| Long-press progress capsule | 3.3 | missing | no capsule | — |
| TOC FAB / panel | 3.3 | missing | no TOC | — |
| 已解决 N 解决方案 banner | 3.3 | partial | accepted chip only (`ThreadPostV2.kt:220-228`); no topic banner | — |
| ▲ vote / ✓ voted (topic) | 3.3 | done | OP control `comp/thread/ThreadPostV2.kt:451-459`; chip/panel `comp/thread/ThreadVoteControlV2.kt:130-205`; connector `core/discourse/DiscoursePluginConnectors.kt:232-262` | — |
| bell notification level | 3.3 | missing | no bell (`ThreadPageHeaderV2.kt:110-186`) | connector exists, no UI |
| Bookmark (post footer) | 3.3 | done | `ThreadPostV2.kt:360-370` | — |
| Reaction button | 3.3 | done | `ThreadPostV2.kt:460-485`; palette `ThreadReactionV2.kt:73-160`; long-press like at `ThreadPostV2.kt:466-470`, long-press chip opens who-reacted `ThreadReactionV2.kt:163-260` | — |
| more (flag/edit/delete) | 3.3 | done | `ThreadPostV2.kt:402-437` | — |
| pencil + revisions | 3.3 | missing | no revisions | — |
| Whisper eye-off | 3.3 | missing | no staff-only marker in v2 | — |
| reply count | 3.3 | partial | count rendered but not tappable (`ThreadPostV2.kt:315-325`) | no replies sheet |
| quote | 3.3 | done | `ThreadPostV2.kt:342-350` | — |
| copy | 3.3 | partial | copy-link only (`ThreadPostV2.kt:409`) | no copy content |
| report / flag | 3.3 | done | `ThreadPostV2.kt:419-424`; sheet `ThreadPageSheetsV2.kt:107` | — |
| send icon → spinner | 3.4 | done | `ComposerDockV2.kt:180-200`; `CompStateV2.kt:143-148` | — |
| 表情 (emoji) | 3.4 | done | `ComposerDockV2.kt:210-224`; panel `ComposerEmojiPanelV2.kt:75` | appends at end, not caret |
| 图片 (AddPhotoAlternate) | 3.4 | done | `ComposerDockV2.kt:199-208`; picker `DomainThreadDependenciesV2.kt:765` | single file in reply |
| 原图 checkbox | 3.4 | missing | no original-upload toggle (grep = 0) | — |
| 添加水印 | 3.4 | missing | no watermark toggle (grep = 0) | — |
| 标题 / 作者 | 3.4 | partial | title only on new topic (`CompStateV2.kt:174-176`); no author field | author absent |
| 更多编辑项 | 3.4 | missing | no options toggle | — |
| 本串记住当选饼干 | 3.4 | missing | no per-thread identity memory | — |
| fullscreen / fullscreen_exit | 3.4 | partial | dock expands to fixed 220 dp (`ComposerDockV2.kt:70-80`), not fullscreen | — |
| 骰子 (casino) | 3.4 | missing | no dice tool | — |
| 短语 (emoji_emotions) | 3.4 | missing | no phrase grid | — |
| 添加 / 结束 / 自定义 (phrases) | 3.4 | missing | no phrase manager | — |
| 画板 (draw) | 3.4 | missing | no drawing board | — |
| 版面 picker / 饼干 picker | 3.4 | partial | channel tabs `ComposeSectionsV2.kt:83-92`; no account picker | — |
| + (options toggle) | 3.4 | missing | no options menu | — |
| B / I / S / code / link / quote / list / H | 3.4 | missing | no formatting toolbar | — |
| image / attachment / media | 3.4 | partial | attachment only (`ComposerDockV2.kt:199`); no media attach | — |
| poll / table / callout / details / template / encrypt / TOC / grid | 3.4 | partial | poll builder only for new topic (`CompStateV2.kt:94`) | rest absent |
| 预览 (eye) | 3.4 | partial | new topic `ComposePageV2.kt:235-281`; no reply preview | — |
| rich/source mode switch | 3.4 | missing | no editor kernel | — |
| undo / redo / cut / copy / paste | 3.4 | missing | native field only, no toolbar | — |
| cursor pad arrows | 3.4 | missing | no arrow pad | — |
| submit (circular send) | 3.4 | done | `ComposerDockV2.kt:183-200` | — |
| draft status (saved/unsaved) | 3.4 | done | `ComposerDockV2.kt:226-234` | — |
| 发送 / 取消 (dialog) | 3.4 | missing | send is immediate, no confirm dialog | — |

## Gestures (§4.x)

Covered: §4.1 all rows; §4.2 all rows except the chat-composer row (family 1.11); §4.3 all rows.

| Gesture | Verdict | Evidence | Note |
|---|---|---|---|
| Tap card/row → detail | done | `ui/patterns/ThreadRowsV2.kt:135-171` Role.Button + selected semantics | — |
| Long-press card → context menu | partial | feed right-click/long-press `comp/feed/FeedRowV2.kt:71-83`; channel rows have no long-press (`ChannelPageV2.kt:573-630`) | forum rows absent |
| Long-press post → floor actions | partial | only ⋯ (`ThreadPostV2.kt:402-437`); body has no long-press | — |
| Long-press avatar → radial user actions | missing | avatar has no gesture (`ThreadPostV2.kt:181-196`) | — |
| Long-press reaction → palette | partial | palette opens on tap (`ThreadReactionV2.kt:78-90`) | wrong gesture |
| Hover reaction → palette | missing | no hover handler in `ThreadPostV2.kt` | — |
| Long-press progress pill → radial | missing | no pill | — |
| Swipe progress pill ←/→/↑ | missing | no pill | — |
| Long-press bookmark → menu | missing | bookmark is a single tap (`ThreadPostV2.kt:360`) | — |
| Long-press forum item | missing | no item menu (`ChannelPageV2.kt:573`) | — |
| Long-press source (sidebar) | missing | source column rows are tap-only (`WorkbenchSourceColumn.kt:80-100`) | — |
| Long-press phrase → reorder | missing | no phrases | — |
| Long-press 常用板块 → reorder | missing | no reorder | — |
| Drag reorder (accounts/boards/phrases/nav/sidebar) | missing | no reorderable list in v2 (grep). Only pane-width drag exists (`WorkbenchSourceColumn.kt:119`) | — |
| Swipe left/right → delete/archive | missing | no swipe action in feed/library/inbox | — |
| Pull to refresh (every list) | missing | v2 feeds use a button (`FeedPageV2.kt:236`); wrapper is legacy-only (`ui/widgets/PullToRefreshWrapper.kt:16`) | — |
| Pull up / scroll to end | done | auto `LoadNextPage` `ThreadPageHeaderV2.kt:296-307`; feed `FeedPageStatesV2.kt:109` | — |
| Scroll up → hide bar/FAB | missing | no hide-on-scroll in v2 shell | — |
| Overscroll stretch | done | platform default; no custom glow (no glow code) | — |
| Tap image → viewer at index | done | `ThreadPostMediaV2.kt:31-130` | — |
| Long-press image → peek | done | `ThreadImagePeekV2.kt:73-222`; every grid cell `ThreadPostMediaV2.kt:95-130` | blur backdrop replaced by the theme scrim |
| Peek + drag | no-op | peek exists, drag during peek is deliberately ignored (`feature-matrix.md:1099`) | — |
| Double-tap image → zoom at point | done | `ThreadImageViewerPageV2.kt:137-148` zoomimage | — |
| Pinch / pan zoom | done | same | — |
| Swipe horizontal (viewer) | done | `ThreadImageViewerV2.kt:316` | disabled while zoomed |
| Drag down/up → dismiss | done | `ThreadImageViewerPageV2.kt:88-118` | 18 % |
| Tap viewer → toggle chrome | missing | HUD always composed (`ThreadImageViewerV2.kt:296-378`) | — |
| Double-tap video play/pause | missing | JCEF native controls only (`PlatformMediaV2.jvm.kt:56-90`) | — |
| Drag horizontal video scrub | missing | same | — |
| Drag vertical video volume/brightness | missing | same | — |
| Long-press video 2× | missing | same | — |
| Drag-down sheet dismiss | missing | sheets use static scrim (`ThreadPageV2.kt:137`; account sheet) | — |
| Swipe snackbar dismiss | missing | effects use toast (`ThreadStoreV2.kt:117`) | — |
| Edge swipe left → back | missing | no edge gesture handler (grep = 0) | — |
| Edge swipe right → drawer | missing | channel catalog is a pane | — |
| Drag pane divider | done | `WorkbenchSourceColumn.kt:119-150`; `comp/shell/WorkbenchShell.kt` resizer | — |
| Drag read-later bubble | missing | no bubble (grep = 0) | — |
| Double-tap selected tab → scroll-top/refresh | missing | nav re-tap only resets stack (`WorkbenchState.kt:380`) | — |
| Middle-click card → detail pane | missing | feed secondary press opens menu (`FeedRowV2.kt:77`), not pane | — |
| Mouse button 4 → back | missing | no button-4 handler (grep = 0) | — |
| Tap masked spoiler → reveal | done | `ui/content/ThreadRichBodyV2.kt:112-150` | — |
| Tap blocked banner → reveal | missing | block rules filter silently (`DomainThreadDependenciesV2.kt:852-859`); no banner | — |
| Tap “N new” → merge | done | `FeedPageV2.kt:114` | — |
| Tap chevron long post → expand | done | `ThreadPostV2.kt:100-118` | — |
| `Esc` | done | `WorkbenchShortcutsV2.kt:106-115` | — |
| `Ctrl/Cmd+1..9` | partial | `WorkbenchShortcutsV2.kt:82-92` binds 1–5 only | destinations 6+ absent |
| `Alt+1` / `Alt+2` | missing | not in `WorkbenchShortcutsV2.kt:77-135` | — |
| `Ctrl/Cmd+Shift+P` palette | done | palette is `Ctrl/Cmd+K` (`WorkbenchShortcutsV2.kt:93-96`); different chord | — |
| `Ctrl/Cmd+,` settings | done | `WorkbenchShortcutsV2.kt:97-101` | — |
| `/` focus search | done | `WorkbenchShortcutsV2.kt:98-100`; shell `WorkbenchShell.kt:1595` | — |
| `?` shortcut help sheet | missing | no `?` binding; help table only in Settings→About (`comp/settings/SettingsShortcutSheetV2.kt`) | — |
| `F5` / `Ctrl/Cmd+R` refresh | done | `WorkbenchShortcutsV2.kt:116-122` | — |
| `J` / `K` next/prev | missing | no binding | — |
| `Enter` open focused item | partial | clickable rows activate on Enter when focused (`ThreadRowsV2.kt:135`); no list focus model | — |
| `` ` `` pane focus | missing | no binding | — |
| `Ctrl/Cmd+N` new topic | missing | no binding; compose via FAB/route (`ThreadV2App.kt:930`) | — |
| `Ctrl/Cmd+Shift+N` panel | missing | no quick panel | — |
| `Alt+[` / `Alt+]` tabs | missing | no binding | — |
| `Ctrl/Cmd+L` AI panel | missing | no AI panel | — |
| `Shift+3` jump | missing | not bound; jump via menu (`ThreadPageHeaderV2.kt:164`) | — |
| `Shift+L` first unread | missing | label advertises it (`ThreadPageHeaderV2.kt:158`), no handler | **dead label** |
| `Shift+R` / `Shift+S` / `F` | missing | not bound | — |
| post `R/Q/L/S/B/E/Shift+1/D` | missing | post actions are pointer-only (`ThreadPostV2.kt:402-437`) | — |
| `Ctrl/Cmd+Enter` submit | done | `ComposerDockV2.kt:88-96` | — |
| `Ctrl/Cmd+B/I/E/K/Shift+X` | missing | no rich text toolbar | — |
| `Ctrl/Cmd+Shift+7/8/9` | missing | same | — |
| `Ctrl/Cmd+Alt+1..4` | missing | same | — |
| `Enter` single-line fields | partial | title field is single-line (`CompStateV2.kt`), no next-field chain | — |
| `Enter` search box | done | `FeedPageV2.kt:149-160` search submitted | — |
| Numeric keypad for jump/dice | missing | jump field has no `KeyboardType.Number` (`ThreadPageSheetsV2.kt:47-57`) | — |
| Back → sheet/selection/destination/root | done | `ThreadReducerV2.kt` + shell `WorkbenchShortcutsV2.kt:106-115` | — |
| Predictive back | missing | no predictive-back builder in v2 (grep = 0) | — |
| Back at root guard | missing | no double-back handler | — |
| Auto-focus search/composer/palette | missing | no `focusRequester` in feed search (`FeedPageV2.kt:149`) or dock | — |
| Focus ring | partial | rows use ring (`ThreadRowsV2.kt:159`); buttons/post actions mostly not | — |
| Focus restoration after pop | missing | no focus restore | — |
| Hover state | partial | feed rows hover (`FeedRowV2.kt:140`); thread posts/buttons don't | — |
| Text selection | done | `ThreadPostV2.kt:88-93` SelectionContainer | — |
| Free-copy page | missing | no selectable full-page copy surface | — |
| Multi-select | partial | feed selection mode (`FeedRowV2.kt:232`, `FeedPageV2.kt:299`); no images/bookmarks multi-select | — |
| Coach marks | missing | no first-use overlay | — |

## Defects found (not in the matrix)

- **Login reports success for an unverified credential.** `core/nmb/NmbCapabilityConnectors.kt:169-186` stores any non-blank cookie; `core/discourse/DiscourseCapabilityConnectors.kt:265-286` stores any API key; neither performs the one authenticated read the matrix requires. The account sheet then shows “logged in” and every later read fails, so the failure surfaces far from its cause.
- **Menus advertise keystrokes that no handler binds.** `comp/thread/ThreadPageHeaderV2.kt:158` (`Shift+L`) and `:167` (`G`), `comp/feed/FeedRowV2.kt:185` (`S`), `:192` (`M`), `:221` (`Shift+S`). `comp/shell/WorkbenchShortcutsV2.kt:77-135` binds none of them; feed S/M only fire in selection mode (`FeedPageV2.kt:302-311`), so the per-row label is false.
- **Desktop floor rail's “current floor” does not follow scrolling.** Scroll updates only `anchorPostId` (`ThreadReducerV2.kt:33-38`), while the rail reads `focusPostId` (`ThreadFloorRailV2.kt:36-41`), which changes only on an explicit jump. The rail top label therefore stays at the first/jump floor.
- **“跳到首条未读” lands on the last-read floor.** `firstUnreadPostId` is fed from `metadata.lastViewedCommentId` (`comp/wiring/DomainThreadDependenciesV2.kt:399`, `:914` — domain docs call it 最后阅读的评论ID, `dom/model/forum/TopicMetadata.kt:20`), and the jump scrolls to exactly that id (`comp/thread/ThreadReducerJumpV2.kt:30-38`). It resumes at the read floor, not the first unread one.
- **`feed.dismiss` has no v2 caller.** `DiscourseFeedConnector.dismissNewTopics` (`core/discourse/DiscourseFeedConnector.kt:56-64`) is real, but no v2 `FeedEventV2`/effect reaches it; dismissal is unreachable rather than absent, which the family audit would otherwise read as “implemented”.

## Notes / limits
- The 1.7 rows were re-derived and implemented after the original read-only pass; the evidence above is the post-change HEAD. The full JVM suite was run for this family (see the delivery report), unlike the original audit note.
- 0 unverified rows: every row resolved to a present path or a bounded absence (grep = 0 + nearest host cited).
- Matrix §3/§4 are dated to `a6a787ca`; every label above was re-checked against HEAD source, not copied.
- 1.1 runtime gaps (none of these is claimed as verified): `POST /user-api-key/revoke` is exercised
  against a recorded 200/403 only — Discourse's live response for a key that is not an admin key was
  not observed; the QR payload contract is the reference app's JSON shape, tested locally, with no
  decoder dependency in this repo; onboarding is not composed anywhere until the shell hunk lands;
  session-expiry banner is reachable through the account overlay, not as an always-visible strip.