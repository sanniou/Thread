package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.components.primitives.ThreadToastHostState
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.feature.channels.ChannelState
import ai.saniou.thread.feature.thread.ThreadDependencies
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * The reader column of the Channels workspace.
 *
 * A missing selection paints the honest empty state with the same toolbar the reader uses;
 * otherwise the real [ThreadReaderHost] loads the topic by id, carrying the author-profile
 * callback through to the floors and the title byline.
 */
@Composable
internal fun ReaderSlot(
    state: ChannelState,
    selection: ThreadChannelsSelection,
    threadDependencies: ThreadDependencies,
    toastHost: ThreadToastHostState?,
    channel: ChannelItem?,
    modifier: Modifier,
    onBack: (() -> Unit)?,
    onOpenProfile: ((String, String) -> Unit)?,
    /** Opens a referenced topic through the page's one-shot pending-open route. */
    onOpenTopic: ((String, String) -> Unit)? = null,
) {
    val source = state.selectedSource
    val topicId = selection.topicId
    if (topicId == null || source == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .testTag(ThreadChannelsTestTags.Reader),
        ) {
            ReaderToolbar(
                title = "阅读",
                subtitle = channel?.title,
                onBack = onBack,
                onRefresh = null,
            )
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ThreadEmpty(
                    title = "没有打开的主题",
                    message = "在主题列表里选一个主题，楼层会在这里打开。",
                )
            }
        }
        return
    }
    ThreadReaderHost(
        topicId = topicId,
        sourceId = source.id,
        sourceName = source.name,
        accent = source.accent,
        capabilities = source.capabilities,
        channelName = channel?.title.orEmpty(),
        dependencies = threadDependencies,
        toastHost = toastHost,
        modifier = modifier,
        onBack = onBack,
        onOpenProfile = onOpenProfile,
        onOpenTopic = onOpenTopic,
    )
}
