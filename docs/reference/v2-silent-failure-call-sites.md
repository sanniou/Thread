# Unapplied call-site patches (for the `v2/app/**` owner)

These two patches were **not** applied because `composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/app/**`
is owned by the `ThreadV2App.kt` split. Everything they depend on already exists and compiles; line
numbers below are from the tree as of this writing and will drift with the split.

---

## 1. D6 — pass the shell toast host into the two `InboxStoreV2` call sites

`InboxStoreV2` now takes a trailing `toastHost: ThreadToastHostState? = null` and routes
`InboxEffectV2.Notify` to it. Without the host, a rolled-back inbox row is still silent (which is
exactly the D6 defect). `null` stays a no-op, never a crash.

### 1a. Quick panel store — `ThreadV2ShellHost.kt:261-267`

`toastHost` is already a local `val` in this same composable (`ThreadV2ShellHost.kt:177`,
`val toastHost = rememberThreadToastHostState()`).

```kotlin
    val inboxQuickStore = remember(inboxDependencies, shellScope) {
        InboxStoreV2(
            dependencies = inboxDependencies,
            scope = shellScope,
            pageSize = InboxQuickPanelSizeV2,
            toastHost = toastHost,                 // <-- add
        )
    }
```

### 1b. Inbox pane — `ThreadV2AppRoutes.kt:271-278` + `ThreadV2ListSlot.kt`

`InboxPaneV2` needs the host handed down. `ThreadV2ListSlot` **already** declares
`toastHost: ThreadToastHostState` as a parameter, so the value is in scope at the call site.

```kotlin
// ThreadV2AppRoutes.kt
internal fun InboxPaneV2(
    dependencies: InboxDependenciesV2,
    refreshToken: WorkbenchRoute,
    selectedItemId: String?,
    onSelectionConsumed: () -> Unit,
    toastHost: ThreadToastHostState,                                   // <-- new
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, scope) {
        InboxStoreV2(dependencies, scope, toastHost = toastHost)       // <-- pass through
    }
```

```kotlin
// ThreadV2ListSlot.kt — the WorkbenchDestination.Inbox branch
        WorkbenchDestination.Inbox -> InboxPaneV2(
            dependencies = wiring.wiredInbox,
            refreshToken = nav.topRoute,
            selectedItemId = nav.selectedForDestination,
            onSelectionConsumed = { dispatch(WorkbenchAction.SelectItem(null)) },
            toastHost = toastHost,                                     // <-- add
        )
```

Import needed: `ai.saniou.coreui.v2.primitives.ThreadToastHostState` in `ThreadV2AppRoutes.kt`.

---

## 2. D7(b) — mount `ConsentOverlayV2` in the app root

`ai.saniou.thread.v2.consent.ConsentOverlayV2(repository, modifier, catalog)` is self-contained:
it reads `ConsentRepository.observe()`, renders `ConsentGateV2` for
`ConsentState.unasked(catalog)`, records the answer for exactly those services (via
`ConsentRepository.answer`, the same object `ConsentTransportGate` consults), and renders nothing
when the repository is null or the read fails.

It must sit **above the shell**, inside the same theme/geometry wrapper the other app-level overlays
use — i.e. inside `ThreadV2AppSheets`, next to the onboarding sheet
(`composeApp/src/commonMain/kotlin/ai/saniou/thread/v2/app/ThreadV2AppSheets.kt:56-107`).

### Step 1 — repository field (`ThreadV2AppModel.kt`, `ThreadV2Repositories`)

```kotlin
    /** 第三方服务 consent; the same object `ConsentTransportGate` reads. */
    val consentRepository: ai.saniou.thread.domain.repository.ConsentRepository,
```

### Step 2 — fill it (`ThreadV2AppModel.kt`, next to the other `di.direct.instance()` lines, ~:171)

```kotlin
    consentRepository = di.direct.instance(),
```

### Step 3 — forward into the settings port (`ThreadV2AppSurfaces.kt:435-441`)

Inside the `DomainSettingsDependenciesV2(...)` block, beside
`settingsRepository = core.repositories.settingsRepository`:

```kotlin
                settingsRepository = core.repositories.settingsRepository,
                consentRepository = core.repositories.consentRepository,
```

This is what makes the 设置 → 网络 → 第三方服务 row live rather than reporting 第三方服务未接线.

### Step 4 — the mount (6 lines), inside `ThreadV2AppSheets`

Add `consentRepository: ConsentRepository?` to the `ThreadV2AppSheets` parameter list, forward it at
the `ThreadV2AppSheets(` call site in `ThreadV2ShellHost.kt` (`consentRepository = repositories.consentRepository,`),
then render:

```kotlin
        // 第三方服务 disclosure: only while a catalog entry has never been answered, and it
        // writes through the repository the transport gate reads.
        if (consentRepository != null) {
            val geometry = classifyThreadWindowV2(maxWidth, maxHeight, appearance.navLayout)
            CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
                ThreadThemeV2(
                    mode = appearance.themeMode,
                    density = appearance.density,
                    typeScale = appearance.fontScale,
                    reducedMotion = appearance.reducedMotion,
                ) { ConsentOverlayV2(repository = consentRepository) }
            }
        }
```

New imports: `ai.saniou.thread.v2.consent.ConsentOverlayV2`,
`ai.saniou.thread.domain.repository.ConsentRepository`.

---

## Why these are patches and not edits

Rule 1 of the brief forbids touching `v2/app/**` while another agent splits `ThreadV2App.kt`. Both
patches are pure plumbing — no new logic — so they cannot conflict with the split semantically; only
line numbers move. Everything they call is already compiled and unit-tested.
