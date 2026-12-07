package ai.saniou.thread.v2.miniapp

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPaneHeader
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadChipRow
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.source.MiniAppSort
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

const val MiniAppDirectoryPageTagV2: String = "v2-mini-app-directory"

/**
 * 应用广场。
 *
 * 排序 / 搜索 / 只看收藏三个控件都真的发请求（[MiniAppSort] 的取值就是接口的
 * `sort` 参数），筛选一变 reducer 就作废续页令牌，所以不会把两种排序混进一个列表。
 * 空状态区分"这个站点没有应用"与"当前筛选没有结果"，两者都不是错误。
 */
@Composable
fun MiniAppDirectoryPageV2(
    state: MiniAppDirectoryStateV2,
    onEvent: (MiniAppDirectoryEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(MiniAppDirectoryPageTagV2),
    ) {
        Column(Modifier.fillMaxSize()) {
            ThreadPaneHeader(
                title = "应用广场",
                count = state.totalCount?.let { "$it 个应用" },
                onBack = onBack,
                backContentDescription = "返回",
                showDivider = true,
                search = {
                    ThreadTextField(
                        value = state.search,
                        onValueChange = { onEvent(MiniAppDirectoryEventV2.SearchChanged(it)) },
                        placeholder = "搜索应用",
                        singleLine = true,
                        contentDescription = "搜索应用",
                        fieldModifier = Modifier.fillMaxWidth(),
                    )
                },
            )
            MiniAppFiltersV2(state = state, onEvent = onEvent)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.phase == MiniAppDirectoryPhaseV2.Unsupported -> ThreadEmptyState(
                        reason = ThreadEmptyReasonV2.NoContent,
                        title = "该来源没有应用广场",
                        body = state.error
                            ?: "来源没有安装应用广场插件，或没有注册对应连接器。",
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    state.isInitialLoading -> MiniAppDirectoryLoadingV2()

                    state.phase == MiniAppDirectoryPhaseV2.Error -> ThreadErrorState(
                        title = "加载应用广场失败",
                        message = state.error,
                        onRetry = { onEvent(MiniAppDirectoryEventV2.Refresh) },
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    state.isEmpty -> MiniAppDirectoryEmptyV2(state = state, onEvent = onEvent)

                    else -> MiniAppDirectoryListV2(state = state, onEvent = onEvent)
                }
            }
        }
    }
}

@Composable
private fun MiniAppFiltersV2(
    state: MiniAppDirectoryStateV2,
    onEvent: (MiniAppDirectoryEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadSegmentedTabs(
            options = MiniAppSort.entries,
            selected = state.sort,
            onSelect = { onEvent(MiniAppDirectoryEventV2.SortChanged(it)) },
            label = { it.label },
            modifier = Modifier.weight(1f, fill = false),
        )
        ThreadChipRow {
            ThreadChip(
                label = "只看收藏",
                onClick = { onEvent(MiniAppDirectoryEventV2.ToggleFavorite) },
                selected = state.favoriteOnly,
            )
        }
    }
}

@Composable
private fun MiniAppDirectoryLoadingV2() {
    Column(
        modifier = Modifier.fillMaxSize().padding(ThreadThemeV2.spacing.s6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ThreadSpinner(size = 22.dp)
        Spacer(Modifier.height(ThreadThemeV2.spacing.s3))
        Text(
            text = "正在读取应用广场…",
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
        )
    }
}

@Composable
private fun MiniAppDirectoryEmptyV2(
    state: MiniAppDirectoryStateV2,
    onEvent: (MiniAppDirectoryEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    if (state.isFiltered) {
        ThreadEmptyState(
            reason = ThreadEmptyReasonV2.NoContent,
            title = "没有符合条件的应用",
            body = "当前排序或筛选下没有应用。清空筛选后再看整个广场。",
            primaryAction = {
                ThreadButton(
                    onClick = { onEvent(MiniAppDirectoryEventV2.Refresh) },
                    text = "重新读取",
                    size = ThreadButtonSize.Compact,
                )
            },
            modifier = Modifier.fillMaxWidth().padding(spacing.s5),
        )
    } else {
        ThreadEmptyState(
            reason = ThreadEmptyReasonV2.NoContent,
            title = "广场里还没有应用",
            body = "服务端返回了这个站点的应用列表，但里面是空的。",
            modifier = Modifier.fillMaxWidth().padding(spacing.s5),
        )
    }
}

@Composable
private fun MiniAppDirectoryListV2(
    state: MiniAppDirectoryStateV2,
    onEvent: (MiniAppDirectoryEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val listState = rememberLazyListState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            last >= state.rows.size - 4
        }
    }
    // 滚动到底部就续页；`loadingMore` 由 reducer 守住，重复触发不会发两次请求。
    LaunchedEffect(shouldLoadMore, state.nextToken) {
        if (shouldLoadMore && state.hasMore && !state.loadingMore) {
            onEvent(MiniAppDirectoryEventV2.LoadMore)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s6),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        items(state.rows, key = { it.appId }) { row ->
            MiniAppRowItemV2(
                row = row,
                onClick = { onEvent(MiniAppDirectoryEventV2.OpenApp(row.appId)) },
            )
        }
        item(key = "directory-footer") {
            MiniAppFooterV2(state = state, onEvent = onEvent)
        }
    }
}

@Composable
private fun MiniAppFooterV2(
    state: MiniAppDirectoryStateV2,
    onEvent: (MiniAppDirectoryEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s4),
        contentAlignment = Alignment.Center,
    ) {
        when {
            state.loadingMore -> ThreadSpinner(size = 18.dp)

            state.pageError != null -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = state.pageError,
                    style = ThreadThemeV2.typography.meta,
                    color = ThreadThemeV2.colors.danger,
                )
                ThreadButton(
                    onClick = { onEvent(MiniAppDirectoryEventV2.LoadMore) },
                    text = "重试",
                    size = ThreadButtonSize.Compact,
                )
            }

            state.hasMore -> ThreadButton(
                onClick = { onEvent(MiniAppDirectoryEventV2.LoadMore) },
                text = "加载更多",
                size = ThreadButtonSize.Compact,
            )

            else -> Text(
                text = "没有更多应用",
                style = ThreadThemeV2.typography.meta,
                color = ThreadThemeV2.colors.inkMuted,
            )
        }
    }
}

@Composable
private fun MiniAppRowItemV2(row: MiniAppRowV2, onClick: () -> Unit) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    ThreadListRow(
        title = row.name,
        meta = row.description.ifBlank { row.authorName.orEmpty() },
        onClick = onClick,
        avatarName = row.name,
        // The app icon is the row's identity; without one the row falls back to the
        // initial-letter avatar so the list stays aligned.
        avatar = row.iconUrl?.takeIf { it.isNotBlank() }?.let { url ->
            {
                ThreadImageV2(
                    url = url,
                    contentDescription = row.name,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(ThreadThemeV2.radii.sm)),
                )
            }
        },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                row.ratingLabel?.let {
                    Text(
                        text = it,
                        style = ThreadThemeV2.typography.meta,
                        color = colors.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                row.usageLabel?.let {
                    Text(
                        text = it,
                        style = ThreadThemeV2.typography.meta,
                        color = colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
    )
}

/** 排序标签；枚举值本身是接口参数，标签只是展示。 */
private val MiniAppSort.label: String
    get() = when (this) {
        MiniAppSort.Hot -> "热门"
        MiniAppSort.Latest -> "最新"
        MiniAppSort.Rating -> "评分"
        MiniAppSort.Used -> "常用"
    }
