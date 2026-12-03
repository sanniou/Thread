package ai.saniou.thread.v2

import ai.saniou.coreui.v2.primitives.ThreadToastHost
import ai.saniou.coreui.v2.primitives.rememberThreadToastHostState
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedPageV2
import ai.saniou.thread.v2.feed.FeedStoreV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadHeaderV2
import ai.saniou.thread.v2.thread.ThreadPageV2
import ai.saniou.thread.v2.thread.ThreadStateV2
import ai.saniou.thread.v2.thread.ThreadStoreV2
import ai.saniou.thread.v2.thread.ThreadVariantV2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier

/**
 * Stateful feed entry point. Owns the store, the toast host and the initial
 * source read; the shell mounts this without touching [FeedPageV2] internals.
 */
@Composable
fun FeedScreenV2(
    dependencies: FeedDependenciesV2,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val toastHost = rememberThreadToastHostState()
    val store = remember(dependencies) {
        FeedStoreV2(dependencies = dependencies, scope = scope, toastHost = toastHost)
    }
    LaunchedEffect(store) { store.start() }
    val state by store.state.collectAsState()

    Box(modifier.fillMaxSize()) {
        FeedPageV2(state = state, onEvent = store::dispatch)
        ThreadToastHost(state = toastHost)
    }
}

/**
 * Stateful thread entry point. [initialState] carries the header ids so the
 * first read can run before any window has loaded.
 */
@Composable
fun ThreadScreenV2(
    initialState: ThreadStateV2,
    dependencies: ThreadDependenciesV2,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val toastHost = rememberThreadToastHostState()
    val store = remember(dependencies, initialState.header?.topicId) {
        ThreadStoreV2(
            dependencies = dependencies,
            scope = scope,
            initialState = initialState,
            toastHost = toastHost,
        )
    }
    LaunchedEffect(store) { store.start() }
    val state by store.state.collectAsState()

    Box(modifier.fillMaxSize()) {
        ThreadPageV2(state = state, onEvent = store::dispatch, onBack = onBack)
        ThreadToastHost(state = toastHost)
    }
}

/** Minimal state for mounting [ThreadScreenV2] before the first read. */
fun threadInitialStateV2(
    topicId: String,
    sourceId: String,
    sourceName: String,
    accent: ThreadSourceV2,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
    channelName: String = "",
    variant: ThreadVariantV2 = ThreadVariantV2.Discussion,
): ThreadStateV2 = ThreadStateV2(
    header = ThreadHeaderV2(
        topicId = topicId,
        sourceId = sourceId,
        sourceName = sourceName,
        accent = accent,
        channelName = channelName,
        variant = variant,
    ),
    dialect = threadDialectV2(capabilities),
)
