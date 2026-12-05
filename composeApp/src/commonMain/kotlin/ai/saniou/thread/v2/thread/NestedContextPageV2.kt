package ai.saniou.thread.v2.thread

import androidx.compose.runtime.Immutable

/**
 * 从某个楼层进入时的祖先链，已映射成展示值。
 *
 * [ancestorsTruncated] 原样来自服务端：true 时 UI 必须写明链条不完整。
 */
@Immutable
data class NestedContextPageV2(
    val ancestors: List<NestedNodeV2> = emptyList(),
    val target: NestedNodeV2,
    val ancestorsTruncated: Boolean = false,
)