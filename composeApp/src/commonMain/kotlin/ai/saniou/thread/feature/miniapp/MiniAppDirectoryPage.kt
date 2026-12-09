package ai.saniou.thread.feature.miniapp

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadPaneHeader
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadChipRow
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme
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

const val MiniAppDirectoryPageTag: String = "thread-mini-app-directory"

/**
 * 应用广场。
 *
 * 排序 / 搜索 / 只看收藏三个控件都真的发请求（[MiniAppSort] 的取值就是接口的
 * `sort` 参数），筛选一变 reducer 就作废续页令牌，所以不会把两种排序混进一个列表。
 * 空状态区分"这个站点没有应用"与"当前筛选没有结果"，两者都不是错误。
 */
@Composable
fun MiniAppDirectoryPage(
    state: MiniAppDirectoryState,
    onEvent: (MiniAppDirectoryEvent) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(MiniAppDirectoryPageTag),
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
                        onValueChange = { onEvent(MiniAppDirectoryEvent.SearchChanged(it)) },
                        placeholder = "搜索应用",
                        singleLine = true,
                        contentDescription = "搜索应用",
                        fieldModifier = Modifier.fillMaxWidth(),
                    )
                },
            )
            MiniAppFilters(state = state, onEvent = onEvent)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.phase == MiniAppDirectoryPhase.Unsupported -> ThreadEmptyState(
                        reason = ThreadEmptyReason.NoContent,
                        title = "该来源没有应用广场",
                        body = state.error
                            ?: "来源没有安装应用广场插件，或没有注册对应连接器。",
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    state.isInitialLoading -> MiniAppDirectoryLoading()

                    state.phase == MiniAppDirectoryPhase.Error -> ThreadErrorState(
                        title = "加载应用广场失败",
                        message = state.error,
                        onRetry = { onEvent(MiniAppDirectoryEvent.Refresh) },
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    state.isEmpty -> MiniAppDirectoryEmpty(state = state, onEvent = onEvent)

                    else -> MiniAppDirectoryList(state = state, onEvent = onEvent)
                }
            }
        }
    }
}

@Composable
private fun MiniAppFilters(
    state: MiniAppDirectoryState,
    onEvent: (MiniAppDirectoryEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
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
            onSelect = { onEvent(MiniAppDirectoryEvent.SortChanged(it)) },
            label = { it.label },
            modifier = Modifier.weight(1f, fill = false),
        )
        ThreadChipRow {
            ThreadChip(
                label = "只看收藏",
                onClick = { onEvent(MiniAppDirectoryEvent.ToggleFavorite) },
                selected = state.favoriteOnly,
            )
        }
    }
}

@Composable
private fun MiniAppDirectoryLoading() {
    Column(
        modifier = Modifier.fillMaxSize().padding(ThreadTheme.spacing.s6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ThreadSpinner(size = 22.dp)
        Spacer(Modifier.height(ThreadTheme.spacing.s3))
        Text(
            text = "正在读取应用广场…",
            style = ThreadTheme.typography.meta,
            color = ThreadTheme.colors.inkMuted,
        )
    }
}

@Composable
private fun MiniAppDirectoryEmpty(
    state: MiniAppDirectoryState,
    onEvent: (MiniAppDirectoryEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    if (state.isFiltered) {
        ThreadEmptyState(
            reason = ThreadEmptyReason.NoContent,
            title = "没有符合条件的应用",
            body = "当前排序或筛选下没有应用。清空筛选后再看整个广场。",
            primaryAction = {
                ThreadButton(
                    onClick = { onEvent(MiniAppDirectoryEvent.Refresh) },
                    text = "重新读取",
                    size = ThreadButtonSize.Compact,
                )
            },
            modifier = Modifier.fillMaxWidth().padding(spacing.s5),
        )
    } else {
        ThreadEmptyState(
            reason = ThreadEmptyReason.NoContent,
            title = "广场里还没有应用",
            body = "服务端返回了这个站点的应用列表，但里面是空的。",
            modifier = Modifier.fillMaxWidth().padding(spacing.s5),
        )
    }
}

@Composable
private fun MiniAppDirectoryList(
    state: MiniAppDirectoryState,
    onEvent: (MiniAppDirectoryEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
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
            onEvent(MiniAppDirectoryEvent.LoadMore)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s6),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        items(state.rows, key = { it.appId }) { row ->
            MiniAppRowItem(
                row = row,
                onClick = { onEvent(MiniAppDirectoryEvent.OpenApp(row.appId)) },
            )
        }
        item(key = "directory-footer") {
            MiniAppFooter(state = state, onEvent = onEvent)
        }
    }
}

@Composable
private fun MiniAppFooter(
    state: MiniAppDirectoryState,
    onEvent: (MiniAppDirectoryEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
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
                    style = ThreadTheme.typography.meta,
                    color = ThreadTheme.colors.danger,
                )
                ThreadButton(
                    onClick = { onEvent(MiniAppDirectoryEvent.LoadMore) },
                    text = "重试",
                    size = ThreadButtonSize.Compact,
                )
            }

            state.hasMore -> ThreadButton(
                onClick = { onEvent(MiniAppDirectoryEvent.LoadMore) },
                text = "加载更多",
                size = ThreadButtonSize.Compact,
            )

            else -> Text(
                text = "没有更多应用",
                style = ThreadTheme.typography.meta,
                color = ThreadTheme.colors.inkMuted,
            )
        }
    }
}

@Composable
private fun MiniAppRowItem(row: MiniAppRow, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    ThreadListRow(
        title = row.name,
        meta = row.description.ifBlank { row.authorName.orEmpty() },
        onClick = onClick,
        avatarName = row.name,
        // The app icon is the row's identity; without one the row falls back to the
        // initial-letter avatar so the list stays aligned.
        avatar = row.iconUrl?.takeIf { it.isNotBlank() }?.let { url ->
            {
                ThreadImage(
                    url = url,
                    contentDescription = row.name,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(ThreadTheme.radii.sm)),
                )
            }
        },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                row.ratingLabel?.let {
                    Text(
                        text = it,
                        style = ThreadTheme.typography.meta,
                        color = colors.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                row.usageLabel?.let {
                    Text(
                        text = it,
                        style = ThreadTheme.typography.meta,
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
