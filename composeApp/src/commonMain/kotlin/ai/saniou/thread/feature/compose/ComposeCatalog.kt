package ai.saniou.thread.feature.compose

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.ComposerMarkup
import androidx.compose.runtime.Immutable

/** Where the compose page can post and which composer controls the source earns. */

@Immutable
data class ComposeSource(
    val id: String,
    val name: String,
    val accent: ThreadSource,
    /** Real capability gate: a source without it can never submit a topic here. */
    val supportsTopicCreation: Boolean = false,
    val requiresTitle: Boolean = false,
    val supportsAttachments: Boolean = false,
    /**
     * Client-side ceiling for one post. Sources that only take one file leave it at 1; the
     * composer appends up to this many and never invents a server limit it cannot read.
     */
    val maxAttachments: Int = 1,
    /** The source accepts a composer poll (Discourse `[poll]` block); replies never do. */
    val supportsPollCreation: Boolean = false,
    /** The connector stamps a watermark the reader may turn off per post. */
    val supportsWatermark: Boolean = false,
    /** The source uploads the original image when asked (Tieba `saveOrigin`). */
    val supportsOriginalImage: Boolean = false,
    /** An optional anonymous display name is a real field on this source. */
    val supportsAnonymousAuthor: Boolean = false,
    /** The picker may return audio/video next to images. */
    val supportsMedia: Boolean = false,
    /** `[a,b]` dice grammar the source's parser understands. */
    val supportsDice: Boolean = false,
    /** The server renders its own `#(name)` emoticon tokens (Tieba). */
    val supportsEmoticonTokens: Boolean = false,
    /** Grammar the server parses; the formatting toolbar exists only for Markdown. */
    val markup: ComposerMarkup = ComposerMarkup.Plain,
    /** `@` autocomplete is backed by the search connector's user promise. */
    val supportsMentions: Boolean = false,
    /** `#` autocomplete is backed by the search connector's tag promise. */
    val supportsHashtags: Boolean = false,
    /** A one-time third-party-client notice before the first send. */
    val requiresPostWarning: Boolean = false,
    /** Source-declared body bounds; null means the source declares none. */
    val minPostLength: Int? = null,
    val maxPostLength: Int? = null,
) {
    /** Real files one post may carry: 0 when the source takes none at all. */
    val attachmentLimit: Int
        get() = if (!supportsAttachments) 0 else maxAttachments.coerceAtLeast(1)
}

/** One selectable channel. [canCreateTopic] mirrors the connector flag when it exists. */
@Immutable
data class ComposeChannel(
    val id: String,
    val name: String,
    val groupId: String = "",
    val groupName: String = "",
    val canCreateTopic: Boolean? = null,
)

/** One repository group (`Channel.groupName`) of selectable channels. */
@Immutable
data class ComposeChannelGroup(
    val id: String,
    val name: String,
    val channels: List<ComposeChannel>,
)

/** Field-level validation. A null field is valid; the page renders these inline. */
