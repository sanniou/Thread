package ai.saniou.thread.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * 本机搜索词历史。
 *
 * 只有这个应用自己写下的查询才会出现在这里：它是搜索框的历史记录，不是来源服务端的
 * "trending" 列表。因此 `Search` 空态里的 热门搜索 只能由 [observeRecent] 非空时渲染，
 * 空历史时整段省略，而不是拿别的数据凑。
 *
 * 写入是最新在前、去重、有上限的；[record] 只记录非空查询。
 */
interface SearchHistoryRepository {
    /** 最近查询，最新在前，最多 [limit] 条；没有历史时发出空列表。 */
    fun observeRecent(limit: Int = DEFAULT_LIMIT): Flow<List<String>>

    /** 记录一次真实提交的查询；重复查询会提到最前。 */
    suspend fun record(query: String)

    /** 清空本机历史。 */
    suspend fun clear()

    companion object {
        const val DEFAULT_LIMIT: Int = 8

        /** 历史最多保存的条数；超出的最旧查询被丢弃。 */
        const val MAX_ENTRIES: Int = 20
    }
}
