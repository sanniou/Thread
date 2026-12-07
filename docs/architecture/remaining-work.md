# Remaining work ledger — closed 2026-12-03

Baseline commit `1a8d4bfe`; this wave was executed in the shared working tree and is
covered by commit "refactor: complete presentation architecture and test gates".

Final: **268 test classes / 1469 tests / 0 failures / 0 errors / 0 skipped**;
Kover line **60.50%** / branch **33.64%** (gate 60/33); desktop `--smoke-check` passes.

## 9A — Adapter + Repository closure — DONE
- 27/27 ViewModel adapters directly instantiated (97 tests).
- 42/42 repositories have direct tests; added ChannelAction, Reference, UserContent,
  DefaultProductActionExecutor.

## 9B — Page-level Compose smoke — DONE
- 21 pages / 51 smoke tests (was 9/27); added Channel, forum Search, TopicDetail, Trend,
  TopicHub, ArticleDetail, AddFeedSource, Post, UserDetail, SourceManager, CommandPalette,
  AppShell.

## 9C — Parameterized helper + paging — DONE
- `core-common/.../rememberParameterizedScreenModel.kt`; page-level `localDI()` = 0.
- Feed/Reader/Trend/GlobalSearch/Topic paging flows moved into `UiState`; no parallel paging
  properties remain.

## 9D — Coverage/CI — DONE
- `composeApp` included in Kover aggregation; gate raised to 60/33.
- CI runs all seven JVM test tasks + coverage + smoke + artifact upload.
- `BookmarkScreenshotSmokeTest` rasterizes a real page and asserts non-background pixels
  (not a pixel-diff golden).

## 9E — Architecture hygiene — DONE
- `PostReducer/PostUiState` are Compose-free (`ComposerText`); Post/ImagePreview ScreenModel
  keys include reply target / stable image fields.
- `ThreadTextField.readOnly` + `textStyle`; all raw product `OutlinedTextField` removed.
- File size is a **diagnostic, not a gate** (see §Note below): the 450-line target was a
  self-imposed rule of thumb from the God-VM split, not a project requirement. The vendored
  palette ports (744/494) stay as-is.
- 16 stale raw-control imports removed.

### Note on the 450-line budget

The 450-line number was invented during the presentation refactor as a proxy for "this file
probably mixes unrelated responsibilities". It was useful then (the God VMs really did hide
coupling), but as a blanket rule it costs more than it returns and is **not a priority**.
Current standing: split a file when it genuinely mixes responsibilities or is hard to navigate
(e.g. the 1500-line thread wiring, the 2800-line composition root); do not split a cohesive
400–900-line file just to cross a number, and never let the number shape feature work.

## 9F/9H — Test isolation — DONE
- Leak-guarded Main dispatcher in forum/reader/feed/composeApp tests; no cross-test
  `Dispatchers.Main` poisoning.
- Page-smoke fixture logs are `CopyOnWriteArrayList`; repeated full runs green.

## 9I — Time/scope leaks — DONE
- `now: () -> Long` injected into all holders that need time; no `Clock.System.now()` in
  holder bodies.
- UserDetail Back moved into its holder; AddFeedSource hidden Main scope removed.
- Remaining `Clock.System.now()` only as composition-boundary defaults in UI components.

## Explicitly bounded residuals
- 15 buffered effect channels are single-consumer by design; no multi-collector/overflow test.
- 13 VMs inject fake text resolvers; real localized strings and hash i18n keys are not
  individually asserted.
- No pixel-diff golden, no Android/iOS UI tests; Kover measures JVM only.
- `Palette.kt` / `ColorCutQuantizer.kt` are vendored ports kept upstream-shaped.
