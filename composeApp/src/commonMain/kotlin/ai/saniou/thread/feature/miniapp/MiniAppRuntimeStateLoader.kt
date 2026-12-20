package ai.saniou.thread.feature.miniapp

import kotlinx.coroutines.CancellationException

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
