package ai.saniou.thread.v2.store

import ai.saniou.coreui.v2.patterns.ThreadPaneHeader
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadChipRow
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.source.StoreSort
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

const val StoreDirectoryPageTagV2: String = "v2-store-directory"

/**
 * 商城首页：分类、排序、只看有货、搜索，商品自适应网格 + 令牌分页。
 *
 * 三个筛选控件都真的发请求（[StoreSort] 的取值就是接口的 `sortBy`/`sortOrder`），
 * 筛选一变 reducer 就作废续页令牌，所以不会把两种筛选混进一个列表。空状态区分
 * "商城没有商品"、"当前筛选没有结果"、"商城未开通"与"暂时读不到"。
 */
@Composable
fun StoreDirectoryPageV2(
    state: StoreStateV2,
    onEvent: (StoreEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(StoreDirectoryPageTagV2),
    ) {
        Column(Modifier.fillMaxSize()) {
            ThreadPaneHeader(
                title = "商城",
                count = state.totalCount?.let { "$it 件商品" },
                onBack = onBack,
                backContentDescription = "返回",
                showDivider = true,
                search = {
                    ThreadTextField(
                        value = state.search,
                        onValueChange = { onEvent(StoreEventV2.SearchChanged(it)) },
                        placeholder = "搜索商品",
                        singleLine = true,
                        contentDescription = "搜索商品",
                        fieldModifier = Modifier.fillMaxWidth(),
                    )
                },
            )
            StoreFiltersV2(state = state, onEvent = onEvent)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.phase == StorePhaseV2.Unsupported -> ThreadEmptyState(
                        reason = ThreadEmptyReasonV2.NoContent,
                        title = "该来源没有商城",
                        body = state.reason ?: StoreUnsupportedReasonV2,
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    state.phase == StorePhaseV2.Unavailable -> ThreadEmptyState(
                        reason = ThreadEmptyReasonV2.NoContent,
                        title = "商城未开通",
                        body = state.reason
                            ?: "这个站点没有商城，或商城不对匿名用户开放。",
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    state.phase == StorePhaseV2.Unknown -> ThreadErrorState(
                        title = "暂时读不到商城",
                        message = state.reason
                            ?: "现在无法确认这个站点有没有商城；这不等于没有。",
                        onRetry = { onEvent(StoreEventV2.Refresh) },
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    state.isInitialLoading -> StoreLoadingV2("正在读取商城…")

                    state.phase == StorePhaseV2.Error -> ThreadErrorState(
                        title = "加载商城失败",
                        message = state.error,
                        onRetry = { onEvent(StoreEventV2.Refresh) },
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    state.isEmpty -> StoreEmptyV2(state = state, onEvent = onEvent)

                    else -> StoreGridV2(state = state, onEvent = onEvent)
                }
            }
        }
    }
}

@Composable
private fun StoreFiltersV2(
    state: StoreStateV2,
    onEvent: (StoreEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s2),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = spacing.s5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadChip(
                label = "全部",
                onClick = { onEvent(StoreEventV2.CategorySelected(null)) },
                selected = state.selectedCategoryId == null,
            )
            state.categories.forEach { category ->
                ThreadChip(
                    label = category.name,
                    onClick = { onEvent(StoreEventV2.CategorySelected(category.id)) },
                    selected = state.selectedCategoryId == category.id,
                    count = category.productCount,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = spacing.s5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadChipRow {
                StoreSort.entries.forEach { sort ->
                    ThreadChip(
                        label = sort.labelV2,
                        onClick = { onEvent(StoreEventV2.SortChanged(sort)) },
                        selected = state.sort == sort,
                    )
                }
            }
            ThreadChip(
                label = "只看有货",
                onClick = { onEvent(StoreEventV2.ToggleInStock) },
                selected = state.inStockOnly,
            )
        }
    }
}

@Composable
private fun StoreLoadingV2(text: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(ThreadThemeV2.spacing.s6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ThreadSpinner(size = 22.dp)
        Spacer(Modifier.height(ThreadThemeV2.spacing.s3))
        Text(
            text = text,
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
        )
    }
}

@Composable
private fun StoreEmptyV2(
    state: StoreStateV2,
    onEvent: (StoreEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    if (state.isFiltered) {
        ThreadEmptyState(
            reason = ThreadEmptyReasonV2.FilteredEmpty,
            title = "没有符合条件的商品",
            body = "当前分类、搜索或有货过滤下没有商品。清除筛选后再看整个商城。",
            primaryAction = {
                ThreadButton(
                    onClick = { onEvent(StoreEventV2.ClearFilters) },
                    text = "清除筛选",
                    size = ThreadButtonSize.Compact,
                )
            },
            modifier = Modifier.fillMaxWidth().padding(spacing.s5),
        )
    } else {
        ThreadEmptyState(
            reason = ThreadEmptyReasonV2.NoContent,
            title = "商城里还没有商品",
            body = "服务端返回了商城，但这一页商品列表是空的。",
            modifier = Modifier.fillMaxWidth().padding(spacing.s5),
        )
    }
}

@Composable
private fun StoreGridV2(
    state: StoreStateV2,
    onEvent: (StoreEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                ?: return@derivedStateOf false
            last >= state.rows.size - 3
        }
    }
    // 滚动到接近底部就续页；`loadingMore` 由 reducer 守住，重复触发不会发两次请求。
    LaunchedEffect(shouldLoadMore, state.nextToken) {
        if (shouldLoadMore && state.hasMore && !state.loadingMore) {
            onEvent(StoreEventV2.LoadMore)
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 180.dp),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = spacing.s5,
            end = spacing.s5,
            bottom = spacing.s6,
        ),
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        items(state.rows, key = { it.id }) { product ->
            StoreProductCardV2(
                product = product,
                onClick = { onEvent(StoreEventV2.OpenProduct(product.id)) },
            )
        }
        item(key = "store-footer", span = { GridItemSpan(maxLineSpan) }) {
            StoreFooterV2(state = state, onEvent = onEvent)
        }
    }
}

@Composable
private fun StoreFooterV2(
    state: StoreStateV2,
    onEvent: (StoreEventV2) -> Unit,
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
                    onClick = { onEvent(StoreEventV2.LoadMore) },
                    text = "重试",
                    size = ThreadButtonSize.Compact,
                )
            }

            state.hasMore -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                ThreadButton(
                    onClick = { onEvent(StoreEventV2.LoadMore) },
                    text = "加载更多",
                    size = ThreadButtonSize.Compact,
                )
                Text(
                    text = "价格与库存由商城提供",
                    style = ThreadThemeV2.typography.micro,
                    color = ThreadThemeV2.colors.inkMuted,
                )
            }

            else -> Text(
                text = "没有更多商品 · 价格与库存由商城提供",
                style = ThreadThemeV2.typography.meta,
                color = ThreadThemeV2.colors.inkMuted,
            )
        }
    }
}
