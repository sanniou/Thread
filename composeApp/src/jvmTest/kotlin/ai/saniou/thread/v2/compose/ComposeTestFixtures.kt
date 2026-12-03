package ai.saniou.thread.v2.compose

import ai.saniou.coreui.v2.theme.ThreadSourceV2

/**
 * Test-only compose catalog and fake port. Lives in `jvmTest`: production must
 * never ship preview sources or channels for the composer.
 */
val testComposeSources: List<ComposeSourceV2> = listOf(
    ComposeSourceV2(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSourceV2.Tieba,
        supportsTopicCreation = true,
        requiresTitle = false,
        supportsAttachments = true,
    ),
    ComposeSourceV2(
        id = "discourse",
        name = "Linux.do",
        accent = ThreadSourceV2.Discourse,
        supportsTopicCreation = true,
        requiresTitle = true,
        supportsAttachments = true,
    ),
)

val testComposeChannelGroups: List<ComposeChannelGroupV2> = listOf(
    ComposeChannelGroupV2(
        id = "综合",
        name = "综合",
        channels = listOf(
            ComposeChannelV2(id = "1", name = "综合版", groupId = "综合", groupName = "综合"),
        ),
    ),
    ComposeChannelGroupV2(
        id = "技术",
        name = "技术",
        channels = listOf(
            ComposeChannelV2(id = "2", name = "技术版", groupId = "技术", groupName = "技术"),
            // A real per-channel gate: the reducer must hide it from selection.
            ComposeChannelV2(
                id = "2-1",
                name = "只读子版",
                groupId = "技术",
                groupName = "技术",
                canCreateTopic = false,
            ),
        ),
    ),
)

data class ComposeSubmitCall(
    val sourceId: String,
    val channelId: String,
    val title: String,
    val body: String,
)

class FakeComposeDependencies(
    private val sourceList: List<ComposeSourceV2> = testComposeSources,
    private val groups: List<ComposeChannelGroupV2> = testComposeChannelGroups,
    var sourcesFailure: Throwable? = null,
    var channelsFailure: Throwable? = null,
    var refreshResult: Result<Unit> = Result.success(Unit),
    var submitResult: Result<ComposeResultV2> = Result.success(
        ComposeResultV2(topicId = "t1", postId = "p1", message = null, sourceId = "tieba"),
    ),
) : ComposeDependenciesV2 {

    val submitCalls: MutableList<ComposeSubmitCall> = mutableListOf()
    val channelRequests: MutableList<String> = mutableListOf()
    val refreshRequests: MutableList<String> = mutableListOf()

    override suspend fun sources(): List<ComposeSourceV2> {
        sourcesFailure?.let { throw it }
        return sourceList
    }

    override suspend fun channels(sourceId: String): Result<List<ComposeChannelGroupV2>> {
        channelRequests += sourceId
        channelsFailure?.let { return Result.failure(it) }
        return Result.success(groups)
    }

    override suspend fun refreshChannels(sourceId: String): Result<Unit> {
        refreshRequests += sourceId
        return refreshResult
    }

    override suspend fun submit(
        sourceId: String,
        channelId: String,
        title: String,
        body: String,
    ): Result<ComposeResultV2> {
        submitCalls += ComposeSubmitCall(sourceId, channelId, title, body)
        return submitResult
    }
}
