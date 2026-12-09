package ai.saniou.thread.feature.store

import ai.saniou.thread.domain.source.StoreAvailability
import ai.saniou.thread.domain.source.StoreProductDetail
import ai.saniou.thread.domain.source.StorePaymentUrl
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 商品详情的读取阶段。 */
enum class StoreDetailPhase { Loading, Ready, Error, Unsupported }

/**
 * 详情状态。
 *
 * [notice] 是购买/打开支付页这一次动作的结果，必须始终说清发生了什么：
 * 地址被政策拒绝、服务端没有外链、或者已经交给浏览器。静默失败会让人以为支付页正在加载。
 */
@Immutable
data class StoreDetailState(
    val sourceId: String,
    val productId: String,
    val phase: StoreDetailPhase = StoreDetailPhase.Loading,
    val detail: StoreProductDetail? = null,
    val error: String? = null,
    val buying: Boolean = false,
    val notice: String? = null,
    val noticeIsError: Boolean = false,
)

/** 支付地址的三种真实结局；[StorePaymentUrl.parse] 为 null 时什么都没有打开。 */
sealed interface StorePaymentOutcome {
    /** 地址通过主机策略，可以交给系统浏览器。 */
    data class Open(val url: String) : StorePaymentOutcome

    /** 拿到了地址但不在允许的主机上：不打开，并说明原因。 */
    data class Blocked(val reason: String) : StorePaymentOutcome

    /** 服务端没有给出地址（含 `200 + success:false` 的业务失败）。 */
    data class Failed(val message: String) : StorePaymentOutcome
}

/** 支付地址被拒绝时的固定文案；测试直接比对它。 */
const val StorePaymentBlockedReason: String =
    "服务端返回的支付地址不在允许的主机（credit.linux.do）上，已阻止打开。"

/**
 * 把一次 `externalPaymentUrl` 读取翻译成可执行结局。
 *
 * 顺序是刻意的：先看读取是否成功，再**在打开的那一刻**校验地址。校验放在这里而不是
 * 读取时，才能挡住中途被替换的地址。
 */
fun storePaymentOutcome(raw: Result<String>): StorePaymentOutcome = raw.fold(
    onSuccess = { link ->
        val url = StorePaymentUrl.parse(link)
        if (url == null) {
            StorePaymentOutcome.Blocked(StorePaymentBlockedReason)
        } else {
            StorePaymentOutcome.Open(url)
        }
    },
    onFailure = { error ->
        StorePaymentOutcome.Failed(
            error.message?.takeIf { it.isNotBlank() } ?: "读取支付地址失败",
        )
    },
)

/**
 * 详情页的状态持有者。
 *
 * 详情是普通读取（不是分页），所以一次 [start] 就够；[retry] 只重读详情，[buy] 只读
 * 支付地址并交给浏览器，两者互不覆盖对方的状态。
 */
class StoreDetailStore(
    private val dependencies: StoreDependencies,
    private val scope: CoroutineScope,
    private val sourceId: String,
    private val productId: String,
) {
    private val mutableState = MutableStateFlow(
        StoreDetailState(sourceId = sourceId, productId = productId),
    )
    val state: StateFlow<StoreDetailState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var buyJob: Job? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        if (!dependencies.supported(sourceId)) {
            mutableState.value = mutableState.value.copy(
                phase = StoreDetailPhase.Unsupported,
                error = StoreUnsupportedReason,
            )
            return
        }
        load()
    }

    fun stop() {
        loadJob?.cancel()
        buyJob?.cancel()
    }

    fun retry() = load()

    /** 购买 / 打开支付页。地址不合法时只更新 [StoreDetailState.notice]，不打开任何东西。 */
    fun buy() {
        val current = mutableState.value
        if (current.phase != StoreDetailPhase.Ready) return
        if (current.buying) return
        // 服务端明确说不可购买时不发请求，直接用它的结论说明原因。
        if (current.detail?.canPurchase == false) {
            mutableState.value = current.copy(
                notice = StoreCannotPurchaseReason,
                noticeIsError = true,
            )
            return
        }
        mutableState.value = current.copy(buying = true, notice = null, noticeIsError = false)
        buyJob?.cancel()
        buyJob = scope.launch {
            val outcome = try {
                storePaymentOutcome(dependencies.externalPaymentUrl(sourceId, productId))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                StorePaymentOutcome.Failed(
                    error.message?.takeIf { it.isNotBlank() } ?: "读取支付地址失败",
                )
            }
            mutableState.value = when (outcome) {
                is StorePaymentOutcome.Open -> {
                    dependencies.openInBrowser(outcome.url)
                    mutableState.value.copy(
                        buying = false,
                        notice = "已请求在浏览器中打开支付页，请在浏览器里完成付款。",
                        noticeIsError = false,
                    )
                }

                is StorePaymentOutcome.Blocked -> mutableState.value.copy(
                    buying = false,
                    notice = outcome.reason,
                    noticeIsError = true,
                )

                is StorePaymentOutcome.Failed -> mutableState.value.copy(
                    buying = false,
                    notice = outcome.message,
                    noticeIsError = true,
                )
            }
        }
    }

    private fun load() {
        loadJob?.cancel()
        mutableState.value = mutableState.value.copy(
            phase = StoreDetailPhase.Loading,
            error = null,
            notice = null,
            noticeIsError = false,
        )
        loadJob = scope.launch {
            val result = try {
                dependencies.product(sourceId, productId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
            mutableState.value = result.fold(
                onSuccess = { detail ->
                    mutableState.value.copy(
                        phase = StoreDetailPhase.Ready,
                        detail = detail,
                        error = null,
                    )
                },
                onFailure = { error ->
                    val message = error.message?.takeIf { it.isNotBlank() } ?: "读取商品失败"
                    mutableState.value.copy(
                        phase = if (error is StoreUnsupportedException) {
                            StoreDetailPhase.Unsupported
                        } else {
                            StoreDetailPhase.Error
                        },
                        detail = null,
                        error = message,
                    )
                },
            )
        }
    }
}

/** 服务端明确报告不可购买时的说明；不是客户端猜测。 */
const val StoreCannotPurchaseReason: String =
    "服务端标记该商品当前不可购买，所以没有支付入口。"
