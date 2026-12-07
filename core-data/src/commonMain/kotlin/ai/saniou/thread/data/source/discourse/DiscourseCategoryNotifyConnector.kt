package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCategory
import ai.saniou.thread.domain.source.ChannelNotifyLevel
import ai.saniou.thread.domain.source.ChannelNotifyLevelConnector
import ai.saniou.thread.domain.source.ChannelNotifyLevelOption

/**
 * Discourse category subscription level.
 *
 * The current level is read from the server's own category payload (`categories.json` carries
 * `notification_level` per category, `DiscourseCategory.kt:35`), and the write is the reference
 * client's route (`POST /category/{id}/notifications`, CFluxDo
 * `lib/services/discourse/_categories.dart:141-148`). After a write the sheet re-reads, so the
 * shown level is the server's answer rather than the value we just sent.
 */
internal class DiscourseCategoryNotifyConnector(
    private val context: DiscourseConnectorContext,
) : ChannelNotifyLevelConnector {
    override val sourceId: String = context.sourceId

    override suspend fun read(channelId: String): Result<ChannelNotifyLevel> =
        discourseCall { context.api.getCategories() }.map { response ->
            val category = response.categoryList.categories
                .flattenCategories()
                .firstOrNull { it.id.toString() == channelId }
            ChannelNotifyLevel(
                currentId = category?.notificationLevel,
                options = LEVELS,
            )
        }

    override suspend fun set(channelId: String, levelId: Int): Result<Unit> =
        discourseCall { context.api.setCategoryNotificationLevel(channelId, levelId) }
}

/**
 * Discourse's five levels with the names and meanings its own UI uses. The ids are the server's
 * enum; the labels/descriptions are presentation, not a capability claim.
 */
private val LEVELS = listOf(
    ChannelNotifyLevelOption(
        id = 1,
        label = "常规",
        description = "只在被提及或回复时通知。",
    ),
    ChannelNotifyLevelOption(
        id = 2,
        label = "追踪",
        description = "该分类每个新主题都会出现在未读里。",
    ),
    ChannelNotifyLevelOption(
        id = 3,
        label = "关注",
        description = "该分类每个新主题和回复都会通知。",
    ),
    ChannelNotifyLevelOption(
        id = 4,
        label = "关注首帖",
        description = "只通知该分类每个新主题的首帖。",
    ),
    ChannelNotifyLevelOption(
        id = 0,
        label = "静音",
        description = "不接收通知，该分类也不再出现在最新列表中。",
    ),
)

private fun List<DiscourseCategory>.flattenCategories(): List<DiscourseCategory> =
    flatMap { category ->
        listOf(category) + category.subcategoryList.orEmpty().flattenCategories()
    }
