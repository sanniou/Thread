# Matrix audit B — family 1.13 Safety (completion record)

Companion to [`matrix-audit-b.md`](matrix-audit-b.md). That file keeps the pre-completion
baseline for rows 1.8–1.13; this file records what family 1.13 looks like **now**, with the
`path:line` evidence behind every verdict.

Verdict rule (from the audit): **done** = connector → repository → v2 wiring → v2 affordance →
real effect. **non-goal** requires proof that all three reference clients lack the capability.

## Summary

| Status | Before | After |
|---|---|---|
| done | 2 | 10 |
| partial | 1 | 0 |
| missing | 8 | 0 |
| non-goal | 0 | 1 |
| unverified | 0 | 0 |

`safety.flagReason` and `safety.reportPost` were already `done` and are unchanged except for
the shared matcher/report plumbing they now sit next to.

## Row verdicts

| Row | Verdict | Connector / data | v2 wiring | v2 affordance | Tests |
|---|---|---|---|---|---|
| `safety.blockUser` | **done** | `ContentBlockMatcher` + scope in `core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/model/block/ContentBlock.kt:158-235`; one filter `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/wiring/DomainContentBlockFilterV2.kt:32-93` | `DomainThreadDependenciesV2.kt:147` (one filter per adapter), floors `:1014`, 楼中楼 `:974-1013`; feed `DomainFeedDependenciesV2.kt:99,255`, social `DomainSocialDependenciesV2.kt:372-375`, inbox `DomainInboxDependenciesV2.kt:94-109`, search `DomainSearchDependenciesV2.kt:139` + `SearchBlockFilterV2.kt` | `ThreadPostV2.kt:93-110` placeholder; `ThreadPageV2.kt:125-134` banner + reveal; `ThreadPageHeaderV2.kt:175-190` 屏蔽作者 stays the write entry | `DomainContentBlockFilterV2Test` (8), `DomainThreadDependenciesV2Test.blockAuthorAlsoAppliesToNestedReplyRows`, `...KeywordRuleHidesMatchingFloorsThroughTheSameMatcher`, `...ChannelScopedRuleOnlyFiresInsideItsChannel` |
| `safety.blockKeyword` | **done** | same matcher (`ContentBlockType.KEYWORD`, AND semantics `ContentBlock.kt:225-229`); rule store `ContentBlockRepository.addKeywordRule` | same single filter; keyword rules are applied on every surface listed above | Settings → 屏蔽规则: keyword field + 添加关键词 (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/settings/SettingsBlockSectionV2.kt:90-110`), rules list with delete (`:69-131`) | `SettingsBlockReducerV2Test.addingAKeywordEmitsOneWriteAndKeepsTheDraftUntilTheServerAnswers`, `SettingsBlockSectionV2SmokeTest.addingAKeywordSendsTheSplitListThroughTheGlobalScope`, `ContentBlockMatcherTest.keywordRuleRequiresEveryKeyword`, `DomainContentBlockFilterV2Test.aKeywordRuleNeedsTheWholeBody` |
| `safety.blockScope` | **done** | `ContentBlockScope`/{GLOBAL,SOURCE,CHANNEL,TOPIC} `ContentBlock.kt:19-57`; SQL migration v10→v11 `core-data/src/commonMain/sqldelight/migrations/10.sqm` (scopeKind/scopeSourceId/scopeTargetId + `idx_content_block_scope`); `ContentBlockRepositoryImpl` maps NULL→GLOBAL | `DomainContentBlockFilterV2.hiddenReason(target)` passes sourceId/channelId/topicId; every caller fills the fields it knows (thread: all three, feed: source, search: source, inbox: actor only) | Settings scope picker 全部/按来源/按版块/按主题 + source/target fields (`SettingsBlockSectionV2.kt:235-300`); rule rows print the scope (`BlockRuleFormatV2.scopeLabel`) | `DatabaseMigrationTest.addsVersionTenContentBlockScopeWithoutLosingRules` (+ seven `assertEquals(11L, Database.Schema.version)` bumps), `ContentBlockMatcherTest.sourceScopedRuleOnlyFiresOnItsSource` / `channelScopedRuleNeedsBothSourceAndChannel` / `topicScopedRuleNeedsBothSourceAndTopic`, `SettingsBlockReducerV2Test.addingAUserRuleCarriesTheChosenScope`, `SettingsBlockSectionV2SmokeTest.blockingAUserFromSettingsSendsTheName` |
| `safety.blockReveal` | **done** | one reveal state `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/block/BlockRevealV2.kt:28-66` (per-row + reveal-all) | page provides it once (`ThreadPageV2.kt:74,132`), rows read it (`rowBlockRevealV2()`) | `BlockedRowPlaceholderV2` "已屏蔽" + rule + 显示 (`block/BlockedRowV2.kt:30-79`); `BlockedRowsBannerV2` "已按你的屏蔽规则隐藏 N 条" + 显示/收起 (`:95-131`) | `BlockedRowRevealV2SmokeTest` (4): placeholder shown, body not leaked before reveal, reveal prints body, no banner on a clean page; `SettingsBlockSectionV2SmokeTest` (5) proves the rule list is editable |
| `safety.blockHideMode` | **done** | `BlockHideMode{TIP,HIDDEN}` + `ContentBlockPreferences` persisted under `content_block_preferences_v1` (`core-domain/.../model/block/ContentBlockPreferences.kt`); `ContentBlockPreferencesRepositoryImpl` (`core-data/.../repository/`) bound in `Di.kt` | `SettingsDependenciesV2.saveBlockHideMode` ← `DomainSettingsDependenciesV2.kt:101`; provided once at the root (`ThreadV2App.kt` `LocalBlockHideModeV2 provides blockPreferences.hideMode`) | Settings chips 提示条/完全隐藏 (`SettingsBlockSectionV2.kt:143-186`); TIP renders the placeholder, HIDDEN skips the row entirely but the banner still counts (`ThreadPostV2.kt:96-99`, `ThreadPostBlocksV2.kt:240`) | `SettingsBlockReducerV2Test.hideModeSelectionWritesThePreferenceAndBothModesExist`, `SettingsBlockSectionV2SmokeTest.theHideModeChipsPersistWhicheverModeIsChosen`, `BlockedRowRevealV2SmokeTest.hiddenModeRemovesTheRowButKeepsTheCount` |
| `safety.reportUser` | **done** | `POST /u/{username}/profile-flags` (`core-data/.../discourse/remote/DiscourseApi.kt:785-790`; controller `user_profile_flags#create`, `config/routes.rb:1024` of discourse/discourse); `DiscourseUserProfileConnector.reportProfile` `:51`; `UserProfileConnector.reportProfile` default-unsupported `ConnectorRegistry.kt:349-360`; payload `available_profile_flag_ids`/`pending_profile_flag_id` → `UserProfile` | `DomainProfileDependenciesV2.report()` `:390-410` submits the server's own first flag id and fails loudly when the site offers none | `canReport = availableProfileFlagIds.isNotEmpty()` (`DomainProfileMappingV2.kt:69`, the only line touched in that shared file); menu entry 举报用户 already gated on `canReport` (`ProfilePageV2.kt:300`) | `DiscourseSafetyContractTest.reportingAProfilePostsTheFlagIdAsAFormField` (+ message/confirmed shape, 404 failure); `DomainProfileDependenciesV2Test.reportUserFlagsTheProfileWithTheServersOwnFirstFlagId` / `...FailsLoudlyWhenTheServerOffersNoFlag` / `...SurfacesTheServerRejection` |
| `safety.moderation` | **non-goal** | — | — | — | see citations below |
| `safety.assign` | **done** | `PUT /assign/claim/{topic_id}`, `PUT /assign/assign`, `PUT /assign/unassign` (`DiscourseApi.kt` assign block; `discourse-assign` `config/routes.rb` + `assign_controller.rb#assign`); `AssignConnector` `ConnectorRegistry.kt:531-544`; `DiscourseAssignConnector` (404 → "该站点未启用指派插件（discourse-assign）"); payload `can_assign`/`assigned_to_*` → `TopicWindow.assignment` | `DomainThreadDependenciesV2.claimTopic/releaseTopic` `:522-537`; reducer gate `ThreadReducerV2.onClaimTopic/onReleaseTopic`; effects `ThreadEffectV2.ClaimTopic/ReleaseTopic` → `ThreadStoreV2.kt:297-312` | header popover entry 认领此话题/取消指派 only when `can_assign` (`ThreadPageHeaderV2.kt:175-190`) + assigned tag `:258-263` | `DiscourseSafetyContractTest.claimingATopicPutsOnlyTheTopicIdInThePath`, `unassigningATopicSendsTheNestedTargetPair`, `aMissingAssignPluginBecomesAnActionableFailure`; `ThreadReducerSafetyV2Test` (4 assign cases) |
| `safety.policy` | **done** | `PUT /policy/accept|unaccept` with `post_id` (`DiscourseApi.kt` policy block; `discourse-policy` `plugin.rb:42-49` + `policy_controller.rb`); `PolicyConnector` `ConnectorRegistry.kt:551-556`; `PostPolicyState` from `policy_can_accept/can_revoke/accepted/revoked` (`PostExtras.policy`) | `DomainThreadDependenciesV2.setPolicy` `:538-550`; reducer `ThreadReducerPostV2.togglePolicy/onPolicySettled/onPolicyFailed`; effect `ThreadEffectV2.SetPolicy` → `ThreadStoreV2.kt:313-330` | per-floor row 本楼包含需要接受的约定 + 接受约定/撤销接受 for exactly the permission the payload reported (`ThreadPostV2.kt:352-392`) | `DiscourseSafetyContractTest.acceptingAPolicySendsThePostIdAndNothingElse`, `aMissingPolicyPluginBecomesAnActionableFailure`; `ThreadReducerSafetyV2Test` (5 policy cases) |
| `safety.flagReason` | done (unchanged) | `DomainThreadDependenciesV2.reportReasons` → `DiscoursePostActionConnector.flagReasons` | unchanged | reason sheet | existing suite |
| `safety.reportPost` | done (unchanged) | `ReportConnector.prepareReport` / `PostActionConnector.report` | `DomainThreadDependenciesV2.submitReport` | 举报 sheet; `ReportOutcomeV2.OpenExternal` for Tieba | existing suite |

## `safety.moderation` — non-goal evidence

Staff moderation is not implemented in any reference client; no third-party client of these
three targets builds a review queue, and the official flows are web-only.

- **TiebaLite**: only a display label. `app/src/main/java/com/huanchengfly/tieba/post/api/models/protos/Extensions.kt:380-383`
  maps the server's `is_bawu`/`bawu_type` to the text "吧主"/"小吧主". There is no delete/ban/
  review action anywhere in the app; the only destructive action is the author's own delete.
- **CFluxDo**: only the reader's *own* pending posts — `lib/models/pending_post.dart:8-13`
  documents `GET /posts/{username}/pending.json` + `DELETE /review/{id}`, and
  `lib/providers/topic_detail/_post_updates.dart:305-315` removes a withdrawn row. That is
  "pending my own post", which this project models as `safety.pendingPosts` (profile), not a
  moderator queue.
- **NMB (lightdao)**: no moderation surface at all — `grep -rn 'moderate|/review|flag' --include=*.dart lib`
  returns three hits, all imports of `utils/bench_flags.dart` (a developer toggle), and no staff action.

Discourse core does have a review queue (`/review.json`), but it is staff-only and no reference
client consumes it. Building a half-admin UI would violate the audit's "no half-admin UI" rule,
so the row stays **non-goal** until a reference client ships one.

## Remaining work / residuals

1. **Reason picker for profile reports.** `safety.reportUser` submits the server's first
   `available_profile_flag_ids` entry because the profile page has no reason sheet yet
   (`ProfileDependenciesV2.report(sourceId, userId)` carries no reason). Discourse clients show a
   flag chooser; adding one needs the profile port to accept a reason id + message.
2. **Assign by name/group.** Only 认领 (claim = assign to current user) and 取消指派 are wired.
   `AssignConnector.assignTopic/assignTopicToGroup` exist and are tested at the request-shape
   level, but the header has no user/group picker (`GET /assign/suggestions` is not fetched).
3. **Policy list of acceptors.** `policy_accepted_by_count`/`policy_not_accepted_by_count` are
   parsed by the plugin but not surfaced; the row prints only the reader's own state.
4. **Feed/social/inbox keyword rules on bodies.** Those surfaces pass the text they already
   have (feed excerpt, social body); a surface that carries no body cannot match a keyword rule,
   which is why the inbox only matches author rules.
5. **`DomainThreadDependenciesV2.kt` is 1110 lines.** The five new methods added ~45 lines; the
   next change to that file should extract the block/assign/policy collaborators, not append.

## Verification

Full serial run (`flock … ./gradlew jvmTest --continue`) — all modules green, 0 failures:

| Module | Tests |
|---|---|
| core-domain | 273 |
| core-data | 731 |
| core-ui | 212 |
| core-network | 55 |
| composeApp | 2058 |
| feature-feed | 35 |
| feature-forum | 513 |
| feature-reader | 91 |
| **Total** | **3968** |

Family-specific suites: `ContentBlockMatcherTest` 9, `DatabaseMigrationTest` 9,
`DiscourseSafetyContractTest` 8, `DomainContentBlockFilterV2Test` 8,
`DomainThreadDependenciesV2Test` 32, `DomainProfileDependenciesV2Test` 23,
`ThreadReducerSafetyV2Test` 10, `SettingsBlockReducerV2Test` 8,
`SettingsBlockSectionV2SmokeTest` 5, `BlockedRowRevealV2SmokeTest` 4.

## Deliberate omissions

- No server-side mute/ignore was invented: `profile.block` and every block rule stay local, as
  the references do (`CFluxDo` filters locally, `TiebaLite` keeps a local BlockManager).
- No fake "已举报" toast anywhere: every path returns the server's own result and a 404 is
  reported as "该站点未启用…插件", never as success.
- No moderation admin UI (see non-goal).
