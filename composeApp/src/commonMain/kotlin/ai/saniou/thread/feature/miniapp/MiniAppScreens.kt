package ai.saniou.thread.feature.miniapp

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CancellationException

/**
 * 广场屏：拥有 store 的生命周期。
 *
 * 与其它屏一致：store 随组合进入而启动、随组合离开而取消，所以离开路由后
 * 在途的续页请求不会再往一个死掉的 state 派发。
 */
@Composable
fun MiniAppDirectoryScreen(
    sourceId: String,
    dependencies: MiniAppDependencies,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, sourceId) {
        MiniAppDirectoryStore(
            dependencies = dependencies,
            scope = scope,
            initialState = MiniAppDirectoryState(sourceId = sourceId),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    MiniAppDirectoryPage(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier,
        onBack = onBack,
    )
}

/**
 * 应用屏：读详情，然后决定运行时容器怎么呈现。
 *
 * 详情是普通读取（不是分页），所以不走 store：一次 LaunchedEffect 拿到结果，
 * 失败就把服务端原文写进 [MiniAppRuntimePhase.Unavailable]，不渲染空壳。
 */
@Composable
fun MiniAppRuntimeScreen(
    sourceId: String,
    appId: String,
    dependencies: MiniAppDependencies,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenDiscussion: (String) -> Unit = {},
) {
    var state by remember(sourceId, appId) {
        mutableStateOf(
            MiniAppRuntimeState(
                sourceId = sourceId,
                appId = appId,
                phase = MiniAppRuntimePhase.Checking,
            ),
        )
    }
    // `attempt` is bumped by Retry; the effect keys on it so a retry re-reads the
    // detail instead of only flipping the phase back to Checking and stopping there.
    var attempt by remember(sourceId, appId) { mutableStateOf(0) }
    LaunchedEffect(sourceId, appId, attempt) {
        state = loadRuntimeState(sourceId, appId, dependencies)
    }

    MiniAppRuntimePage(
        state = state,
        modifier = modifier,
        onBack = onBack,
        onOpenInBrowser = { state.browserUrl?.let(dependencies::openInBrowser) },
        onOpenDiscussion = {
            state.discussionTopicId?.let { topicId ->
                dependencies.openDiscussion(sourceId, topicId)
                onOpenDiscussion(topicId)
            }
        },
        onRetry = {
            state = state.copy(phase = MiniAppRuntimePhase.Checking, reason = null)
            attempt += 1
        },
        content = {
            val runtimeUrl = state.runtimeUrl
            if (runtimeUrl != null) {
                MiniAppRuntimeFrame(
                    url = runtimeUrl,
                    modifier = Modifier.fillMaxSize(),
                    onLoadFailed = { message ->
                        // 站方页面自己会显示「浏览器无法安全运行此应用」；我们把这次
                        // 加载失败转成 ExternalOnly，并保留原因，绝不留下空白容器。
                        state = state.copy(
                            phase = MiniAppRuntimePhase.ExternalOnly,
                            runtimeUrl = null,
                            reason = message,
                        )
                    },
                )
            }
        },
    )
}

/**
 * 把一次详情读取翻译成运行时状态。
 *
 * 三条分支都是真实的：应用存在且本机能渲染 → Embedded；应用存在但本机不能 →
 * ExternalOnly 并给出浏览器地址；应用不存在 → Unavailable 并保留服务端原文。
 */
internal suspend fun loadRuntimeState(
    sourceId: String,
    appId: String,
    dependencies: MiniAppDependencies,
): MiniAppRuntimeState {
    val browserUrl = dependencies.pageUrl(sourceId, appId)
    val runtimeUrl = dependencies.runtimeUrl(sourceId, appId)
    val detail = try {
        dependencies.detail(sourceId, appId)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }
    return detail.fold(
        onSuccess = { loaded ->
            val title = loaded.row.name
            if (runtimeUrl != null) {
                MiniAppRuntimeState(
                    sourceId = sourceId,
                    appId = appId,
                    phase = MiniAppRuntimePhase.Embedded,
                    title = title,
                    runtimeUrl = runtimeUrl,
                    browserUrl = browserUrl,
                    discussionTopicId = loaded.discussionTopicId,
                )
            } else {
                MiniAppRuntimeState(
                    sourceId = sourceId,
                    appId = appId,
                    phase = MiniAppRuntimePhase.ExternalOnly,
                    title = title,
                    browserUrl = browserUrl,
                    discussionTopicId = loaded.discussionTopicId,
                    reason = "本机没有可用的内嵌运行时，所以这里不提供内嵌容器。" +
                        "用浏览器打开仍是完整的应用。",
                )
            }
        },
        onFailure = { error ->
            MiniAppRuntimeState(
                sourceId = sourceId,
                appId = appId,
                phase = MiniAppRuntimePhase.Unavailable,
                title = appId,
                browserUrl = browserUrl,
                reason = error.message?.takeIf { it.isNotBlank() } ?: "读取应用详情失败",
            )
        },
    )
}
