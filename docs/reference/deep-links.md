# Thread link grammar

Every link Thread accepts is parsed by one function:
`WorkbenchDeepLinkV2.parse` in
`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/shell/WorkbenchEntryV2.kt`.
Nothing else in the app parses an entry URL, so this document and that parser
cannot drift: `WorkbenchDeepLinkV2Test` asserts every host listed here parses.

## Where links come from

| Source | Path | `AppEntrySource` |
|---|---|---|
| OS launch argument (`thread …`, a `.desktop` `Exec=` line, a browser handler) | `composeApp/src/jvmMain/kotlin/ai/saniou/thread/main.kt` → `enqueueLaunchArgs` | `LAUNCH_ARG` |
| Tray balloon click | `DesktopSystemNotificationService.notify(deepLink = …)` → `AppEntryController` | `NOTIFICATION` |
| Clipboard intake offer | `ClipboardIntakeHostV2` → `AppEntryController` | `EXTERNAL` |
| In-app "copy link" round-trip, tests, previews | `AppEntryController.open(url)` | `EXTERNAL` |

Entries are a buffered one-shot queue (`AppEntryController`), consumed exactly
once by the shell host. An entry that arrives before the session is ready is
held, not dropped (see "Session gate" below).

## `thread://` hosts

The scheme is `thread://` (case-insensitive). Path segments are positional;
unknown segments are an error, never a guess.

| Link | Lands on | Notes |
|---|---|---|
| `thread://home` | Home | |
| `thread://channels` | Channels | |
| `thread://feed` | Feed | |
| `thread://library` | Library · 收藏 | same as `thread://library/saved` |
| `thread://library?tab=saved\|history\|read-later` | Library tab | spec §4.7 spelling |
| `thread://library/history` | Library · 历史 | path alias for the tab |
| `thread://history` | Library · 历史 | legacy alias |
| `thread://read-later` | Library · 稍后读 | `readlater` also accepted |
| `thread://inbox` | Inbox | the tray inbox notification uses this |
| `thread://chat` | Chat list | |
| `thread://chat/{channelId}` | that conversation | |
| `thread://channel/{sourceId}/{channelId}` | channel browse | |
| `thread://forum/{sourceId}/{topicId}` | thread reader | ids come from the link, never invented |
| `thread://topic-hub/{sourceId}/{topicId}` | topic hub | |
| `thread://reader/{articleId}` | reader article | reader articles live in the `feed` namespace |
| `thread://user/{sourceId}/{userId}` | profile | |
| `thread://social` | social timeline | inside the Feed destination |
| `thread://social/{sourceId}/{postId}` | one social post | |
| `thread://search` | search page, empty field | |
| `thread://search?q={query}` | search page with that query | |
| `thread://compose` | composer, no channel | |
| `thread://compose/{channelId}` | composer, channel preselected | |
| `thread://settings` | Settings | |
| `thread://browser?url={http(s) url}` | in-app browser | the only host that takes a URL argument |

Malformed links (missing ids, unknown host, unknown library tab) are reported in
a toast (`无法打开此链接：…`) instead of opening a route with an invented id.

## http(s) links

`http://` and `https://` are not routed by string: `ContentLinkRepository`
decides whether the URL addresses local content (a topic, a comment, an
article, a social post) or belongs outside the app. A local hit opens the v2
route; anything else goes through the link policy (see the link policy in
`docs/design/thread-3.0-ui-contract.md`).

## Session gate

An entry that needs a source (forum/reader/social/channel/user) is held while
the account store has not loaded its accounts yet, so a cold start from a
notification does not land on a signed-out page and then bounce. The gate is
`isEntrySessionReadyV2(accountLoaded, sourceCount)`; when it turns true the
buffered entries are applied in arrival order.

## OS scheme registration

A dev build is started from a terminal or an IDE, so nothing registers
`thread://` with the OS. The packaged desktop app is produced by
`compose.desktop.application.nativeDistributions` (jpackage), which cannot write
a MIME handler; registering the scheme needs a hand-written `.desktop` entry
(`MimeType=x-scheme-handler/thread;` plus `Exec=… %u`) shipped beside the
package. That is a packaging task, not an app capability, and is deliberately
not done here — the parser, the argv path and the documented grammar above are
what the app itself owns.
