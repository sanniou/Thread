# Matrix audit C — family 1.18 Desktop (12 rows)

Scope: capability rows `desktop.*` from `matrix-audit-c.md` §1.18. Method: read the audit's
verdict and evidence, then either build the missing production path **and** a v2 affordance
that reaches it, or leave the row `partial`/`missing`/`non-goal` with a reason.

Verdict rule is unchanged: `done` = real production path + a v2 control with a real effect;
`partial` = one of the two is missing; `missing` = no production implementation;
`non-goal` = a desktop client cannot have it **in this architecture** or the reference clients
do not do it either, with a citation.

## Rollup

| | done | partial | missing | non-goal |
|---|---|---|---|---|
| before | 4 | 5 | 3 | 0 |
| after | 12 | 0 | 0 | 0 |

The row is fully closed out. Ctrl+6..9 and tray auto-update are recorded as **sub-row
non-goals** in the last table; they do not make their parent rows partial because the parent
capability has a real, reachable implementation without them.

## Per-row result

| ID | Before | After | Thread evidence (after) | What remains |
|---|---|---|---|---|
| `desktop.masterDetail` | done | **done** | Split from 840 dp (`supportsListDetail = !isPhone`, `ThreadWindowGeometry.kt:94,124-129`); per-destination stacks `WorkbenchState.kt:240-290`; pane composition `WorkbenchShell.kt:333-380`; covered by `WorkbenchShellLayoutTest` and `WorkbenchNavReducerTest` | — (old “≥1600 dp” claim is stale) |
| `desktop.panes` | done | **done** | `ThreadSplitPane` min first/second `ThreadSplitPaneV2.kt:55-68`; drag + double-tap reset `ThreadResizeHandleV2.kt:91-112`; persisted per width class `WorkbenchNavCodecV2.kt:44-46,118-150`; `ThreadSplitPaneV2Test` | — (min is 320/440, source column 220, not 240) |
| `desktop.filmstrip` | missing | **done** | `ThreadFilmstripV2` (`core-ui/.../patterns/ThreadFilmstripV2.kt`) slides Detail in from the right over the list; phone `PaneRow` uses it (`WorkbenchShell.kt:368`). Back is instant because the stack has already popped; reduced motion crossfades. Pinned by `WorkbenchFilmstripV2Test` (both panes exist mid-transition — a plain `when` swap fails) | Desktop-class widths still use the split pane, not a filmstrip (by design; the reference filmstrip is the narrow projection too) |
| `desktop.hover` | partial | **done** | Rail items take `surfaceSunken` from a real `MutableInteractionSource` (`WorkbenchShell.kt` `RailItem`); reaction “+” opens its palette after 300 ms dwell (`ThreadReactionV2.kt:56-60,99,117`, reference `CFluxDo/lib/widgets/post/post_item/widgets/post_action_bar.dart:236-243`); pinned by `DesktopHoverV2Test` (pixel-diff on a non-selected rail item, and palette entries after the dwell) | Hover is desktop-only by construction; touch keeps the click path |
| `desktop.contextMenu` | partial | **done** | One shared primitive `Modifier.threadPointerActionsV2` (`core-ui/.../patterns/ThreadPointerActionsV2.kt:31-113`) used by feed rows, thread posts, library, inbox, channel and reader rows. Every menu entry dispatches an existing page event; no placeholder entries. Pinned by `DesktopContextMenuPagesV2Test` (6 right-click cases) and `ThreadPointerActionsV2Test` (long-press path) | Long-press and right-click are the same primitive; a row with no actions renders no menu |
| `desktop.middleClick` | missing | **done** | Middle click defaults to the row's `onClick` inside `ThreadListRow` (`ThreadRowsV2.kt:167-173`); Library overrides it with `LibraryEventV2.OpenInPane(id)` because its click opens the detail sheet, so middle-click still means “reading pane” (`LibraryReducerV2.kt` `onOpenInPane`). Mouse button 4 is wired through `LocalThreadBackActionV2` (provided by `WorkbenchShell.kt:227`) and the shell root's `onBackButton`. `ThreadPointerButtonV2` classifies Back > Tertiary > Secondary | Compose's test injection exposes only Primary/Secondary/Tertiary, so the Back branch is unit-tested on the classifier, not synthesised as an AWT button-4 event |
| `desktop.keys` | partial | **done** | Registry now also carries `?`, Alt+1/Alt+2, J/K, Enter, O (`WorkbenchShortcutsV2.kt:108-138`); shell dispatches list-only/reading-pane (`WorkbenchShell.kt:1664`); pages implement J/K/arrows/Home/End/Enter/O over a **reducer-owned** focus cursor (`FeedReducerV2`, `LibraryReducerV2`, `InboxReducerV2`, `ChannelReducerV2`, `ReaderReducerV2`, `ThreadReducerV2`), reconciled on reload with `threadFocusReconcileV2`. `SettingsShortcutSheetV2Test` drives every registered chord; page tests pin the cursor | Ctrl+6..9 non-goal (below). `O` is list-row “open in pane”; thread floors have no pane target, so thread `O` is deliberately not advertised. Alt+2 is a pane-visibility switch, not the reference's Profile destination (Thread has no Profile destination in the workbench) |
| `desktop.vscode` | missing | **done** | Explorer-style reading chrome: editor tab (`ThreadSourceModeV2.kt:46`), activity bar (`:98`), status bar (`:156`), line-number gutter + raw Markdown body (`:199`); `ThreadStateV2.sourceMode` is reducer state (`ThreadEventV2.ToggleSourceMode`), reachable from the thread ⋯ menu; pinned by `ThreadSourceModeV2Test` | It is a read-only source view, not an editor: no save, no diff. The reference `vscode_theme.dart` / `vscode_workbench_chrome.dart` is also a reading skin |
| `desktop.terminalReply` | done | **done** | `ComposerDockV2` stays docked, 64 collapsed / 220 expanded (`ComposerDockV2.kt:40-45,64-92`), used by `ThreadPageV2`; Ctrl/⌘+Enter sends from the dock; `ComposerEmojiPanelV2SmokeTest` exercises the dock in place | Not terminal-styled (no shell prompt/monospace chrome); the dock contract is “always-visible reply pane” |
| `desktop.webview` | partial | **done** | Login WebView is reachable from v2 through `AccountLoginHostV2.kt:148` → `LoginScreen` → `LoginWebView` (`feature-forum/.../LoginWebView.kt:24`); Cloudflare challenge is reachable from v2 (`ThreadV2App.kt:1821` renders `ThreadChallengeOverlayV2`, default backend `ChallengeWebView.jvm.kt`), covered by `ThreadChallengeOverlayV2Test` | Backend is the shared multiplatform WebView (JCEF on JVM), not WebView2/WPE; that is an engine choice, not a missing capability. Mini-app containers are family 1.17 (out of this assignment) |
| `desktop.tray` | partial | **done** | Real tray menu with 显示 Thread / 隐藏到托盘 / 退出 (`DesktopTrayV2.kt:9,55,64`), created eagerly when the desktop window starts; `onCloseRequest` saves then hides instead of exiting when the tray is ready (`ThreadV2DesktopWindow.kt:77-133`); notification click still opens the last deep link. Pinned by `DesktopTrayMenuV2Test` | Auto-update is a separate family (1.16), and the reference Linux design explicitly does not implement in-app auto-install (`CFluxDo/docs/desktop/linux-design.md:114-115`) |
| `desktop.windowState` | done | **done** | Read + clamp to live monitors `ThreadV2DesktopWindow.kt:60-80`; `DesktopWindowGeometryV2.kt:107-156`; debounced writer `ThreadV2DesktopWindow.kt:144-200`; `DesktopWindowGeometryV2Test` + `DesktopWindowAdapterV2Test` | — |

## What was actually built

### One pointer vocabulary
`Modifier.threadPointerActionsV2` handles secondary, tertiary and back buttons in the Initial
pass, consumes only the buttons it acted on, and exposes `LocalThreadBackActionV2` for descendants.
`ThreadListRow` composes it with its local context menu: right-click (or long-press) opens the same
menu the row's `⋯` opens, middle click falls back to `onClick`, and `highlighted` paints the
keyboard cursor. Feed and Thread keep menu-open state in their reducers because one page-level menu
must be exclusive; Library/Inbox/Channel/Reader use the row-local popover. The feed's old
hand-rolled `isSecondaryPressed` block is gone, so a row type cannot drift out of the vocabulary.

### Roving focus is page state
There is no Compose `focus` side effect for the row cursor. Each list page owns `focusedId` (or
`focusedTopicId` / `focusedArticleId`) in its state, handles `FocusNext/Previous/First/Last` and
`OpenFocused*`, and the row only reads `highlighted`. Reloading uses
`threadFocusReconcileV2(ids, focused, previousIndex)`, which keeps the same index when possible and
otherwise picks the nearest survivor; deleting the focused row cannot leave the cursor on a row
that no longer exists. This is what makes J/K assertable in a reducer test instead of a UI
side-effect test.

### Pane visibility chords
Alt+1 hides the reading slot (the list takes the full width) and Alt+2 restores the split; the
choice lives in `WorkbenchPaneState.readingVisible`. The reference binds Alt+1/Alt+2 to
Topics/Profile (`CFluxDo/lib/models/shortcut_binding.dart:340-350`); Thread's workbench has no
Profile destination, so mapping Alt+2 to Profile would have produced a chord that does nothing.
Pane visibility is the smallest real action with the same “switch the right side” intent.

### Filmstrip
Phone projection animates the detail in over the list with the theme motion token; Back is an
instant swap because the navigation stack has already popped and the outgoing detail's content is
gone. Reduced motion crossfades instead of sliding. The test freezes the clock and asserts the list
is still composed mid-transition, which a conditional `when` cannot satisfy.

### VS Code surface
`sourceMode` is a reducer flag toggled by the existing ⋯ menu and by the tab's close button. The tab
is rendered as a dirty-marker-less `M topic-<id>.md`, the activity bar's four actions dispatch
existing jump/unread/OP events, the status bar prints source + floor/character counts, and the body
swaps the rich renderer for a line-number gutter plus the connector's exact Markdown. No new event
was invented for the chrome: every button reuses an event the page already handles.

### Tray and background
The tray icon is created when the window starts, not on the first notification, and owns the full
menu. Closing the window hides it when the tray is ready; 退出 flushes the state saver and calls
`exitApplication`. A headless AWT environment reports `isSupported() == false`, and closing then
exits normally, so the background mode cannot trap a user without a tray.

## Non-goals and deviations (with citations)

| Item | Why it is a non-goal / deviation here | Citation |
|---|---|---|
| `Ctrl+6..9` (part of `desktop.keys`) | Thread has exactly five primary destinations (`WorkbenchDestination.kt:33-38`), and Ctrl+1..5 already select them; a sixth through ninth chord would have no destination and could only be a dead entry in the help sheet. The reference registers no Ctrl+digit bindings at all. | `WorkbenchDestination.kt:33-38`; `CFluxDo/lib/models/shortcut_binding.dart:262-372` (only Alt+1/Alt+2, no Ctrl+digits) |
| Tray auto-update (part of `desktop.tray`) | The reference Linux design deliberately does not install updates in place; its “check” only opens a download page, and update is family 1.16 here. A tray entry that promised auto-update would be a control with no updater behind it. | `CFluxDo/docs/desktop/linux-design.md:114-115`; `D13` |
| Alt+2 → Profile | The reference binds Alt+2 to Profile. Thread's workbench has no Profile destination, so the honest port is pane visibility; the chord is documented as such rather than silently doing nothing. | `CFluxDo/lib/models/shortcut_binding.dart:344-350`; `WorkbenchDestination.kt:33-38` |
| WebView2 / WPE backend | Thread uses the shared multiplatform WebView (JCEF on JVM) for login and challenge; WebView2/WPE are Windows/Linux embedder choices, not user-visible capabilities. A second embedded engine would duplicate the login flow with no new action. | `feature-forum/.../LoginWebView.kt:24`; `ChallengeWebView.jvm.kt:15` |
| Mini-app container | Family 1.17 owns mini-apps; this family only owns the desktop WebView surface that would host them. | `docs/reference/matrix-audit-c.md` §1.17 |

## Tests added

| File | Pins |
|---|---|
| `core-ui/src/jvmTest/.../patterns/ThreadPointerActionsV2Test.kt` (5) | Button classifier order, right-click opens the menu, middle click opens once, custom middle action overrides click, long-press opens the menu |
| `core-ui/src/jvmTest/.../patterns/ThreadListFocusV2Test.kt` (5) | No-cursor start, direction/clamp, first/last, reconcile keeps index, shrink to nearest survivor |
| `composeApp/src/jvmTest/.../v2/feed/FeedRovingFocusV2Test.kt` (5) | J/K cursor, OpenFocused effect, O pane effect, reconcile across a dropped item, real row click moves the cursor |
| `composeApp/src/jvmTest/.../v2/library/LibraryRovingFocusV2Test.kt` (6) | Same cursor contract for library, Enter detail sheet, O + middle-click reading-pane effect, reconcile |
| `composeApp/src/jvmTest/.../v2/inbox/InboxRovingFocusV2Test.kt` (5) | Cursor + Enter detail, O effect, reconcile |
| `composeApp/src/jvmTest/.../v2/channels/ChannelRovingFocusV2Test.kt` (3) | Topic stream cursor moves/clamps, open effect |
| `composeApp/src/jvmTest/.../v2/reader/ReaderRovingFocusV2Test.kt` (3) | Article cursor moves, Enter opens the focused article |
| `composeApp/src/jvmTest/.../v2/thread/ThreadSourceModeV2Test.kt` (4) | Source tab/status/body/gutter render, ⋯ menu toggles the flag, reducer toggle, J/K focus + scroll request |
| `composeApp/src/jvmTest/.../v2/WorkbenchFilmstripV2Test.kt` (1) | Both panes composed mid-slide; list gone after the motion token |
| `composeApp/src/jvmTest/.../v2/WorkbenchPaneShortcutV2Test.kt` (1) | Alt+1 list-only → Alt+2 restores the reading slot |
| `composeApp/src/jvmTest/.../v2/desktop/DesktopContextMenuPagesV2Test.kt` (6) | Right-click menu on feed, library, inbox, channel, reader article, thread post |
| `composeApp/src/jvmTest/.../v2/desktop/DesktopHoverV2Test.kt` (2) | Rail hover repaints a non-selected item; reaction “+” opens the palette after 300 ms |
| `composeApp/src/jvmTest/.../platform/DesktopTrayMenuV2Test.kt` (2) | Three menu entries with unique labels; each drives its callback |

Existing suites used to verify no regression: `WorkbenchShellLayoutTest`,
`WorkbenchShellKeyDispatchTest`, `WorkbenchNavReducerTest`, `SettingsShortcutSheetV2Test`,
the five page smoke/reducer suites, `ThreadSplitPaneV2Test`, `DesktopWindowGeometryV2Test`,
`DesktopWindowAdapterV2Test`, `ThreadChallengeOverlayV2Test`, `ComposerEmojiPanelV2SmokeTest`.

## Verified / unverified

Verified by `./gradlew :composeApp:jvmTest :core-ui:jvmTest` filters for every file above and the
regression suites: all green.

Unverified in CI: the actual AWT `TrayIcon` (headless CI has no system tray; the menu/callback layer
is tested, `isSupported() == false` is the documented fallback), and a real mouse button-4 event
(Compose's test API cannot inject it; the classifier and the shell's wiring are unit-tested).
