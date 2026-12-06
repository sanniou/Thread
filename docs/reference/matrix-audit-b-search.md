# Matrix audit B — family 1.8 (Search) after module completion

Scope: capability rows 29–44 of `docs/reference/matrix-audit-b.md` (family **1.8**, 16 rows).
This file is the module-completion update for 1.8 only; the shared `matrix-audit-b.md` is
being edited concurrently by another agent and is intentionally **not** touched here.

Rule (unchanged from the parent audit): `done` = real production path **and** a v2 affordance
with a real effect; `partial` = real core path but the v2 affordance is missing/narrower, or only
the legacy shell reaches it; `missing` = no production implementation; `non-goal` = proven absent
in all three reference clients, deliberately not built.

Baseline for this update: parent audit at `41799fff` recorded 1.8 as **done 2 / partial 7 /
missing 7**.

## 1.8 after module completion

| Family | Rows | done | partial | missing | non-goal | unverified |
|---|---|---|---|---|---|---|
| 1.8 Search | 16 | 16 | 0 | 0 | 0 | 0 |

Delta vs. baseline: `search.local`, `search.remote`, `search.inChannel`, `search.tabs`,
`search.history`, `search.users`, `search.tags` partial → **done**;
`search.sort`, `search.highlight`, `search.media`, `search.jumpToFloor`, `search.semantic`,
`search.advanced`, `search.mentionValidate` missing → **done**.
`search.suggest` and `search.empty` were `done` at baseline and are re-verified below.

No row in 1.8 is `partial` or `missing` any more, and nothing is left `unverified`.

## The blocking defect: Tieba and NMB contributed zero rows

`DomainSearchDependenciesV2.searchSource` used to reach Tieba/NMB only through the grouped
`ForumSearchConnector.search(ForumSearchRequest)`, whose default fails
(`core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/source/ConnectorRegistry.kt:59`).
Both sources advertise `supportsSearch = true` but implement only the per-type pager methods, so
every Tieba/NMB query landed in the `Unsupported` issue list with an empty result set.

Fixed by giving each source a **real** `Source.getSearchPage` (plus a rich
`ForumSearchConnector.searchPage(query, SearchSpec, PageRequest)` that carries
users/channels/tags), and by routing through a declared paging profile. The decision per source:

### Tieba — remote paging, real endpoint

`GET mo/q/search/thread` via `AppHybridTiebaApi.searchThread`
(`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/tieba/remote/AppHybridTiebaApi.kt`),
`pn` one-based, `rn` = page size, `st` = sort, `tt` = 1 (topics) / 2 (topics+replies), `word` = term.
Implementation: `core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/tieba/TiebaSearchAdapter.kt`,
wired at `TiebaSource.kt:141` (`getSearchPage`) and `TiebaSearchConnector.kt:62` (`searchPage`).

Two rules make it honest rather than optimistic:

- `data.has_more == 1` is the **only** continuation signal. A full page is never treated as
  "more" (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/tieba/TiebaSearchAdapter.kt:68`), unlike the legacy `TiebaSearchPagingSource` which sets
  `nextKey = if (data.isEmpty()) null else page + 1`.
- `searchUser` / `searchForum` are single-page endpoints, so they are attached to page one only
  and never refetched on a continuation (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/tieba/TiebaSearchAdapter.kt:70-76`).

Paging profile added: `PagingProfileRegistry` `tieba`/`search` = numbered, `pageSize = 20`,
`pageBase = 1`, jump `PAGE`/`EXACT`
(`core-data/src/commonMain/kotlin/ai/saniou/thread/data/paging/PagingProfileRegistry.kt`).

### NMB — local cache search, because no remote API exists

NMB's `searchTopics`/`searchComments` are a **local SQLite `LIKE` over cached rows**
(`core-data/src/commonMain/sqldelight/ai/saniou/thread/db/table/forum/Topic.sq:197-205`,
`core-data/src/commonMain/sqldelight/ai/saniou/thread/db/table/forum/Comment.sq:182-192`). There is no NMB search endpoint: `NmbXdApi` exposes only
`getForumList`/`showf`/`timeline`/`thread`/`po`/`ref`/`feed`, and the reference client `lightdao`
ships no NMB search either — its only "search" is a Google Custom Search call to
`https://www.googleapis.com/customsearch/v1` (`lightdao/lib/utils/google_cse_api.dart:100-135`),
i.e. third-party web search, not an A岛 server capability.

So NMB is declared `SearchCapabilities(remote = false, local = true)` and its paging profile is a
**local** numbered page over the cache (`nmb`/`search`, `pageSize = 20`, `pageBase = 1`).
`NmbSearchAdapter` pages with the real `countSearchTopics`/`countSearchComments` totals, so the
continuation is a true "there are more cached hits" and not a full-page guess
(`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/nmb/NmbSearchAdapter.kt`). Every NMB row is labelled **本地缓存** in the UI
(`SearchResultRowsV2.kt` `isLocal` badge) and the scope chip reads `A岛·本地`
(`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/search/SearchControlsV2.kt:123`). Local LIKE hits are never presented as server results.

## Rows

| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| `search.local` | Local/offline search | done | `search.local` is a first-class mode of the port (`SearchRequestV2.mode`, `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/search/SearchDependenciesV2.kt:36-44`). Two real paths in `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/wiring/SearchLocalSource.kt`: a cache-only source pages its own adapter (`pageOwnCache` → `SearchSourceRouter.localPage`, real total + cursor), everything else reads the shared cache through `GlobalSearchRepository` (`pageSharedCache`, `GlobalSearchRepositoryImpl` FTS/LIKE). Type filters come from the tab (`SearchTabV2.localTypes()`), and a scoped local search filters by source so selecting 贴吧 cannot show A岛 rows. Availability is probed, not assumed (`SearchDependenciesV2.hasLocalSearch()` → `SearchEventV2.LocalSearchAvailable`), so `本地缓存` only appears when a cache is actually wired. | — |
| `search.remote` | Remote full-text | done | Discourse `GET /search.json` (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/DiscourseSource.kt:338-380`); Tieba `GET mo/q/search/thread` with real `pn`/`rn`/`st`/`tt` (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/tieba/TiebaSearchAdapter.kt:47-78`); NMB has no remote endpoint and says so (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/wiring/SearchSourceRouter.kt:48-53` fails "只有本地缓存，没有远端搜索"). The zero-row defect is closed and pinned by `TiebaSearchAdapterTest` (9 tests) and `NmbSearchAdapterTest` (7 tests), including `cachedHitsAreReturnedInsteadOfZeroRows` and `cachedTopicsAreFoundInsteadOfZeroRows`. | — |
| `search.inChannel` | In-forum search | done | `ForumSearchConnector.searchChannelPage` (default fails, `core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/source/ConnectorRegistry.kt:146`), Tieba impl over `MiniTiebaApi.searchPost` with server totals (`TiebaSearchAdapter.searchChannelPage`), v2 caller `ChannelDependenciesV2.searchChannel` (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/channels/ChannelDependenciesV2.kt:32`) → `DomainChannelDependenciesV2` (search paging profile + `scope=in-channel` fingerprint) → `ChannelSearchBarV2`/`ChannelSearchPaneV2` (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/channels/ChannelSearchPaneV2.kt`), state/reducer in `ChannelSearchReducerV2.kt`, store job in `ChannelStoreV2`. The bar only renders when the source declares `inChannelSearch`, so no reader meets a box that would fail. Tests: 6 in `ChannelReducerV2Test`, 3 in `DomainChannelDependenciesV2Test`, 3 in `ChannelPageV2SmokeTest`. | — |
| `search.tabs` | Result type tabs | done | Paging is per tab: `SearchStateV2.tabTokens`/`tabsWithMore` with `currentTokens`/`currentHasMore` resolved per tab (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/search/SearchStateV2.kt:230-347`); the All tab keeps the merged fan-out cursor in `sourceTokens` while 主题/回复/用户/标签 each keep their own. `SearchReducerV2.onSelectTab` resumes that tab's cursor and only issues a load when the tab has neither rows nor a cursor. A tab's tab-type also drives the wire filter (`SearchTabV2.typeFilterOf()`). Tests: `eachTabKeepsItsOwnCursorAndReloadingATabResumesIt`, `aTabWithoutRowsOrCursorLoadsOnSelectionAndOneWithRowsDoesNot`, `tabSelectsTheWireTypeFilterForPagedSources`. | — |
| `search.sort` | Result sort | done | `SearchSort{Relevance,Latest,Oldest,Likes,Views}` in `core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/model/search/SearchSpec.kt`; only sorts a source declares are offered (`SearchCapabilities.sorts` → `SearchStateV2.availableSorts`, hidden when ≤1). Real parameters: Tieba `st` 2/1/0 (`TiebaSearchAdapter.tiebaSortCode`, `Likes`/`Views` throw instead of sending a fake value), Discourse `order:latest|likes|views` as a query token (`DiscourseSource.discourseOrderToken`, `Oldest` throws). The sort is part of the paging fingerprint, so a token from "相关度第 2 页" cannot be replayed as "最新第 2 页". Tests: `sortAndTypeMapToWireValues`, `unsupportedSortFailsInsteadOfSendingAFakeParameter`, `sortAndFiltersBecomeQueryTokensInTheReferenceOrder`, `choosingASortTheSourceDeclaresRestartsTheSearchWithIt`, `choosingASortNoSourceDeclaresIsRefusedWithABanner`. | — |
| `search.suggest` | Keyword suggestions | done (re-verified) | `DomainSearchDependenciesV2.suggest` fans out to sources declaring `supportsSearchSuggestions`, dedupes, caps at `SUGGESTION_LIMIT = 8`; `SearchStoreV2` debounces at `SUGGEST_DEBOUNCE_MS = 250L` and drops stale keystrokes; rows render in `SearchSuggestionsV2` (testTag `v2-search-suggestions`) and accept via `searchKeyV2`. | 250 ms vs the matrix's 500 ms — deliberate, unchanged from baseline. |
| `search.history` | Search history | done | Local store for **every** source: `SearchHistoryStoreV2` (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/wiring/SearchHistoryStoreV2.kt`, `LIMIT = 12`, `MAX_TERM_LENGTH = 120`, keyed `v2.search.history.<scope>`, mutex-guarded) merged with whatever the server also reports (`recent()` = local first, then remote, distinct, capped at 12). Per-row delete: 「删除」 on each idle recent row → `SearchEventV2.RemoveRecent` → `SearchEffectV2.RemoveRecent` → store `remove` (optimistic, `ClearRecentFailed` on failure); 清除 still clears local then fans out to servers. Tests: `historyRecordsAndDeletesOneTermPerScope`, `recentsMergeLocalHistoryWithTheServerList`. | — |
| `search.highlight` | Keyword highlighting | done | Implemented **in the existing v2 markup pipeline**, not a second renderer: `BodyHtmlV2` recognises `<span class="search-highlight">` (Discourse's real snippet markup) into `highlights`, `BodyBuilderV2.build(highlightStyle, highlightTerms)` paints those ranges and additionally marks plain-text term matches, `BodyMarkupV2.parse` and `ThreadRichBodyV2` thread the style through (`core-ui/src/commonMain/kotlin/ai/saniou/coreui/v2/content/`). Search rows pass `searchHighlightStyleV2()` (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/search/SearchResultRowsV2.kt:267`) plus `highlightTermsV2()` derived from the submitted query; a reply hit renders the marked-up snippet as its row title via `ThreadListRow(titleContent = …)`. Tests: 4 in `BodyMarkupV2Test` (`serverSearchHighlightSpansBecomeRangesOnlyWhenPaintIsRequested`, `plainTextPayloadsMarkTheQueryTermsInstead`, `oneCharacterTermsAreNotHighlighted`, `markupFromTheServerStillWinsOverTermMatching`) and `aServerHighlightedSnippetRendersAsTheRowTitleWithoutLiteralTags`. | — |
| `search.media` | Media in results | done | `SearchMediaV2(url, thumbnailUrl, isVideo)` on both row types; `SearchResultMapper` maps `Topic.images`/`Comment.images` with `MEDIA_LIMIT = 3` and detects video by extension; `SearchMediaStripV2` (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/search/SearchResultRowsV2.kt:347`) renders up to 3 × 40 dp `ThreadImageThumbV2` thumbs, or one 视频 badge when any item is a video, plus `+N`. The payload is real: Tieba's search `media[]` used to be dropped entirely and is now mapped (`TiebaSearchConnector.MediaInfo.toSearchImage`, `small_pic`/`water_pic` as thumbnails, `vsrc`/`vpic` as video). Tests: `searchRowsKeepTheirMediaAndUserEnrichment`, `aVideoMediaBecomesAThumbnailWithAVideoExtension`. | — |
| `search.users` | User search | done | Tieba users come through the token path as a page-one side payload (`searchUser` → `Author(intro, level?)`), enriched where the source reports it: `Author.intro`/`level` (`core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/model/forum/Author.kt`), Tieba `intro` mapped, `SearchUserV2.intro/level/avatarUrl` rendered by `UserRowV2` (`Lv.$level`, 60-char intro, avatar via `ThreadImageV2`). Discourse users come from the grouped payload. Level stays `null` where the payload has none rather than being invented. Tests: `searchRowsKeepTheirMediaAndUserEnrichment`, `allSourceSearchAggregatesDedupesAndMapsHits`. | — |
| `search.jumpToFloor` | Jump by post number | done | `SearchControlsReducerV2.jumpOfferFor` offers 「跳转到 No.x」 only for `^[1-9]\d*$` and only when a scope source declares a usable jump (`canJump` ← `PagingProfileRegistry.jumpCapability(TOPIC)`); the chip is `SearchControlsV2.kt:163`. Accepting it emits `OpenFloor`, which `ThreadV2App`'s `wiredSearch` maps to `WorkbenchRoutes.thread(sourceId, topicId, floor = floor)`, i.e. the existing `JumpRequest`/`ThreadPage` path, so the source's declared `JumpCapability` is honoured (Tieba `NEAREST_PAGE`, Discourse `EXACT`, NMB `PAGE`). Thread-scoped offers open the thread id directly. Tests: `aNumericQueryOffersAJumpOnlyForASourceThatDeclaresIt`, `aNonNumericOrZeroQueryNeverOffersAJump`, `activatingAPageScopedJumpOpensThatThreadId`, `activatingAThreadScopedJumpAsksForThatFloor`, `aNumericQueryOffersTheJumpChipAndActivatingItNavigates`. | — |
| `search.tags` | Tag search / autocomplete | done | `searchTags` is wired end to end: `ForumSearchConnector.searchTags(query, limit, categoryId)` → `DiscourseSource.searchTags` → `DiscourseApi.searchTags` (`tags/filter/search` with `q`, `limit`, `categoryId`), consumed by `SearchDependenciesV2.suggestTags` → `SearchEffectV2.LoadTagSuggestions` → `SearchStoreV2` (debounced) → `SearchFiltersSheetV2` tag field with `TagSuggestionsLoaded`. Category scope is real: the slug is only forwarded when it is a numeric id, so a word slug is never sent as a bogus `categoryId`. Tag rows/chips still re-search on tap (`activate` → `searchFor(tab = All)`). Tests: `tagAutocompleteSendsTheRealParameters` (asserts `categoryId=12`), `tagSuggestionsAreScopedOnlyWhenTheCategoryIsANumericId`, `tagSuggestionsOnlyQueryTagAutocompleteSources`, `tagSuggestionsAreDedupedAndCapped`, `typingATagAsksTheScopedAutocompleteAndClearingItStops`, `clickingATagStartsARealTagSearch`. | — |
| `search.semantic` | AI semantic search | done | Resolves to the real `discourse-ai` endpoint, gated on a **real capability probe**: `GET discourse-ai/embeddings/semantic-search?q=` (`DiscourseApi.semanticSearch`), used by `DiscourseSource.searchPageV2` for `SearchMode.Semantic` with the same `DiscourseGroupedSearchResponse` parsing as `/search.json` (reference `CFluxDo/lib/services/discourse/_search.dart:27-36`). Semantic is single-page, so a continuation fails honestly ("语义搜索不支持翻页"). Presence is established by `probeSemanticSearch()` — one real request, cached, `HttpStatusException` 403/404/422 treated as "absent" — and only a `true` answer flips `SearchSourceV2.supportsSemantic`, so the toggle **cannot appear** when the plugin is missing (`SearchStoreV2.probeSemantic`, `SearchStateV2.availableModes`). Tests: `semanticSearchHitsThePluginEndpointWithTheSameQuery`, `semanticSearchRefusesToPage`, `semanticProbeReportsAbsenceOn404InsteadOfFailing`, `semanticProbeReportsPresenceOnSuccess`, `semanticProbeIsOnlyAskedWhenTheSourceDeclaresIt`, `sourcesOnlyExposeSearchableCatalogEntries`. | — |
| `search.advanced` | Advanced filter panel | done | `SearchFiltersSheetV2` (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/search/SearchFiltersSheetV2.kt`) is a real panel that draws **only** the axes the scope declares (`supportsAuthorFilter`/`supportsCategoryFilter`/`supportsTagFilter`/`supportsDateRange`/`supportsTitleOnly` ← `SearchCapabilities`), commits on 应用 (no request per keystroke), and clears in one step. Wire form: Discourse query grammar `in:title`, `@user`, `#parent:child`/`#slug`, `tags:x`, `status:y`, `after:`/`before:` in the reference order (`SearchFilters.discourseTokens`, reference `CFluxDo/lib/models/search_filter.dart:145-190`); Tieba gets `fname` for a channel scope plus `sm`/`tt`/`rn`. A filter set for one source and then applied to a source that never declared it fails loudly ("来源 'X' 不支持筛选：作者") instead of returning unfiltered rows (`SearchSourceRouter.axesMissingFrom`). Tests: `sortAndFiltersBecomeQueryTokensInTheReferenceOrder`, `advancedFiltersAreSentWithTheRequestAndClearingResetsThem`, `aFilterTheSourceNeverDeclaredIsReportedInsteadOfSilentlyDropped`, `aFilterTheSourceDoesDeclareIsSent`, `theSortAndFilterControlsOnlyShowWhatTheSourceDeclares`. | — |
| `search.mentionValidate` | Mention validation | done | Wired into the composer **pre-send** path: `ComposeStoreV2.submit` calls `ComposeDependenciesV2.validateMentions(sourceId, body)` before `submitWithProgress`; `DomainComposeDependenciesV2.validateMentions` gates on `capabilities.search.mentionValidation`, extracts `@name` (`MENTION_PATTERN`, cap 20) and calls `ForumSearchConnector.checkMentions` → `DiscourseSource.checkMentions` → `DiscourseApi.checkMentions` (`composer/mentions`, `names[]`). An invalid handle blocks the send with `MentionsRejected` (rolls back submitting state, names the handles, nothing is sent); a transport failure reports "@提及校验失败" instead of posting unvalidated; a source that does not declare the capability posts without a gate (honest, not silently "validated"). Tests: `anUnknownMentionBlocksTheSubmitBeforeAnythingIsSent`, `aSourceWithoutMentionValidationPostsWithoutAGate`, `aFailedMentionCheckReportsTheFailureInsteadOfPostingUnvalidated`, `mentionValidationSendsNamesAndMapsTheAnswer`, `mentionValidationIsOnlyAskedOfASourceThatDeclaresIt`, `aDeclaredMentionCapabilityWithoutAConnectorFailsInsteadOfPretending`. | — |
| `search.empty` | Named empty state | done (re-verified) | `SearchStateV2.emptyReason()` maps to a named `ThreadEmptyReasonV2`, and the pane names the actual situation rather than one generic message: failed sources (with 重试), unsupported sources, no results, no sources, and — new — a cache-only scope ("本地缓存里没有匹配" / "该来源只检索已缓存的帖子；先浏览相关板块再搜索。", `SearchPageV2.kt:258-276`). | — |

## Tests added for 1.8

Contract / adapter (MockEngine, path + query asserted):

- `core-data/src/jvmTest/kotlin/ai/saniou/thread/data/source/tieba/TiebaSearchAdapterTest.kt` — 9 tests:
  `firstPageRequestsTheRealSearchEndpointWithDeclaredParams` (`/mo/q/search/thread`, `pn=1`, `rn=20`,
  `st=2`, `tt=1`), `secondPageUsesTheTokenAndDoesNotRefetchSinglePageEndpoints`,
  `cachedHitsAreReturnedInsteadOfZeroRows`, `sortAndTypeMapToWireValues`,
  `unsupportedSortFailsInsteadOfSendingAFakeParameter`,
  `inForumSearchSendsTheForumNameAndUsesServerTotals`, `tokenFromADifferentQueryIsRejected`,
  `searchRowsKeepTheirMediaAndUserEnrichment`, `aVideoMediaBecomesAThumbnailWithAVideoExtension`.
- `core-data/src/jvmTest/kotlin/ai/saniou/thread/data/source/nmb/NmbSearchAdapterTest.kt` — 7 tests:
  `cachedTopicsAreFoundInsteadOfZeroRows`, `localPagingUsesTheRealCountNotAFullPageGuess`,
  `aFullLastPageStillReportsNoContinuation`, `cachedCommentsAreSearchableThroughThePostFilter`,
  `topicAndCommentCursorsAreNotInterchangeable`, `userAndTagFiltersAreRejectedHonestly`,
  `localSearchIsDeclaredAndRemoteIsNot`.
- `core-data/src/jvmTest/kotlin/ai/saniou/thread/data/source/discourse/DiscourseSearchContractTest.kt` — 10 tests:
  `searchSendsQPageAndTypeFilter`, `sortAndFiltersBecomeQueryTokensInTheReferenceOrder`,
  `relevanceSendsNoOrderToken`, `secondPageSendsTheNativePageNumber`,
  `semanticSearchHitsThePluginEndpointWithTheSameQuery`, `semanticSearchRefusesToPage`,
  `semanticProbeReportsAbsenceOn404InsteadOfFailing`, `semanticProbeReportsPresenceOnSuccess`,
  `tagAutocompleteSendsTheRealParameters`, `mentionValidationSendsNamesAndMapsTheAnswer`.
- `core-data/src/jvmTest/kotlin/ai/saniou/thread/data/paging/PagingProfileRegistryTest.kt` — added
  `tiebaSearchIsOneBasedNumberedWithPageJump`, `nmbSearchIsTheLocalCacheAndStillPages`.
- `core-ui/src/jvmTest/kotlin/ai/saniou/coreui/v2/content/BodyMarkupV2Test.kt` — 4 highlight tests
  (listed under `search.highlight`).

Wiring / reducer / UI:

- `composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/wiring/DomainSearchDependenciesV2Test.kt` — 25 tests,
  including the required regression `cachedHitsAreReturnedInsteadOfZeroRows` equivalents on the wiring
  side: `aCacheOnlySourcePagesItsOwnAdapterInsteadOfTheSharedCache`,
  `aScopedLocalSearchNeverShowsAnotherSourcesCachedRows`,
  `anAggregateRemoteSearchSkipsLocalOnlySourcesWithoutAnIssue`,
  `aFilterTheSourceNeverDeclaredIsReportedInsteadOfSilentlyDropped`,
  `richSearchPageCarriesItsTokenIntoTheNextRequest`, `localOnlySourceRefusesRemoteModeInsteadOfReturningNothing`.
- `composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/search/SearchReducerV2Test.kt` — per-tab cursors, sort,
  filters, jump offers, tag autocomplete (names listed per row above).
- `composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/search/SearchStoreV2Test.kt` —
  `localCacheCapabilityComesFromTheWiringNotFromASource`, `aWiringWithoutACacheNeverOffersLocalMode`,
  plus the existing debounce/stale-page tests migrated to `SearchRequestV2`.
- `composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/search/SearchPageV2SmokeTest.kt` — jump chip,
  declared-only controls, 本地 chip label, server-highlighted snippet.
- `composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/channels/ChannelPageV2SmokeTest.kt` — 3 in-forum
  search UI tests.
- `composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/compose/ComposeStoreV2Test.kt` — 3 mention-gate tests.

The required "zero rows" regression is `TiebaSearchAdapterTest.cachedHitsAreReturnedInsteadOfZeroRows`
and `NmbSearchAdapterTest.cachedTopicsAreFoundInsteadOfZeroRows` — both fail if the adapter returns an
empty page for a query the fixture proves has hits.

## Verification

`flock /tmp/thread-gradle.lock env JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew jvmTest --console=plain`
→ BUILD SUCCESSFUL, 516 result XMLs, **3861 tests, 0 failures, 0 errors, 0 skipped**
(counts include a concurrently-landing `v2/shell` change by another agent; the 1.8 work itself
accounts for 1984 composeApp / 703 core-data / 212 core-ui tests before that landing):

| module | tests |
|---|---|
| composeApp | 1988 |
| core-data | 703 |
| core-domain | 264 |
| core-network | 55 |
| core-ui | 212 |
| feature-feed | 35 |
| feature-forum | 513 |
| feature-reader | 91 |

`./gradlew :composeApp:run --args="--smoke-check" --console=plain` → BUILD SUCCESSFUL,
prints `Thread Desktop offline startup probe passed: discourse, nmb, tieba`.

## File-size compliance

Every file this module touched is under the 450-line limit. Largest search files:
`SearchReducerV2.kt` 446, `SearchPageV2.kt` 432, `SearchStateV2.kt` 410, `SearchResultRowsV2.kt` 398,
`SearchControlsV2.kt` 371, `DomainSearchDependenciesV2.kt` 307 (split from 404 into
`SearchSourceRouter.kt` 198 + `SearchLocalSource.kt` 142 + `SearchHitMergeV2.kt` 80),
`SearchResultMapper.kt` 291, `SearchStoreV2.kt` 237, `TiebaSearchAdapter.kt` 226,
`ChannelSearchPaneV2.kt` 188, `NmbSearchAdapter.kt` 129.

Pre-existing files over budget that this module only appended a search bar to:
`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/channels/ChannelPageV2.kt` (1078) and
`ChannelStateV2.kt`/`ChannelReducerV2.kt` (~500/455). The search pane itself was extracted to
`ChannelSearchPaneV2.kt` + `ChannelSearchReducerV2.kt` rather than grown inside them; splitting the
remaining channel files is out of 1.8 scope.

## Notes

- `search.local`'s shared-cache path offers no continuation, and says so: `GlobalSearchRepository`
  returns the newest N per type and has no cursor. Only a cache-only source (NMB) pages its own
  adapter with a real total. This is a deliberate asymmetry, not an oversight.
- NMB's row is `done` on the strength of *local cache search* being a real capability with a real
  pager, a real total, and an explicit 本地缓存 label — not on the strength of a remote endpoint,
  which does not exist in any reference client.
- `SearchMode.Semantic` never appears in the UI without a successful probe; there is no
  configuration flag or build constant that can turn it on.
