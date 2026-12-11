package ai.saniou.thread.feature.wiring

import ai.saniou.thread.data.paging.CHAT_CONNECTOR_FAMILY
import ai.saniou.thread.data.paging.ConnectorPageTokens
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.PROFILE_CONNECTOR_FAMILY
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.feature.chat.ChatPmFolder
import ai.saniou.thread.feature.profile.ProfileFollowKind
import ai.saniou.thread.feature.profile.ProfileTab

/**
 * 连接器表面的令牌工厂：适配器唯一构造 [ConnectorPageTokens] 的地方。
 *
 * 每个工厂把“实例 source + surface + 查询指纹”固定在一起，指纹来自
 * [LocalPagingQueries]——适配器与测试、以及任何后续仓库都只能得到同一个字符串，
 * 令牌不会因为两边各写一份指纹而被判过期。
 *
 * 令牌信封的 `source` 是实例 id（如用户配置的 Discourse 站点），`family` 只是
 * 分页档案的键（`profile` / `chat`），因此不同 source 的令牌互不通用。
 */
internal fun profileTopicsTokens(sourceId: String, userId: String): ConnectorPageTokens =
    ConnectorPageTokens(
        family = PagingFamily(sourceId = sourceId, family = PROFILE_CONNECTOR_FAMILY),
        surface = PagingSurfaces.PROFILE_TOPICS,
        query = LocalPagingQueries.profileTopics(sourceId, userId),
    )

internal fun profileActionsTokens(
    sourceId: String,
    userId: String,
    tab: ProfileTab,
    filter: String?,
): ConnectorPageTokens = ConnectorPageTokens(
    family = PagingFamily(sourceId = sourceId, family = PROFILE_CONNECTOR_FAMILY),
    surface = PagingSurfaces.PROFILE_ACTIONS,
    query = LocalPagingQueries.profileActions(
        sourceId = sourceId,
        userId = userId,
        // 枚举名是稳定名称：Replies 与 Activity 的令牌互不通用。
        tab = tab.name,
        filter = filter,
    ),
)

internal fun profileFollowersTokens(
    sourceId: String,
    userId: String,
    kind: ProfileFollowKind,
): ConnectorPageTokens = ConnectorPageTokens(
    family = PagingFamily(sourceId = sourceId, family = PROFILE_CONNECTOR_FAMILY),
    surface = PagingSurfaces.PROFILE_FOLLOWERS,
    query = LocalPagingQueries.profileFollowers(
        sourceId = sourceId,
        userId = userId,
        kind = kind.name,
    ),
)

internal fun chatPmTokens(sourceId: String, folder: ChatPmFolder): ConnectorPageTokens =
    ConnectorPageTokens(
        family = PagingFamily(sourceId = sourceId, family = CHAT_CONNECTOR_FAMILY),
        surface = PagingSurfaces.CHAT_PM,
        query = LocalPagingQueries.chatPm(sourceId = sourceId, folder = folder.name),
    )
