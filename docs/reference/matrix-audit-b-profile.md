# Matrix audit B — family 1.12 (Profile / badges / trust / invites) after module completion

Scope: capability rows of `docs/reference/matrix-audit-b.md:97-111` (family **1.12**, 15 rows).
This file is the module-completion update for 1.12 only; the shared `matrix-audit-b.md` is
being edited concurrently by another agent and is intentionally **not** touched here.

Rule (unchanged from the parent audit): `done` = real production path **and** a v2 affordance
with a real effect; `partial` = real core path but the v2 affordance is missing/narrower, or only
the legacy shell reaches it; `missing` = no production implementation; `non-goal` = proven absent
in all three reference clients, deliberately not built.

Baseline for this update: parent audit at `ae05c3fd` recorded 1.12 as **done 9 / partial 2 /
missing 4**.

## 1.12 after module completion

| Family | Rows | done | partial | missing | non-goal | unverified |
|---|---|---|---|---|---|---|
| 1.12 Profile | 15 | 13 | 0 | 0 | 2 | 0 |

Delta vs. baseline: `profile.follow` partial → **done** (real Discourse `PUT|DELETE /follow/{u}`
connector); `profile.activityExtra` partial → **done** (reactions / boosts / votes / solved
slices behind one `UserHistorySlice` contract); `profile.pending` missing → **done** (real
`GET posts/{u}/pending.json` + `DELETE review/{id}`); `profile.statsEdit` missing → **done**
(local display preference, the only kind any reference client has); `profile.trust` missing →
**non-goal** (no public route in any client); `profile.watch` missing → **non-goal** (no server
feature in any client).

## Per-row verdicts

| Row | Verdict | Evidence (production path) | What remains |
|---|---|---|---|
| `profile.view` | done | `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/wiring/DomainProfileDependenciesV2.kt:75-155` (full profile / relation-only fallback / unsupported); page `ProfilePageV2.kt:378-401`. NMB has neither connector → unsupported state. | NMB profile (source has no user system). |
| `profile.tabs` | done | `ProfileStateV2.kt:11-16` (摘要/主题/回复/动态), rendered `ProfilePageV2.kt:390-400`. | No followed-forums tab; secondary streams are `profile.activityExtra`. |
| `profile.edit` | done | Form + `ProfileDependenciesV2.updateProfile`; validation `wiring/DomainProfileWritesV2.kt:16-60`; adapter override `DomainProfileDependenciesV2.kt:416-427`; store `ProfileStoreV2.kt:377`. | Tieba only (needs `UserRelationConnector.updateProfile`); Discourse edit is not advertised. |
| `profile.avatar` | done | 更换头像 → `AttachmentPicker` → `uploadPortrait`, size/type checks `wiring/DomainProfileWritesV2.kt:62-95`; adapter `DomainProfileDependenciesV2.kt:429-434`. | No square crop (resize is server-side). |
| `profile.follow` | done | Discourse connector `core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/DiscourseUserRelationConnector.kt:30-66` → `DiscourseApi.kt:847-860` (`PUT /follow/{username}` / `DELETE /follow/{username}`), registered in `DiscourseSourceFactory.kt:111-115`; capability `DiscourseSource.kt:803`; adapter `DomainProfileDependenciesV2.kt:156-167`; button gated `ProfilePageV2.kt:597-598` on `canFollow = relationAvailable && canFollow != false && !currentUser` (`DomainProfileMappingV2.kt:63`). 404 from a site without the plugin surfaces as a banner, never a flipped button. | Per-user `can_follow` stays the second gate. |
| `profile.block` | done | Local `ContentBlockRepository.addUserRule` `DomainProfileDependenciesV2.kt:368-386`; menu `ProfilePageV2.kt:277-330`. | Local only, applies to thread rows. |
| `profile.copyId` | done | Menu → reducer banner → host clipboard `DomainProfileDependenciesV2.kt:410-411`. | — |
| `profile.badges` | done | Earned grid + catalog sheet `ProfilePageV2.kt:155-167,637-748`; adapter `DomainProfileDependenciesV2.kt:278-305`. | Discourse only. |
| `profile.trust` | **non-goal** | Displayed level + honest note `ProfilePageV2.kt:483-492` ("晋升条件只在站点管理设置中，公开 API 不提供"). No public route exists: `grep -rn "trust_level" CFluxDo/lib/services` → **0 hits**; the only reference implementation is `CFluxDo/lib/pages/trust_level_requirements_page.dart:55` which fetches a hard-coded external page `https://connect.linux.do/` and HTML-scrapes it (`:55-140`) — not a Discourse endpoint, so it cannot be reproduced honestly for arbitrary sites. TiebaLite: 0 hits for `trust`. NMB has no user system. | Deliberately not built: any panel would have to invent the requirements. |
| `profile.invites` | done | Real list/create/revoke sheet from Settings (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/settings/SettingsPageV2.kt:118-133`; `v2/invites/InvitesDependenciesV2.kt:16-31`). | Lives in Settings, not the profile. |
| `profile.pending` | done | `GET posts/{username}/pending.json` → `{pending_posts:[…]}` (`DiscourseApi.kt:896-901`), withdraw `DELETE review/{id}` with **404 = already gone = success** (`DiscourseApi.kt:906-911`, `DiscourseUserHistoryReader.kt:241-256`); mapper `DiscourseUserHistoryMappers.kt:132-144` (no reply-target floor number: the self-visible serializer does not carry one, so none is invented); owner-only capability `connector → v2` `DomainProfileDependenciesV2.kt:112-130,247-270`; section `ProfileExtrasSectionsV2.kt:48-160` rendered above the tabs for the owner (no menu entry, because the queue is a section of the page, not a dialog). | Self-only and unpaged (endpoint returns the whole queue); that is the endpoint's shape, not a shortcut. |
| `profile.followList` | done | Paged sheet `ProfilePageV2.kt:755-790`, `ProfileExtrasSheetsV2.kt:192`; adapter `DomainProfileDependenciesV2.kt:308-355`. | — |
| `profile.activityExtra` | done | One `UserHistorySlice` contract on `UserProfileConnector` (`core-domain/.../source/ConnectorRegistry.kt`), four real endpoints: reactions `GET discourse-reactions/posts/reactions.json?username=&before_reaction_user_id=` (cursor from last raw row), boosts `GET discourse-boosts/users/{u}/boosts-given.json?before_boost_id=` via `DiscourseBoostConnector`, votes `GET topics/voted-by/{u}.json?page=` (+ `more_topics_url`), solved `GET solution/by_user.json?username=&offset=`; reader `core-data/.../discourse/DiscourseUserHistoryReader.kt:57-256`; chips `ProfileStateV2.kt:418-425` rendered only for advertised slices `ProfileActivitySectionV2.kt:57-75`; adapter `DomainProfileDependenciesV2.kt:236-245` → `DomainProfileExtrasV2.kt:32-75`. The old `已解决` chip sent action type `15`; no reference client sends `15` — CFluxDo maps the `solved` tab to the endpoint (`CFluxDo/lib/pages/user_profile_page.dart:249-261,345-347`), which is what the new chip uses. Impossible-in-`user_actions` slices are documented: bookmarks moved to their own model (type `3` has no rows), `2/6/7/9/11` are private action types the server refuses for other users, so no chip is offered for them (`ProfileActionRowsV2.kt` KDoc). | Solved has no continuation signal at all, so it is a single page; a full page is not evidence of more. |
| `profile.watch` | **non-goal** | Only CFluxDo has 追觅: `CFluxDo/lib/pages/seeking_page.dart:23-25` documents it as a panel ported from a browser extension, and `CFluxDo/lib/providers/seeking_provider.dart:162` runs a client-side `Timer` that re-polls the same public endpoints — there is no server "watch user" feature or route (`grep -rn "watch" CFluxDo/lib/services` → 0 server routes). TiebaLite: 0 hits for `monitor|watchUser|追觅`. NMB: no user system at all (`docs/reference/lightdao-inventory.md:286` — login is an external browser page). | Deliberately not built: a local poller would duplicate the same public reads the app already makes and would claim a "subscription" that does not exist. |
| `profile.statsEdit` | done | `ProfileStatKeyV2` / `ProfileStatsPrefsV2` (`ProfileExtrasStateV2.kt`), reducer `ProfileExtrasReducerV2.kt`, sheet `ProfileExtrasSectionsV2.kt:218-300` (menu "统计项显示…", honest note "仅改变本机的显示；服务器不保存这项设置。"), persistence over `SettingsRepository` key `v2.profile.stats-prefs` (`wiring/DomainProfileExtrasV2.kt:120-160`); hero/summary grids filter by the preference (`ProfilePageV2.kt:437,853`). Reference precedent: CFluxDo `lib/models/profile_stats_config.dart` + `lib/providers/profile_stats_provider.dart:8` + `lib/pages/profile_stats_edit_page.dart` store the same kind of local config. | Local to this device by design — the UI says so; there is no server profile-stats endpoint in any reference client. |

## Tests that would have caught the old gaps

| Row | Test |
|---|---|
| `profile.follow` | `DiscourseProfileExtrasContractTest.followPutsTheUsernameInThePathAndReportsTheServerMessage`, `.unfollowDeletesTheSameRoute`, `.aSiteWithoutTheFollowRouteFailsLoudlyInsteadOfPretending`; `DomainProfileExtrasDependenciesV2Test.discourseFollowIsOfferedOnlyOnceTheRelationConnectorIsRegistered` |
| `profile.activityExtra` | `DiscourseProfileExtrasContractTest.reactionsReadTheCursorQueryAndExposeTheReactionValue`, `.aFullReactionPageCarriesTheLastRawRowAsTheNextCursor`, `.theReactionCursorIsSentOnTheSecondPage`, `.votesReadTheNumberedPageAndStopWhenTheServerSaysSo`, `.votesMintATokenOnlyWhenMoreTopicsUrlIsPresent`, `.solvedReadsTheOffsetAndNeverClaimsAnotherPage`, `.givenBoostsUseTheirOwnSurfaceSoTheirTokenCannotBeReplayed`; `ProfileExtrasReducerTest.onlySlicesTheSourceCanServeBecomeChips`, `.selectingAReactionChipReadsTheReactionSliceNotAnActionFilter`, `.aLateReactionPageCannotLandOnTheSolvedChip`; `ProfileExtrasAffordanceSmokeTest.theOwnerSeesTheQueueAndOnlyTheChipsTheSourceCanServe` |
| `profile.pending` | `DiscoursePendingPostContractTest.pendingReadsTheOwnersQueueAndKeepsANewTopicWithoutATopicId`, `.withdrawingAQueuedPostDeletesItsReviewableId`, `.a404OnWithdrawMeansItWasAlreadyGoneSoTheRowMayDisappear`, `.a500OnWithdrawIsAFailureSoTheRowStays`; `ProfileExtrasReducerTest.withdrawingARowKeepsItUntilTheServerConfirms`, `.aConfirmedWithdrawRemovesExactlyThatRow`, `.aFailedWithdrawKeepsTheRowAndReportsWhy`; `ProfileExtrasAffordanceSmokeTest.anotherUsersProfileHasNoQueueSurface` |
| `profile.statsEdit` | `ProfileExtrasReducerTest.togglingAStatOnlyAffectsItsOwnGroup`, `.savingAChangedPreferenceWritesItAndKeepsTheSheetOpenUntilItLands`, `.hiddenStatsAreDroppedFromTheCardWithoutInventingZeros`, `.storedNamesDecodeInDeclarationOrderAndUnknownNamesAreDropped`, `.anEmptyStoredGroupStaysEmptyInsteadOfFallingBackToDefaults`; `DomainProfileExtrasDependenciesV2Test.statPreferencesRoundTripThroughLocalSettings`; `ProfileExtrasAffordanceSmokeTest.theStatsEditorOpensFromTheMenuAndWritesTheLocalPreference` |
| `profile.trust` / `profile.watch` (non-goals) | `ProfileExtrasAffordanceSmokeTest.theTrustNoteStaysAndNoRequirementsOrWatchSurfaceExists` asserts the level + honest note stay and that no "信任等级要求" / "监控用户" / "追觅" surface appears; the absence proof is the greps above. |

## Deliberately not done

- No trust-levels panel. Any such page would either hard-code another site's rules (CFluxDo
  scrapes `connect.linux.do`) or invent them.
- No watch/monitor-user feature. CFluxDo's 追觅 is a client-side poller over existing public
  endpoints; shipping it would claim a subscription the server does not have.
- No per-filter counts on the activity chips: `/user_actions.json` reports no per-filter totals.
- No paging on the moderation queue: the endpoint returns the whole queue and has no page
  parameter.

## Verification

Serial, under the shared Gradle lock (`flock /tmp/thread-gradle.lock env
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew …`):

- `:core-data:jvmTest` — 723 tests, 714 pass. 5 failures are outside this family and were
  already failing in the working tree (another agent's in-progress work):
  `HistoryRepositoryImplTest.observeRecentHonorsLimitAndReturnsNewestFirstWithoutSchemaChange`
  (schema 10 → 11), three `LoginVerificationContractTest` cases (untracked new test), and
  `DiscourseCapabilityConformanceTest.everyAdvertisedCapabilityIsBackedByARegisteredConnector`
  (`assign`/`policy` advertised without being passed to that test's registry).
- `:composeApp:jvmTest` — 2043 tests, all pass.
- `:core-domain:jvmTest` — 273 tests, all pass. `:core-network:jvmTest` — 55 tests, all pass.
- This family: `v2.profile.*` 101 tests, `v2.wiring.DomainProfileDependenciesV2Test` 23 tests,
  `v2.wiring.DomainProfileExtrasDependenciesV2Test` 4 tests,
  `data.source.discourse.DiscourseProfileExtrasContractTest` 10 tests,
  `data.source.discourse.DiscoursePendingPostContractTest` 4 tests — all pass.
