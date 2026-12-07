package ai.saniou.thread.v2.store

import ai.saniou.thread.v2.shell.WorkbenchRefreshEffectV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier

/**
 * 商城首页屏：拥有 store 的生命周期。
 *
 * 与其它 v2 屏一致：store 随组合进入而启动、随组合离开而取消，所以离开路由后在途的
 * 续页请求不会再往一个死掉的 state 派发。
 */
@Composable
fun StoreDirectoryScreenV2(
    sourceId: String,
    dependencies: StoreDependenciesV2,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenProduct: (String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    // 回调每次组合都可能重新分配；商店状态不能因此被重建。
    val openProduct = rememberUpdatedState(onOpenProduct)
    val store = remember(dependencies, sourceId) {
        StoreBrowseStoreV2(
            dependencies = dependencies,
            scope = scope,
            initialState = StoreStateV2(sourceId = sourceId),
            onOpenProduct = { productId -> openProduct.value(productId) },
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    WorkbenchRefreshEffectV2(store) { store.dispatch(StoreEventV2.Refresh) }
    val state by store.state.collectAsState()

    StoreDirectoryPageV2(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier,
        onBack = onBack,
    )
}

/**
 * 商品详情屏：一次详情读取 + 一次支付地址读取。
 *
 * 与列表屏分开持有状态：详情失败不会影响列表已经读到的行，返回后列表也不会重新加载。
 */
@Composable
fun StoreDetailScreenV2(
    sourceId: String,
    productId: String,
    dependencies: StoreDependenciesV2,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, sourceId, productId) {
        StoreDetailStoreV2(
            dependencies = dependencies,
            scope = scope,
            sourceId = sourceId,
            productId = productId,
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    StoreDetailPageV2(
        state = state,
        onBack = onBack,
        onRetry = store::retry,
        onBuy = store::buy,
        modifier = modifier,
    )
}
