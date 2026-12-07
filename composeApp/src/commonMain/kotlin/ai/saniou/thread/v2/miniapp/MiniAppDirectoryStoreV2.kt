package ai.saniou.thread.v2.miniapp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 执行 [MiniAppDirectoryEffectV2] 并持有广场状态。
 *
 * 每次加载都会取消上一次：搜索是边打字边发请求的，两个 in-flight 读同时回来时后发的
 * 那个才是用户想要的列表（这也是参考客户端用 generation 计数器解决的同一个问题）。
 */
class MiniAppDirectoryStoreV2(
    private val dependencies: MiniAppDependenciesV2,
    private val scope: CoroutineScope,
    initialState: MiniAppDirectoryStateV2,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<MiniAppDirectoryStateV2> = mutableState.asStateFlow()

    private val sourceId: String = initialState.sourceId
    private var loadJob: Job? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        if (!dependencies.available(sourceId)) {
            dispatch(MiniAppDirectoryEventV2.Unsupported("该来源没有应用广场"))
            return
        }
        dispatch(MiniAppDirectoryEventV2.Load)
    }

    fun stop() {
        loadJob?.cancel()
    }

    fun dispatch(event: MiniAppDirectoryEventV2) {
        val reduction = MiniAppDirectoryReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: MiniAppDirectoryEffectV2) {
        when (effect) {
            is MiniAppDirectoryEffectV2.Load -> load(effect)
            is MiniAppDirectoryEffectV2.OpenApp -> dependencies.openApp(effect.sourceId, effect.appId)
        }
    }

    private fun load(effect: MiniAppDirectoryEffectV2.Load) {
        loadJob?.cancel()
        val append = effect.token != null
        loadJob = scope.launch {
            dependencies.directory(
                sourceId = effect.sourceId,
                sort = effect.sort,
                query = effect.search,
                favoriteOnly = effect.favoriteOnly,
                token = effect.token,
            ).fold(
                onSuccess = { page ->
                    dispatch(
                        if (append) {
                            MiniAppDirectoryEventV2.PageLoaded(
                                rows = page.rows,
                                nextToken = page.nextToken,
                                totalCount = page.totalCount,
                            )
                        } else {
                            MiniAppDirectoryEventV2.Loaded(
                                rows = page.rows,
                                nextToken = page.nextToken,
                                totalCount = page.totalCount,
                            )
                        },
                    )
                },
                onFailure = { error ->
                    val message = error.message?.takeIf { it.isNotBlank() }
                        ?: "加载应用广场失败"
                    dispatch(
                        when {
                            error is MiniAppUnsupportedExceptionV2 ->
                                MiniAppDirectoryEventV2.Unsupported(message)

                            append -> MiniAppDirectoryEventV2.PageFailed(message)
                            else -> MiniAppDirectoryEventV2.Failed(message)
                        },
                    )
                },
            )
        }
    }
}
