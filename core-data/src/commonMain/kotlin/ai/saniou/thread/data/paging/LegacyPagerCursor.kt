package ai.saniou.thread.data.paging

/**
 * 旧 Pager 的游标在历史上就是"页码字符串"（`PagedResult.nextCursor`），缓存表按页码落库。
 * 这段转换只能有一处：散落在各个 repository 里的 `cursor.toIntOrNull()` 会把 source 的
 * 页码约定当成自己的约定，一旦某个 source 换基（Tieba `pn` 零基、Discourse feed 零基）
 * 缓存就会错位一页。
 *
 * 新代码不要用这里：token 表面走 [PageTokenCodec] / [NumberedPageTokens]。
 */
fun legacyPagerCursorPage(cursor: String?, defaultPage: Int): Int =
    cursor?.toIntOrNull() ?: defaultPage

/** 旧 Pager 的下一个页码游标；空页由调用方决定终止。 */
fun legacyPagerNextPageCursor(cursor: String?, defaultPage: Int): String =
    (legacyPagerCursorPage(cursor, defaultPage) + 1).toString()
