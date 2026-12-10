package ai.saniou.thread.ui.pages.channels

import ai.saniou.thread.feature.channels.ChannelCatalogPhase
import ai.saniou.thread.feature.channels.ChannelEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/**
 * The Channels page's two host-driven requests: ⌘N and ⌘R.
 *
 * Both arrive as one-shot inputs from [ai.saniou.thread.ui.app.ThreadWorkspace], which owns
 * the single global key handler. Keeping them here rather than in the page body keeps
 * [ThreadChannelsPage] under the file budget while the rules stay in one place:
 *
 *  - ⌘N opens the composer as soon as the selected board can be posted to. A request that
 *    arrives while the catalog is still loading waits for it; a request for a board that
 *    cannot be posted to is consumed, so it can never fire later against an unrelated board.
 *  - ⌘R reloads the column the reader is looking at: the directory's catalog while the
 *    first column is on screen, the board's topic list otherwise. The reader's own refresh
 *    stays its toolbar key.
 */
@Composable
internal fun ThreadChannelsHostRequests(
    composeRequest: Boolean,
    canCompose: Boolean,
    catalogPhase: ChannelCatalogPhase,
    onCompose: () -> Unit,
    onComposeConsumed: () -> Unit,
    refreshRequest: Int,
    stage: ThreadChannelsStage,
    onRefresh: (ChannelEvent) -> Unit,
) {
    LaunchedEffect(composeRequest, canCompose, catalogPhase) {
        if (!composeRequest) return@LaunchedEffect
        when {
            canCompose -> {
                onCompose()
                onComposeConsumed()
            }

            catalogPhase == ChannelCatalogPhase.Loading ||
                catalogPhase == ChannelCatalogPhase.Refreshing -> Unit

            else -> onComposeConsumed()
        }
    }
    LaunchedEffect(refreshRequest) {
        if (refreshRequest == 0) return@LaunchedEffect
        onRefresh(
            if (stage == ThreadChannelsStage.Directory) {
                ChannelEvent.Refresh
            } else {
                ChannelEvent.RefreshTopics
            },
        )
    }
}
