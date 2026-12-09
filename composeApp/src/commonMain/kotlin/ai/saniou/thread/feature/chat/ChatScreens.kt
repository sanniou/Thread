package ai.saniou.thread.feature.chat

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier

/**
 * Stateful Chat destination list. Owns one [ChatListStore] for the selected
 * source; [initialState] lets the app pass the source name/accent and whether the
 * source exposes private messages before the first read.
 */
@Composable
fun ChatListScreen(
    dependencies: ChatListDependencies,
    modifier: Modifier = Modifier,
    initialState: ChatListState = ChatListState(),
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, initialState.sourceId) {
        ChatListStore(
            dependencies = dependencies,
            scope = scope,
            initialState = initialState,
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    ChatChannelsPane(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier.fillMaxSize(),
    )
}

/**
 * Stateful conversation route. The store is keyed by the channel id so opening a
 * different channel never reuses another channel's window or draft.
 */
@Composable
fun ChatConversationScreen(
    sourceId: String,
    channelId: String,
    dependencies: ChatConversationDependencies,
    modifier: Modifier = Modifier,
    sourceName: String = "",
    onBack: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, sourceId, channelId) {
        ChatConversationStore(
            dependencies = dependencies,
            scope = scope,
            initialState = ChatConversationState(
                sourceId = sourceId,
                channelId = channelId,
                sourceName = sourceName,
                attachmentsSupported = dependencies.supportsAttachments,
                typingPresenceSupported = dependencies.supportsTypingPresence,
                aiSummarySupported = dependencies.supportsAiSummary,
            ),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    ChatConversationPane(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier.fillMaxSize(),
        onBack = onBack,
    )
}
