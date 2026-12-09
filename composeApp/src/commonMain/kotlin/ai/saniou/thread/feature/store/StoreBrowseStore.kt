package ai.saniou.thread.feature.store

import ai.saniou.thread.domain.source.StoreAvailability
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 搜索防抖：参考客户端 400 ms；分类/排序点击不走这条路径。 */
const val StoreSearchDebounceMs: Long = 300L

/** 商城确实不可用时的说明（入口被隐藏后，恢复到旧路由的情形）。 */
const val StoreUnsupportedReason: String = "该来源没有商城（能力位或连接器缺失）。"

/**
 * 执行 [StoreEffect] 并持有商城状态。
 *
 * 首次加载先探测：`Absent` 直接进入"商城未开通"，`Unknown` 进入可重试的"暂时读不到"，
 * 两者都不会发商品请求。只有探测确认 `Available` 才读分类与第一页 —— 这样一次网络
 * 抖动不会变成一个"空商城"。
 *
 * 每次加载都会取消上一次：搜索是边打字边发的，后发的那个才是用户想要的列表。
 */
class StoreBrowseStore(
    private val dependencies: StoreDependencies,
    private val scope: CoroutineScope,
    private val initialState: StoreState,
    private val onOpenProduct: (String) -> Unit = {},
    private val searchDebounceMs: Long = StoreSearchDebounceMs,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<StoreState> = mutableState.asStateFlow()

    private val sourceId: String = initialState.sourceId
    private var loadJob: Job? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        if (!dependencies.supported(sourceId)) {
            dispatch(StoreEvent.Unsupported(StoreUnsupportedReason))
            return
        }
        dispatch(StoreEvent.Load)
    }

    fun stop() {
        loadJob?.cancel()
    }

    fun dispatch(event: StoreEvent) {
        val reduction = StoreReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: StoreEffect) {
        when (effect) {
            is StoreEffect.Load -> load(effect)
            is StoreEffect.OpenProduct -> {
                if (effect.productId.isNotBlank()) onOpenProduct(effect.productId)
            }
        }
    }

    private fun load(effect: StoreEffect.Load) {
        loadJob?.cancel()
        val append = effect.token != null
        loadJob = scope.launch {
            if (effect.debounce && searchDebounceMs > 0) delay(searchDebounceMs)
            // 追加页不重新探测、也不重读分类：商城已经在屏幕上，多一次探测只是多一个
            // 会和翻页竞争的请求。
            val categories = if (append) {
                emptyList()
            } else {
                when (val availability = probe()) {
                    is StoreAvailability.Absent -> {
                        dispatch(StoreEvent.Unavailable(availability.reason))
                        return@launch
                    }

                    is StoreAvailability.Unknown -> {
                        dispatch(StoreEvent.Unknown(availability.reason))
                        return@launch
                    }

                    StoreAvailability.Available -> Unit
                }
                dependencies.categories(sourceId).fold(
                    onSuccess = { it },
                    onFailure = { error ->
                        dispatch(StoreEvent.Failed(error.messageOr("读取商城分类失败")))
                        return@launch
                    },
                )
            }
            dependencies.products(
                sourceId = sourceId,
                categoryId = effect.categoryId,
                search = effect.search,
                sort = effect.sort,
                inStockOnly = effect.inStockOnly,
                token = effect.token,
            ).fold(
                onSuccess = { page ->
                    dispatch(
                        if (append) {
                            StoreEvent.PageLoaded(page)
                        } else {
                            StoreEvent.Loaded(categories = categories, page = page)
                        },
                    )
                },
                onFailure = { error ->
                    val message = error.messageOr("读取商品失败")
                    dispatch(
                        when {
                            error is StoreUnsupportedException ->
                                StoreEvent.Unsupported(message)

                            append -> StoreEvent.PageFailed(message)
                            else -> StoreEvent.Failed(message)
                        },
                    )
                },
            )
        }
    }

    /**
     * 探测；任何失败的读取都是 Unknown，绝不当成 Absent —— 把一次超时读成"没有商城"
     * 会让这个入口在本机永久消失。
     */
    private suspend fun probe(): StoreAvailability = try {
        dependencies.probe(sourceId)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        StoreAvailability.Unknown(error.messageOr("读取商城状态失败"))
    }
}

/** 错误文案：服务端原文优先，取不到才用兜底。 */
private fun Throwable.messageOr(fallback: String): String =
    message?.takeIf { it.isNotBlank() } ?: fallback
