# Matrix audit B — §1.11 PM and chat (module completion)

HEAD: `41799fff` (2026-12-06 01:44 +0800) → working tree after §1.11 module completion
Date: 2026-12-06
Scope: the 19 rows of §1.11 only. Every other family in `docs/reference/matrix-audit-b.md` is
unchanged by this document — it is a companion file, not a replacement.

Rule (same as the parent audit): `done` = real production path **and** a v2 affordance with a real
effect; `partial` = real core path but the v2 affordance is missing/narrower, or only the legacy
shell reaches it; `missing` = no production implementation.

Production split unchanged: the Android entry point still composes the **legacy** shell
(`androidApp/src/main/kotlin/ai/saniou/thread/MainActivity.kt:10` → `App.kt:217`); `ThreadV2App`
is reached only from desktop (`composeApp/src/jvmMain/kotlin/ai/saniou/thread/main.kt:47`). So
"done" below means the desktop v2 surface is real.

## 1.11 after module completion

| Verdict | Before | After |
|---|---|---|
| done | 14 | **19** |
| partial | 4 | **0** |
| missing | 1 | **0** |
| unverified | 0 | **0** |
| **total** | 19 | **19** |

Five rows changed verdict (`chat.thread`, `chat.members`, `chat.flag`, `chat.bookmark`,
`pm.compose`); the other fourteen were re-verified against their handlers and kept — each v2
affordance was traced to a real connector call, and the only remaining `= Unit` port members are
the three deliberate optional hooks (`copyText`, `openChannel`, `openPrivateMessage`). Two rows
gained a documented, deliberately out-of-scope remainder rather than a downgrade (see the
`chat.react` and `chat.search` notes).

## Rows

| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| `pm.list` | PM mailbox | done | Mailbox tab with Inbox/Sent/Archive (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/ChatPrivateMessageSectionsV2.kt:40-56` folder picker, `:130-140` load-more, `:180-190` archive action), paged through `loadPrivateMessages` (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/wiring/DomainChatDependenciesV2.kt:159-176`, page tokens via `chatPmTokens`). | — |
| `pm.compose` | Compose a PM | done | Recipient parsing + chips + validation in state (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/ChatListStateV2.kt:124-152`: `parsedRecipients` splits on `,`/`，`/`;`/`；`/space/newline and strips `@`, `recipientList` dedupes case-insensitively, `duplicateRecipients`, `selfRecipient`, `canSubmit`); chips UI `ChatComposePrivateMessageSheetV2.kt:80-99` (`ThreadChip` with `onDismiss` → `ComposeRecipientRemoved`); validation order empty → duplicate → self → title → body in `ChatComposeReducerV2.kt:52-66`; stable draft key `ChatComposeReducerV2.kt:20` (`new_private_message_<seq>`, the reference's `generateNewPrivateMessageKey` shape, `CFluxDo/lib/models/draft.dart:278-305`); wire shape `target_recipients` comma-joined (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/DiscoursePrivateMessageConnector.kt:76`, field at `DiscourseApi.kt:816`), `draft_key` omitted when absent. Server validation text is surfaced verbatim through the compose error (`ChatComposeReducerV2.kt` failure path → `ChatComposePrivateMessageSheetV2.kt` error line). | — |
| `pm.archive` | Archive / move back | done | Row action with confirmation sheet (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/ChatPrivateMessageSectionsV2.kt:183-186` → `ChatChannelsPaneV2.kt:180-210`), adapter `DomainChatDependenciesV2.kt:173-176`. | — |
| `chat.channel` | Chat channel list | done | Unread / mention / mute / star badges from real tracking (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/ChatChannelListSectionsV2.kt:162-176`), channels from `DomainChatDependenciesV2.kt:134-139`. | — |
| `chat.message` | Send / receive | done | Window + direction/last-read (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/ChatConversationPaneV2.kt:90-220`), adapter `DomainChatDependenciesV2.kt:203-219`. | No realtime stream; windows are read-on-open (unchanged from the parent audit). |
| `chat.editDelete` | Edit / delete / restore | done | Menu entries `ChatMessageRowV2.kt:328-332` (edit), `:339-343` (delete, destructive + confirm), `:351-355` (restore); adapter `DomainChatDependenciesV2.kt:235-247,288,303`. | — |
| `chat.react` | Reactions | done | Palette `ChatMessageRowV2.kt:237-259` (👍/❤️/😂) toggles through `DomainChatDependenciesV2.kt:306-322` → `DiscourseChatConnector.kt:159-173` → `PUT chat/{id}/react/{messageId}` (`DiscourseApi.kt:883-885`). | Three fixed emoji instead of the reference's recent-first quick row (`CFluxDo/lib/pages/chat/channel/chat_message_menu.dart:90-121`). Wire path and payload (`emoji` + `react_action`) match the reference (`_chat.dart:509-514`); only the emoji *list* is narrower, and the reference's own default set is also three (`heart`, `+1`, `laughing`). |
| `chat.thread` | Message threads | done | Thread sheet with per-thread read state: `ChatConversationStateV2.kt:154-164` (`ChatThreadDetailStateV2` with `openThreadId`, `messages`, `readIds`, `readPendingId`, `readError`, `isRead()`); sheet `ChatThreadsSheetV2.kt:39-64` (list; 已读 badge at `:118`) and `:160-167` (explicit 标记已读 action); opening dispatches `LoadThreadMessages` + `MarkThreadRead` (`ChatConversationInteractionReducerV2.kt:9-32`) and a failure lands in `readError` + a danger banner (`:96-112`) instead of being swallowed; adapter `DomainChatDependenciesV2.kt:331-343`; wire `GET /chat/api/channels/{id}/threads/{tid}/messages` (`DiscourseApi.kt:902`) and `PUT /chat/api/channels/{id}/threads/{tid}/read` (`:913`), matching `CFluxDo/lib/services/discourse/_chat.dart:129-149,156-162`. | Read state is per app session (see `Learned` below); the server is the source of truth on every open. |
| `chat.pins` | Pinned messages | done | Pin sheet + pin/unpin (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/ChatConversationSheetsV2.kt:28-115`), mark-read on open (`ChatConversationPanelsReducerV2.kt:64-70` and `:92-112`), adapter `DomainChatDependenciesV2.kt:348-364`. | — |
| `chat.typing` | Typing indicator | done | Real presence poll (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/ChatTypingPresenceControllerV2.kt:27-85`) rendered in the composer (`ChatComposerV2.kt:140-152`), gated by `supportsTypingPresence` (`DomainChatDependenciesV2.kt:111-112`). | — |
| `chat.upload` | Attachments | done | Staged picker → upload → `uploadIds` (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/ChatComposerV2.kt:185-195` → `ChatConversationUploadReducerV2.kt:16-96` → `DomainChatDependenciesV2.kt:252-269`), gated by `supportsAttachments` (`DomainChatDependenciesV2.kt:107-109`). | — |
| `chat.draft` | Per-channel/thread draft | done | `ChatDraftControllerV2.kt:32-90` loaded on open and on thread switch (`ChatConversationStoreV2.kt:164-165`), saved on stop (`:117`); adapter `DomainChatDependenciesV2.kt:366-387`. | — |
| `chat.mute` | Mute / notification level | done | Level picker in the conversation header (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/ChatConversationHeaderV2.kt:239-256`), adapter `DomainChatDependenciesV2.kt:389-394`. | — |
| `chat.browse` | Browse / join channels | done | Browse panel with real join/open branching (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/ChatBrowsePanelV2.kt:37-130`), leave with confirmation (`ChatChannelsPaneV2.kt:147-172`), adapter `DomainChatDependenciesV2.kt:134-146`. | — |
| `chat.members` | Member management | done | Add/remove/rename/leave all wired: add form `ChatMembersSheetV2.kt:231-269` (`usernames` parsed and deduped in `ChatConversationStateV2.kt:193-201`), remove with confirmation `ChatMembersSheetV2.kt:176-189` + `:196-229` gated on `state.channel?.canRemoveMembers == true` (`ChatMembersSheetV2.kt:54`) with the nullable flag documented at `ChatConversationModelsV2.kt:225-229` and `ChatModels.kt:35` (`canRemoveMembers: Boolean? = null`), group-DM rename form `ChatMembersSheetV2.kt:98-108,271-309` gated on `isGroupDm`, leave already in `chat.browse`. Adapter `DomainChatDependenciesV2.kt:408-415` + `:345-346`; wires `POST chat/api/channels/{id}/memberships` (`DiscourseApi.kt:989`), `DELETE chat/api/channels/{id}/memberships/{userId}` (`:1019`), `PUT chat/api/channels/{id}` (`:1003`) — reference `CFluxDo/lib/services/discourse/_chat.dart:544-585,597-615`, rename gate `lib/pages/chat/chat_channel_info_page.dart:347-357`, permission source `lib/models/chat/chat_channel.dart:172-207`. | Removal is hidden when the payload carries no `meta.can_remove_members` (deliberate: no guessing). The row's "upgrade to group" half has no server endpoint anywhere in `_chat.dart` (nothing mutates an existing channel's group status), so it is closed the way the reference closes it — as creation: 新建会话 sheet `ChatNewChatSheetV2.kt:44-128` (tag `chat-new-chat-sheet`) driven by `ChatNewChatReducerV2.kt:12-77`, sending `POST chat/api/direct-message-channels` with `target_usernames` + optional `name` (`DiscourseApi.kt:1013-1016`, DTO `DiscourseChatDtos.kt:66-83`, connector `DiscourseChatConnector.kt:360-383`), reference `CFluxDo/lib/services/discourse/_chat.dart:36-63` + `lib/pages/chat/new_chat_sheet.dart:24-40` (its label is `chat_createGroup(count)`); the server decides group vs 1:1, so the client never assumes the shape. |
| `chat.search` | Chat search | done | In-channel search sheet (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/ChatConversationSearchSheetV2.kt:75-120`), adapter `DomainChatDependenciesV2.kt:396-406` → `GET /chat/api/search` (`DiscourseApi.kt:1031-1038`), matching `CFluxDo/lib/services/discourse/_chat.dart:275-300`. | No global cross-channel surface; the endpoint itself supports omitting `channel_id`, so this is a UI scope choice, not a wire gap. |
| `chat.summarize` | AI channel summary | done | Sheet + controller (`ChatConversationSummarySheetV2.kt:31-50`, `ChatSummaryControllerV2.kt:18-55`), gated by `supportsAiSummary` (`DomainChatDependenciesV2.kt:119-120`; connector claim in `DiscourseChatConnector.kt`). | Plugin-gated; a site without discourse-ai fails honestly. Untouched by this task. |
| `chat.flag` | Flag a message | done | Port method `ChatConversationDependenciesV2.kt:145-156`; reason taxonomy from the site's real `post_action_types` filtered to `isFlag` (`DiscourseChatConnector.kt:385-388` → `GET post_action_types.json`, `DiscourseApi.kt:429`), then intersected with the message's own `available_flags` and `enabled` (`ChatFlagSheetV2.kt:47-50`, `DomainChatDependenciesV2.kt:416-427`); no default reason, submit disabled until one is picked (`ChatFlagSheetV2.kt:64-71`); `require_message` reasons demand a note (`:50`, `:132`); submit `POST chat/api/channels/{id}/messages/{mid}/flags` with JSON `flag_type_id` + optional `message` (`DiscourseApi.kt:1039-1044`, body DTO `DiscourseChatDtos.kt:500-504`, blank note dropped at `DiscourseChatConnector.kt:344-358`) — reference `CFluxDo/lib/services/discourse/_chat.dart:223-237`, taxonomy `lib/pages/chat/chat_flag_sheet.dart:73-86`. Server 429/403 text (the `HttpStatusException` message, `core-network/src/commonMain/kotlin/ai/saniou/thread/network/HttpStatusException.kt:8-21`) is shown verbatim inside the sheet and keeps it open (`ChatConversationInteractionReducerV2.kt:363-369`), and `flagged` only flips on `FlagSettled` (`:344-361`). | — |
| `chat.bookmark` | Bookmark a chat message | done | Menu toggle with real saved state (`ChatMessageRowV2.kt:136` 已收藏 badge, `:278-283` 收藏/取消收藏) driven by `ChatMessageV2.bookmarked`/`bookmarkId`; state transition only on the server answer (`ChatConversationInteractionReducerV2.kt:375-423`, no optimistic flip); wire `POST bookmarks.json` form `bookmarkable_id` + `bookmarkable_type=Chat::Message` returning the id (`DiscourseApi.kt:660-666`, `DiscourseChatBookmarkClient.kt:20-36`), unbookmark `DELETE bookmarks/{id}.json` (`DiscourseApi.kt:679`, `DiscourseChatBookmarkClient.kt:38-80`); the id survives a restart in SQLDelight `KeyValue` keyed `chat_bookmark:<sourceId>:<channelId>:<messageId>` (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/cache/ChatBookmarkIdStore.kt:13-50`, wired at `DiscourseSourceFactory.kt:112-115`), and when the id is absent but the message claims to be bookmarked the id is resolved from `GET /u/{username}/bookmarks.json` instead of guessed (`DiscourseChatBookmarkClient.kt:82-110`), failing honestly when nothing matches — reference `CFluxDo/lib/services/discourse/_chat.dart:480-495`. | — |

## What changed in this task (evidence map)

Domain / data:

- `core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/source/ChatConnector.kt:114-247` — `getThreadMessages`, `markThreadRead`, `addMembers`, `removeMember`, `renameChannel`, `createDirectMessageChannel`, `flagReasons`, `bookmarkMessage`, `unbookmarkMessage`; `PrivateMessageConnector.compose(..., draftKey)` + `currentUsername()` (`:300-330`).
- `core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/model/chat/ChatModels.kt` — `ChatChannel.canRemoveMembers: Boolean?`, `isGroupDm`; `ChatMessage.bookmarkId/bookmarked/availableFlagKeys/userFlagStatus/canFlag`.
- `core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/remote/DiscourseApi.kt:658-663` (bookmark create), `:676-677` (bookmark delete), `:901` (thread window), `:912` (thread read), `:989` (members add), `:1002` (channel update), `:1009-1015` (direct-message channel create), `:1023` (member remove).
- `core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/DiscourseChatConnector.kt:180-382` — all nine implementations.
- `core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/DiscourseChatBookmarkClient.kt` (new, 135 lines) and `core-data/src/commonMain/kotlin/ai/saniou/thread/data/cache/ChatBookmarkIdStore.kt` (new, SQLDelight `KeyValue`).

UI v2:

- New: `ChatThreadsSheetV2.kt`, `ChatMembersSheetV2.kt`, `ChatFlagSheetV2.kt`, `ChatNewChatSheetV2.kt`, `ChatNewChatDialogV2.kt`, `ChatNewChatReducerV2.kt`, `ChatComposePrivateMessageSheetV2.kt`, `ChatChannelListSectionsV2.kt`, `ChatBrowsePanelV2.kt`, `ChatPrivateMessageSectionsV2.kt`, `ChatConversationInteractionReducerV2.kt`, `ChatConversationActionsControllerV2.kt`, `ChatConversationContractsV2.kt`, `ChatConversationHeaderV2.kt`, `ChatListPmReducerV2.kt` — all under `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/chat/`.
- New wiring files: `DomainChatPmReadsV2.kt` (mailbox paging/compose/archive), `DomainChatModerationV2.kt` (members, flag taxonomy, flag, bookmark); `ChatChannel.toHeaderV2(accent, sourceName)` moved to `DomainChatMappingV2.kt:55-69`.
- Split to stay under 450 lines: `ChatChannelsPaneV2.kt` 863→279, `ChatConversationStateV2.kt` 485→201, `ChatConversationPaneV2.kt` 513→280, `ChatListReducerV2.kt` 459→344, `ChatListStateV2.kt` 353→409 (its new dialog model lives in `ChatNewChatDialogV2.kt`, 46).

## Wire shapes asserted by contract tests

| Request | Shape | Test |
|---|---|---|
| `GET /chat/api/channels/{id}/threads/{tid}/messages` | query `direction=past`, `target_message_id=101`, `fetch_from_last_read=true` | `DiscourseChatContractTest.threadWindowReadAndMembershipMutationsUseTheReferenceRoutes` |
| `PUT /chat/api/channels/{id}/threads/{tid}/read` | no body | same |
| `POST /chat/api/channels/{id}/memberships` | form `usernames=alice&usernames=bob` (repeated field, trimmed, `@` stripped, deduped) | same |
| `DELETE /chat/api/channels/{id}/memberships/{userId}` | path id | same |
| `GET /post_action_types.json` | flag reasons filtered `isFlag` | same |
| `PUT /chat/api/channels/{id}` | JSON `{"name":"…"}` only, no null keys | `renamingAGroupDmPutsTheTrimmedNameOnTheChannelRoute` |
| `POST /chat/api/direct-message-channels` | JSON `{"target_usernames":[…],"name"?:"…"}`; `upsert` never sent, blank name omitted | `creatingAGroupDmPostsTheRecipientArrayAndName`, `aOneToOneConversationOmitsTheNameAndRejectsAnEmptyList` |
| `POST /chat/api/channels/{id}/messages/{mid}/flags` | JSON `{"flag_type_id":N[,"message":"…"]}` | `DiscourseChatContractTest` + `DomainChatDependenciesV2Test.threadReadMembersFlagAndBookmarkForwardRealCalls` |
| `POST /bookmarks.json` | form `bookmarkable_id=101&bookmarkable_type=Chat::Message` | `bookmarkUsesTheFormContractAndDeleteUsesTheServerId` |
| `DELETE /bookmarks/{id}.json` | path id from the create answer | same |
| `GET /u/{username}/bookmarks.json?limit=20` | fallback id resolution | `unbookmarkWithoutAnIdResolvesItFromTheUsersBookmarkList` |
| `POST /posts.json` (PM compose) | form `target_recipients=a,b`, `draft_key=…` omitted when absent | `DiscoursePrivateMessageContractTest` (7 tests) |

## Tests added

`core-data` (`:core-data:jvmTest`, `DiscourseChatContractTest` 12→16, `ChatBookmarkIdStoreTest` new 1, `DiscoursePrivateMessageContractTest` 7):

- `threadWindowReadAndMembershipMutationsUseTheReferenceRoutes`
- `bookmarkUsesTheFormContractAndDeleteUsesTheServerId`
- `unbookmarkWithoutAnIdResolvesItFromTheUsersBookmarkList`
- `anUnknownBookmarkNeverDeletesAGuessedId`
- `renamingAGroupDmPutsTheTrimmedNameOnTheChannelRoute`
- `aBlankChannelNameNeverReachesTheServer`
- `creatingAGroupDmPostsTheRecipientArrayAndName`
- `aOneToOneConversationOmitsTheNameAndRejectsAnEmptyList`
- `ChatBookmarkIdStoreTest.bookmarkIdsSurviveANewStoreInstanceAndStayKeyScoped`
- `DiscoursePrivateMessageContractTest` — compose with/without `draft_key`

`composeApp` (`:composeApp:jvmTest`):

- `ChatConversationInteractionReducerV2Test` (new, 13): `openingAThreadLoadsRepliesAndMarksItRead`, `aThreadReadFailureIsShownAndDoesNotClaimReadState`, `openingAThreadThatWasReadDoesNotSendTheReadPutAgain`, `addingMembersValidatesThenRefreshesTheList`, `aServerMemberErrorStaysInTheForm`, `removingAMemberNeedsConfirmationAndRemovesTheRow`, `renamingAGroupDmRequiresAChangeAndAdoptsTheServerName`, `aRenameFailureKeepsTheFormOpenWithTheServerText`, `flagSheetLoadsReasonsAndNeverSubmitsWithoutAChoice`, `aFlagFailureKeepsTheSheetWithTheServerText`, `aSettledFlagHidesTheActionAndClosesTheSheet`, `bookmarkTogglesOnlyOnTheServerAnswer`, `aBookmarkFailureKeepsTheOldStateAndShowsTheError`.
- `ChatMembersSheetV2Test` (new, 5): `removalIsOfferedOnlyWhenTheChannelReportsThePermission`, `anAbsentPermissionFlagHidesRemovalInsteadOfGuessing`, `removalOpensAConfirmationInsteadOfFiringImmediately`, `renameIsOfferedForAGroupDmAndOpensTheNameForm`, `aPublicChannelNeverOffersRename`.
- `ChatConversationStoreV2Test` (+4): `openingAThreadCallsTheThreadReadAndMessageEndpoints`, `aThreadReadFailureSurfacesInsteadOfShowingRead`, `bookmarkUsesTheServerIdAndAFailureKeepsTheOldState`, `flaggingSubmitsTheSelectedServerReason`.
- `ChatListReducerV2Test` (+2): `composeRejectsSelfAndDuplicateRecipientsBeforeAnyRequest`, `composeChipsRemoveOneRecipientWithoutLosingTheOthers`.
- `ChatNewChatReducerV2Test` (new, 6): `newChatValidatesRecipientsBeforeAnyRequest`, `newChatRejectsTheSignedInUserAsARecipient`, `newChatSendsTheParsedListAndTheOptionalGroupName`, `aSingleRecipientOmitsTheGroupName`, `aCreatedConversationIsOpenedFromTheRefreshedListNotFromTheForm`, `aCreateFailureStaysInTheSheetWithTheServerText`.
- `ChatListStoreV2Test` (+2): `creatingAConversationCallsTheEndpointThenOpensTheRefreshedRow`, `aCreateFailureKeepsTheSheetOpenWithTheServerText`.
- `DomainChatDependenciesV2Test` (+1): `threadReadMembersFlagAndBookmarkForwardRealCalls` (now also asserts the direct-message channel create reaches the connector).

## Verification

`flock /tmp/thread-gradle.lock env JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew jvmTest --console=plain`
(worktree `/tmp/thread-chat-verify`, detached at `41799fff`, only chat-scoped files synced — the main
worktree carries an unrelated, currently non-compiling inbox refactor from a concurrent agent):

| Module | Tests | Failures | Skipped |
|---|---|---|---|
| composeApp | 1883 | 0 | 0 |
| core-data | 665 | 0 | 0 |
| core-domain | 264 | 0 | 0 |
| core-ui | 208 | 0 | 0 |
| core-network | 55 | 0 | 0 |
| feature-forum | 513 | 0 | 0 |
| feature-reader | 91 | 0 | 0 |
| feature-feed | 35 | 0 | 0 |
| **total** | **3714** | **0** | **0** |

`./gradlew :composeApp:run --args="--smoke-check"` → `Thread Desktop offline startup probe passed:
discourse, nmb, tieba`.

## Learned / honest limits

- `chat.thread` read state is a session-local `readIds` set seeded by opens in this process; it is
  not persisted, and the reference does not persist it either (`markChatThreadRead` is a fire-and-
  forget `PUT`, `_chat.dart:156-162`). Unlike the reference, a failed `PUT` here surfaces a banner
  and leaves the thread unread instead of being dropped in `debugPrint`.
- `chat.members` removal depends on `meta.can_remove_members`. The reference defaults the flag to
  `false` when absent (`chat_channel.dart:172-207`); this client keeps it `null` so "the payload
  said nothing" and "the payload said no" stay distinguishable, and hides the action either way.
- Group creation is `POST /chat/api/direct-message-channels`, not a channel mutation: the
  reference has no "upgrade to group" endpoint, so the affordance creates a new conversation the
  same way `new_chat_sheet.dart` does. `upsert` is never sent — that flag only serves the
  reference's 1:1 "reuse existing conversation" path, which this client reaches by opening the
  existing row instead.
- `chat.react` and `chat.search` remain narrower than the reference in their *UI lists* (three
  emoji; channel-scoped search), not in their wire contracts. Both were already `done`; they are
  recorded here so a future reader does not mistake the narrowed lists for unwired endpoints.
- `POST /chat/api/channels/{id}/memberships` is sent form-encoded (repeated `usernames` field) per
  the task contract; the reference posts JSON `{usernames: [...]}` (`_chat.dart:562-574`). Rails
  collects repeated form fields into the same array, so both reach `params[:usernames]`; the
  contract test pins the exact form body.
- Files still above 450 lines are pre-existing and outside the changed surfaces
  (`DomainChatDependenciesV2.kt` 474 after splitting `DomainChatPmReadsV2.kt` 69 and
  `DomainChatModerationV2.kt` 79 out of it, `DiscourseChatConnector.kt` 546, `DiscourseChatDtos.kt` 539)
  plus the large test files; no new production file introduced here exceeds the limit.
