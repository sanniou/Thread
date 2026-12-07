package ai.saniou.thread.v2.miniapp

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 广场路由的宿主：`app` 参数为空是广场，否则是应用详情 + 运行时容器。
 *
 * 两条路由共用一个入口，因为它们是同一份插件数据的两种视图；拆成两个宿主会让
 * 导航栈里的"返回"落在一个不存在的中转页上。
 */
@Composable
fun MiniAppRoutePaneV2(
    sourceId: String,
    appId: String?,
    dependencies: MiniAppDependenciesV2,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onOpenDiscussion: (String) -> Unit = {},
) {
    if (appId.isNullOrBlank()) {
        MiniAppDirectoryScreenV2(
            sourceId = sourceId,
            dependencies = dependencies,
            modifier = modifier,
            onBack = onBack,
        )
    } else {
        MiniAppRuntimeScreenV2(
            sourceId = sourceId,
            appId = appId,
            dependencies = dependencies,
            modifier = modifier,
            onBack = onBack,
            onOpenDiscussion = onOpenDiscussion,
        )
    }
}
