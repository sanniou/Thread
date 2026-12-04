package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.PagingProfile

/**
 * 一个运行期 source 实例的分页身份。
 *
 * 两个 id 含义不同，不能混用：
 * - [sourceId] 是实例 id（例如用户自定义的 Discourse 站点 `linuxdo`），用作令牌信封的
 *   `source` 字段，保证不同实例的令牌互不通用；
 * - [family] 是规范家族 id（`discourse`），用作 [PagingProfileRegistry] 的键。
 *
 * 注册表按家族声明档案，而 Discourse 实例 id 由用户配置，所以必须用
 * [SourceDescriptor.type] 解析家族，绝不能从 id 字符串猜测（`PagingFamily.of`）。
 */
data class PagingFamily(
    val sourceId: String,
    val family: String,
) {
    fun profile(surface: String): PagingProfile =
        PagingProfileRegistry.pagingProfile(family, surface)

    fun jumpCapability(surface: String): JumpCapability =
        PagingProfileRegistry.jumpCapability(family, surface)

    companion object {
        /** 按 source 实例 id + 声明的 [SourceType] 解析分页身份。 */
        fun of(sourceId: String, type: SourceType): PagingFamily =
            PagingFamily(sourceId = sourceId, family = familyOf(type))

        private fun familyOf(type: SourceType): String = when (type) {
            SourceType.DISCOURSE -> "discourse"
            SourceType.TIEBA -> "tieba"
            SourceType.NMB -> "nmb"
            // 其它连接器（social / local / 未来插件）的 type 本身就是家族键；
            // 未注册的家族由注册表给出确定性的保守回退。
            else -> type.value
        }
    }
}
