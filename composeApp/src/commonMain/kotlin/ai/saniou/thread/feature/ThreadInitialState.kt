package ai.saniou.thread.feature

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.thread.ComposerState
import ai.saniou.thread.feature.thread.ThreadHeader
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.thread.ThreadVariant

/** Minimal state for mounting a thread before the first read. */
fun threadInitialState(
    topicId: String,
    sourceId: String,
    sourceName: String,
    accent: ThreadSource,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
    channelName: String = "",
    variant: ThreadVariant = ThreadVariant.Discussion,
    privateMessage: Boolean = false,
    floor: Long? = null,
    postId: String? = null,
    poOnly: Boolean = false,
    reverse: Boolean = false,
    bookmarkId: String? = null,
    bookmarkFloor: Long? = null,
): ThreadState = ThreadState(
    header = ThreadHeader(
        topicId = topicId,
        sourceId = sourceId,
        sourceName = sourceName,
        accent = accent,
        channelName = channelName,
        variant = variant,
        privateMessage = privateMessage,
    ),
    dialect = threadDialect(capabilities),
    initialFloor = floor,
    initialPostId = postId,
    pendingFocusFloor = floor,
    // Both sources with a watermark field default to stamping (Tieba `pic_water_type=2`,
    // NMB reference `water=1`); a source without the field keeps the neutral off value.
    composer = ComposerState(water = capabilities.supportsWatermark),
    poOnly = poOnly,
    reverse = reverse,
    bookmarkId = bookmarkId,
    bookmarkFloor = bookmarkFloor,
)
