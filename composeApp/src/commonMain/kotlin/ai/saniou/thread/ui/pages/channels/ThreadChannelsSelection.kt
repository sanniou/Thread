package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadLayout
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp

/**
 * Draggable Channels pane widths. Both defaults are the board's fixed columns, so a host
 * without a persistence store keeps today's geometry until the user drags a divider.
 */
data class ThreadChannelsPaneWidths(
    val channelList: Dp = ThreadLayout.channelListWidth,
    val topicList: Dp = ThreadLayout.topicListWidth,
)

/** Which single column a narrow window shows (contract §1: <720 is one column). */
enum class ThreadChannelsStage { Directory, Topics, Reader }

/**
 * A cross-page request to open one topic in the Channels reader.
 *
 * Every id is copied from the row that produced the request; none is derived from a
 * title, URL or display name. [channelId] is null when the origin genuinely cannot name
 * a board (an inbox reference, a locally stored reply): the page then opens the reader
 * from [sourceId] + [topicId] instead of guessing a board. No floor is carried because
 * `ThreadReaderHost` exposes no `JumpToFloor` entry; a comment target therefore opens
 * the topic root rather than fabricating a floor position.
 */
data class PendingTopicOpen(
    val sourceId: String,
    val channelId: String?,
    val topicId: String,
) {
    init {
        require(sourceId.isNotBlank()) { "A pending topic needs a source id" }
        require(topicId.isNotBlank()) { "A pending topic needs a topic id" }
        if (channelId != null) require(channelId.isNotBlank()) {
            "A pending topic channel id must be null or non-blank"
        }
    }
}

/** A cross-page request to open one board (search channel hit, etc.). */
data class PendingChannelOpen(
    val sourceId: String,
    val channelId: String,
) {
    init {
        require(sourceId.isNotBlank()) { "A pending channel needs a source id" }
        require(channelId.isNotBlank()) { "A pending channel needs a channel id" }
    }
}

/**
 * The Channels workspace selection, kept local to the page.
 *
 * The channel selection is mirrored into `ChannelStore` (its reducer owns the topic
 * read), while the topic selection and the narrow-window stage live only here. No domain
 * model is changed: both ids are the ones the catalog and the page rows carry.
 *
 * [pendingOpen] is the one-shot hand-off used by Home/Search/Inbox/Library: they cannot
 * reach this page's state, so the page injects the request here and consumes it once the
 * source, channel and topic list are in the state the reader needs.
 */
@Stable
class ThreadChannelsSelection {
    var channelId: String? by mutableStateOf(null)
        private set

    var topicId: String? by mutableStateOf(null)
        private set

    var stage: ThreadChannelsStage by mutableStateOf(ThreadChannelsStage.Directory)
        private set

    /** A request that has not been applied yet; cleared exactly once by the page. */
    var pendingOpen: PendingTopicOpen? by mutableStateOf(null)
        private set

    /** Records a cross-page open request; a newer request replaces an unconsumed one. */
    fun requestOpen(target: PendingTopicOpen) {
        pendingOpen = target
    }

    /** Marks [pendingOpen] applied so a later recomposition cannot reopen the same topic. */
    fun consumePendingOpen() {
        pendingOpen = null
    }

    /**
     * Opens a topic whose row named no board (inbox/history reply).
     *
     * The previous channel selection is dropped: keeping it would show the new topic under
     * a board that does not own it. The reader only needs a source and a topic id.
     */
    fun openWithoutChannel(topicId: String) {
        channelId = null
        this.topicId = topicId
        stage = ThreadChannelsStage.Reader
    }

    /** A new channel starts a fresh topic list; the open reader belongs to the old one. */
    fun selectChannel(channelId: String) {
        if (this.channelId != channelId) {
            this.channelId = channelId
            topicId = null
        }
        stage = ThreadChannelsStage.Topics
    }

    fun selectTopic(topicId: String) {
        this.topicId = topicId
        stage = ThreadChannelsStage.Reader
    }

    /** Back from the reader: the topic list stays loaded, the reader store is disposed. */
    fun closeTopic() {
        topicId = null
        stage = ThreadChannelsStage.Topics
    }

    /** Back from a channel's topics: the catalog is the first column again. */
    fun showDirectory() {
        topicId = null
        stage = ThreadChannelsStage.Directory
    }

    /** A channel removed by a catalog refresh must not keep a dead selection alive. */
    fun retainChannels(channelIds: Set<String>) {
        if (channelId != null && channelId !in channelIds) {
            channelId = null
            topicId = null
            stage = ThreadChannelsStage.Directory
        }
    }
}
