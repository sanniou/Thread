package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * Filter bar above the stream: reply count, the dialect's own filters, the Q&A 排序 switch and
 * the jump chip.
 *
 * Kept apart from the reading header because every entry here is a list-level filter: the header
 * survives window transitions and must not own them.
 */

internal const val TYPE_SCALE_DOWN_TAG = "thread-type-scale-down"
internal const val TYPE_SCALE_VALUE_TAG = "thread-type-scale-value"
internal const val TYPE_SCALE_UP_TAG = "thread-type-scale-up"
@Composable
internal fun ThreadFilterBarV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    /** Immersive reading is a page-local mode; null keeps the chip out of a preview. */
    immersive: Boolean = false,
    immersiveAvailable: Boolean = false,
    onToggleImmersive: () -> Unit = {},
    /**
     * 阅读字号 (A−/A+). Null keeps the control out of previews that have no reading page;
     * the page always passes its persisted holder.
     */
    readingTypeScale: ThreadReadingTypeScaleStateV2? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val dialect = state.dialect
    val focusFloor = state.focusPostId?.let { state.post(it)?.floor }
    // 树形流不渲染楼层顺序，也不走平铺分页：这些筛选/跳转在树形里点了什么都不会发生，
    // 所以树形下只保留模式开关，不渲染会撒谎的控件。没有插件的来源永远是平铺流。
    val flatStream = !dialect.supportsNestedTree || state.viewMode == ThreadViewModeV2.Flat

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.filterBarHeight)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = "全部回复 ${state.header?.replyCount ?: 0}",
            style = typography.label,
            color = colors.inkSecondary,
            maxLines = 1,
        )
        // 平铺/树形 只对装了嵌套话题插件的来源出现：没有插件的站点连这个开关都不显示，
        // 而不是让读者切到一个每次都会 404 的视图。
        if (dialect.supportsNestedTree) {
            ThreadSegmentedTabs(
                options = ThreadViewModeV2.entries,
                selected = state.viewMode,
                onSelect = { mode -> onEvent(ThreadEventV2.SetViewMode(mode)) },
                label = { mode ->
                    when (mode) {
                        ThreadViewModeV2.Flat -> "平铺"
                        ThreadViewModeV2.Tree -> "树形"
                    }
                },
                modifier = Modifier.width(148.dp),
            )
        }
        if (flatStream) {
            if (dialect.supportsPoOnly) {
                ThreadChip(
                    label = "只看楼主",
                    selected = state.poOnly,
                    onClick = { onEvent(ThreadEventV2.TogglePoOnly) },
                )
            }
            if (dialect.supportsReverse) {
                ThreadChip(
                    label = "倒序",
                    selected = state.reverse,
                    onClick = { onEvent(ThreadEventV2.ToggleReverse) },
                )
            }
            if (dialect.showsNestedReplies) {
                ThreadChip(
                    label = "含楼中楼",
                    selected = state.nestedVisible,
                    onClick = { onEvent(ThreadEventV2.ToggleNestedVisible) },
                )
            }
            VoteOrderChipsV2(state = state, onEvent = onEvent)
            if (dialect.supportsTopicViewFilters) {
                ThreadChip(
                    label = "热门回复",
                    selected = state.viewFilter.mode == ThreadTopicViewV2.Hot,
                    onClick = {
                        onEvent(
                            SetThreadViewFilter(
                                if (state.viewFilter.mode == ThreadTopicViewV2.Hot) {
                                    ThreadViewFilterV2.All
                                } else {
                                    ThreadViewFilterV2(ThreadTopicViewV2.Hot)
                                },
                            ),
                        )
                    },
                )
                ThreadChip(
                    label = "只看顶层",
                    selected = state.viewFilter.mode == ThreadTopicViewV2.TopLevel,
                    onClick = {
                        onEvent(
                            SetThreadViewFilter(
                                if (state.viewFilter.mode == ThreadTopicViewV2.TopLevel) {
                                    ThreadViewFilterV2.All
                                } else {
                                    ThreadViewFilterV2(ThreadTopicViewV2.TopLevel)
                                },
                            ),
                        )
                    },
                )
                if (state.viewFilter.mode == ThreadTopicViewV2.User) {
                    ThreadChip(
                        label = state.viewFilter.label,
                        selected = true,
                        onClick = { onEvent(SetThreadViewFilter(ThreadViewFilterV2.All)) },
                    )
                }
            }
            if (immersiveAvailable) {
                ThreadChip(
                    label = "沉浸",
                    selected = immersive,
                    onClick = onToggleImmersive,
                )
            }
            Spacer(Modifier.width(spacing.s4))
            if (dialect.supportsJump) {
                val floor = focusFloor ?: 1
                val label = state.totalFloors?.let { total -> "#$floor / $total" } ?: "#$floor"
                ThreadChip(label = label, onClick = { onEvent(ThreadEventV2.OpenJumpDialog) })
            }
        }
        // 阅读字号：只作用于正文，与 设置→外观→字号 各自持久化。到边界时按钮禁用并
        // 保持当前值可见，而不是点下去什么都不发生。
        if (readingTypeScale != null) {
            val holder = readingTypeScale
            val scale = holder.scale
            Spacer(Modifier.width(spacing.s4))
            Text(
                text = "字号",
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
            ThreadChip(
                label = "A−",
                onClick = { holder.step(-1) },
                enabled = scale.canDecrease,
                modifier = Modifier.testTag(TYPE_SCALE_DOWN_TAG),
            )
            ThreadChip(
                label = scale.label,
                onClick = holder::reset,
                enabled = scale.canReset,
                modifier = Modifier.testTag(TYPE_SCALE_VALUE_TAG),
            )
            ThreadChip(
                label = "A+",
                onClick = { holder.step(1) },
                enabled = scale.canIncrease,
                modifier = Modifier.testTag(TYPE_SCALE_UP_TAG),
            )
        }
    }
}
