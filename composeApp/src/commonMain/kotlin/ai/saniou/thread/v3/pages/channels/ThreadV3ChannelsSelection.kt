package ai.saniou.thread.v3.pages.channels

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Which single column a narrow window shows (contract §1: <720 is one column). */
enum class ThreadV3ChannelsStage { Directory, Topics, Reader }

/**
 * The Channels workspace selection, kept local to the page.
 *
 * The channel selection is mirrored into `ChannelStoreV2` (its reducer owns the topic
 * read), while the topic selection and the narrow-window stage live only here. No new
 * domain model is introduced: both ids are the ones the catalog and the page rows carry.
 */
@Stable
class ThreadV3ChannelsSelection {
    var channelId: String? by mutableStateOf(null)
        private set

    var topicId: String? by mutableStateOf(null)
        private set

    var stage: ThreadV3ChannelsStage by mutableStateOf(ThreadV3ChannelsStage.Directory)
        private set

    /** A new channel starts a fresh topic list; the open reader belongs to the old one. */
    fun selectChannel(channelId: String) {
        if (this.channelId != channelId) {
            this.channelId = channelId
            topicId = null
        }
        stage = ThreadV3ChannelsStage.Topics
    }

    fun selectTopic(topicId: String) {
        this.topicId = topicId
        stage = ThreadV3ChannelsStage.Reader
    }

    /** Back from the reader: the topic list stays loaded, the reader store is disposed. */
    fun closeTopic() {
        topicId = null
        stage = ThreadV3ChannelsStage.Topics
    }

    /** Back from a channel's topics: the catalog is the first column again. */
    fun showDirectory() {
        topicId = null
        stage = ThreadV3ChannelsStage.Directory
    }

    /** A channel removed by a catalog refresh must not keep a dead selection alive. */
    fun retainChannels(channelIds: Set<String>) {
        if (channelId != null && channelId !in channelIds) {
            channelId = null
            topicId = null
            stage = ThreadV3ChannelsStage.Directory
        }
    }
}
