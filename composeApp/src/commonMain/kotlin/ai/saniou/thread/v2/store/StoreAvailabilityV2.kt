package ai.saniou.thread.v2.store

import ai.saniou.thread.domain.source.StoreAvailability
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 商城入口的三态。
 *
 * [Hidden] 覆盖"能力位/连接器缺失"、"探测中"与 `Absent` 三种情况 —— 它们对用户是同一
 * 件事：现在没有可点的商城。[Retry] 是 `Unknown`：入口保留，点开是一个可重试的说明。
 * [Open] 才是真正可以进入的商城。
 */
enum class StoreEntryV2 {
    /** 不显示入口：没有能力位、没有连接器、还在探测，或站点说没有商城。 */
    Hidden,

    /** 入口可见，但会先说明"暂时读不到"并提供重试。 */
    Retry,

    /** 入口可见且可进入。 */
    Open,
}

/**
 * 入口可见性的纯规则。
 *
 * 三条都成立才 `Open`：能力位 + 连接器（[supported]）、探测结果为 `Available`。
 * `Unknown` 是 `Retry` 而不是 `Hidden`：一次网络抖动不能把商城永久藏起来。
 * `null`（还没探测完）是 `Hidden`：结果出来前渲染入口，就是"点了才知道不存在"。
 */
fun storeEntryV2(
    supported: Boolean,
    availability: StoreAvailability?,
): StoreEntryV2 = when {
    !supported -> StoreEntryV2.Hidden
    availability == null -> StoreEntryV2.Hidden
    availability is StoreAvailability.Absent -> StoreEntryV2.Hidden
    availability is StoreAvailability.Unknown -> StoreEntryV2.Retry
    else -> StoreEntryV2.Open
}

/**
 * 一个来源的探测状态持有者。
 *
 * 探测结论按来源缓存在本次会话：`Absent` 是站点的回答，同一个会话里反复问同一个 404
 * 只是噪音；`Unknown` 允许 [retry] 重新探测，因为那正是"现在读不到"的意思。
 */
class StoreAvailabilityStoreV2(
    private val dependencies: StoreDependenciesV2,
    private val scope: CoroutineScope,
    private val sourceId: String,
) {
    private val mutableState = MutableStateFlow<StoreAvailability?>(null)
    val availability: StateFlow<StoreAvailability?> = mutableState.asStateFlow()

    private var probeJob: Job? = null
    private var started = false

    /** 当前入口状态。`supported == false` 时永远是 [StoreEntryV2.Hidden]。 */
    val entry: StoreEntryV2
        get() = storeEntryV2(dependencies.supported(sourceId), mutableState.value)

    fun start() {
        if (started) return
        started = true
        if (!dependencies.supported(sourceId)) return
        probe()
    }

    fun stop() {
        probeJob?.cancel()
    }

    /** 重新探测；只有 `Unknown` 需要它，但 `Absent` 重探也无害（站点可能刚开通）。 */
    fun retry() {
        if (!dependencies.supported(sourceId)) return
        probe()
    }

    private fun probe() {
        probeJob?.cancel()
        probeJob = scope.launch {
            mutableState.value = try {
                dependencies.probe(sourceId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                // 读失败不是"没有商城"的证据。
                StoreAvailability.Unknown(
                    error.message?.takeIf { it.isNotBlank() } ?: "读取商城状态失败",
                )
            }
        }
    }
}

/**
 * 入口三态的 Compose 桥：探测一次当前来源，随组合进入/离开启停。
 *
 * `Absent` 隐藏入口；`Unknown` 保留入口（`Retry`），页面自己再给重试 —— 一次网络抖动
 * 不能让商城在本机永久消失。探测结果出来之前一律 `Hidden`。
 */
@androidx.compose.runtime.Composable
fun rememberStoreEntryV2(
    sourceId: String,
    dependencies: StoreDependenciesV2,
): StoreEntryV2 {
    if (sourceId.isBlank() || !dependencies.supported(sourceId)) return StoreEntryV2.Hidden
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val store = androidx.compose.runtime.remember(dependencies, sourceId) {
        StoreAvailabilityStoreV2(
            dependencies = dependencies,
            scope = scope,
            sourceId = sourceId,
        )
    }
    androidx.compose.runtime.LaunchedEffect(store) { store.start() }
    androidx.compose.runtime.DisposableEffect(store) {
        onDispose { store.stop() }
    }
    val availability by store.availability.collectAsState()
    return storeEntryV2(supported = true, availability = availability)
}
