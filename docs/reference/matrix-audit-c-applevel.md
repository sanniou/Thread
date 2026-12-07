# Family 1.19 — app-level / platform

Row-by-row result for the sixteen capabilities in `matrix-audit-c.md` §1.19. References were read
as behaviour/protocol evidence only: `CFluxDo` (Flutter, Discourse), `lightdao` (Flutter, NMB) and
`TiebaLite-4.0-dev` (Kotlin/Java Android, Tieba). No code was copied.

Thread is a **desktop-first** product: Android/iOS still ship the legacy shell, and Android/iOS
verification was explicitly abandoned. A row is therefore only `done` when the *desktop* path is
real and testable; Android-only platform concepts are `non-goal` with the citation that proves the
reference clients treat them as platform plumbing rather than product features, plus what a desktop
equivalent is (or why none exists).

Rollup: **10 done / 0 partial / 0 missing / 6 non-goal** (was 0/6/10/0).

| ID | Verdict | Evidence | What remains |
|---|---|---|---|
| `app.deepLinks` | **done** | `WorkbenchEntryV2.kt:73-192` parses `thread://` for home, channels, feed, library (+`?tab=`), history, read-later, inbox, settings, chat, chat/{id}, forum/{src}/{topic}, reader/{id}, **channel/{src}/{id}**, **topic-hub/{src}/{id}**, **user/{src}/{id}**, **search?q=**, **compose[/{channel}]**, **browser?url=**, social, social/{src}/{post}; a missing id is reported (`Unsupported`), never guessed. http(s) is classified here and resolved against the local DB by `ContentLinkRepositoryImpl`, so a link can never silently become a browser route. Query values are percent-decoded (`percentDecodeV2`, UTF-8 aware, `+`→space, malformed escapes kept literal). Grammar documented in `docs/reference/deep-links.md`. Tests: `WorkbenchDeepLinkRoutesV2Test` (12), `WorkbenchEntryV2Test` (20, pre-existing). | OS scheme registration is **not** done: jpackage `nativeDistributions` cannot write a MIME handler, and a hand-written `.desktop` (`MimeType=x-scheme-handler/thread;`, `Exec=… %u`) would have to ship beside the package. `argv` and in-app entries are the real paths today; the packaging task is recorded in `deep-links.md`, not faked. |
| `app.pendingLink` | **done** | Entry routing extracted to `WorkbenchEntryHostV2.kt:27-82`: while `sessionReady` is false nothing is collected, and because `AppEntryController` is a buffered channel the entry **waits** instead of being dropped. `ThreadV2App.kt:1190` derives the gate from `accountState.loaded` (true when the host has no account store). Tests: `WorkbenchEntryHostV2Test.anEntryArrivingBeforeTheSessionIsReadyIsHeldAndAppliedAfterwards`, `anEntryIsAppliedExactlyOnceEvenAfterTheGateFlipsBackAndForth`. | — |
| `app.clipboardIntake` | **done** | Real clipboard read: `ClipboardIntakeEffectV2.kt:32-66` reads once on cold start and again on window-focus regain (250 ms poll, 400 ms debounce), through `rememberClipboardReaderV2` → `LocalClipboardManager.getText()`. `extractClipboardLinkV2` finds a link inside surrounding prose and trims trailing punctuation; `clipboardFingerprintV2` normalizes scheme/host case, default port, fragment and trailing slash. Offer card `ClipboardOfferCardV2` is non-blocking with 打开 / 取消 / 不再提示; suppression is persisted under `clipboard_suppressed_links_v1`, bounded to 64 oldest-first; the *offer* itself is deliberately not persisted. Mounted only when the host installed a store, from `AppLevelOverlaysV2.kt:49` (wired at `ThreadV2App.kt:1978`). Tests: `ClipboardIntakeReducerV2Test` (6), `ClipboardLinkExtractionV2Test` (6), `ClipboardIntakeEffectV2Test` (5), `ClipboardOfferCardV2Test` (4). | No clipboard read while the switch is off — asserted, not assumed (`aDisabledIntakeNeverReadsTheClipboard`). |
| `app.linkPolicy` | **done** | `LinkRiskV2.kt` classifies Trusted/Normal/Risky/Dangerous/Blocked with the reference rule grammar (`^regex`, `**keyword`, `*.domain`, `host/path/*`, bare host), priority blocked > dangerous > risky > trusted; loopback/private hosts are `Risky` (a self-hosted forum is legitimate), never `Blocked`. `LinkPolicyReducerV2` raises a pending link when the risk requires asking and opens straight through when a remembered preference answers; risky/dangerous/blocked always ask, and `Resolve` on a blocked link opens nothing. `LinkConfirmSheetV2` renders both real destinations plus 取消, and for `Blocked` renders **no** open button at all. Preference + rules persist (`link_open_preference_v1`, `link_rules_v1`); "以后都在应用内打开" is offered only for Normal/Trusted. "In app" becomes the browser route through `LinkPolicyControllerV2.inAppRequest` (reducer stays pure). Tests: `LinkRiskV2Test` (9), `LinkPolicyReducerV2Test` (7), `LinkPolicyStoreV2Test` (3), `LinkConfirmSheetV2Test` (4). | No rule-editing UI: `SetRules` exists and persists, but a settings surface would live in `composeApp/.../v2/settings/**`, which another agent owns. The classifier, the store and the sheet are complete; only the editor is absent, and it is not advertised anywhere. |
| `app.browser` | **done** | Real destination, not an overlay: `WorkbenchRoutes.Browser` + `WorkbenchRoutes.browser(url)` (`WorkbenchState.kt:73-76,196-199`), rendered in the reading pane (`ThreadV2App.kt:1953`) on the already-shipped `compose-webview` 2.0.3 desktop engine (`InAppBrowserSurfaceV2.jvm.kt`). Address bar with host label, 重新加载 (re-keys the surface so the engine is genuinely recreated), 在浏览器中打开; `normalizeBrowserAddressV2` upgrades a bare host to https and refuses `javascript:`/`file:`/`thread:`/`about:`. The route survives a restart through `WorkbenchNavCodecV2` (and a corrupted non-http address is refused on decode). A load failure is reported from an effect and hands the exact URL to the OS handler. Android/iOS actuals report `supported = false` and the page shows 此版本没有内置浏览器 with a real action — no empty WebView. Tests: `BrowserAddressV2Test` (4), `BrowserReducerV2Test` (6), `BrowserPageV2Test` (5). | **No bookmarks / history / downloads.** `webview-desktop.jar` 2.0.3 has no download API (verified by listing the jar: no `download` class) and this page persists no history, so those three buttons would be dead controls. CFluxDo does ship them (`lib/pages/my_browser_page.dart`, `download_list_page.dart`), so this is a genuine gap against the reference — recorded as a gap, not called a non-goal. |
| `app.shareTarget` | **non-goal** | Inbound `ACTION_SEND` does not exist in any reference client: `CFluxDo/android/app/src/main/AndroidManifest.xml` has only `ACTION_VIEW` filters plus a `fluxdo`/`discourse` scheme filter and **no** `ACTION_SEND` intent-filter (`ACTION_SEND` appears only outbound at `android/app/src/main/kotlin/com/github/lingyan000/fluxdo/PublicFileChannel.kt:329`); `lightdao` and `TiebaLite` are the same (TiebaLite `PhotoViewActivity.kt:212` is outbound). The desktop equivalent already exists: `main.kt:134` `enqueueLaunchArgs` accepts `thread://`/`http(s)` argv **and** a real file path (read and routed as `FILE_IMPORT`), i.e. "open with" / drop-on-icon. | A full inbound share *receiver* would require an Android activity + intent-filter and an iOS share extension, neither of which any reference client has and neither of which the desktop product can use. What a desktop "receive" would still need: a file-drop target on the window (`onDropTarget`), which is a separate gesture (§4) rather than a share target. |
| `app.launcherShortcuts` | **non-goal** | Android launcher concept, implemented only by the Android-only Tieba client: `TiebaLite-4.0-dev/app/src/main/res/xml/shortcut_new.xml` (static shortcuts + `ic_shortcut_*` mipmaps). Neither shipped Flutter client has a shortcuts xml or `ShortcutManager` call. Desktop equivalent is the OS-level app menu / jump list, which jpackage does not expose. | Would need `res/xml/shortcuts.xml` + `ShortcutManagerCompat` on an Android surface that does not ship v2, plus launcher icons per shortcut. Nothing to build for a desktop-first product. |
| `app.qsTile` | **non-goal** | Android quick-settings concept, Tieba-only: `TiebaLite-4.0-dev/app/src/main/java/.../services/OKSignTileService.java` (a real `TileService`). Absent from `CFluxDo` and `lightdao` manifests entirely. | Would need a `TileService` + `android.permission.BIND_QUICK_SETTINGS_TILE` on Android, bound to a sign-in action that is itself Android-only in the reference. No desktop equivalent exists (desktop has no quick-settings surface). |
| `app.notifChannel` | **done** | Desktop equivalent implemented as a real notification *category*: `core-ui/.../platform/AppEntry.kt` `enum NotificationCategory { Inbox, Chat, Download, System }`, `SystemNotificationService.notify(..., category)`; `DesktopSystemServices.kt:192` maps it to `TrayIcon.MessageType` (Inbox/Chat→INFO, Download→WARNING, System→NONE) — a total `when`, so the parameter is always read and a future producer cannot silently inherit the inbox severity. `ShellBootstrapCoordinator.kt:145` is the one producer today and sends `Inbox`; the tray balloon is the desktop surface. The other three categories are declared so the mapping is total, and are **not** produced by anything yet (the update download lives in 1.16, which another agent owns) — no UI renders them. Tests: `DesktopNotificationCategoryV2Test` (3), `ShellBootstrapCoordinatorTest` (13, updated). | AWT has no channel registry, so "channel" here means balloon severity, not per-channel user muting. Per-channel muting would need a settings surface (not owned by this family) and a store; the severity split is what exists today and it is visible. |
| `app.backgroundJob` | **done** | The 15-min in-process loop is unchanged (`ShellBootstrapCoordinator.kt`, `ThreadV2BackgroundRefresh.kt`), but it is now **gated**: `RefreshGateV2` / `PersistedRefreshGateV2` (`RefreshGateV2.kt`) persists the last completed tick under `background_refresh_last_tick_v1`, and `DesktopBackgroundRefreshBridge` runs every tick through `runGatedRefreshV2`. A restart inside the interval skips the tick; a clock that moved backwards still refreshes (a negative elapsed time counts as due); a skipped tick does not overwrite the recorded time. Wired in `main.kt:102-119` with the real `SettingsRepository`. Tests: `RefreshGateV2Test` (7). | No OS scheduler (`JobScheduler`/`WorkManager`/launchd): the process must be alive, which is what the tray provides. Network constraint is not enforced by the OS; each collaborator already records its own failure. |
| `app.widget` | **non-goal** | Home-screen widget: absent from all three references. No `AppWidgetProvider` and no `appwidget` receiver in `TiebaLite-4.0-dev/app/src/main` (its receivers are `BootCompleteSignReceiver` and `AutoSignAlarm` for sign-in), and no `Glance`/`home_widget` in either Flutter client. | Would need `AppWidgetProvider` + `RemoteViews` layout on Android, and there is no desktop equivalent (desktop "widgets" are separate apps). Not a product feature Thread is missing. |
| `app.predictiveBack` | **non-goal** | Android-14 platform concept. `CFluxDo/android/app/src/main/AndroidManifest.xml` and `lightdao/android/app/src/main/AndroidManifest.xml` both set `android:enableOnBackInvokedCallback="true"`, and `lightdao/lib/main.dart:158,171` installs `PredictiveBackPageTransitionsBuilder()`; `CFluxDo` goes further with `PredictiveBackOverlayHandler` (`lib/widgets/layout/pane_projection_back_scope.dart:69-83`). Both are Android-gesture plumbing. | Desktop has no system back gesture. The equivalent — a back *action* that closes the topmost layer in a fixed ladder — already exists and is tested (`WorkbenchShortcutsV2` Esc/Back, `reduceWorkbenchNav` `back()`: shortcut help → palette → search → stack pop). An Android `OnBackInvokedCallback` would need a v2 Android shell, which does not exist. |
| `app.edgeToEdge` | **non-goal** | Android system-bar concept: `CFluxDo/lib/main.dart:213,289` and `lightdao/lib/main.dart:36` call `SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge)` — both guarded by `Platform.isAndroid` in CFluxDo's case. Desktop windows have no status/nav bars to draw under. | The part that does apply on desktop is IME/inset padding on composer surfaces, which already exists (`ChatComposerV2.kt:93`, `ComposerDockV2.kt:77`, `SocialReplyComposerV2.kt:81`). System-bar insets and contrast enforcement would need an Android v2 shell. |
| `app.multiWindow` | **done** | The row is "state survives resize/split". `WorkbenchShell` reclassifies live through `classifyThreadWindowV2` without touching navigation; per-width pane geometry, source column and window placement are persisted (`WorkbenchNavCodecV2`, `DesktopWindowGeometryV2`) and restored on the first frame. Tests: `WorkbenchResizeStateV2Test` (2) — one nav state held across Desktop→Phone→Studio keeps the same route, the same stack depth and the same selected source, while only the pane projection changes; `WorkbenchShellLayoutTest` (11, pre-existing) covers the breakpoints and restored widths. | A **second top-level window** is deliberately not built: neither reference ships one (no `multi_window`/`window_manager` dependency in `CFluxDo/pubspec.yaml` or `lightdao/pubspec.yaml`, and no second-window API in either codebase). Persisted placement + pane geometry already give a restart the same layout, so the observable user value of the row is met without a second scene. |
| `app.crashReport` | **done** | Real capture point: Compose 1.13 desktop has no composition-error boundary (`ui-desktop` contains no `CompositionErrorBoundary`; only tooling's `CompositionErrorContext`), so the honest boundary is `LocalWindowExceptionHandlerFactory` / `WindowExceptionHandler` — `DesktopCrashHandlerV2.jvm.kt` installs it and reports into `CrashStateHolderV2`; `CrashBoundaryV2` renders `CrashFallbackV2` for the shell and 重试 re-keys the subtree by `caughtCount` so the content composes a genuinely fresh instance. The fallback shows the real class + first message line and offers **no** "send report" button (nothing uploads). `ThreadV2DesktopWindow.kt:83,149` creates the holder outside the window composition so handler and boundary share one instance. Tests: `CrashReducerV2Test` (5) + `CrashBoundaryV2Test` (4) — fallback renders, retry re-composes, no upload button, ids stay distinct across retries. | Nothing is persisted or uploaded. An uncaught failure outside the shell (e.g. in the tray) still uses the default AWT path. |
| `app.perfGuards` | **done** | Real frame monitor: `rememberFrameStatsV2` (`FrameStatsMonitorV2.kt:23-62`) awaits `withFrameNanos` in a loop and records each frame's total and work time; budget is `1e9/refreshRate + 1_700_000` ns — the same 1.7 ms slack CFluxDo uses (`lib/utils/frame_jank_monitor.dart`, `_budgetSlackUs = 1700`) so both classify a frame identically. `FrameStatsOverlayV2` shows 预算 / 最慢 / 掉帧 plus the last three samples, and says 等待第一帧… instead of inventing 0 fps. `PerfOverlayHostV2` returns **before** the monitor when disabled, so the loop does not exist; the switch is the ⋯ menu's 帧诊断 item, persisted under `perf_overlay_enabled_v1`, and the item itself only renders when the host installed a diagnostics store. Tests: `FrameStatsV2Test` (5), `ShellDiagnosticsReducerV2Test` (3), `PerfOverlayHostV2Test` (4), `ShellDiagnosticsMenuV2Test` (2). | No jank export file (CFluxDo writes `snapshotFile()`/`exportText()`); the overlay is live-only. Frame *build* vs *raster* is not split, because Compose's `withFrameNanos` gives one frame callback rather than Android's `FrameMetrics`. |

## How this was verified

```
flock /tmp/thread-gradle.lock env JAVA_HOME=/usr/lib/jvm/java-21-openjdk \
  ./gradlew :composeApp:jvmTest --console=plain
```

`BUILD SUCCESSFUL`, 289 suites / **2369 tests**, 0 failures (whole `:composeApp` jvmTest task, not
only the new classes; the task is shared with other in-flight work, so the total moves — the
per-class numbers below are what this family added). **111 of those tests are new**, in 22 classes across 17 files:

| Test class | Tests | Row |
|---|---|---|
| `WorkbenchDeepLinkRoutesV2Test` | 12 | `app.deepLinks` |
| `WorkbenchEntryHostV2Test` | 5 | `app.pendingLink` |
| `ClipboardIntakeReducerV2Test` | 6 | `app.clipboardIntake` |
| `ClipboardLinkExtractionV2Test` | 6 | `app.clipboardIntake` |
| `ClipboardIntakeEffectV2Test` | 5 | `app.clipboardIntake` |
| `ClipboardOfferCardV2Test` | 4 | `app.clipboardIntake` |
| `LinkRiskV2Test` | 9 | `app.linkPolicy` |
| `LinkPolicyReducerV2Test` | 7 | `app.linkPolicy` |
| `LinkPolicyStoreV2Test` | 3 | `app.linkPolicy` |
| `LinkConfirmSheetV2Test` | 4 | `app.linkPolicy` |
| `BrowserAddressV2Test` | 4 | `app.browser` |
| `BrowserReducerV2Test` | 6 | `app.browser` |
| `BrowserPageV2Test` | 5 | `app.browser` |
| `DesktopNotificationCategoryV2Test` | 3 | `app.notifChannel` |
| `RefreshGateV2Test` | 7 | `app.backgroundJob` |
| `WorkbenchResizeStateV2Test` | 2 | `app.multiWindow` |
| `CrashReducerV2Test` | 5 | `app.crashReport` |
| `CrashBoundaryV2Test` | 4 | `app.crashReport` |
| `FrameStatsV2Test` | 5 | `app.perfGuards` |
| `ShellDiagnosticsReducerV2Test` | 3 | `app.perfGuards` |
| `PerfOverlayHostV2Test` | 4 | `app.perfGuards` |
| `ShellDiagnosticsMenuV2Test` | 2 | `app.perfGuards` |

`ShellBootstrapCoordinatorTest` (13) was updated for the new `category` parameter.

Non-JVM targets are **not** verified from this machine: `:composeApp:compileAndroidMain` cannot run
(`SDK location not found`), and `:composeApp:compileKotlinIosSimulatorArm64` already fails before
`composeApp` is reached (`core-network` has no Native actuals for `HttpEngineFactory`,
`NetworkEngineCapabilities`, `ProxyProbe`, `WireUtils` — untouched by this work). The
android/ios `InAppBrowserSurfaceV2` actuals are therefore compile-checked by inspection only.

## Defects found while building this

1. **The link host could hand a `javascript:` URL to the OS.** `normalizeBrowserAddressV2` was applied
   when *navigating* but the 在浏览器中打开 button passed `state.url`, so an address typed but not
   submitted was never the risk — and once submitted, an unnormalized `draft` could still be shown.
   Fixed by deriving one `visibleAddress` (normalized draft while editing, else the committed URL) and
   using it for both the system handoff and the unsupported-platform action. Pinned by
   `BrowserPageV2Test.aNonHttpAddressIsRefusedByTheAddressBar`.
2. **A failed page load wrote state during composition.** `InAppBrowserSurfaceV2.jvm.kt` called
   `onOpenExternal` from the composable body, which mutates the page's `state` mid-composition.
   Moved into a `LaunchedEffect` guarded by a per-URL `reportedFailure` flag.
3. **`linkHostV2` returned the whole authority when there was no userinfo** —
   `substringBefore('@', missingDelimiterValue = authority)` is a no-op when `@` is absent, so
   `https://a.test:8443/x` reported `a.test:8443` as the host and the bare-host rule could not match.
   Fixed to `authority.substringAfterLast('@').substringBefore(':')`.
4. **`clipboardFingerprintV2` leaked the default port into the path.** It sliced `rest` by the
   *normalized* authority length, so `https://a.test:443/t/1` produced the path `:443/t/1` and
   `…/t/1` vs `…/t/1` from the bare host had different fingerprints. Fixed by keeping the raw
   authority for the split.
5. **Crash report ids collided after a retry.** `id = (state.report?.id ?: 0L) + 1L` restarts at 1
   once `report` is cleared, so two separate crashes could share an id (and a Compose `key`). Fixed
   to `state.caughtCount + 1L`, which never resets.
6. **The percent-decoder mangled multi-byte UTF-8 and mis-bounded the escape.** The first version
   appended each byte as its own `Char` (`%E4%B8%AD` became mojibake) and used the tautological
   condition `index + 2 < value.length + 1`. Rewritten to buffer consecutive escapes into a
   `ByteArray` and to check `index + 3 <= value.length` with an explicit hex-digit test.
7. **The link-policy store kept a live settings subscription it did not need.** It observed its own
   rule key, so every write re-entered `SetRules` → `PersistRules` and the collector outlived the
   test's scope (two tests only passed with `backgroundScope`). Removed: the store is the only writer
   of that key, so the observer could only ever read its own write back.
8. **The ⋯ menu built `List<ThreadPopoverEntryV2?>`.** `listOf(item, diagnostics?.let { … })` leaked a
   nullable element into a non-null list. Rewritten with `buildList { add(…) }`.
9. **`app.deepLinks` had routes with no way in.** `channel`, `topic-hub`, `user`, `search` and
   `compose` existed as routes and were reachable in-app but not by link, so a shared URL could only
   open the home page. Added to the parser with "report, never guess" semantics for a missing id.
10. **A bare `thread://browser` had no validation.** The route is now the only direct entry to the
    browser and its address is validated twice: by the parser (`isHttpUrl`) and by the nav codec on
    restore (`aCorruptedBrowserRouteIsNotRestored`).
11. **The clipboard effect was mounted twice.** Extracting the app-level surfaces into
    `AppLevelOverlaysV2` left the original `ClipboardIntakeEffectV2` call in `ThreadV2App` as well, so
    a cold start performed two clipboard reads and two 250 ms focus-polling loops existed. The
    duplicate (and its three now-unused imports) was removed; the effect lives only in
    `AppLevelOverlaysV2.kt:49`.
12. **重新加载 was a dead control.** It bumped a `reloadToken` that nothing read, so pressing it did
    nothing — exactly the failure mode rule 1 forbids. The web surface is now wrapped in
    `key(reloadToken) { InAppBrowserSurfaceV2(...) }`, because `rememberWebViewState` is remembered
    per composition slot and only a new key recreates the engine.

## Files

New production files (all under 200 lines; `ThreadV2App.kt` grew only by wiring, the
app-level surfaces were extracted into `AppLevelOverlaysV2.kt` so it did not grow with them):

| File | Concern |
|---|---|
| `composeApp/.../v2/links/LinkRiskV2.kt` | risk tiers, rule grammar, host parsing, remembered-preference resolution |
| `composeApp/.../v2/links/LinkPolicyStateV2.kt` | `LinkPolicyStateV2` / events / effects / pure reducer |
| `composeApp/.../v2/links/LinkPolicyStoreV2.kt` | settings persistence + effect execution |
| `composeApp/.../v2/links/LinkPolicyControllerV2.kt` | in-app hand-off channel for the shell |
| `composeApp/.../v2/links/LinkPolicyHostV2.kt`, `LinkConfirmSheetV2.kt` | the confirm sheet and its blocked variant |
| `composeApp/.../v2/intake/ClipboardIntakeStateV2.kt` | offer, suppression, fingerprinting, link extraction, pure reducer |
| `composeApp/.../v2/intake/ClipboardIntakeStoreV2.kt` | persisted suppression list |
| `composeApp/.../v2/intake/ClipboardIntakeEffectV2.kt` | cold-start + focus-regain triggers, real clipboard read |
| `composeApp/.../v2/intake/ClipboardOfferCardV2.kt` | the non-blocking offer card |
| `composeApp/.../v2/browser/BrowserStateV2.kt` | address normalization, editing state, pure reducer |
| `composeApp/.../v2/browser/BrowserPageV2.kt` | address bar, reload, system handoff, unsupported state |
| `composeApp/.../v2/browser/InAppBrowserSurfaceV2.kt` (+ `.jvm.kt`, `.android.kt`, `.ios.kt`) | `expect`/`actual` web surface |
| `composeApp/.../v2/perf/FrameStatsV2.kt` | frame samples, budget arithmetic, accumulator |
| `composeApp/.../v2/perf/FrameStatsMonitorV2.kt` | the real `withFrameNanos` loop |
| `composeApp/.../v2/perf/FrameStatsOverlayV2.kt`, `PerfOverlayHostV2.kt` | the overlay and its enable gate |
| `composeApp/.../v2/perf/ShellDiagnosticsV2.kt` | persisted overlay switch + reducer + store |
| `composeApp/.../v2/crash/CrashStateV2.kt` | report/state/events/reducer + `CrashStateHolderV2` |
| `composeApp/.../v2/crash/CrashFallbackV2.kt`, `CrashBoundaryV2.kt` | the fallback surface and the re-keying boundary |
| `composeApp/.../v2/app/RefreshGateV2.kt` | persisted last-tick gate |
| `composeApp/.../v2/app/WorkbenchEntryHostV2.kt` | session-gated entry collector |
| `composeApp/.../v2/app/AppLevelOverlaysV2.kt` | one mount point for the five app-level surfaces |
| `composeApp/src/jvmMain/.../v2/crash/DesktopCrashHandlerV2.jvm.kt` | `WindowExceptionHandler` installation |
| `docs/reference/deep-links.md` | the `thread://` grammar and its sources |

Changed: `core-ui/.../platform/AppEntry.kt` (notification category), `composeApp/.../v2/shell/WorkbenchEntryV2.kt`
(new hosts, UTF-8 percent decoding), `WorkbenchState.kt` (browser route), `WorkbenchNavCodecV2.kt`
(browser restore), `WorkbenchShell.kt` (⋯ 帧诊断 item), `ThreadV2App.kt` (wiring + browser pane),
`composeApp/src/jvmMain/.../platform/DesktopSystemServices.kt` (category→`MessageType`, gated bridge),
`composeApp/src/jvmMain/.../v2/desktop/ThreadV2DesktopWindow.kt` (crash holder + handler),
`composeApp/src/jvmMain/kotlin/ai/saniou/thread/main.kt` (persisted refresh gate),
`composeApp/.../app/ShellBootstrapCoordinator.kt` (inbox category).

## Deliberately not done

- **OS scheme registration for `thread://`.** jpackage `nativeDistributions` (Dmg/Msi/Deb) cannot
  emit a MIME handler, so the `.desktop` file with `MimeType=x-scheme-handler/thread;` and
  `Exec=… %u` would have to ship beside the package. CFluxDo does exactly that
  (`CFluxDo/linux/runner/com.github.molchuan.cfluxdo.desktop`, installed by
  `linux/CMakeLists.txt:163-166`, plus `windows/fluxdo_url_scheme.reg`), so the gap is real — it is
  a packaging task with no build target in this repo, and faking it in Kotlin is impossible.
- **Browser bookmarks / history / downloads.** `webview-desktop.jar` 2.0.3 exposes no download API
  and the page persists no history; three dead buttons would be worse than none. CFluxDo has all
  three, so this stays recorded as a gap against the reference.
- **A second top-level window.** Neither Flutter client ships multi-window; the row's stated
  capability (state survives resize/split) is met and tested.
- **Android share target / launcher shortcuts / QS tile / widget / predictive back / edge-to-edge.**
  All six are Android platform plumbing that only the Android-only Tieba client (or Android-only
  code paths in the Flutter clients) implement, and no v2 Android shell exists to host them.
- **A link-rule editor UI.** `SetRules` persists and is tested, but the settings surface belongs to
  `composeApp/.../v2/settings/**`, which another agent owns; the ⋯ menu therefore does not advertise
  one.
- **Per-category notification muting.** The category exists and changes the balloon severity; muting
  needs a settings row and a store, neither of which this family owns.
- **Live network verification of the in-app browser.** The desktop engine needs a display and a
  network; the page's own contract (address normalization, refusal of non-http schemes, no dead
  affordances, system handoff) is pinned by tests, the engine itself is not.

## What is unverified

Stated plainly, because the point of this exercise is to leave nothing ambiguous:

- **The web engine itself.** `InAppBrowserSurfaceV2.jvm.kt` compiles against `compose-webview`
  2.0.3 and the startup probe passes, but no test opens a real page: a unit test has no display and
  no network. What is tested is the page around the engine (address handling, refusal, handoff, no
  dead affordances).
- **The clipboard on a real desktop session.** `ClipboardIntakeEffectV2` is tested through its
  `read` lambda; `rememberClipboardReaderV2` itself (the `LocalClipboardManager` call) is only
  exercised by the app running on a desktop with a clipboard. The focus poll is likewise not
  exercised against a real window manager — the tests drive the debounce logic directly.
- **The tray balloon.** `DesktopNotificationCategoryV2Test` asserts the category→`MessageType`
  mapping is total and distinct; whether the OS renders `WARNING` differently from `INFO` depends on
  the desktop environment and is not asserted anywhere.
- **The crash handler end to end.** `CrashBoundaryV2Test` reports a crash into the holder directly
  and asserts the fallback and the retry. That `WindowExceptionHandler` is the factory desktop
  Compose actually calls was established by inspecting `ui-desktop-1.13.0.jar` (`javap` shows
  `LocalWindowExceptionHandlerFactory` / `WindowExceptionHandler`); no test throws from inside a real
  `Window`.
- **Android/iOS.** `:composeApp:compileAndroidMain` fails with `SDK location not found` on this
  machine, and the iOS target already fails in `core-network` before `composeApp` is reached. The
  `InAppBrowserSurfaceV2.android.kt` / `.ios.kt` actuals are therefore compile-checked by inspection
  only. This does not affect the desktop product, but it is not "verified".
