package ai.saniou.thread.ui.pages.feed

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.feed.FeedSource
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Which single column a narrow feed window shows (contract §1: <720 is one column). */
enum class ThreadFeedStage { List, Reader }

/**
 * The row the reader pane has open, resolved once at click time.
 *
 * The four presentation fields are the ones [ai.saniou.thread.ui.pages.channels.ThreadReaderHost]
 * needs before its first read; they come from the row and its [FeedSource], never from a new
 * domain model. The row's identity is the feed's own `"<sourceId>:<topicId>"` grammar.
 */
@Immutable
data class ThreadFeedTarget(
    val itemId: String,
    val topicId: String,
    val sourceId: String,
    val sourceName: String,
    val channelName: String,
    val accent: ThreadSource,
    val capabilities: SourceCapabilities,
)

/**
 * The Feed workspace selection, kept local to the page.
 *
 * The feed store owns the rows, the filters and the paging; this object only records which row
 * is open and whether a narrow window is drilling into the reader. Nothing is registered
 * globally, so leaving the destination drops the selection with the composition.
 */
@Stable
class ThreadFeedSelection {
    var target: ThreadFeedTarget? by mutableStateOf(null)
        private set

    var stage: ThreadFeedStage by mutableStateOf(ThreadFeedStage.List)
        private set

    /**
     * Opens [item]. [source] is the row's source from `state.sources`; when a refresh has not
     * delivered it yet, the row's own source name and the identity table's accent still open
     * the reader instead of swallowing the click. Default capabilities then simply offer less.
     */
    fun open(item: FeedItem, source: FeedSource?) {
        target = ThreadFeedTarget(
            itemId = item.id,
            topicId = item.id.substringAfter(':'),
            sourceId = item.sourceId,
            sourceName = source?.name ?: item.sourceName.ifBlank { item.sourceId },
            channelName = item.channelName,
            accent = source?.accent ?: SourceIdentityTable.accentFor(item.sourceId),
            capabilities = source?.capabilities ?: SourceCapabilities(),
        )
        stage = ThreadFeedStage.Reader
    }

    /**
     * Opens a topic named by a reference rather than by a feed row.
     *
     * The feed may never have listed the referenced topic, so the target is built from the
     * source the reference itself names. `itemId` keeps the row-highlight grammar and simply
     * matches no list row; the reader still loads [topicId] directly.
     */
    fun openTopic(
        topicId: String,
        sourceId: String,
        sourceName: String,
        source: FeedSource?,
    ) {
        target = ThreadFeedTarget(
            itemId = "$sourceId:$topicId",
            topicId = topicId,
            sourceId = sourceId,
            sourceName = source?.name ?: sourceName.ifBlank { sourceId },
            channelName = "",
            accent = source?.accent ?: SourceIdentityTable.accentFor(sourceId),
            capabilities = source?.capabilities ?: SourceCapabilities(),
        )
        stage = ThreadFeedStage.Reader
    }

    /** Back from the reader on a narrow window: the list is the first column again. */
    fun close() {
        target = null
        stage = ThreadFeedStage.List
    }
}
