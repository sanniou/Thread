package ai.saniou.thread.v2.miniapp

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 平台是否能承载应用运行时页面。
 *
 * 运行时的隔离来自站点自己：`discourse-mini-app` 把应用装在
 * `/mini-app-api/.../runtime` 的子 frame 里，带 `sandbox` 属性；宿主只需要渲染
 * `/apps/<id>?embed_mode=true` 这一页（参考客户端 `lib/pages/mini_app/mini_app_page.dart`
 * 的 `embedUrl`）。所以"能不能内嵌"等价于"这个平台有没有 WebView"，
 * 不是"我们能不能自己造沙箱"。
 */
expect fun miniAppRuntimeAvailableV2(): Boolean

/**
 * 应用运行时页面。
 *
 * 只在 [miniAppRuntimeAvailableV2] 为 true 时被组合。加载失败通过 [onLoadFailed]
 * 上报真实原因（含站点自己的 SANDBOX_UNAVAILABLE 文案），页面据此换成
 * "在浏览器中打开"，绝不把空白当成"应用正在运行"。
 */
@Composable
expect fun MiniAppRuntimeFrameV2(
    url: String,
    modifier: Modifier,
    onLoadFailed: (String) -> Unit,
)
