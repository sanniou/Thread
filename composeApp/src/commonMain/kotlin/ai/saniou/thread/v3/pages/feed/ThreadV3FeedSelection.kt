package ai.saniou.thread.v3.pages.feed

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Which single column a narrow feed window shows (contract §1: <720 is one column). */
enum class ThreadV3FeedStage { List, Reader }

/**
 * The row the reader pane has open, resolved once at click time.
 *
 * The four presentation fields are the ones [ai.saniou.thread.v3.pages.channels.ThreadV3ReaderHost]
 * needs before its first read; they come from the row and its [FeedSourceV2], never from a new
 * domain model. The row's identity is the feed's own `"<sourceId>:<topicId>"` grammar.
 */
@Immutable
data class ThreadV3FeedTarget(
    val itemId: String,
    val topicId: String,
    val sourceId: String,
    val sourceName: String,
    val channelName: String,
    val accent: ThreadSourceV2,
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
class ThreadV3FeedSelection {
    var target: ThreadV3FeedTarget? by mutableStateOf(null)
        private set

    var stage: ThreadV3FeedStage by mutableStateOf(ThreadV3FeedStage.List)
        private set

    /**
     * Opens [item]. [source] is the row's source from `state.sources`; when a refresh has not
     * delivered it yet, the row's own source name and the identity table's accent still open
     * the reader instead of swallowing the click. Default capabilities then simply offer less.
     */
    fun open(item: FeedItemV2, source: FeedSourceV2?) {
        target = ThreadV3FeedTarget(
            itemId = item.id,
            topicId = item.id.substringAfter(':'),
            sourceId = item.sourceId,
            sourceName = source?.name ?: item.sourceName.ifBlank { item.sourceId },
            channelName = item.channelName,
            accent = source?.accent ?: SourceIdentityTableV2.accentFor(item.sourceId),
            capabilities = source?.capabilities ?: SourceCapabilities(),
        )
        stage = ThreadV3FeedStage.Reader
    }

    /** Back from the reader on a narrow window: the list is the first column again. */
    fun close() {
        target = null
        stage = ThreadV3FeedStage.List
    }
}
