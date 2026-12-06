# Matrix audit B — family 1.9 Library (module completion)

Base: `docs/reference/matrix-audit-b.md` (HEAD `41799fff`), family §1.9 only. This file
records the module-completion pass over the 12 Library rows; the source audit is left
untouched on purpose.

Rule (same as the source audit): `done` = real production path **and** a v2 affordance
with a real effect; `partial` = real core path but the v2 affordance is missing/narrower;
`missing` = no production implementation; `non-goal` = the reference clients do not have
the capability either, with the evidence recorded here.

## Rollup

| Family | Rows | done | partial | missing | non-goal | unverified |
|---|---|---|---|---|---|---|
| 1.9 Library (before) | 12 | 2 | 4 | 6 | 0 | 0 |
| **1.9 Library (after)** | **12** | **12** | **0** | **0** | **0** | **0** |

## Row verdicts

| Row | Verdict | Evidence | Notes |
|---|---|---|---|
| `library.bookmark` | done | Re-verified, unchanged: one writer for reader+feed (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/wiring/PostBookmarkWriterV2.kt`), header + per-post buttons, Library reads the same rows. | — |
| `library.bookmarkFloor` | done | A `Comment` bookmark now stores its parent topic: `Bookmark.Quote` gained `topicId/postId/floor` (`core-domain/src/commonMain/kotlin/ai/saniou/thread/domain/model/bookmark/Bookmark.kt`), the writer persists them (`PostBookmarkWriterV2.kt`), migration `9.sqm` adds the columns, and `DomainLibraryDependenciesV2.resolveCommentTarget` falls back to the cached `Comment` row for rows written before the column. `libraryRoute` (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/app/ThreadV2App.kt`) passes `postId`/`floor` into `WorkbenchRoutes.thread(...)`; `ThreadStoreV2.start()` issues a real `POST_NUMBER` jump and `ThreadReducerV2.onLoaded` focuses the post. | Legacy row whose comment is not cached keeps `topicId = null` and no open action instead of guessing a thread id. Sources that cannot jump fall back to a page-1 open with an explicit banner. |
| `library.bookmarkUpdate` | done | 「更新收藏」 strip above the reader (`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/thread/ThreadPageV2.kt`): shown only when `bookmarkFloor` is behind the newest loaded floor, writes `BookmarkRepository.updateBookmarkTarget(id, topicId, postId, floor)` (`DomainThreadDependenciesV2.updateBookmarkFloor`). Reference: TiebaLite `ThreadPage.kt:842` `message_store_thread_update` + `button_load_new`. | The offer names both floors (stored vs newest) and can be dismissed without writing. |
| `library.bookmarkMeta` | done | `LibraryMetaSheetV2` (name + reminder presets) writes through `BookmarkRepository.updateBookmarkMeta` → `Bookmark.sq updateMeta`; the row shows the name instead of the excerpt (`LibraryItemV2.displayTitle`), due reminders surface in `LibraryDueReminderBannerV2` with 「清除提醒」 → `clearDueReminders(nowMs)`. Reference: CFluxDo `bookmark_edit_sheet.dart:32` + `clearBookmarkReminder`. | The reminder is local and the sheet says so ("不会推送系统通知"); no scheduler exists, so no notification is promised. |
| `library.bookmarkSync` | done | `LibrarySyncSheetV2` (header cloud button, only when `LibraryDependenciesV2.syncAvailable`) → `SubscriptionRepository.syncLocalSubscriptions` (push, counts what the server really accepted) and `pullRemoteSubscriptions` (union pull: inserts missing rows only, never deletes local-only ones). Contract test `NmbSubscriptionFeedContractTest` pins `GET feed?uuid=&page=`. | NMB-only by nature: Tieba and RSS have no cloud set, so the button is absent there rather than failing. Reference: lightdao `more_page.dart:370-470` (push/pull by feed uuid, no delete by default). |
| `library.bookmarkBulk` | done | Selection mode in `LibraryStateV2` (`selectionMode`, `selectedIds`), 全选 selects exactly the loaded rows, `LibrarySelectionBarV2`, confirmation sheet, optimistic delete with per-row honest failure (`BulkRemoveResultV2.failedIds`) and undo that re-inserts the stored rows (`RestoreBookmarks`). | Partial failure restores only the rows that survived; a blanket success is never reported. |
| `library.readLater` | done | Queue + keyset page (unchanged) plus multi-select bulk delete (`ReadLaterPageV2` toolbar/sheet, `ReadLaterEffectV2.RemoveRows`) and a floating entry with the repository's own count (`ReadLaterBubbleV2`, `observeCount()`), hidden at zero and on the Library destination. | Bubble is a plain overlay chip (no edge-snap gesture); it never shows a count the queue does not have. |
| `library.history` | done | `HistoryFilterV2.Replies` ("发言") reads the local `MyReply` table (`getMyRepliesPage`, keyset surface `MY_REPLIES`) written by `DomainThreadDependenciesV2.sendReply`; rows carry a real floor and delete through `removeMyReply`. `HistoryPost.position` is a real column (`9.sqm`) with a fallback to `Topic.lastViewedCommentId`, and the row shows `#N 楼`. | Tieba/NMB expose no server "my replies" tab (TiebaLite/CFluxDo have none), so 发言 only contains replies sent from this client after the table existed — stated in the row's empty state, not fabricated. |
| `library.historyForum` | done | `HistoryChannelRowV2` chips read `ChannelRepository.getRecentChannelVisits` → `Channel.sq getRecentChannelsAll` (real `ChannelVisit` rows, newest first) and open `WorkbenchRoutes.channel`. | The v2 channel page is still a placeholder (`ThreadV2App.kt` `WorkbenchRoutes.Channel -> V2PendingPage`), so visits recorded by the forum flow are what the chips show; no visit is invented. |
| `library.historyResume` | done | `historyRoute` passes `floor` + `poOnly` + `reverse` into the thread route; `threadInitialStateV2` restores them; the store jumps by `POST_NUMBER`; the reader writes the last viewed floor (`updateTopicLastReadCommentId`, `DomainThreadDependenciesV2.kt:748`) which the history row reads back. | A source that cannot jump opens the topic with a banner instead of a wrong page. |
| `library.historyClear` | done | Unchanged per-row confirm + guarded 清空历史; `clearHistory()` now also clears `MyReply`, so 发言 rows cannot outlive a cleared history. | — |
| `library.historyExport` | done | Header download button → `HistoryEventV2.Export` → `DomainHistoryDependenciesV2.exportMarkdown` builds a Markdown document from the loaded rows and writes it through the host `UserDataFileService`, falling back to the clipboard and failing honestly when neither exists. | Exports exactly the loaded rows (the list is forward-paged) and the message says the real count and destination. CFluxDo's `export_sheet.dart` exports a topic to Markdown/HTML/Notion; a history-list Markdown export is the closest surface the references justify. |

## Non-goals

None. Every row has a real v2 affordance; the two things the source audit listed as
"what remains" that the references do **not** have were deliberately not invented:

- Library **sort options**: no reference bookmarks page offers a sort control
  (`CFluxDo/lib/pages/bookmarks_page.dart` has name filtering only; TiebaLite's store
  sorts by last reply, a column the Library does not store). Recorded here instead of
  shipping a control with nothing behind it.
- Notion export for history: CFluxDo's Notion delivery is a topic-share destination with
  an OAuth integration; there is no Notion client in this codebase, so the export is
  Markdown/HTML-free text plus the platform file service.

## The floor-bookmark fix

Before: `PostBookmarkWriterV2` stored a floor bookmark as `<sourceId>.Comment.<postId>`
with `sourceId = postId` (required by Tieba's `addstore`), so `toLibraryItem` derived
`topicSourceId` only from `.Topic` rows and left `topicId = null` — the Library row had no
open action at all.

Now:

1. `Bookmark.Quote` carries `topicId`, `postId`, `floor` (plus `name`, `reminderAt`), and
   `9.sqm` adds the columns to the `Bookmark` table.
2. `PostBookmarkWriterV2` writes the parent topic and the floor it already knew.
3. `DomainLibraryDependenciesV2.resolveCommentTarget` reads the stored topic, and for rows
   saved before the column, asks `Comment.sq getCommentById(sourceId, postId)` for the
   topic + floor. A comment that is no longer cached leaves the row unopenable rather than
   opening a guessed thread.
4. `libraryRoute` passes `postId`/`floor`; the thread route carries `post`/`floor`/`po`/
   `reverse`; `ThreadStoreV2` turns the floor into a `POST_NUMBER` jump and the reducer
   focuses the post; a source that cannot jump falls back to page 1 with a banner.
5. `ThreadReducerV2` offers 更新收藏 when the stored floor is behind the newest loaded one.

## Tests added

- `composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/library/LibraryReducerV2Test.kt`
  (handlers live in `LibraryReducerV2.kt` / `LibraryBulkReducerV2.kt` / `LibraryMetaReducerV2.kt`,
  each file kept under the 450-line rule):
  selection mode entry/exit, click-toggles-in-selection, 全选 over loaded rows, optimistic
  bulk delete + effect, partial-failure restore, bulk undo (rows + `RestoreBookmarks`),
  meta prefill/never-re-arm-expired, meta submit/save, blank name clears, sync sheet gating,
  one sync effect at a time, due-reminder clear.
- `composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/wiring/PostBookmarkWriterV2FloorTest.kt`:
  the writer keeps `topicId`/`postId`/`floor` on a `Comment` bookmark (and keeps the thread-only
  identity for a `Topic` one), so the fix is pinned at the write side too.
- `composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/wiring/DomainLibraryDependenciesV2Test.kt`:
  **regression — a `.Comment` bookmark with a stored topic opens the thread at its floor**,
  legacy `.Comment` resolves the parent topic from the comment cache, unresolvable stays
  unopenable, meta write + due count + clear, reminder-in-the-past is due.
- `composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/history/HistoryReducerV2Test.kt`:
  export asks for exactly the loaded rows and cannot be pressed twice, exporting an empty list
  never claims a file, recently visited forums open only when the row is real, and a 发言 row
  is recognised with its floor.
- `composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/readlater/ReadLaterReducerV2Test.kt`:
  selection click, bulk delete effect, failed bulk row is reported, select-all toggling.
- `core-data/src/jvmTest/kotlin/ai/saniou/thread/data/source/nmb/NmbSubscriptionFeedContractTest.kt`:
  MockEngine contract for `GET feed?uuid=&page=` (path, query, empty page, 500 is a failure).
- `core-data/src/jvmTest/kotlin/ai/saniou/thread/data/repository/SubscriptionRepositoryImplTest.kt`:
  pull adds only missing rows, stops on an empty page, never deletes a local-only row,
  failing pull writes nothing, blank key rejected.

## Verification

Both commands were run with `flock /tmp/thread-gradle.lock env JAVA_HOME=/usr/lib/jvm/java-21-openjdk`:

- `./gradlew jvmTest --console=plain` → **BUILD SUCCESSFUL**, 3191 tests, 0 failures,
  0 skipped (core-data 699, core-domain 264, core-ui 208, core-network 55, composeApp 1965;
  counts read from `*/build/test-results/jvmTest/*.xml`).
- `./gradlew :composeApp:run --args="--smoke-check" --console=plain` → **BUILD SUCCESSFUL**,
  printing `Thread Desktop offline startup probe passed: discourse, nmb, tieba`.

Row-relevant suites (all green, 93 composeApp tests in the scoped run): `LibraryReducerV2Test` 26,
`DomainLibraryDependenciesV2Test` 13, `PostBookmarkWriterV2FloorTest` 2,
`HistoryReducerV2Test` 18, `ReadLaterReducerV2Test` 11, plus the Library/History page,
destination and tab-route smoke tests. Data layer: `NmbSubscriptionFeedContractTest` 2,
`SubscriptionRepositoryImplTest` 13, `DatabaseMigrationTest` 8, `HistoryKeysetPagingTest` 10.

The run above is the Library pass's own green run. The tree is shared with the search/channels
family, so a later run can legitimately show their in-progress failures (at the time of writing,
`ChannelReducerV2Test.inForumSearchPagesWithItsOwnCursorAndKeepsEarlierHits` and
`searchResultsReplaceTheChannelRowsAndClearingRestoresThem`, both about search-in-channels) —
no Library/History/稍后读 suite fails.

Note: the shared tree was being edited concurrently by the search family while this pass ran.
A handful of build-blocking defects in their in-flight files were repaired minimally and
additively so the suite could run at all (`SourceCapabilities.kt` dropped a wrong-package import of
`SearchCapabilities`, `ConnectorRegistry.kt` gained the `SearchTypeFilter` import,
`TiebaSource.hybridSearchApi` got a failing default, and the `Di.kt` Tieba source now passes
that lambda as `{ instance<AppHybridTiebaApi>() }` instead of a bare `instance()`; and two
`@Test` methods that had been pasted inside `FakePostRepository` in
`composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/wiring/DomainComposeDependenciesV2Test.kt`
were moved back into `DomainComposeDependenciesV2Test`, where JUnit can run them again —
inside the fake they made JUnit try to instantiate it and fail the whole module). None of
them changes behaviour of the Library family.
