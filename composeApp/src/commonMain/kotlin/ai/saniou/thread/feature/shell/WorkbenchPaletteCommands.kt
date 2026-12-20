package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.patterns.ThreadCommandItem
import ai.saniou.thread.feature.store.StoreEntry
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Widgets

/**
 * 命令面板里的应用广场入口，`null` 表示这个来源没有广场。
 *
 * 抽成纯函数是因为"没有广场就不显示入口"是 brief 的硬规则，而它埋在私有 composable
 * 里就只能靠 UI 测试间接覆盖；这样它可以被直接断言。
 */
internal fun miniAppsCommand(supported: Boolean): ThreadCommandItem? =
    if (!supported) {
        null
    } else {
        ThreadCommandItem(
            id = "route:mini-apps",
            label = "应用广场",
            icon = Icons.Outlined.Widgets,
        )
    }

/**
 * 命令面板里的商城入口。
 *
 * 三条门都要过（能力位 + 连接器 + 运行时探测），所以这里吃的是 [StoreEntry] 而不是
 * 一个布尔值：`Hidden` 没有入口，`Retry` 有一个"暂时读不到"的入口（打开后可重试），
 * `Open` 直接进商城。抽成纯函数才能直接断言，而不必渲染整个面板。
 */
internal fun storeCommand(entry: StoreEntry): ThreadCommandItem? =
    when (entry) {
        StoreEntry.Hidden -> null
        StoreEntry.Retry -> ThreadCommandItem(
            id = "route:store-retry",
            label = "商城（暂时读不到，可重试）",
            icon = Icons.Outlined.Storefront,
        )
        StoreEntry.Open -> ThreadCommandItem(
            id = "route:store",
            label = "商城",
            icon = Icons.Outlined.Storefront,
        )
    }
