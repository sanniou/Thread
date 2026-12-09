package ai.saniou.thread.feature.store

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 商城路由的宿主：`productId` 为空是商城首页，否则是商品详情。
 *
 * 两条路由共用一个入口，因为它们是同一份商城数据的两种视图；拆成两个宿主会让导航栈
 * 里的"返回"落在一个不存在的中转页上。
 */
@Composable
fun StoreRoutePane(
    sourceId: String,
    productId: String?,
    dependencies: StoreDependencies,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onOpenProduct: (String) -> Unit = {},
) {
    if (productId.isNullOrBlank()) {
        StoreDirectoryScreen(
            sourceId = sourceId,
            dependencies = dependencies,
            modifier = modifier,
            onBack = onBack,
            onOpenProduct = onOpenProduct,
        )
    } else {
        StoreDetailScreen(
            sourceId = sourceId,
            productId = productId,
            dependencies = dependencies,
            modifier = modifier,
            onBack = onBack,
        )
    }
}
