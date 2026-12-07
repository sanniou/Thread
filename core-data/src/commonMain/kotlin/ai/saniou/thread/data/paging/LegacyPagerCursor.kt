package ai.saniou.thread.data.paging

/**
 * 旧 Pager 的下一页页码游标；空页由调用方决定终止。
 *
 * 仍在使用的地方只剩 trend 的 RemoteMediator。新代码不要用这里：token 表面走
 * [PageTokenCodec] / [NumberedPageTokens]。
 */
fun legacyPagerNextPageCursor(cursor: String?, defaultPage: Int): String =
    ((cursor?.toIntOrNull() ?: defaultPage) + 1).toString()
