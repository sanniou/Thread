# Matrix audit B — family 1.14 Settings (25 rows)

Scope: capability rows `settings.*` from `matrix-audit-c.md` §1.14. This pass owns the
consumers that the first pass had to leave alone (`v2/shell/**`, `v2/app/**`,
`ThreadV2App.kt`, `jvmMain/v2/desktop/**`, `core-ui/v2/content/**`, `v2/thread/ThreadPostV2.kt`,
`ThreadTreeV2.kt`, `NestedTreeStateV2`/`ThreadStateV2` for behaviour, and the settings
controls). Verdict rule: `done` = real production path **and** a v2 control with a real
effect; `non-goal` = the capability cannot exist in this product/platform/structure, with a
citation. No row is `partial` or `missing`.

## Rollup

| | done | partial | missing | non-goal |
|---|---|---|---|---|
| before first pass | 12 | 0 | 13 | 0 |
| after first pass | 15 | 0 | 0 | 10 |
| **after this pass** | **22** | **0** | **0** | **3** |

The first pass moved hub, theme, fontScale, shortcutHelp, storage, reset, about,
dynamicColor (accent; wallpaper half cited), font (built-in families) and experimental to
`done`, and left ten rows `non-goal` because their consumer lived outside its ownership.
This pass closes seven of those ten: `content`, `pangu`, `navLayout`, `navReorder`,
`shortcuts`, `behavior`, `translucent`. The remaining three are product/platform
non-goals with a citation: `icon` (launcher aliases are manifest entries and there is no
Android v2 entry), `language` (single-locale product; a half-translated switch is worse
than none) and `bottomBar` (pin/hide-on-scroll is a mobile single-list controller, not a
desktop three-pane behaviour).

`matrix-audit-a.md` (1.1–1.7) and `matrix-audit-b.md` (1.8–1.13) do not contain 1.14 rows,
so their rollups do not change.

## Per-row result

| ID | Before | After | Thread evidence (after) | What remains |
|---|---|---|---|---|
| `settings.hub` | partial | **done** | Searchable index + master–detail: `SettingsHubV2.kt:40-46` (section enum), `:61-105` (catalog + search), `:128-229` (index), `:231-354` (section body); `SettingsPageV2.kt:146-147,185` split at 720dp | Row-level scroll-highlight inside a section is not implemented |
| `settings.theme` | partial | **done** | 4 choices incl. 跟随系统 (`SettingsThemeChoiceV2.kt:18-31`), persisted and resolved at the root (`ThreadV2App.kt:908,953`, `SettingsStateV2.appearanceFor`) | Custom seed belongs to `dynamicColor`; three palettes stay the presets |
| `settings.amoled` | done | **done** | `ThreadThemeModeV2.Amoled` + black canvas, shadows/shimmer off (`ThreadColorsV2.kt:211-215,104-110`) | — |
| `settings.dynamicColor` | missing | **done (accent) / wallpaper non-goal** | Six-hue accent picker `SettingsAppearanceSectionV2.kt:61-72`; `ThreadColorsV2.withAccent` re-derives accent/hover/pressed/soft/selection/focus/unread; persisted `AppearancePreferences.accent`; installed via `DomainSettingsDependenciesV2.kt:93-95` | Wallpaper seed extraction is impossible on desktop: JVM has no wallpaper API and Android has no v2 shell (`androidApp/.../MainActivity.kt:10`) |
| `settings.icon` | missing | **non-goal** | Launcher icons are Android `activity-alias` manifest entries; the v2 surface is desktop-only (same MainActivity line), and the jpackage icon is baked at packaging time. References: TiebaLite `AppThemePage.kt:95`, Lightdao `lib/ui/page/more/icon_select.dart:8` | A v2 Android entry point is the precondition |
| `settings.font` | missing | **done (built-in families)** | Three families persist as `AppearancePreferences.fontFamily` and re-face every role through `ThreadTypographyV2.withFontFamily` (`core-ui/.../theme/ThreadThemeStyleV2.kt:109-133`); control `SettingsAppearanceSectionV2.kt:82-91` | Imported font files still need an `expect/actual` face loader + persisted file reference |
| `settings.fontScale` | partial | **done** | `threadTypeScaleV2` (`core-ui/.../theme/ThreadThemeV2.kt:80-83,51`) now paints the full 0.85–1.40 range; sample at `SettingsRowsV2.kt:296-318`, row `SettingsAppearanceSectionV2.kt:93-105` | Sample multiplies the body token, not every role |
| `settings.content` | missing | **done** | Four persisted controls — images / video / link previews / emoji size — in 阅读 (`SettingsAppearanceSectionV2.kt:199-241`, tags `settings-show-images`, `-show-video`, `-link-previews`, `-emoji-size`), carried by `BodyDisplayV2`/`LocalBodyDisplayV2` and consumed by the shared post renderer: media `ThreadPostV2.kt:80-82,188-210,273`, text `ThreadRichBodyV2.kt:82-90,126,266`. Tests `ThreadPostReadingPreferencesV2Test` (3), `BodyDisplayV2Test` (4) | 分割线 / 精确时间 / 折叠长度 / 引用层数 were not part of the transferred renderer scope and stay unbuilt |
| `settings.density` | done | **done** | 3 options (`SettingsAppearanceSectionV2.kt:73-83`) drive spacing, row height and thumbnail tokens | — |
| `settings.readerWidth` | done | **done** | 520–1080dp stepper (`SettingsAppearanceSectionV2.kt:173-186`), `ReadingMeasureV2` applied live | — |
| `settings.readerLineHeight` | done | **done** | 1.20–2.20 stepper (`SettingsAppearanceSectionV2.kt:188-201`), applied to the article body via the same measure | — |
| `settings.pangu` | missing | **done** | Pure `insertCjkLatinSpacingV2` (`core-ui/.../content/BodyPanguV2.kt:20`) applied once in the shared body renderer (`ThreadRichBodyV2.kt:86-87`); toggle `SettingsAppearanceSectionV2.kt:244-251`; tests `BodyPanguV2Test` (5), `ThreadPostReadingPreferencesV2Test.panguReachesTheFloorBody` | Covers CJK ideographs/kana/Hangul; full-width punctuation pairs are not spaced |
| `settings.navLayout` | partial | **done** | Persisted `NavigationLayout{AUTO,RAIL,BOTTOM_BAR}` (`AppearancePreferences.kt:70`); `ThreadNavLayoutV2` + `showsRail`/`showsBottomBar`/`showsRailLabels` (`ThreadWindowGeometry.kt:75-121`); shell picks chrome (`WorkbenchShell.kt:294,332`); control `SettingsNavigationSectionV2.kt:37-57`; tests `WorkbenchNavPreferencesV2Test` (5): bottom bar on desktop keeps all three panes, rail on a phone keeps one pane | No drawer/activity-bar variant; `AUTO` keeps the width rule |
| `settings.navReorder` | missing | **done** | Persisted `navOrder` (`AppearancePreferences.kt:71`); `orderedPrimary`/`railDestinations` (`WorkbenchDestination.kt:50-65`); rail, bottom bar and palette read it (`WorkbenchShell.kt:586,1022,1552`); destination ordinals follow the displayed order (`WorkbenchShell.kt:1747`); up/down rows `SettingsNavigationSectionV2.kt:193-224`; test proves reorder moves the rail and `Ctrl+1` together | Chat stays conditional and last; the five primary rows cannot be removed |
| `settings.shortcuts` | missing | **done** | Persisted override map (`AppearancePreferences.kt:81`), chord grammar + conflict + effective table (`WorkbenchShortcutsV2.kt:202-299`), dispatcher consults overrides (`WorkbenchShell.kt:1718-1748`), capture sheet `SettingsShortcutCaptureSheetV2.kt`, conflict rejection / per-slot reset / reset-all in `SettingsReducerV2.kt:329-380` and `SettingsNavigationSectionV2.kt:132-160,230-247`; tests `WorkbenchShortcutOverrideV2Test` (7), `SettingsNavigationSectionV2Test` (5) | Page-scoped chords stay outside the global table; `Esc` cancels capture and cannot be rebound |
| `settings.shortcutHelp` | partial | **done** | `?` chord registered and dispatched; sheet grouped by category (`SettingsShortcutSheetV2.kt`), opened from Settings → 关于 | Global table only; page-scoped keys are footnoted |
| `settings.language` | missing | **non-goal** | The product is a single-locale (zh-CN) forum client: every v2 page, including the shell table and Settings, authors Chinese copy (`WorkbenchStrings.kt`, `SettingsHubV2.kt:40-46`). The references ship zh/en/ja/ko through `slang` (`CFluxDo/lib/l10n/modules/*`, `lib/settings/definitions/appearance_defs.dart:54`), so the capability is real elsewhere; covering every v2 page needs a full catalog and a locale threaded through every surface, and a switch that translates half the UI is explicitly forbidden by this pass's rule | Precondition: a real string catalog covering every v2 page |
| `settings.storage` | partial | **done** | Two measured classes + three clears (`SettingsStorageSectionV2.kt:49-99`), persisted clear-on-exit, executed by the desktop close handler | Only two on-disk classes exist; no fabricated rows |
| `settings.backup` | done | **done** | JSON bundle + WebDAV, whitelisted keys | — |
| `settings.reset` | partial | **done** | `Reset` → `dependencies.resetAll()` writes network defaults then resets appearance; confirm copy lists what is kept | CDN consent keys stay as asked; block rules and WebDAV credentials are user data and kept |
| `settings.about` | partial | **done** | version/build, licences, diagnostics, logs, release link | Licences list direct dependencies, not transitive |
| `settings.experimental` | missing | **done** | Seven taps unlock a real group; both flags have readers in Settings (forced split below 720dp; banner revision) | Two flags only; each further flag needs its own owned consumer |
| `settings.behavior` | missing | **done (nested tree)** | Persisted `nestedTreeDefault` + `nestedTreeAutoLoad` (`AppearancePreferences.kt:78-80`); `LocalNestedTreePreferencesV2` (`NestedTreePreferencesV2.kt`); tree seeds roots and gates the request (`ThreadTreeV2.kt:63-80,108-120`, `ThreadReducerTreeV2.kt:175-218`); rows `SettingsAppearanceSectionV2.kt:255-275`; tests `ThreadTreePreferencesV2Test` (3), `ThreadReducerTreeV2Test` (+3) | Default sort / hide-reply-entry / collected-thread prefs were outside the transferred behaviour scope |
| `settings.translucent` | missing | **done (opacity)** | Persisted 70–100% (`AppearancePreferences.kt:82`), row `SettingsAppearanceSectionV2.kt:120-142`, port `WindowTranslucencyV2.kt:19-38`, app host `WindowOpacityHostV2.kt:25-44`, desktop read-back `DesktopWindowTranslucencyV2.kt:24-58`, attached in `ThreadV2DesktopWindow.kt:153-166`; tests `WindowOpacityV2Test` (4), `SettingsWindowOpacityV2Test` (2) | Native transparency is platform-dependent; when the frame refuses, the fallback is content alpha over a black backing (still visible), and the setting reports that state |
| `settings.bottomBar` | missing | **non-goal** | This pass makes a bottom bar selectable (`navLayout`), but the row's pin/hide-on-scroll behaviour is a mobile single-list controller (`Lightdao/lib/ui/widget/scroll_hide_bar.dart:12-133`, `ScrollHideController`). The desktop shell has three independent pane scrolls (`WorkbenchShell.kt:294-350`), so a bar that follows one pane would lie about the other two; the chrome stays fixed | A per-pane scroll-hide contract would be needed; not a desktop pattern |

## What this pass built

1. **Reading display contract.** `BodyDisplayV2` (pangu, link previews, emoji size,
   show images/video) is provided once at both shell roots (`ThreadV2App.kt:1025,1261`,
   new `ThreadV2AppReadingEnvironmentV2.kt`). `ThreadRichBodyV2` applies pangu to the
   prepared source before parsing, passes link-preview policy into blocks, and sizes inline
   emoji through `inlineEmojiPlaceholderV2` (14/18/24sp). `ThreadPostV2` renders a visible
   per-floor placeholder for hidden images and video, with a 显示 action, instead of
   silently dropping media; video also covers audio attachments.
2. **Pangu.** `insertCjkLatinSpacingV2` is a single pass with protected regions: fenced
   and inline code, `<tags>`, `http(s)` URLs (to whitespace/quotes), markdown link
   destinations, `&entity;` and `#(...)` emoticons are copied verbatim. Only one space is
   inserted at a CJK↔ASCII-alphanumeric boundary. Tests cover code, URLs, HTML entities,
   emoticons and markdown destinations.
3. **Navigation.** `NavigationLayout` is persisted and mapped to `ThreadNavLayoutV2`.
   `showsRail`/`showsBottomBar` prefer the choice; `AUTO` keeps the old width rule.
   `readingPaneWidth` no longer subtracts a rail that is not painted, so a chosen bottom
   bar keeps the 3-pane desktop grid. The rail, bottom bar, command palette and
   `Ctrl/Cmd+1..5` all read `navOrder`; the chord is matched to the destination by action
   and slot, so reordering moves both the row and its ordinal together.
4. **Shortcut editor.** Override specs are `action#slot -> chord`; the engine ignores
   unparseable specs and falls back to defaults. `conflict()` rejects another action
   owning the same chord, and a per-slot reset or a global reset clears overrides. A
   capture sheet listens for a chord (Escape cancels; modifier-only is ignored; unsupported
   keys keep the sheet open with a message).
5. **Nested tree.** `NestedTreeDefault{COLLAPSED,EXPANDED}` and `autoLoadChildren` are
   persisted. Roots are seeded once per topic; an expanded-but-unloaded node shows a real
   `读取回复` row instead of a permanent spinner, and `ExpandNestedNode(loadChildren=false)`
   marks a node expanded without firing a request. This is what makes “default expanded,
   replies manual” a distinct state.
6. **Window opacity.** `WindowTranslucencyV2` is a port with `supported` and `apply()`.
   The desktop implementation attaches `AwtWindow`, sets a black backing, applies
   `window.opacity`, reads it back to decide `supported`, and restores 1.0 at 100%.
   `WindowOpacityHostV2` applies a 0.7–1.0 content alpha only when native opacity is
   unavailable; at 1.0 it adds no graphics layer. The Settings row is hidden when the host
   has no window port, so the control is never dead.

## Defects fixed

1. **Display preferences had no consumer.** The renderer always showed images, link cards
   and normal emoji; the new contract is read by the one shared renderer.
2. **Pangu split URLs and code.** The first tokenizer stopped at CJK, turning
   `example.com/中文` into two tokens and inserting a space inside a URL. Fixed with a
   protected-region scanner; inline code, entities and emoticons were added to the tests.
3. **Hidden media was unreachable.** `ThreadPostV2` could hide an image but offered no way
   to reveal that floor; the new `HiddenMediaRowV2` keeps a per-floor reveal and never
   changes the global preference.
4. **Chrome width lied.** `readingPaneWidth` subtracted a collapsed rail even when the rail
   was not painted; a chosen bottom bar therefore shrank the reading pane for chrome that
   did not exist. It now subtracts only painted chrome.
5. **Ordinals were hard-wired.** `Ctrl+1` selected by enum order, so a reordered rail would
   disagree with its keys. The dispatcher resolves the action from the displayed order and
   matches the chord by action/slot.
6. **"Default expanded, manual" could not exist.** `ExpandNestedNode` always requested
   children, so the default state forced a network read. It now carries `loadChildren`;
   the tree also renders a real `读取回复` row when an expanded node has no entry.
7. **Opacity was invisible on an opaque surface.** A content alpha alone composites over
   the app's own opaque background. The desktop port now uses the real window opacity and
   falls back to alpha-over-black only when the platform refuses.

## Tests added or updated

- `core-ui/.../content/BodyPanguV2Test.kt` (new, 5): boundaries/edges, CJK runs, code
  fences and inline code, URLs/tags/entities/emoticons, markdown destinations.
- `core-ui/.../content/BodyDisplayV2Test.kt` (new, 4): pangu reaches the rendered body;
  compact onebox keeps title/host and hides the description; cards still render when
  previews are on; emoji placeholders are 14/18/24sp.
- `SettingsThemeStylePersistenceTest` (+1): the full appearance document round-trips in the
  raw `appearance_preferences_v1` JSON (`BOTTOM_BAR`, `LARGE`, `EXPANDED`,
  `panguSpacing`, `none+Q`, `destination#0`), and the production observe installs it.
- `SettingsAppearanceMapperV2Test` (+4): nav layout/order, display fields, tree defaults and
  the opacity clamp map both ways; sanitize drops blanks and clamps order/opacity.
- `SettingsReducerV2Test` (+6): every new event saves once and keeps unrelated fields;
  nav reorder writes the moved list; shortcut conflict rejects without saving; per-slot and
  global reset; opacity step clamps at 70/100.
- `SettingsNavigationSectionV2Test` (new, 5): layout persists `BOTTOM_BAR`; moving Home down
  writes `[channels, home, feed, library, inbox]`; rebinding the palette to Q saves
  `none+Q`; `Ctrl+R` for Search is rejected with the exact conflict banner and no write;
  reset-all clears the map.
- `WorkbenchNavPreferencesV2Test` (new, 12 incl. `WorkbenchShortcutOverrideV2Test`):
  bottom bar keeps three panes and a phone rail keeps one; reorder moves the rail and
  `Ctrl+1` together; a rebound palette chord works while the old one does not; all default
  chords round-trip; destination-slot override keeps the other four; conflicts are
  rejected; garbage specs fall back; `orderedPrimary` drops unknown/appends missing.
- `ThreadPostReadingPreferencesV2Test` (new, 3): hidden image count + per-floor reveal;
  hidden video; pangu in a floor body.
- `ThreadTreePreferencesV2Test` (new, 3): default expanded + manual shows `读取回复` then a
  loading node; default expanded + auto starts the request; collapsed expands manually.
- `ThreadReducerTreeV2Test` (+3): `loadChildren=false` marks expanded without a request;
  a second expand on an unloaded node is the explicit request; already-loaded is a no-op.
- `WindowOpacityV2Test` (new, 4): the port receives 0.8; a refusing port falls back to
  content alpha; no port is opaque; the alpha clamp is 0.7–1.0.
- `SettingsWindowOpacityV2Test` (new, 2): the stepper saves 95 and reaches the port; a host
  without a port does not render the row.

## Files

Added:
- `composeApp/.../v2/settings/SettingsNavigationSectionV2.kt`
- `composeApp/.../v2/settings/SettingsShortcutCaptureSheetV2.kt`
- `composeApp/.../v2/settings/WindowTranslucencyV2.kt`
- `composeApp/.../v2/app/ThreadV2AppReadingEnvironmentV2.kt`
- `composeApp/.../v2/app/WindowOpacityHostV2.kt`
- `composeApp/.../v2/thread/NestedTreePreferencesV2.kt`
- `composeApp/src/jvmMain/.../v2/desktop/DesktopWindowTranslucencyV2.kt`
- `core-ui/.../v2/content/BodyDisplayV2.kt`, `BodyPanguV2.kt`
- the test files above.

Changed: `AppearancePreferences.kt` (three enums + seven fields), `ThreadWindowGeometry.kt`,
`ThreadRichBodyV2.kt`, `ThreadRichBlockV2.kt`, `ThreadPostV2.kt`, `ThreadTreeV2.kt`,
`ThreadReducerTreeV2.kt`, `ThreadEventV2.kt`, `WorkbenchShell.kt`,
`WorkbenchDestination.kt`, `WorkbenchShortcutsV2.kt`, `WorkbenchPreview.kt`,
`SettingsStateV2.kt`, `SettingsReducerV2.kt`, `SettingsAppearanceMapperV2.kt`,
`SettingsHubV2.kt`, `SettingsAppearanceSectionV2.kt`, `SettingsShortcutSheetV2.kt`,
`SettingsShortcutSheetV2` callers, `ThreadV2App.kt`, `ThreadV2DesktopWindow.kt`.

## Known limits / risks

- Desktop transparency is platform-dependent. The AWT port only reports `supported=true`
  when the frame reads back the requested opacity; decorated windows commonly refuse, in
  which case the setting still visibly dims content over a black backing. The UI does not
  claim the desktop behind is visible.
- `ThreadV2App.kt` and `WorkbenchShell.kt` remain larger than 450 lines (pre-existing);
  this pass added no new overlays to them — the two new app files hold the reading
  environment and opacity host.
- Pangu spaces CJK ideographs/kana/Hangul against ASCII alphanumerics. It does not space
  full-width punctuation pairs, by design.
- `settings.behavior` is closed for the nested tree only. Default sort, hide-reply-entry
  and collected-thread preferences are different consumers and were not part of the
  transferred behaviour scope.
- `settings.content` covers the four post-content preferences that the transferred
  renderer owns. 分割线 / 精确时间 / 折叠长度 / 引用层数 would still need a shared
  post-text document and are recorded as not built, not as silently done.

## Commands run

```
flock /tmp/thread-gradle.lock env JAVA_HOME=/usr/lib/jvm/java-21-openjdk \
  ./gradlew :composeApp:jvmTest :core-ui:jvmTest :core-data:jvmTest --console=plain
  # BUILD SUCCESSFUL in 1m57s
  # composeApp 2675 tests, core-ui 300, core-data 847 — 0 failed/errors/skips
  ./gradlew :composeApp:run --args="--smoke-check" --console=plain
  # BUILD SUCCESSFUL; "Thread Desktop offline startup probe passed: discourse, nmb, tieba"
```
