package ai.saniou.thread.domain.model

/**
 * 定义数据源的功能能力，用于 UI 层进行功能降级。
 */
data class SourceCapabilities(
    val supportsChannelCatalog: Boolean = true,
    val supportsFeedAggregation: Boolean = true,
    val supportsSearch: Boolean = false,
    val supportsTopicCreation: Boolean = false,
    val supportsReplies: Boolean = false,
    val supportsAttachments: Boolean = false,
    val supportsUserContent: Boolean = false,
    val supportsLogin: Boolean = false,
    val supportsPagination: Boolean = true,
    val commentPageSize: Int? = null,
    val hasSubComments: Boolean = false, // 是否支持楼中楼
    val hasUpvote: Boolean = false,      // 是否支持点赞
    val hasDownvote: Boolean = false,    // 是否支持点踩
    val hasPoOnly: Boolean = false,      // 是否支持只看PO
    val hasJumpPage: Boolean = false,    // 是否支持跳页
    val hasPoll: Boolean = false,        // 是否支持投票
    val hasHotReplies: Boolean = false,  // 是否支持热评
    /** Channel-level sign-in (e.g. Tieba forum sign / mSign). */
    val supportsChannelSign: Boolean = false,
    /** Read-only forum rules / 吧规. */
    val supportsForumRules: Boolean = false,
    /** Follow / unfollow other users (e.g. Tieba concern). */
    val supportsUserFollow: Boolean = false,
    /** Edit own profile (e.g. Tieba profileModify). */
    val supportsProfileEdit: Boolean = false,
    /** Remote search keyword suggestions (e.g. Tieba searchSug). */
    val supportsSearchSuggestions: Boolean = false,
    /** Read-only forum detail (intro, member/thread counts, level, member preview). */
    val supportsForumDetail: Boolean = false,
    /** Topic aggregation hub (e.g. Tieba topicDetail: topic intro + related threads). */
    val supportsTopicHub: Boolean = false,
    /** Non-admin content reporting (e.g. Tieba checkjubao). */
    val supportsReport: Boolean = false,
) {
    companion object {
        val Default = SourceCapabilities()
    }
}
