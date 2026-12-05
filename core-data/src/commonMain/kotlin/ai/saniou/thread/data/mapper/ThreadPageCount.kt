package ai.saniou.thread.data.mapper

import kotlin.math.ceil
import kotlin.math.max

/**
 * NMB 串每页的真实回复条数。
 *
 * 服务端每页固定返回 1 条 Tips 哨兵（`id = 9999999`）+ 19 条回复，所以
 * `commentPageSize = 19` 指的是回复条数，哨兵不算。
 */
internal const val NMB_REPLIES_PER_PAGE = 19

/**
 * 串的总页数：`max(1, ceil(replyCount / pageSize))`。
 *
 * 下限必须是 1：0 条回复的串仍然有第 1 页（主楼页），报 0 页会让跳页 UI
 * 没有可落地的页码。整除时不多算一页：418 条回复 = 22 页。
 *
 * [pageSize] 默认是 NMB 的 19，通用映射器传入各源自己声明的页大小。
 */
internal fun nmbThreadPageCount(
    replyCount: Long,
    pageSize: Int = NMB_REPLIES_PER_PAGE,
): Int = max(1, ceil(replyCount.toDouble() / pageSize).toInt())
