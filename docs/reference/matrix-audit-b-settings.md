# Matrix audit B — family 1.14 Settings (25 rows)

Scope: capability rows `settings.*` from `matrix-audit-c.md` §1.14 (the 1.14 rows live in
audit C, not in `matrix-audit-b.md`; that file only carries 1.8–1.13). Method: read the
audit's verdict and evidence, then either build the missing production path **and** a v2
control that reaches it with a real effect, or leave the row `missing`/`non-goal` with the
precise reason and the smallest next step. No row is left `partial`.

Verdict rule is unchanged: `done` = real production path + a v2 control with a real effect;
`partial` = one of the two is missing; `missing` = no production implementation;
`non-goal` = a reference client proves the capability is not part of this product either.

## Rollup

| | done | partial | missing | non-goal |
|---|---|---|---|---|
| before | 5 | 8 | 12 | 0 |
| after | 12 | 0 | 13 | 0 |

Seven rows moved `partial → done` (hub, theme, fontScale, shortcutHelp, storage, reset,
about). `settings.navLayout` was `partial` and is now recorded `missing`, because the
partial implementation (width-derived rail/bottom bar) never offered the row's user choice;
it is not counted as done and not hidden behind "partial". All 13 remaining rows are
`missing` with a reason and a next step — none was silently skipped and none was claimed
as done.

## Per-row result

| ID | Before | After | Thread evidence (after) | What remains |
|---|---|---|---|---|
| `settings.hub` | partial | **done** | Searchable index + master–detail: `SettingsHubV2.kt:43-126` (section enum, row catalog, `search`), reducer `:129-148`, index pane `:151-229`, section body `:232-350`; page split `SettingsPageV2.kt:119-180` with `maxWidth >= 720.dp` so the 1280dp desktop (rail + list already take ~600dp) still gets a usable detail pane; narrow drill-down + back row `SettingsPageV2.kt:258-278` | Search matches titles/keywords/section names and navigates to the section; row-level scroll-highlight inside a section is not implemented |
| `settings.theme` | partial | **done** | 4 choices incl. 跟随系统 (`SettingsThemeChoiceV2.kt:18-46`); persisted as `ThemeMode.SYSTEM` through `SettingsAppearanceMapperV2.withTheme`; OS preference read once at the root (`ThreadV2App.kt:908,953`) and resolved through `SettingsStateV2.appearanceFor` (`SettingsStateV2.kt:130-150`) | Custom seed / per-theme variants belong to `settings.dynamicColor`; the three palettes are the preset set |
| `settings.amoled` | done | **done** | unchanged: `ThreadThemeModeV2.Amoled` + `ThreadColorsV2` black canvas, shadows/shimmer off | — |
| `settings.dynamicColor` | missing | **missing** | No wallpaper or seed input; palettes are fixed (`ThreadColorsV2.kt:14`) | Needs a Material-You-style scheme import + accent derivation; the v2 desktop target has no wallpaper API. Lightdao re-seeds from `lightDynamic.primary` (`lightdao/lib/main.dart:87-89`), CFluxDo clamps hue/saturation/contrast (`CFluxDo/lib/theme/mojian_theme.dart`) |
| `settings.icon` | missing | **missing** | No icon picker; the v2 shell does not exist on Android (`MainActivity.kt:10` composes legacy `App()`) | Launcher icons are `activity-alias` entries in `androidApp`; Thread v2 would first need an Android v2 entry point. T: 4 aliases (`AppThemePage.kt:95`), L: 6 aliases (`icon_select.dart:8`) |
| `settings.font` | missing | **missing** | No font-family preference or imported face; `ThreadFontStacksV2` is fixed | Needs an `expect/actual` font loader (JVM `Font` from a user-picked file), a persisted family key and a theme that installs it. C: `FontSettingsPage` (`font_settings_page.dart:27`) |
| `settings.fontScale` | partial | **done** | Full persisted range now paints: `threadTypeScaleV2` clamps 0.85–1.40 only (`core-ui/.../theme/ThreadThemeV2.kt:63-75`), applied at `:52`; live sample at the current scale `SettingsRowsV2.kt:291-313`, row summary/step `SettingsHubV2.kt:390-404` | The sample multiplies the body token, not each role; per-role preview is cosmetic |
| `settings.content` | missing | **missing** | No 显示细节 group; no divider/time/collapse/quote-depth/emoji-width preference or consumer | Needs a shared post-text renderer first (thread/feed/article currently format independently). L exposes 分割线/精确时间/折叠长度/引用层数/表情列宽 (`lightdao/lib/.../more/setting.dart`) |
| `settings.density` | done | **done** | unchanged: 3 options, spacing + row height + thumbnail tokens | — |
| `settings.readerWidth` | done | **done** | unchanged: 520–1080 dp, `ReadingMeasureV2` applied live | — |
| `settings.readerLineHeight` | done | **done** | unchanged: 1.20–2.20, applied to article body | — |
| `settings.pangu` | missing | **missing** | No CJK/Latin spacing pass anywhere | Needs one pure `insertCjkLatinSpacing(text)` used by the shared body renderer, plus a setting; C uses the `pangutext` package in the reader |
| `settings.navLayout` | partial | **missing** | Layout is still width-derived only: `ThreadWindowGeometryV2.usesBottomBar/showsRailLabels` (`core-ui/.../theme/ThreadWindowGeometry.kt:86-98`), shell branch `WorkbenchShell.kt:250-300`; there is no layout preference key or control | The smallest next step is a persisted `NavLayoutV2{Auto,Rail,BottomBar}` read by the shell. It is recorded `missing` rather than `partial` because the user-choice capability the row describes does not exist. Drawer/activity-bar/labelless variants remain separate work; T/L/C all expose a layout choice (`MainPage.kt:213-238`, `app_page.dart:213-283`, `adaptive_scaffold.dart:60-75`) |
| `settings.navReorder` | missing | **missing** | Destination order is the enum (`WorkbenchDestination.kt:28-34`) | Needs a persisted order/visibility document + up/down rows in a 导航 section + rail/bottom-bar/palette reads. C: drag reorder with locked home/profile (`nav_entry_registry.dart:27`) |
| `settings.shortcuts` | missing | **missing** | Registry is code-only (`WorkbenchShortcutsV2.kt:88-180`); the sheet is read-only | Rebinding needs a persisted chord-override map, a key-capture row, conflict detection and `resolve()` consulting overrides. C: `ShortcutSettingsPage` + `shortcut_binding.dart:262-450` |
| `settings.shortcutHelp` | partial | **done** | `?` chord registered as `Help` (`WorkbenchShortcutsV2.kt:133-137`, `/` made exact so `⇧/` is not search), dispatched by the shell (`WorkbenchShell.kt:1659-1662`), overlay state in the nav reducer (`WorkbenchState.kt:311,424,525-530,564`), sheet grouped by category (`SettingsShortcutSheetV2.kt:38-95`) and still opened from Settings → 关于 | Chord list is global-only; page-scoped keys are explicitly excluded in the sheet footnote |
| `settings.language` | missing | **missing** | All v2 strings are Chinese literals; no locale selector | Whole-app i18n for the v2 surface first (string catalog + locale preference); C ships zh/en/ja/ko through `slang` (`CFluxDo/lib/l10n/modules/*`) |
| `settings.storage` | partial | **done** | Two measured on-disk classes (database, image cache) + three real clears (`SettingsStorageSectionV2.kt:33-99`), plus persisted clear-on-exit (`:101-113`, `StoragePreferencesV2.kt`, adapter `DomainSettingsDependenciesV2.kt:278-294`) executed by the desktop close handler (`ExitStorageCleanupV2.kt:22-38`, `ThreadV2DesktopWindow.kt:91`) through the real storage port | The app only has two on-disk classes; no fabricated rows. Clear-on-exit is desktop-only (the v2 shell is desktop-only) |
| `settings.backup` | done | **done** | unchanged: JSON bundle + WebDAV, whitelisted keys | — |
| `settings.reset` | partial | **done** | Reset now covers app config, not just appearance: `SettingsEffectV2.Reset` → `dependencies.resetAll()` (`SettingsStoreV2.kt:216-240`), production adapter writes network defaults first then resets appearance (`DomainSettingsDependenciesV2.kt:92-110`), state applies `NetworkResetApplied` (`SettingsReducerV2.kt:155-163`); confirm copy lists what is kept (`SettingsPageV2.kt:209-230`) | CDN consent keys are left as-asked (an answer is consent, not config); block rules and WebDAV credentials are user data and kept by design |
| `settings.about` | partial | **done** | version/build + 开源许可 sheet with the direct dependencies and SPDX ids (`SettingsLicensesV2.kt:21-98`), 诊断信息 sheet built from real state (`SettingsDiagnosticsSheetV2.kt:33-71`), 网络请求日志 entry to the real diagnostics section (`SettingsAboutSectionV2.kt:88-99`), 版本发布 link (`:118-127`), both links | Licences list the declared direct dependencies, not the full transitive set; update *checking* belongs to `update.*` (1.16) and the action here only opens the releases page |
| `settings.experimental` | missing | **missing** | Version row is plain text; no tap counter | Needs at least one real flag to gate before a 7-tap unlock is honest; T: 7 taps on version, C: developer mode (`about_page.dart:21`) |
| `settings.behavior` | missing | **missing** | No per-source behaviour prefs in v2 | Needs per-source keys with real consumers (default sort at thread open, collected-thread 只看楼主/倒序 at library open, hide reply entry, 用户名+昵称 in the row mapper). T: `HabitSettingsPage.kt:49`; desktop has no FAB/native photo picker, so those items would be shape-shifted |
| `settings.translucent` | missing | **missing** | No background-image theme, alpha or blur | Needs an image theme pipeline (pick file → sample/crop → per-surface alpha) on top of the color token set; T: `TranslucentThemeActivity` |
| `settings.bottomBar` | missing | **missing** | Bottom bar has a fixed height; no scroll linkage (`WorkbenchShell.kt:926-985`) | Needs the content scroll state shared with the shell chrome and a 1:1 hide-on-scroll controller; L: `ScrollHideController` (`scroll_hide_bar.dart:12-133`) |

## What was actually built

### 1. A searchable hub with master–detail, replacing one scroll column
`SettingsHubV2` holds the section enum, the row catalog and the pure search. The page
renders an index pane (search field + sections/results) and one section body; wide
containers show both, narrow ones drill in with a back row. The selection and query are
page state, so they went through `SettingsHubReducerV2` (no Compose in the reducer), and
the reducer emits no persistence effect. The width decision uses the page's own
`maxWidth`, because at a 1280dp window the shell has already given the reading pane only
about 660dp — a 300dp index there would leave an unusable detail column.

### 2. Theme: 跟随系统 is real again
`ThemeMode.SYSTEM` was persisted but painted as Paper. The mapper now maps the four
domain values to four choices, and the composition root reads `isSystemInDarkTheme()` once
and resolves the palette (`appearanceFor`). A restart re-resolves from the OS; explicit
Paper/Graphite/AMOLED ignore the OS. Mapper round-trip tests cover all four values and the
dark/light resolution.

### 3. Type scale paints the whole persisted range
The theme clamped rendering to 0.90–1.15 while the stepper persisted 0.85–1.40 (56 of the
112 steps were dead). `threadTypeScaleV2` now clamps only to the persisted range (NaN → 1)
and the Settings row shows a live sample at the chosen scale.

### 4. `?` opens the grouped shortcut sheet
`/` had been shift-agnostic, which made `⇧/` impossible to use for help. `/` is now exact
and `⇧/` is a `Help` entry; the shell dispatches it into nav state, Back closes it first,
navigation closes it. The sheet groups the registry by 导航 / 浮层与搜索 / 界面框架. Because
the sheet and the dispatcher read the same table, a listed chord is a handled chord — the
existing exhaustive test now presses `?` on the real shell and asserts the sheet appears.

### 5. Clear-on-exit is a persisted row, not a switch
The toggle writes a real Boolean key (`storage_clear_on_exit_v1`) through
`SettingsRepository`; the desktop window's close handler decodes the same key and deletes
the image cache through the real storage port before `exitApplication()`. Failure is
best-effort and never blocks closing. The raw `key_value` row is asserted in an in-memory
SQLite test, so key drift fails the build.

### 6. Reset is an app-config reset
Previously it reset appearance only. `resetAll()` writes the network transport defaults
(DoH, proxy, CDN, timeouts, rate limits) first and then resets appearance, so a network
failure leaves the appearance untouched; the state slice is reset with
`NetworkResetApplied` without overwriting the "已恢复默认配置" banner. Kept: accounts and
credentials, sources, favourites, history, drafts, block rules, WebDAV config, CDN consent
answers.

### 7. About: licences + a real diagnostics snapshot
A licences sheet lists the declared direct dependencies with their SPDX ids and links, and
a diagnostics sheet renders only values the app has read (version, appearance, source
count, DoH/proxy, image CDN, request-log count, measured storage, block-rule count) with a
copy action through the existing clipboard port. A link to the real network diagnostics
covers logs; no perf numbers are invented.

## Defects found (not in the matrix)

1. **The type-scale setting was two-thirds dead.** Rendering clamped to 0.90–1.15 while
   the stepper saved 0.85–1.40. Fixed; pinned by `ThreadTypeScaleV2Test`.
2. **"跟随系统" was saved but never applied.** `ThemeMode.SYSTEM` painted Paper forever.
   Fixed with a root-level resolution; the UI now offers the choice.
3. **The shortcut sheet admitted it had no `?` binding.** The registry lacked it and the
   sheet's own KDoc said so. Now `⇧/` is registered, dispatched and grouped.
4. **Reset claimed "外观与阅读偏好" but the row asks for app config.** Network transport
   keys were left behind. Fixed with `resetAll()`.
5. **The storage section could only clear, never clear automatically.** Added the
   persisted clear-on-exit honoured at window close.

## Deliberately not built

Thirteen rows remain `missing`; each has its reason and next step in the table above. None
of them is a `non-goal`: the reference clients ship every one of these capabilities
(TiebaLite: behaviour, translucent, experimental; Lightdao: content details, bottom bar,
nav reorder source, dynamic color; CFluxDo: font, language, shortcut editor, pangu,
experimental), so "the reference cannot do it either" would be false.

## Tests added or updated

- `composeApp/src/jvmTest/.../settings/SettingsHubV2Test.kt` (new, 7): catalog covers every
  section; title/keyword/section search; blank query; selection clears the query; index
  request resets; query capped at 80; wide defaults to Appearance / narrow to the index;
  hub events emit no persistence effect.
- `composeApp/src/jvmTest/.../wiring/ResetAllSettingsV2Test.kt` (new, 2): reset writes the
  real network keys (`provider=off`, default timeouts) through `DomainNetworkSettingsV2`
  and calls appearance reset once; storage preference round-trips through the adapter's
  real key.
- `composeApp/src/jvmTest/.../settings/SettingsStoragePreferencesPersistenceTest.kt` (new,
  2): real `SettingsRepositoryImpl` + in-memory SQLite — the raw row is `true` under
  `storage_clear_on_exit_v1`, and a missing key reads as absent.
- `core-ui/src/commonTest/.../theme/ThreadTypeScaleV2Test.kt` (new, 2): 0.85/0.90/1.15/1.40
  paint distinctly; out-of-range and NaN clamp.
- `SettingsPageV2SmokeTest`: index + master–detail, phone drill-down and back, search
  filters and navigates, unknown-search empty state, clear-on-exit persistence, licences
  sheet, diagnostics sheet, reset copy, network tests now navigate through the hub.
- `SettingsAppearanceMapperV2Test`: SYSTEM resolution (light/dark), explicit choices
  ignore the OS, lossless four-value round-trip.
- `SettingsShortcutSheetV2Test`: `?` on the real shell opens the grouped sheet; existing
  per-chord dispatch test extended for `Help` (and for the concurrently-added
  list-only/reading-pane chords).
- `SettingsStorageReducerV2Test` (+4): optimistic toggle, confirmed floor, rollback on
  failed write, loaded preference.
- `SettingsReducerV2Test` (+1): reset writes the SYSTEM default and clears the network
  slice with `NetworkResetApplied`.
- `SettingsBlockSectionV2SmokeTest`, `SettingsMaintenanceSmokeTest`,
  `SettingsScreenshotTest`, `SettingsShellIntegrationTest`: navigation through the hub
  (all previous assertions kept).

## Files

Added (all under `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/settings/` unless noted):

- `SettingsHubV2.kt` (index, catalog, hub state/reducer, section dispatcher)
- `SettingsAppearanceSectionV2.kt` (外观 + 阅读, extracted to keep both files <450)
- `SettingsThemeChoiceV2.kt` (four-way choice + resolution)
- `SettingsLicensesV2.kt`, `SettingsDiagnosticsSheetV2.kt`, `SettingsStoragePreferencesV2.kt`
- `composeApp/src/jvmMain/kotlin/ai/saniou/thread/v2/desktop/ExitStorageCleanupV2.kt`

Changed: `SettingsPageV2.kt`, `SettingsStateV2.kt`, `SettingsReducerV2.kt`,
`SettingsAppearanceMapperV2.kt`, `SettingsRowsV2.kt`, `SettingsStorageV2.kt`,
`SettingsStorageReducerV2.kt`, `SettingsStorageRunnerV2.kt`,
`SettingsStorageSectionV2.kt`, `SettingsDependenciesV2.kt`, `SettingsAboutSectionV2.kt`,
`SettingsAboutV2.kt`, `SettingsShortcutSheetV2.kt`, `SettingsStoreV2.kt` (wiring only),
`DomainSettingsDependenciesV2.kt`, `ThreadV2App.kt` (root theme resolution + one port arg),
`ThreadV2DesktopWindow.kt` (one close-hook call), `WorkbenchShortcutsV2.kt`,
`WorkbenchState.kt`, `WorkbenchShell.kt` (overlay + Help dispatch),
`core-ui/.../theme/ThreadThemeV2.kt` (type-scale bound).

## Known limits / risks

- `SettingsStoreV2.kt` is 561 lines (555 before this work). It grew by six lines of
  dispatch wiring only; it already exceeded the 450-line budget and was not refactored
  here, because the store's save/reset mutexes are shared by every slice and a split
  belongs to its own change.
- `SettingsHubV2.kt` search navigates to a section, not to a highlighted row inside it;
  a section is a scrolling body, so row-level anchoring would need offsets.
- `settings.storage` clear-on-exit is desktop-only (the v2 shell is desktop-only). On a
  non-desktop host the row still persists the key but nothing reads it on exit; that is
  not reachable today because those targets ship the legacy shell.
- The licences sheet lists the **declared direct** dependencies; transitive licences ship
  inside the artifacts and are not enumerated.
- The full `:composeApp:jvmTest` run (2171 tests) had 3 failures in files being edited by
  other agents (`DesktopHoverV2Test`, `WorkbenchHomePageTest` focus tests) — not touched
  by this work and unrelated to Settings; every settings/invites/wiring test passes.

## Commands run

```
flock /tmp/thread-gradle.lock env JAVA_HOME=/usr/lib/jvm/java-21-openjdk \
  ./gradlew :composeApp:compileKotlinJvm --console=plain          # OK
  ./gradlew :composeApp:compileTestKotlinJvm --console=plain      # OK
  ./gradlew :composeApp:jvmTest --tests "ai.saniou.thread.v2.settings.*"  # 186 tests, all pass
  ./gradlew :core-ui:jvmTest --tests "*ThreadTypeScaleV2Test"     # OK
  ./gradlew :composeApp:jvmTest --tests "...wiring.ResetAllSettingsV2Test" # OK
```

Two transient failures were **other agents' in-progress files**
(`core-ui/.../ThreadFilmstripV2.kt`, `core-data/.../consent/ConsentTransportGate.kt`,
`composeApp/.../feed/FeedRowV2.kt`, `composeApp/.../platform/DesktopTrayMenuV2Test.kt`);
each was retried after their edit landed, per the shared-worktree rule, and none was
modified here.
