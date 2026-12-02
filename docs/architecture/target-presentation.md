# Target presentation architecture

Status: **Theme 1 contract**. Search (W1) was the first migrated slice; all 27 ViewModels now
follow this shape. See [refactor-status.md](refactor-status.md) for the migration ledger,
dependency counts, deviations and residual debt.

The goal is not "more layers". It is to make presentation logic testable without Compose,
Voyager, Kodein, a Main dispatcher, or testing through a 15-argument constructor.

## 1. Layering

```
Composable Screen (route identity, stateless rendering)
        │  state: StateFlow<UiState>     events: onEvent(Event)
        ▼
ViewModel (thin ScreenModel: lifecycle + scope adapter only)
        │
        ▼
StateHolder (orchestration: debounce, paging, async calls, effects)
        │  actions
        ▼
Reducer (pure, synchronous: (UiState, Action) -> UiState)
        │
        ▼
Narrow dependencies (repository interfaces / small function interfaces)
```

One screen owns one `UiState`, one `Event` type, one reducer and one state holder. The
`ViewModel` contains no business decisions.

## 2. Non-negotiable rules

### UI is stateless

- A `Screen`/route keeps its identity and arguments; it renders from one state object and
  forwards user intents as events. It must not compute search/filter/paging decisions.
- Keep navigation (`navigator.push`, page arguments, `rememberScreenModel` tags) in the UI.
- The current `SearchPage` still derives display-only labels; that is fine. It does not own
  query/debounce/paging logic.

### One immutable UiState

- Exactly one `data class` describes everything the screen renders (plus paging flows when
  the screen uses Paging 3). No parallel `MutableStateFlow`s that the UI has to combine.
- State is only replaced through the reducer; the holder exposes `StateFlow<UiState>` and
  never exposes a mutable flow.
- If a screen truly has one-shot effects, those are not state. See "Effects" below.
- Paging `Flow<PagingData<T>>` is allowed inside state because the UI consumes it as a lazy
  paging source. It is still immutable state: a new pager replaces the old field.

### Events are a sealed interface

- One `sealed interface Event` per screen (or `sealed class` where the existing contract uses
  one). Events describe user intent only: query changed, type changed, clear, apply item.
- Async completions are **not** UI events. They become internal `Action`s dispatched by the
  holder (loaded, failed, result replaced).

### Reducer is pure

- `fun reduce(state: UiState, action: Action): UiState` is synchronous, deterministic and
  side-effect free. No coroutines, no repositories, no Compose, no logging, no clocks.
- Pure means "same inputs, same output". This is where state-transition tests live and why
  they need no dispatcher at all.
- Reducer tests must be able to construct every reachable state without fakes.

### Effects are separate

Search has no one-shot effects today. When a slice needs them (toast, navigation command,
share sheet), use the same pattern:

```kotlin
sealed interface FeatureEffect {
    data class ShowMessage(val text: String) : FeatureEffect
}

private val _effects = Channel<FeatureEffect>(Channel.BUFFERED)
val effects: Flow<FeatureEffect> = _effects.receiveAsFlow()
```

The UI collects `effects` in `LaunchedEffect` and consumes each item once. Never put
one-shot effects into `UiState` (they would replay) and never launch UI work from a reducer.

### StateHolder owns orchestration

- Takes a narrow `*Dependencies` object built by the composition root. No `localDI()`,
  Kodein `instance()`, service locator, or hidden singleton inside the holder.
- The dependencies object must contain only what this screen actually calls. Prefer
  repository interfaces; small function interfaces are acceptable when they are narrower
  than an existing concrete use case.
- Never take 10+ concrete use cases. Guidance:
  - 1-6 collaborators: pass them directly in the dependencies object.
  - More than that: split the screen by concern, or introduce one small port that expresses
    the screen's need (e.g. `suspend (String) -> Result<Feed>`).
  - A concrete `final` use case is acceptable as a leaf call when it can be constructed from
    a fake repository (Search does this). Do **not** create an interface per class just to
    make it mockable.
- Takes an explicit `CoroutineScope`; production passes `screenModelScope`, tests pass
  `backgroundScope`/`TestScope`. No `GlobalScope`, no `Dispatchers.Main` hard-coded in the
  holder. If CPU/IO work needs a different dispatcher, inject it explicitly or use
  `withContext(...)` at that call site.
- The holder maps events to actions, starts/cancels debounced flows, creates pagers with
  `cachedIn(scope)`, and turns async results into reducer actions.
- The holder must be constructible in a plain JVM test: no Compose, Voyager, Android or
  Kodein types in its constructor.

### ViewModel is a thin adapter

- Extends `ScreenModel` (Voyager), constructs the holder with `screenModelScope`, exposes
  `state` and `onEvent`, and nothing else.
- Constructor stays compatible with the feature DI module. Keeping the same parameter names
  and defaults is part of the contract; update the DI factory only when unavoidable.
- The constructor may stay wide because it is the DI seam, not the test seam. The holder's
  `*Dependencies` object is the unit that must stay narrow; tests construct holders, not
  ViewModels.
- No debounce, repository calls, paging creation, or validation in the ViewModel.

## 3. Testing contract

Infrastructure: `kotlinx-coroutines-test` (version catalog `kotlinx-coroutines-test`, added
to the tested module's `commonTest`). No Turbine, no MockK.

- Reducer tests: plain `kotlin.test`, no coroutines at all. Assert transitions directly.
- Holder tests: `runTest` + the test scheduler (`StandardTestDispatcher` under the hood).
  Construct the holder with `backgroundScope` so its infinite debounce collectors are
  cancelled at test end:
  ```kotlin
  @OptIn(ExperimentalCoroutinesApi::class)
  class MyHolderTest {
      @Test
      fun queryStartsSearchAfterDebounce() = runTest {
          val holder = MyStateHolder(deps, backgroundScope)
          holder.onEvent(Event.QueryChanged("kotlin"))
          runCurrent()
          assertTrue(repository.calls.isEmpty())
          advanceTimeBy(299); runCurrent()
          assertTrue(repository.calls.isEmpty())
          advanceTimeBy(1); runCurrent()
          assertEquals(listOf("kotlin"), repository.calls)
      }
  }
  ```
- Use `advanceTimeBy(n)` followed by `runCurrent()`: `advanceTimeBy` does not execute tasks
  scheduled exactly at the target time.
- Fakes over mocks. Fake repositories record call arguments and expose a settable
  suspend handler for results/failures; fake `SourceRepository`/`Source` only implement the
  capability lookup the screen needs.
- Assert:
  - repository method and exact arguments (source id, channel id, query, `isForum`),
  - state transitions and paging field identity,
  - debounce boundaries (before/at the threshold),
  - stale/in-flight async results do not overwrite newer state,
  - consume-hide behavior after selecting a suggestion.
- No Compose, no `Dispatchers.setMain`, no network, no database in state tests.
- Test names describe behavior: `queryChangeSearchesOnlyAfterDebounce`,
  `staleSuggestionResultDoesNotOverwriteNewerQuery`.

## 4. Migration recipe (one vertical slice per PR)

1. Pick one screen with a clear state machine. Do not batch unrelated screens.
2. Write down current public behavior (debounce values, fallbacks, ordering, navigation).
3. Extract a single `UiState` from the existing contract. Keep field names where practical.
4. Extract a pure reducer. Cover every transition, including ignored/stale ones.
5. Build a `*Dependencies` object with only the collaborators used by the holder.
6. Add the holder with an injected `CoroutineScope`. Move debounce/paging/async orchestration
   there. Async completions become actions.
7. Reduce the `ViewModel` to a `ScreenModel` adapter. Keep its public constructor compatible
   with DI and keep route/Screen identity and `rememberScreenModel` tags unchanged.
8. Add reducer + holder tests. Use fakes; do not add new frameworks.
9. Run the module's JVM tests and the app compile/tests:
   ```
   JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :<module>:jvmTest :composeApp:compileKotlinJvm :composeApp:jvmTest --console=plain
   ```
10. Only refactor one slice in the PR. Leave other features untouched.

## 5. Migration rules

- **Do not change route/Screen identity.** `SearchPage(sourceId, channelId, channelName,
  initialQuery)` and its `rememberScreenModel` tag stay as-is. No navigation behavior change.
- **Keep public behavior.** Preserve debounce values, query handling, paging type selection,
  clear semantics, fallbacks, and consume-hide behavior. A refactor that changes behavior is
  a separate product change.
- **Keep DI bindings working.** The existing factory must still resolve the ViewModel. Update
  it only if the constructor cannot stay source-compatible.
- **One vertical slice per PR.** No mass ViewModel rewrite, no cross-feature cleanups.
- **No mass interface-per-class.** Fakes over mocks, narrow ports only where a concrete class
  is genuinely untestable.
- **No new abstraction without a second use.** The reducer/holder split is the baseline; do
  not add a framework, event bus, or generic MVI library.

## 6. Search exemplar (copy this shape)

Files:

| File | Responsibility |
|---|---|
| `feature-forum/.../search/SearchUiState.kt` | single immutable `SearchUiState` |
| `feature-forum/.../search/SearchContract.kt` | `Event` + `SearchType` |
| `feature-forum/.../search/SearchReducer.kt` | `SearchAction`, `SearchResults`, pure `SearchReducer` |
| `feature-forum/.../search/SearchStateHolder.kt` | `SearchDependencies`, debounce/paging/suggestions orchestration |
| `feature-forum/.../search/SearchViewModel.kt` | thin `ScreenModel` adapter |
| `feature-forum/src/commonTest/.../search/SearchReducerTest.kt` | pure transition tests |
| `feature-forum/src/commonTest/.../search/SearchStateHolderTest.kt` | orchestration tests with fakes |
| `feature-forum/src/commonTest/.../search/SearchTestFixtures.kt` | fake repository/source helpers |

Public API:

```kotlin
data class SearchUiState(
    val query: String = "",
    val searchType: SearchType = SearchType.THREAD,
    val threadPagingData: Flow<PagingData<Topic>> = emptyFlow(),
    val replyPagingData: Flow<PagingData<Comment>> = emptyFlow(),
    val channelPagingData: Flow<PagingData<Channel>> = emptyFlow(),
    val userPagingData: Flow<PagingData<Author>> = emptyFlow(),
    val suggestions: List<SearchSuggestion> = emptyList(),
    val supportsSuggestions: Boolean = false,
    val isChannelScoped: Boolean = false,
    val consumedSuggestionQuery: String? = null,
)

sealed interface SearchAction
sealed interface SearchResults

object SearchReducer {
    const val MAX_SUGGESTIONS = 8
    fun reduce(state: SearchUiState, action: SearchAction): SearchUiState
}

data class SearchDependencies(
    val sourceId: String,
    val repository: ForumSearchRepository,
    val channelId: String? = null,
    val channelName: String? = null,
    val initialQuery: String = "",
    val getSearchSuggestions: GetSearchSuggestionsUseCase? = null,
    val sourceRepository: SourceRepository? = null,
)

class SearchStateHolder(
    dependencies: SearchDependencies,
    scope: CoroutineScope,
) {
    val state: StateFlow<SearchUiState>
    fun onEvent(event: SearchContract.Event)

    companion object {
        const val SEARCH_DEBOUNCE_MILLIS = 300L
        const val SUGGESTION_DEBOUNCE_MILLIS = 250L
    }
}

class SearchViewModel(
    sourceId: String,
    repository: ForumSearchRepository,
    channelId: String? = null,
    channelName: String? = null,
    initialQuery: String = "",
    getSearchSuggestions: GetSearchSuggestionsUseCase? = null,
    sourceRepository: SourceRepository? = null,
) : ScreenModel {
    val state: StateFlow<SearchUiState>
    fun onEvent(event: SearchContract.Event)
}
```

Preserved Search behavior that tests lock down:

- search trigger debounce: **300 ms**, `distinctUntilChanged`, `collectLatest`;
- suggestion debounce: **250 ms** on `(query, searchType)`;
- `isForum = !isChannelScoped && searchType == CHANNEL` passed to suggestions;
- applying a suggestion sets the query, clears suggestions, and records
  `consumedSuggestionQuery`; the row stays hidden until the next edit;
- clearing query empties query, suggestions and all four pagers, but keeps `searchType`;
- channel-scoped search calls `searchChannelTopics`, forces `THREAD`, and ignores type
  switching; blank channel name falls back to `channelId`;
- blank query never starts a search;
- paging per type: `THREAD -> searchTopics`, `REPLY -> searchComments`,
  `CHANNEL -> searchChannels`, `USER -> searchUsers`.

## 7. Definition of done for a migrated slice

- [ ] One immutable `UiState`; no parallel UI state flows.
- [ ] One `Event` sealed type; effects (if any) separate and consumed once.
- [ ] Pure reducer with tests for every transition, including ignored/stale actions.
- [ ] State holder takes a narrow dependencies object and an explicit scope.
- [ ] No DI/service-locator access, no Compose/Voyager/Android in the holder or reducer.
- [ ] `ViewModel` contains only construction + delegation.
- [ ] Public constructor and DI binding still resolve; route/Screen identity unchanged.
- [ ] Holder tests use `runTest` + test scheduler + fakes; no Compose/Main/network.
- [ ] Existing public behavior is unchanged.
- [ ] Module JVM tests and `:composeApp:compileKotlinJvm` pass.

## 8. Known deviations and risks in the exemplar

- The old nested `SearchContract.State` was replaced by the top-level `SearchUiState`.
  Repo-wide grep showed only `SearchViewModel` consumed it; `SearchPage` reads fields through
  `viewModel.state` and was left unchanged. Downstream code outside this repo would need the
  type rename.
- `SearchUiState.consumedSuggestionQuery` is orchestration metadata that the UI never reads.
  It lives in the state so the reducer can model consume-hide purely. If a later screen does
  not need that transition, keep such flags in the holder instead.
- Paging flows in `UiState` use flow identity; reducer tests therefore assert field identity,
  not deep paging content. This is intentional and avoids Paging test infrastructure.
- Search still depends on the concrete `GetSearchSuggestionsUseCase`, not an interface. It is
  testable because the use case is a thin call over `ForumSearchRepository`; this avoids an
  interface-per-class explosion.
- Suggestion failure clears the list unconditionally, matching the previous behavior (even for
  a stale failure). Success is guarded against stale queries in the reducer.
- The holder currently has no dedicated dispatcher parameter: callers choose the dispatcher
  through the injected scope. Add an injected dispatcher only when a slice introduces real
  background work; do not default to `Dispatchers.Main`.

Post-migration audit (2026-12-03): the 27 slices are tracked in `refactor-status.md`. Closed:
paging flows now live in `UiState` (Feed/Reader/Trend/GlobalSearch/Topic), `PostReducer` uses pure
`ComposerText` instead of `TextFieldValue`, page-level `localDI()` is 0 (helper in `core-common`),
and clocks/Back/scope leaks are injected. Remaining debt, not sanctioned patterns: buffered
one-shot effects are single-consumer by design, text resolvers at the holder boundary are not
asserted against real strings, and pixel-diff/Android/iOS UI tests are absent. They do not change
the rules above.
