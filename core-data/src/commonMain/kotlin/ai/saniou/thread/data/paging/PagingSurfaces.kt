package ai.saniou.thread.data.paging

/**
 * surface 名称常量。
 *
 * 这些字符串同时是 [PagingProfileRegistry] 的键与令牌信封里的 `surface` 字段，
 * 必须与注册表声明保持一致；集中在一处避免三个适配器各写一份字面量而拼错。
 */
object PagingSurfaces {
    const val FEED = "feed"
    const val CHANNEL = "channel"
    const val COMMENTS = "comments"
    const val TOPIC = "topic"
    const val SEARCH = "search"

    /** 嵌套（树形）话题的子回复页（Discourse `/n/topic/{id}/children/...`）。 */
    const val NESTED = "nested"

    /**
     * `discourse-boosts` 的“某用户发出的 Boost”列表：游标分页（`before_boost_id`），
     * 服务端每页 20，只有向前一个方向。
     *
     * 游标值不出现在 UI 请求里：调用方只传 [ai.saniou.thread.domain.paging.PageRequest]，
     * 适配器把它编进令牌。
     */
    const val BOOSTS = "boosts"

    // 社交时间线的本地缓存游标表面（source 家族为 "social"）。
    const val SOCIAL = "timeline"

    // 本地 keyset 表面（Library / Inbox / Reader / History / 稍后读 各自独立，令牌互不通用）。
    const val LIBRARY = "library"
    const val INBOX = "inbox"
    const val READER = "reader"

    /** v2 History：`accessTime DESC, id ASC` 的本地 keyset 表面。 */
    const val HISTORY = "history"

    /** 「稍后读」列表：`createdAt DESC, id ASC` 的本地 keyset 表面。 */
    const val READ_LATER = "read-later"

    /** 我的回复（本机记录）：`createdAt DESC, id ASC` 的本地 keyset 表面。 */
    const val MY_REPLIES = "my-replies"

    // 连接器表面（source 家族为 "profile" / "chat"）：`UserProfileConnector` 与
    // `PrivateMessageConnector` 仍以 native 页码（actions 为 offset）取页，页码基准
    // 只在适配器里换算。
    const val PROFILE_TOPICS = "topics"
    const val PROFILE_ACTIONS = "actions"
    const val PROFILE_FOLLOWERS = "followers"
    const val CHAT_PM = "pm"
}
