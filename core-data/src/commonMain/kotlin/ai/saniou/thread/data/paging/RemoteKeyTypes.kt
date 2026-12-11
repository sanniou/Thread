package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.pagingQueryFingerprint

/**
 * 旧 Pager（`GenericRemoteMediator` + `DefaultRemoteKeyStrategy`）的 RemoteKey 命名空间。
 *
 * RemoteKey 表用 `type` 把不同查询的键隔开。旧实现把 source/topic/日期拼进 `type`，但
 * 漏掉了影响分页内容的过滤条件（po / 倒序 / 时间线 / 排序 / 关键词）：切到另一个过滤条件时
 * 仍会读到上一个条件的 `nextKey`，于是新查询从旧游标继续，跳过或重复一整页。
 *
 * 这里把查询指纹折进 `type`：条件一变就是一个全新的命名空间，没有键 → REFRESH 从头开始，
 * 旧键留在原命名空间里既不参与新查询，也不会被误当成新查询的游标。
 *
 * @param surface 表面标识（`channel` / `thread` / `trend` / `subscription`）
 * @param scope 该表面实例与查询的全部输入（source、channel/thread、po、reverse、日期……）
 */
fun pagingRemoteKeyType(surface: String, vararg scope: Pair<String, Any?>): String {
    val fingerprint = pagingQueryFingerprint(*scope)
    return "$surface:$fingerprint"
}
