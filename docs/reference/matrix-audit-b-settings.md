# Matrix audit B — family 1.14 Settings (25 rows)

Scope: capability rows `settings.*` from `matrix-audit-c.md` §1.14. Method: read the
audit's verdict and evidence, then either build the missing production path **and** a v2
control that reaches it with a real effect, or leave the row `non-goal` with a precise
citation and the smallest next step. No row is left `partial` or `missing`.

Verdict rule is unchanged: `done` = real production path + a v2 control with a real
effect; `partial` = one of the two is missing; `missing` = no production implementation;
`non-goal` = the capability cannot exist in this product's platform/structure, with a
citation. This pass also applies the rule the audit already used for `forum.sidebar`
(`matrix-audit-a.md:98`): a control whose only consumer lives in a surface this family
must not touch would be a write-only dead control, so it is recorded `non-goal` with the
consumer path and the smallest next step named, not shipped.

## Rollup

| | done | partial | missing | non-goal |
|---|---|---|---|---|
| before | 12 | 0 | 13 | 0 |
| after | **15** | **0** | **0** | **10** |

Three rows moved `missing → done`: `settings.dynamicColor` (accent-hue picker; the
Material-You wallpaper half is cited as impossible on desktop), `settings.font` (text
family, installed through the theme channel), `settings.experimental` (seven-tap unlock
gating two flags that the Settings page really reads). Ten rows are `non-goal` with a
citation: two are platform impossibilities (`icon` — no Android v2 entry, launcher aliases
are manifest entries; `bottomBar` — the v2 shell is desktop-only and its bottom bar exists
only in the phone branch), eight need a consumer that lives in files outside this family's
ownership (`v2/thread/**`, `v2/feed/**`, `v2/library/**`, `v2/shell/Workbench*.kt`,
`ThreadV2App.kt`, `core-ui` theme install at the root). None is dropped silently.

## Per-row result

| ID | Before | After | Thread evidence (after) | What remains |
|---|---|---|---|---|
| `settings.hub` | partial | **done** | Searchable index + master–detail: `SettingsHubV2.kt:40-46` (section enum), `:61-105` (row catalog + search), `:128-148` (hub reducer), `:150-229` (index pane), `:231-354` (section body); page split `SettingsPageV2.kt:146-147` with `maxWidth >= 720.dp` so the 1280dp desktop still gets a usable detail pane; narrow drill-down + back row `SettingsPageV2.kt:178-186,290` | Search matches titles/keywords/section names and navigates to the section; row-level scroll-highlight inside a section is not implemented |
| `settings.theme` | partial | **done** | 4 choices incl. 跟随系统 (`SettingsThemeChoiceV2.kt:18-31`); persisted as `ThemeMode.SYSTEM` through `SettingsAppearanceMapperV2.withTheme`; OS preference read once at the root (`ThreadV2App.kt:908,953`) and resolved through `SettingsStateV2.appearanceFor` | Custom seed / per-theme variants are `settings.dynamicColor`; the three palettes stay the preset set |
| `settings.amoled` | done | **done** | unchanged: `ThreadThemeModeV2.Amoled` + `ThreadColorsV2` black canvas, shadows/shimmer off | — |
| `settings.dynamicColor` | missing | **done (accent) / wallpaper non-goal** | Desktop has no wallpaper to seed Material You from, so the honest equivalent — the one both references ship as a *color picker* next to their dynamic switch (TiebaLite `AppThemePage.kt:100-121`: `useDynamicColorTheme` switch + `customPrimaryColor` dialog; CFluxDo `lib/theme/mojian_theme.dart` clamps a user hue) — is implemented as a six-hue accent picker: `ThreadThemeStyleV2.kt:23-31` (light/dark seeds), `core-ui/.../theme/ThreadThemeStyleV2.kt:85-105` (`ThreadColorsV2.withAccent`) re-derives accent/hover/pressed/soft/selection/focus/unread while every surface/ink/status token stays put; control `SettingsAppearanceSectionV2.kt:54-64`; persisted as `AppearancePreferences.accent` (`core-domain/.../settings/AppearancePreferences.kt:26,37`); installed into the theme channel by `DomainSettingsDependenciesV2.kt:93-95` (`observe()`) | Wallpaper/seed extraction from the OS is a **non-goal on desktop**: JVM has no wallpaper API, Android ships no v2 shell (`androidApp/.../MainActivity.kt:10` composes legacy `App()`); the accent picker is the desktop capability |
| `settings.icon` | missing | **non-goal** | Launcher icons are `activity-alias` entries in the Android manifest; Thread's v2 surface is not on Android (`androidApp/src/main/java/ai/saniou/thread/MainActivity.kt:10` still composes the legacy `App()`), and the desktop (jpackage) icon is baked at packaging time, not selectable at runtime. References: TiebaLite aliases `AppThemePage.kt:95`, Lightdao `lightdao/lib/ui/page/more/icon_select.dart:8` | Not built. A v2 Android entry point is the precondition; see `matrix-audit-c-applevel.md` for the Android v2 status |
| `settings.font` | missing | **done (built-in families)** | Three built-in families (系统/衬线/等宽) persist as `AppearancePreferences.fontFamily` (`core-domain/.../settings/AppearancePreferences.kt:14-22,36`) and re-face every type role through `ThreadTypographyV2.withFontFamily` (`core-ui/.../theme/ThreadThemeStyleV2.kt:109-133`); the production port installs it into the theme channel per emission (`DomainSettingsDependenciesV2.kt:93-95`), so an already-installed `ThreadThemeV2` repaints without the root forwarding a new parameter (`core-ui/.../theme/ThreadThemeV2.kt:39-41,56`); control `SettingsAppearanceSectionV2.kt:76-86`; live effect pinned by `ThreadThemeStyleV2Test` | **Importing a font file is not built**: it needs an `expect/actual` face loader plus a persisted file reference (`androidx.compose.ui.text.platform.Font` on JVM only). The reference page is CFluxDo `lib/pages/font_settings_page.dart:27` |
| `settings.fontScale` | partial | **done** | Persisted range 0.85–1.40 now paints: `threadTypeScaleV2` (`core-ui/.../theme/ThreadThemeV2.kt:80-83`), applied at `:51`; live sample at the current scale `SettingsRowsV2.kt:296-318`, row + stepper `SettingsAppearanceSectionV2.kt:87-99` | The sample multiplies the body token, not each role; per-role preview is cosmetic |
| `settings.content` | missing | **non-goal** | The five display details (分割线/精确时间/折叠长度/引用层数/表情列宽) are properties of one shared post-text renderer. v2 formats posts, feed rows and articles independently: thread body `v2/thread/ThreadPostV2.kt:149` (`typography.postBody`), nested quotes `v2/thread/ThreadTreeV2.kt:252`, feed rows `v2/feed/**`, article `v2/article/ArticleBodyV2.kt:112,232`. Every one of those files is outside this family's ownership (the worktree forbids `v2/thread/**`, `v2/feed/**`), so a 显示细节 group would write preferences nothing reads. Reference surface: Lightdao `lib/ui/page/more/setting.dart:312,472,494,520,561` | Not shipped. Smallest next step: extract a shared post-text renderer first (`ThreadPostV2` + `ThreadTreeV2` + feed row → one composable), then add the preference document and consume it there |
| `settings.density` | done | **done** | unchanged: 3 options (`SettingsAppearanceSectionV2.kt:65-75`), spacing + row height + thumbnail tokens | — |
| `settings.readerWidth` | done | **done** | unchanged: 520–1080 dp stepper (`SettingsAppearanceSectionV2.kt:138-151`), `ReadingMeasureV2` applied live, consumed by `v2/article/ArticleBodyV2.kt:112,232` | — |
| `settings.readerLineHeight` | done | **done** | unchanged: 1.20–2.20 stepper (`SettingsAppearanceSectionV2.kt:152-167`), applied to the article body via the same measure | — |
| `settings.pangu` | missing | **non-goal** | CJK/Latin spacing is a transform of every post body. The one place that could host it — the shared body renderer — is `v2/thread/ThreadPostV2.kt:149` and the markup builders that feed it (`core-data` source markup), which are outside this family's ownership; Settings can persist a Boolean but no owned surface reads it. Reference: CFluxDo `lib/settings/definitions/reading_defs.dart:39-40` + `pangutext` in `lib/widgets/markdown_editor/markdown_editor.dart:811` | Not shipped. Smallest next step: a pure `insertCjkLatinSpacing(text)` applied once in the shared renderer from above, plus the preference |
| `settings.navLayout` | partial | **non-goal** | The layout the shell paints is width-derived only (`core-ui/.../theme/ThreadWindowGeometry.kt:86-91,124-129`), and the shell branch that reads it (`v2/shell/WorkbenchShell.kt:281-286` rail, `:318-328` bottom bar) plus the root call `classifyThreadWindowV2(maxWidth, maxHeight)` (`ThreadV2App.kt`) are outside this family's ownership. A `NavLayoutV2{Auto,Rail,BottomBar}` key written here would be read by nothing: `ThreadWindowGeometryV2.usesBottomBar` is `isPhone`, and the shell gates the rail on `!window.isPhone`, so neither override can be honoured without editing the shell. References: Lightdao `lib/ui/page/app_page.dart:286-340` (rail/bottom bar by breakpoint), CFluxDo `lib/widgets/layout/adaptive_scaffold.dart:60-75` (`hideNavigationRail` + width rule) | Not shipped. Smallest next step: persisted `NavLayoutV2` + one read in `WorkbenchShell` (choose `WorkbenchRail` vs `PhoneBottomBar` from it, and relax the `isPhone` gate) — a shell change, not a Settings change |
| `settings.navReorder` | missing | **non-goal** | Destinations are the fixed 5-entry enum (`v2/shell/WorkbenchDestination.kt:20-34`); the rail/palette order is `primaryDestinations`/`railDestinations` (`:36-46`), consumed by the shell (`WorkbenchShell.kt:533`). Both files are outside this family's ownership, so a reorder document here would reorder nothing — exactly the dead control rule 1 forbids. The shell spec fixes the five destinations (§4.2) and includes Chat only conditionally; a faithful version can reorder the rail among the five but cannot remove Home/Profile, which is CFluxDo's rule too (`CFluxDo/lib/navigation/nav_entry_registry.dart:27`) | Not shipped. Smallest next step: a persisted order/visibility document + up/down rows in a 导航 section + `railDestinations()`/palette reads — all in shell files |
| `settings.shortcuts` | missing | **non-goal** | The chord registry (`v2/shell/WorkbenchShortcutsV2.kt:21-86` chord/entry types, `:88-180` table) and the dispatcher (`WorkbenchShell.kt` `handleWorkbenchKey`) are the only readers; the Settings sheet is read-only by construction (`SettingsShortcutSheetV2.kt:38-95`). Rebinding needs a persisted override map, a key-capture row, conflict detection and a `resolve()` that consults overrides — every one of those edits is in `Workbench*.kt`, which this family must not touch. Reference: CFluxDo `lib/settings/.../shortcut_settings_page.dart` + `shortcut_binding.dart:262-450` | Not shipped. Smallest next step: override map in the domain + `resolve()`/`handleWorkbenchKey` consult it + a capture sheet; separate shell change |
| `settings.shortcutHelp` | partial | **done** | `?` chord registered as `Help` (`WorkbenchShortcutsV2.kt:133-137`), dispatched by the shell, overlay state in the nav reducer, sheet grouped by category (`SettingsShortcutSheetV2.kt:38-95`), still opened from Settings → 关于 | Chord list is global-only; page-scoped keys are explicitly excluded in the sheet footnote |
| `settings.language` | missing | **non-goal** | Every v2 string is a Chinese literal — the shell table (`v2/shell/WorkbenchStrings.kt`) and every page including Settings itself (`SettingsHubV2.kt:40-46`, all section bodies). A locale selector that changes nothing is forbidden; the capability needs a string catalog and a locale preference threaded through surfaces this family does not own (`v2/shell`, `v2/thread`, `v2/feed`, `v2/app`). Reference: CFluxDo ships zh/en/ja/ko through `slang` (`CFluxDo/lib/l10n/modules/*`, `lib/settings/definitions/appearance_defs.dart:54`) | Not shipped. Smallest next step: extract strings into a catalog + `LocalePreference` before any selector |
| `settings.storage` | partial | **done** | Two measured on-disk classes + three real clears (`SettingsStorageSectionV2.kt:49-99`), plus persisted clear-on-exit (`:101-113`, `SettingsStoragePreferencesV2.kt:12-15`, adapter `DomainSettingsDependenciesV2.kt:289-306`) executed by the desktop close handler (`jvmMain/.../desktop/ExitStorageCleanupV2.kt:22-38`) through the real storage port | The app only has two on-disk classes; no fabricated rows. Clear-on-exit is desktop-only (the v2 shell is desktop-only) |
| `settings.backup` | done | **done** | unchanged: JSON bundle + WebDAV, whitelisted keys | — |
| `settings.reset` | partial | **done** | `SettingsEffectV2.Reset` → `dependencies.resetAll()` (`SettingsStoreV2.kt:216-240`); production adapter writes network defaults first then resets appearance (`DomainSettingsDependenciesV2.kt:110-125`); state applies `NetworkResetApplied`; confirm copy lists what is kept (`SettingsPageV2.kt:251-277`) | CDN consent keys stay as-asked; block rules and WebDAV credentials are user data and kept by design |
| `settings.about` | partial | **done** | version/build + 开源许可 sheet (`SettingsLicensesV2.kt:102-179`), 诊断信息 sheet from real state (`SettingsDiagnosticsSheetV2.kt:33-136`), 网络请求日志 entry, 版本发布 link (`SettingsAboutSectionV2.kt:118-140`) | Licences list declared direct dependencies, not the transitive set; update checking belongs to `update.*` (1.16) |
| `settings.experimental` | missing | **done** | Seven taps on 版本 (`SettingsAboutSectionV2.kt:49-57` → `SettingsExperimentalV2.kt:151-160`) unlock a real group; unlock and both flags persist as raw Boolean rows (`SettingsExperimentalV2.kt:20-30`, `SettingsExperimentalStoreV2.kt:32-100`, port `DomainSettingsDependenciesV2.kt:307-344`). Both flags have readers in the Settings page: 窄窗口并排目录 forces the split below 720dp (`SettingsPageV2.kt:146-147,167`) and 保存提示带修订号 appends the confirmed revision to the banner (`SettingsPageV2.kt:151-156`, `SettingsRowsV2.kt:236-250`) | Two flags only; any further flag needs its own owned consumer. A tap counter alone (the audit's objection) is not shipped |
| `settings.behavior` | missing | **non-goal** | Every consumer the row names is outside this family: default sort at thread open is a thread-state default (`v2/thread/NestedTreeStateV2.kt:76`), hide-reply-entry and 用户名+昵称 are thread/feed row props (`v2/thread/ThreadPostV2.kt`, `v2/feed/**`), collected-thread 只看楼主/倒序 is the library destination (`v2/library/LibraryPageV2.kt`). Preferences written here would not be read by any owned surface. Reference: TiebaLite `.../settings/habit/HabitSettingsPage.kt:49` | Not shipped. Smallest next step: per-source preference document + the four consumers above, as a thread/feed/library change |
| `settings.translucent` | missing | **non-goal** | A background-image theme needs an image surface under the whole shell and alpha/blur tokens. The v2 token set is an opaque color contract (`ThreadColorsV2.kt`) installed at the root (`ThreadV2App.kt:2061-2066`), and the root is outside this family's ownership; desktop also has no wallpaper to inherit (the reference samples a gallery image: TiebaLite `activities/TranslucentThemeActivity.kt:1-40` uses `Palette` over a picked bitmap). A Settings-only alpha slider would tint nothing | Not shipped. Smallest next step: image-theme pipeline in `ThreadThemeV2` (surface alpha tokens + an image layer) plus the root install and a file port |
| `settings.bottomBar` | missing | **non-goal** | The v2 bottom bar exists only in the phone branch (`v2/shell/WorkbenchShell.kt:318-328`, `PhoneBottomBar` `:994`), and `usesBottomBar` is `isPhone` (`ThreadWindowGeometry.kt:86`). The v2 shell ships desktop-only, so pin/hide-on-scroll has no surface to move: the desktop chrome is the rail. Reference: Lightdao `lib/ui/widget/scroll_hide_bar.dart:12-133` (`ScrollHideController`) is a mobile bottom-bar controller | Not shipped. Smallest next step: only meaningful together with a bottom-bar layout on desktop (`settings.navLayout` above) |

## What was actually built (this pass)

### 1. Accent hue = the desktop answer to dynamic color
`ThreadThemeStyleV2` (core-ui) holds the two choices a token *set* can absorb without a new
palette. `ThreadColorsV2.withAccent` re-derives the accent family (accent, hover, pressed,
soft, on-soft, selection, focus ring, unread) from one authored light/dark seed per hue and
leaves every surface, line, ink and status token untouched. The six seeds reuse hues the
palette already declares (indigo/teal/green/amber/rose/violet), and a core-ui test asserts
the accent contrast pairs stay ≥ 4.5:1 on Paper, Graphite and Amoled. `ThreadAccentV2.Default`
returns the authored palette unchanged, so the stock look is byte-identical.

### 2. Font family installed through the theme channel
`AppearancePreferences` gained `fontFamily` and `accent` (both with defaults, so the existing
`appearance_preferences_v1` row decodes without a migration and default values are omitted
from the JSON). The production port installs the decoded style into
`ThreadThemeStyleStoreV2` on every repository emission, and `ThreadThemeV2` collects that
flow: an already-installed theme repaints when the choice changes, without the root
forwarding new parameters. `withFontFamily` re-faces all twelve roles except `code`/`numeric`
(they stay mono/tabular unless the reader chose all-mono).

### 3. Seven taps unlock two flags that really paint
`SettingsExperimentalV2` + `SettingsExperimentalStoreV2` own the tap counter and the two
Boolean rows (`settings_experimental_unlocked_v1`, `..._force_split_v1`,
`..._verbose_feedback_v1`). The About section shows a countdown (`再点击 N 次`) and, after
unlock, a 实验性 group. Both flags are read by the Settings page itself: forcing the split
below 720dp keeps the index beside the detail; the verbose banner appends `· r<revision>`.
A failed write rolls back only these rows.

## Defects found (not in the matrix)

1. **The appearance row could not carry a font/accent choice at all.** `SettingsStateV2`
   only knew theme/density/motion/scale/measure, so any new appearance preference would
   have been page state. Fixed by extending the domain object (defaults preserve old rows)
   and the presentation appearance.
2. **A theme option could not repaint without the root.** Fonts and accents are not
   `ThreadThemeV2` arguments; installing them in the root would need edits outside this
   family. The style channel closes that gap and is covered by a compose test that changes
   the choice *after* the theme is composed.
3. **The version row was plain text**, so the audit's "seven taps" could not even be
   counted. It is now a clickable row with a persisted unlock and a countdown hint.

## Tests added or updated

- `core-ui/src/jvmTest/.../theme/ThreadThemeStyleV2Test.kt` (new, 5): every accent keeps
  the accent contrast pairs ≥ 4.5:1 on all three palettes; accents are pairwise distinct
  while surfaces/ink/status stay identical; `Default` returns the authored palette; font
  choice re-faces roles and keeps code monospace; a style installed *after* composition
  repaints the already-installed theme.
- `SettingsThemeStylePersistenceTest.kt` (new, 3): real `SettingsRepositoryImpl` +
  in-memory SQLite — `SERIF`/`TEAL` are in the raw `appearance_preferences_v1` JSON and read
  back; the production `DomainSettingsDependenciesV2.observe()` installs the style into the
  channel; an unset row installs the stock style.
- `SettingsExperimentalPersistenceTest.kt` (new, 3): absent rows read as defaults; unlock
  and both flags are raw Boolean rows under their exact keys and round-trip through the
  port; a port without a settings repository reports its failure instead of success.
- `SettingsExperimentalReducerV2Test.kt` (new, 7): six taps write nothing / the seventh
  unlocks and persists; toggles are ignored while locked; an unlocked toggle persists the
  whole document; a failed write rolls back; loaded rows reach the controls; a stale
  success does not clear a newer write; the store writes through the port and adopts the
  answer.
- `SettingsExperimentalSectionV2Test.kt` (new, 7): seven real taps on 版本 unlock the
  section and record the write; the countdown hint; the forced split shows index + detail
  at 390dp; without the flag the same width still drills down; the banner carries `r0`;
  the default banner is unchanged.
- `SettingsAppearanceMapperV2Test` (+1): font/accent round-trip for every enum value, and
  the control → domain → painted-style chain.
- `SettingsReducerV2Test` (+2): font/accent selections save the domain value and keep the
  other choice; re-selecting the current value emits no write.

## Files

Added (under `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/settings/` unless noted):

- `SettingsExperimentalV2.kt` (preferences document, page slice, events, reducer)
- `SettingsExperimentalStoreV2.kt` (load once, serialized saves, rollback)
- `SettingsExperimentalSectionV2.kt` (hidden group + countdown hint)
- `SettingsThemeChannelV2.kt` (decodes the domain choice into the theme channel)
- `core-ui/src/commonMain/kotlin/ai/saniou/coreui/v2/theme/ThreadThemeStyleV2.kt`
  (accent seeds, font choice, channel, `withAccent`, `withFontFamily`)

Changed: `SettingsStateV2.kt`, `SettingsReducerV2.kt`, `SettingsAppearanceMapperV2.kt`,
`SettingsRowsV2.kt`, `SettingsAppearanceSectionV2.kt`, `SettingsHubV2.kt` (catalog rows),
`SettingsPageV2.kt` (experimental store + split/banner readers), `SettingsAboutSectionV2.kt`
(clickable version row + hidden group), `SettingsDependenciesV2.kt` (two port methods),
`DomainSettingsDependenciesV2.kt` (style install on observe + experimental read/write),
`core-domain/.../settings/AppearancePreferences.kt` (two enums + two fields),
`core-ui/.../theme/ThreadThemeV2.kt` (collect the channel).

## Known limits / risks

- The accent picker changes the *accent* family only. Status colors (ok/warn/danger/info)
  stay semantic, and source accents stay per-source — recoloring them would break the
  "identity vs chrome" contract.
- `settings.font` ships the three built-in Compose families. Imported font files are not
  offered: loading one needs an `expect/actual` face loader and a persisted file reference.
- `ThreadThemeStyleStoreV2` is process-wide state. It is installed from the repository (one
  writer) and read only by `ThreadThemeV2`; tests reset it in `@AfterTest`. A host that
  never starts the settings store keeps the stock style.
- `SettingsStoreV2.kt` stays at 561 lines: this pass did not touch it. The experimental
  slice has its own store specifically so the appearance store's dispatch table and
  revision path do not grow.
- The full `:composeApp:jvmTest` run (2581 tests) is green. `:core-data:jvmTest` has one
  foreign failure, `DiscoursePostingConnectorTest.repliesRejectAPollBeforeAnySideEffect`
  (the connector now accepts a poll in a reply — the composer/poll agent's in-progress
  change; `core-data/.../discourse/DiscoursePollMarkup.kt` is modified in the shared
  worktree and no Settings file is involved).
- Eight rows are `non-goal` because their only consumer is in a file this worktree forbids
  (`v2/shell/Workbench*.kt`, `ThreadV2App.kt`, `v2/thread/**`, `v2/feed/**`,
  `v2/library/**`). Each names the exact consumer path and the smallest next step; they are
  not platform impossibilities and should be revisited by the family that owns those
  surfaces.

## Commands run

```
flock /tmp/thread-gradle.lock env JAVA_HOME=/usr/lib/jvm/java-21-openjdk \
  ./gradlew :core-ui:compileKotlinJvm --console=plain                 # OK
  ./gradlew :core-ui:jvmTest --console=plain                          # OK (all)
  ./gradlew :composeApp:compileKotlinJvm --console=plain              # OK
  ./gradlew :composeApp:jvmTest --tests "ai.saniou.thread.v2.settings.*"  # OK (209+)
  ./gradlew :composeApp:jvmTest :core-data:jvmTest --console=plain
    # composeApp: 2581 tests, 0 failed
    # core-data:   844 tests, 1 failed (foreign poll test above)
```
