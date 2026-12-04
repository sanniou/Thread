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

    // 社交时间线的本地缓存游标表面（source 家族为 "social"）。
    const val SOCIAL = "timeline"

    // 本地 keyset 表面（Library / Inbox / Reader 各自独立，令牌互不通用）。
    const val LIBRARY = "library"
    const val INBOX = "inbox"
    const val READER = "reader"
}
