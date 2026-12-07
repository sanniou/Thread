# Presentation refactor status

Snapshot: **2026-12-03 05:10 +0800** (after Themes 6A-6D, 7A-7H, 8A, 9A-9I2), working tree on top of
`64e02505` (`release: 0.56`).
All numbers below were re-computed from source/XML. The final JVM test run is
**268 test classes / 1469 tests / 0 failures / 0 errors / 0 skipped**.
Page-level Compose smoke covers **21 pages / 51 tests** plus one screenshot smoke; pixel-diff goldens remain 0.

This is the migration ledger for the presentation pattern defined in
[`target-presentation.md`](target-presentation.md). The target rules are unchanged; this file
records what was migrated, how dependency counts moved, and what debt remains.

## 1. Target pattern

```
Screen (stateless rendering, route identity)
  -> ViewModel (Voyager ScreenModel; construction + delegation only)
    -> StateHolder (orchestration; injected CoroutineScope; narrow `*Dependencies`)
      -> Reducer (pure `(UiState, Action) -> UiState`)
        -> narrow ports / repository or use-case calls
```

Per screen: one immutable `UiState`, one `Event` sealed type, one pure reducer, one holder (or a
small facade over concern holders), and one-shot `Effect`s in a buffered `Channel`.

## 2. Slices migrated

The W labels below are the **presentation-refactor slices** referenced by the slice reports. They
are not the same numbering as the UI-redesign waves in `doc/UI_ARCHITECTURE.md` §10.

| Slice | Scope | ViewModels | Status |
|---|---|---|---:|
| **W1** | Search exemplar | `SearchViewModel` | 1 / 1 |
| **W2** | Shell / auxiliary screens (`composeApp`) | `ActivityCenter`, `Bookmark`, `History`, `Inbox`, `Operations`, `GlobalSearch`, `SyncSettings`, `SocialDetail` | 8 / 8 |
| **W3** | Forum main path (`feature-forum`) | `ForumDetail`, `Channel`, `ImagePreview`, `SourceInit`, `Post`, `Reference`, `SourceManager`, `Subscription`, `TopicDetail`, `TopicHub`, `Topic`, `Trend`, `UserDetail`, `User` | 14 / 14 |
| **W4** | Reader + Feed | `Feed`, `ArticleDetail`, `AddFeedSource`, `Reader` | 4 / 4 |
| | **Total** | | **27 / 27** |

Artifacts in the working tree:

- **27 reducers** (`*Reducer.kt`, all `object` + pure `reduce`).
- **27 screen `UiState` types**: 25 in dedicated `*UiState.kt` files, `SyncSettingsUiState`
  (typealias in `composeApp/src/commonMain/kotlin/ai/saniou/thread/feature/settings/SyncSettingsReducer.kt:10`)
  and `SocialDetailUiState` (in
  `composeApp/src/commonMain/kotlin/ai/saniou/thread/feature/social/SocialDetailContract.kt`). The shared `PagingUiState` helper also lives in its own file.
- **46 screen holder files**: 4 facade/composition roots (`ChannelStateHolder`, `FeedStateHolder`,
  `ReaderStateHolder`, `TopicStateHolder`) + 42 concern holders. Plus the shell
  `AppStateHolder` (out of the 27; see debt).
- **27 reducer test files**, **41 holder test files** and **27 ViewModel adapter test files** (101 presentation test files / 830 tests).
- **268 test classes / 1469 tests** total. The remaining 639 tests are core-module tests,
  core-ui Compose tests, integration, shell, offline-discovery, database/paging/contract tests,
  and 21 page-level smoke classes (51 tests) plus one screenshot smoke.
- **6 core-ui Compose UI test files / 24 tests** (W1 atoms/patterns; not counted as presentation
  VM tests). `ThreadTestTheme.kt` is a test-theme helper, not a test file.

Theme 5A removed the remaining page-level *business dependency* lookups:

- **Inbox**: `ContentLinkRepository` moved into `InboxStateHolder`, which emits
  `OpenExternal` / `OpenInternal` / `Unsupported` effects.
- **Channel**: `UpdateWorkspaceSessionUseCase` moved into `ChannelActionsStateHolder` actions.
- **Post**: `SourceCatalog` moved into the `PostCapabilities` port/state.
- **TopicDetail**: `ContentGraphRepository`, workspace last-content bookkeeping and the image
  provider moved into the new `TopicRelatedStateHolder` (5th concern holder; VM 17→21 params).
- **ArticleDetail**: content-graph, workspace and related pager moved into
  `ArticleDetailStateHolder` (VM 4→6 params).
- **Routes.kt**: `FeedRoute` now uses Voyager Kodein `rememberScreenModel()`.

## 3. Dependency counts for the 27 ViewModels

Method:

- **After**: primary-constructor parameters parsed from the current source with a depth-aware
  Kotlin parameter parser (`(`, `<`, `[`, `{` nesting; `->` does not close a generic; strings and
  annotations skipped). “Deps” excludes `String`, `Int`, `Long`, `Boolean`, `Float`, `Double`.
- **Before**: the pre-refactor source was never committed. Counts were recovered from the
  pre-refactor `*ViewModel.class` signatures in Gradle's local build cache (entries without a
  `*StateHolder` field, minimum constructor arity). For the 25 VMs that exist at `HEAD`, the
  counts match `git show HEAD:<path>` source parsing exactly. `ForumDetailViewModel` and
  `TopicHubViewModel` do not exist at `HEAD`; their pre-refactor classes (6 and 5 params) were
  produced by the uncommitted pre-refactor tree and match the current counts.

| ViewModel | before params | before deps | after params | after deps | Δ params | concern holders | max holder deps |
|---|---:|---:|---:|---:|---:|---:|---:|
| ActivityCenterViewModel | 3 | 3 | 3 | 3 | 0 | 1 | 5 |
| AddFeedSourceViewModel | 2 | 2 | 3 | 3 | +1 | 1 | 4 |
| ArticleDetailViewModel | 4 | 3 | 6 | 5 | +2 | 1 | 6 |
| BookmarkViewModel | 3 | 3 | 3 | 3 | 0 | 1 | 4 |
| ChannelViewModel | 16 | 16 | 16 | 16 | 0 | 3 (+facade) | 5 |
| FeedViewModel | 9 | 9 | 9 | 9 | 0 | 2 (+facade) | 6 |
| ForumDetailViewModel | 6 | 3 | 6 | 3 | 0 | 1 | 6 |
| GlobalSearchViewModel | 4 | 4 | 6 | 6 | +2 | 1 | 7 |
| HistoryViewModel | 1 | 1 | 1 | 1 | 0 | 1 | 4 |
| ImagePreviewViewModel | 3 | 2 | 3 | 2 | 0 | 1 | 3 |
| InboxViewModel | 1 | 1 | 2 | 2 | +1 | 1 | 3 |
| OperationsViewModel | 2 | 2 | 2 | 2 | 0 | 1 | 4 |
| PostViewModel | 6 | 6 | 7 | 7 | +1 | 1 | 9 |
| ReaderViewModel | 12 | 12 | 12 | 12 | 0 | 3 (+facade) | 6 |
| ReferenceViewModel | 1 | 1 | 1 | 1 | 0 | 1 | 2 |
| SearchViewModel | 4 | 1 | 7 | 3 | +3 | 1 | 7 |
| SocialDetailViewModel | 5 | 3 | 5 | 3 | 0 | 1 | 6 |
| SourceInitViewModel | 4 | 3 | 4 | 3 | 0 | 1 | 5 |
| SourceManagerViewModel | 4 | 4 | 4 | 4 | 0 | 1 | 4 |
| SubscriptionViewModel | 6 | 6 | 6 | 6 | 0 | 1 | 7 |
| SyncSettingsViewModel | 13 | 13 | 13 | 13 | 0 | 4 (no facade) | 6 |
| TopicDetailViewModel | 15 | 15 | 21 | 21 | +6 | 5 | 7 |
| TopicHubViewModel | 5 | 2 | 5 | 2 | 0 | 1 | 5 |
| TopicViewModel | 11 | 8 | 11 | 8 | 0 | 2 (+facade) | 5 |
| TrendViewModel | 4 | 3 | 4 | 3 | 0 | 1 | 4 |
| UserDetailViewModel | 10 | 8 | 10 | 8 | 0 | 3 | 7 |
| UserViewModel | 3 | 3 | 3 | 3 | 0 | 1 | 3 |
| **Total** | **157** | **137** | **173** | **152** | **+16** | **42 + 4 facades** | **9** |

Interpretation:

- The **ViewModel constructor barely changed by design** (`target-presentation.md` §2/§5: keep
  the DI-facing constructor source-compatible). The refactor moved orchestration out of the VM,
  it did not shrink the DI seam. 20 of 27 VMs have identical before/after counts.
- Theme 5A moved four page-side collaborators into holders: `TopicDetail 17→21 (+4)`,
  `ArticleDetail 4→6 (+2)`, `Inbox 1→2 (+1)`, `Post 6→7 (+1)`. Relative to the pre-refactor
  baseline the same four VMs are `+6`, `+2`, `+1`, `+1`.
- The remaining increases are product behavior that shipped with the slices:
  `Search +3` (`initialQuery`, suggestions use case, source repository),
  `GlobalSearch +2` (suggestions), `AddFeedSource +1` (injectable `CoroutineScope` for the
  non-Voyager sheet).
- The effective unit of testability is the **concern holder**: the largest holder dependency set
  is 9 (Post), versus 16 in the old `ChannelViewModel` and 15 in the old
  `TopicDetailViewModel`. The 15→21-argument `TopicDetailViewModel` now builds five holders whose
  dependency sets are 5–7 each.
- Facade holders (`Channel`, `Feed`, `Reader`, `Topic`) still take their sub-dependency groups;
  those are composition objects, not external collaborators, and are excluded from
  “max holder deps”.

## 4. `localDI()` count

Command: `grep -rn "localDI(" --include="*.kt" composeApp core-* feature-* | grep -v /build/`.

| Point in time | calls | files | location |
|---|---:|---:|---|
| `HEAD` `64e02505` | 17 | 17 | all in pages + `App.kt` |
| First post-refactor snapshot (18:31) | 19 | 19 | +2 new pages (`ForumDetailPage`, `TopicHubPage`); `App.kt` call moved to `Routes.kt` |
| Theme 5A final (19:37) | 0 | 0 | no source match, including imports |
| Theme 8A final (00:56, 2026-12-03) | 13 | 13 | parameterized pages construct their tagged ScreenModel through `di.direct.factory<Params, VM>()`; business dependencies remain in the factory |
| Theme 9C1 final (02:21, 2026-12-03) | **1** | **1** | one call inside `core-common/.../rememberParameterizedScreenModel.kt`; **0 in pages** |

Theme 8A temporarily reintroduced `localDI()` in 13 parameterized pages to fix Voyager-Kodein's
tagged lookup. Theme 9C1 moved that seam into
`core-common/.../compose/rememberParameterizedScreenModel.kt`: pages call the helper with their
route tag/params, the helper performs the untagged factory lookup. Page-level `localDI()` is now 0;
the only source match is the helper itself (plus a KDoc mention).


## 5. Test count before / after

The 121 baseline is the pre-refactor audit snapshot recorded at 16:10; that tree was never
committed. `HEAD` only contains 46 files / 84 tests because the product/UI work itself was
uncommitted. The after column is the final 2026-12-03 snapshot and matches the final XML.

| Module | before files | before `@Test` | after files | after `@Test` | Δ tests |
|---|---:|---:|---:|---:|---:|
| core-common | 0 | 0 | 0 | 0 | 0 |
| core-domain | 10 | 18 | 36 | 196 | +178 |
| core-data | 32 | 67 | 73 | 235 | +168 |
| core-network | 0 | 0 | 0 | 0 | 0 |
| core-ui | 3 | 7 | 21 | 81 | +74 |
| feature-forum | 4 | 14 | 64 | 512 | +498 |
| feature-feed | 0 | 0 | 4 | 35 | +35 |
| feature-reader | 0 | 0 | 9 | 91 | +91 |
| composeApp | 7 | 15 | 61 | 319 | +304 |
| **Total** | **56** | **121** | **268** | **1469** | **+1348** |

Infrastructure added: `libs.kotlinx.coroutines.test` in `commonTest` for `feature-forum`,
`feature-feed`, `feature-reader`, and in `jvmTest` for `composeApp`. No Turbine, no MockK, no
`Dispatchers.setMain` (0 matches); holder tests use `backgroundScope` and `advanceTimeBy`.
Theme 5A added 21 tests: Inbox +3, Channel +4, Post +1, TopicDetail +7,
ArticleDetail +6; the Theme 5A milestone was 123/829 (`TopicRelatedStateHolderTest.kt` is the
extra class versus the 122 in the handoff note). Theme 5B then added 5 `core-ui` Compose UI test
files / 21 tests (W1 atoms/patterns). Themes 6A-6D/7A-7E/8A then added API/repository/use-case/
page-smoke/shell tests, taking the final total to **268 classes / 1469 tests**. `ThreadTestTheme.kt`
is a test-theme helper, not a test file. `core-ui/build.gradle.kts` adds
`jvmTest.dependencies { implementation(compose.uiTest) }`; tests use
`@file:OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)` and
`androidx.compose.ui.test.v2.runComposeUiTest`; task `:core-ui:jvmTest`.

## 6. Known deviations / risks carried by the slices

These are **debt, not sanctioned variants**. They do not change the target rules.

### 6.1 Effects buffering

15 effect channels use `Channel<Effect>(Channel.BUFFERED)` + `receiveAsFlow()`: 12 holder files
(ArticleDetail, Bookmark, GlobalSearch, FeedTimeline, ForumDetail, Inbox, Post, SourceManager,
Subscription, TopicHub, Trend, User) plus `TopicDetailStore`, `UserDetailStore`, and
`TopicReducer.kt` (which contains `TopicStateStore`). Consequences:

- single-consumer semantics; a second collector would split effects;
- buffered items are retained while no collector is attached, but overflow suspends the sender;
- `SubscriptionPage`, `TrendPage`, `UserDetailPage`, `UserPage` use `collectLatest`, which cancels
  an in-flight effect handler if a newer effect arrives;
- tests collect effects into a list in `backgroundScope` (e.g.
  `feature-forum/src/commonTest/kotlin/ai/saniou/forum/workflow/forumdetail/ForumDetailStateHolderTest.kt:56`),
  but do not test multiple collectors or buffer overflow.

### 6.2 Paging inside `UiState` (closed by Theme 9C2)

All five paging flows now live in their screen state:

| State | Field |
|---|---|
| `FeedUiState` | `timeline: Flow<PagingData<TimelineItem>>` |
| `ReaderUiState` | `articles: Flow<PagingData<Article>>` |
| `TrendUiState` | `trendPaging: Flow<PagingData<TrendItem>>` |
| `GlobalSearchUiState` | `collectionResults: Flow<PagingData<GlobalSearchResult>>` |
| `TopicUiState` | `topics` (duplicate removed) |

Holders install the flow once through an explicit reducer action; flow identity stays stable for
the holder lifetime, so `collectAsLazyPagingItems()` does not restart on unrelated state changes.
Tests assert initial-state presence and identity preservation. No parallel paging properties remain.

### 6.3 Localization at the boundary

13 ViewModels resolve Compose strings and pass a text resolver / message lambda into the holder:
`ActivityCenter`, `Bookmark`, `History`, `Inbox`, `Operations`, `GlobalSearch`, `SyncSettings`,
`SocialDetail`, `Post`, `Reference`, `SourceManager`, `Subscription`, `AddFeedSource`, plus the
`Channel`/`Topic` default text objects. This keeps holders free of Compose resources, but:

- holder tests always inject fake text resolvers, so the real localized strings are untested;
- `SyncSettingsViewModel` (161 lines) and `AppStateHolder` call `getString(...)` directly;
- hash-based i18n keys remain a W6 issue in `doc/UI_ARCHITECTURE.md`.

### 6.4 Prefixed behavior fixes

- Forum suggestions are rendered with a ` · 吧` suffix so “进吧” and “搜关键词” stay
  distinguishable:
  `feature-forum/src/commonMain/kotlin/ai/saniou/forum/ui/components/SearchSuggestionRow.kt:65`,
  locked by `SearchSuggestionLabelTest.forumSuggestionCarriesForumSuffix`.
- Refresh task keys are namespaced: `forum:<sourceId>:catalog` in
  `feature-forum/src/commonMain/kotlin/ai/saniou/forum/workflow/home/ChannelReducer.kt:57,78`;
  `reader:` in `feature-reader/src/commonMain/kotlin/ai/saniou/reader/workflow/reader/ReaderReducer.kt:67,97`;
  feed filters both prefixes in
  `feature-feed/src/commonMain/kotlin/ai/saniou/feature/feed/workflow/FeedReducer.kt:88,141-142`.
  This prevents cross-feature refresh failures from contaminating state, and is covered by the
  Channel/Reader/Feed reducer tests.
- Search gained `initialQuery` + `consumedSuggestionQuery` semantics; the consume-hide behavior is
  locked by `SearchReducerTest` / `SearchStateHolderTest`.

### 6.5 Other deviations (closed or explicitly bounded)

- **Post reducer purity**: Theme 9E replaced `TextFieldValue`/`TextRange` with pure
  `ComposerText` (clamped text + selection); `PostReducer/PostUiState` have no Compose imports.
  The UI boundary maps to the String-based `ThreadTextField`.
- **UserDetail Back**: Theme 9I moved `Event.Back` into `UserDetailContentStateHolder`; the
  ViewModel no longer launches `screenModelScope`.
- **AddFeedSource scope**: Theme 9I removed the hidden `CoroutineScope(Main.immediate)` default;
  `ReaderScreen` supplies its remembered scope.
- **Clocks**: Themes 9I/9I2 injected `now` into GlobalSearch/SyncSettings appearance+sources/
  ChannelWorkspace/Trend/TopicMetadata/TopicEngagement/ReaderSessionPersister, plus pure
  `SourceHealthCard.isRateLimitActive` and `PoTag.holidayEmojiFor`. Composition-root defaults
  remain at the boundary; no holder body reads `Clock.System.now()`.
- **Shell**: `AppStateHolder` remains a facade over four holders (Theme 7D); not reducer-based,
  but covered by 32 shell tests.

## 7. Remaining architectural debt

Updated after Themes 9A-9I2.

1. **ViewModel adapters**: 27/27 directly instantiated (Theme 9A); no adapter gap.
2. **Page-level Compose UI**: 21 pages / 51 smoke tests + 1 screenshot smoke. Missing:
   golden/pixel-diff, Android/iOS UI, and a few transient skeleton states.
3. **Coverage gate**: Kover 0.9.11 includes composeApp; line **60.50%** / branch **33.64%**;
   threshold 60/33.
4. **API contracts**: 10/10 interfaces, 127/127 methods covered.
5. **Repository contracts**: 42/42 have direct tests.
6. **Effects/localization**: 15 buffered effect channels intentionally single-consumer; no
   multi-collector/overflow test. 13 VMs inject fake text resolvers; real localized strings are
   not individually asserted. Hash i18n keys remain.
7. **`AppStateHolder`**: split into 4 holders with 32 tests; not reducer-based.
8. **DI seams**: page-level `localDI()` is 0; one helper in core-common. Wide VM constructors
   remain (TopicDetail 21, Channel 16, SyncSettings 13) because adapters are the DI seam.
9. **Core-ui size**: `Palette.kt` 744 / `ColorCutQuantizer.kt` 494 are vendored ports. The
   "<450 lines for first-party files" target was a self-imposed heuristic from this refactor,
   not a project rule; it is now a diagnostic only (see `remaining-work.md` §Note).

## 8. Reproduction

Run from the repository root.

```bash
# 1. Module test files and @Test methods (source of truth).
#    Final snapshot: 268 classes / 1469 tests; core-ui 21 classes / 81 tests.
for d in core-domain core-data core-ui feature-forum feature-feed feature-reader composeApp; do
  echo -n "$d files="
  find "$d/src" \( -name '*Test.kt' -o -name '*Tests.kt' \) | wc -l
  echo -n "$d tests="
  find "$d/src" \( -name '*Test.kt' -o -name '*Tests.kt' \) \
    | xargs grep -h '@Test' | wc -l
done

# 2. Gradle XML cross-check (final 2026-12-03 run).
python3 - <<'PY'
import glob, xml.etree.ElementTree as ET
for m in ["core-domain","core-data","core-ui","feature-forum","feature-feed","feature-reader","composeApp"]:
    t=f=e=s=0
    for p in glob.glob(m+"/build/test-results/**/*.xml", recursive=True):
        r=ET.parse(p).getroot()
        t+=int(r.get("tests",0)); f+=int(r.get("failures",0))
        e+=int(r.get("errors",0)); s+=int(r.get("skipped",0))
    print(m, t, f, e, s)
PY

# 3. localDI (expect no output) and composition-root DI.
grep -rn "localDI" --include='*.kt' composeApp core-* feature-* | grep -v /build/
grep -rn "di.direct.instance" --include='*.kt' composeApp core-* feature-* | grep -v /build/

# 4. ViewModel constructor parse (after) and HEAD cross-check (before).
python3 - <<'PY'
import os, re
ROOT="."
PRIM={"String","Int","Long","Boolean","Float","Double","Unit"}
def params(src, cls):
    m=re.search(r"(?:^|\n)\s*(?:public\s+|internal\s+|open\s+|abstract\s+|final\s+)*class\s+"+re.escape(cls)+r"\b", src)
    if not m: return []
    i=m.end()
    while i<len(src) and src[i] in " \t\r\n": i+=1
    if i>=len(src) or src[i]!="(": return []
    depth=0; cur=""; out=[]; j=i; q=None; esc=False
    while j<len(src):
        c=src[j]
        if q:
            cur+=c
            if esc: esc=False
            elif c=="\\": esc=True
            elif c==q: q=None
            j+=1; continue
        if c in "\"'": q=c; cur+=c; j+=1; continue
        if c=="-" and j+1<len(src) and src[j+1]==">": cur+="->"; j+=2; continue
        if c in "(<[{":
            depth+=1
            if depth>1: cur+=c
            j+=1; continue
        if c in ")>]}":
            depth-=1
            if depth==0 and c==")":
                if cur.strip(): out.append(cur.strip())
                break
            cur+=c; j+=1; continue
        if c=="," and depth==1: out.append(cur.strip()); cur=""
        else: cur+=c
        j+=1
    return out
for base,_,files in os.walk("."):
    if "/build/" in base or "/Test" in base or base.endswith("/di") or "/TiebaLite" in base: continue
    for f in files:
        if not f.endswith("ViewModel.kt"): continue
        p=os.path.join(base,f); src=open(p,encoding="utf-8").read()
        ps=params(src,f[:-3]); types=[x.split(":",1)[1].split("=")[0].strip().rstrip("?").rsplit(".",1)[-1] for x in ps]
        print(f[:-3], len(ps), sum(1 for t in types if t not in PRIM))
PY
```

For the pre-refactor counts, `git show HEAD:<path>` gives the same numbers for the 25 VMs that
exist at `HEAD`. The two VMs absent from `HEAD` were recovered from the pre-refactor compile
output in `~/.gradle/caches/build-cache-1` (class-file constructor signatures); the extraction is
documented below.

Pre-refactor class-signature recovery for the two VMs absent from `HEAD`:

```bash
# 1. Find build-cache entries that contain the class.
for e in ~/.gradle/caches/build-cache-1/*; do
  tar -tzf "$e" 2>/dev/null | grep -q 'ForumDetailViewModel.class' && echo "$e"
done

# 2. Extract one entry and read the primary constructor.
mkdir -p /tmp/pre && tar -xzf <entry> -C /tmp/pre
javap -p /tmp/pre/**/ForumDetailViewModel.class | grep 'public .*ForumDetailViewModel('
```

Choose the pre-refactor entry: it has no `*StateHolder` field and contains the old
`MutableStateFlow`/`load()` members. Its constructor arity (6 for `ForumDetailViewModel`, 5 for
`TopicHubViewModel`) is the “before” value in §3.
