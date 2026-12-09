package ai.saniou.thread.feature.thread

import androidx.compose.runtime.Immutable

/**
 * 从某个楼层进入时的祖先链，已映射成展示值。
 *
 * [ancestorsTruncated] 原样来自服务端：true 时 UI 必须写明链条不完整。
 */
@Immutable
data class NestedContextPage(
    val ancestors: List<NestedNodeV2> = emptyList(),
    val target: NestedNodeV2,
    val ancestorsTruncated: Boolean = false,
)