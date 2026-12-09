package ai.saniou.thread.feature.miniapp

import androidx.compose.runtime.Immutable
import ai.saniou.thread.domain.source.MiniAppSort

/** 广场当前的读取阶段。 */
enum class MiniAppDirectoryPhase { Loading, Ready, Error, Unsupported }

/**
 * 广场里的一行，已经是展示形态。
 *
 * 每个计数都保持可空：`null` 表示服务端没有报告，页面显示"未提供"而不是 `0`。
 * [ratingLabel] 与 [usageLabel] 都在这里算好，页面不重复判断 null。
 */
@Immutable
data class MiniAppRow(
    val appId: String,
    val name: String,
    val description: String = "",
    val iconUrl: String? = null,
    val version: String? = null,
    val ratingAverage: Double? = null,
    val ratingCount: Int? = null,
    val usageCount: Int? = null,
    val isFavorited: Boolean = false,
    val authorName: String? = null,
) {
    /**
     * 只有真的有过评分才显示分数。
     *
     * 需要**两个**字段：`rating_average` 单独存在时是站点的默认值（参考客户端也只在
     * `ratingCount > 0` 时采用它），显示「★ 0.0」会让人以为有人打了零分。
     */
    val ratingLabel: String?
        get() {
            val count = ratingCount?.takeIf { it > 0 } ?: return null
            val average = ratingAverage ?: return null
            return "★ $average（$count 人）"
        }

    val usageLabel: String?
        get() = usageCount?.let { "$it 次使用" }
}

/**
 * 应用详情的展示形态。
 *
 * [discussionTopicId] 为 null 时不显示"讨论"入口 —— 不链到猜出来的主题。
 */
@Immutable
data class MiniAppDetailV2(
    val row: MiniAppRow,
    val discussionTopicId: String? = null,
)

/** 详情的读取阶段。 */
enum class MiniAppDetailPhase { Loading, Ready, Error }

/**
 * 广场的单一不可变状态。
 *
 * [rows] 只在 [phase] 为 Ready 时有意义；[loadingMore] 与 [pageError] 是追加页的
 * 独立状态，追加失败不清空已经读到的行。[nextToken] 是不透明令牌，页面只回传，
 * 不做任何页码算术。
 */
@Immutable
data class MiniAppDirectoryState(
    val sourceId: String,
    val sourceName: String = "",
    val phase: MiniAppDirectoryPhase = MiniAppDirectoryPhase.Loading,
    val rows: List<MiniAppRow> = emptyList(),
    val error: String? = null,
    val sort: MiniAppSort = MiniAppSort.Hot,
    /** 当前的搜索词；空串表示不过滤。 */
    val search: String = "",
    val favoriteOnly: Boolean = false,
    val nextToken: String? = null,
    val loadingMore: Boolean = false,
    val pageError: String? = null,
    val totalCount: Long? = null,
) {
    val hasMore: Boolean get() = nextToken != null

    /** 空状态只在真的读完了、且确实没有行的时候显示。 */
    val isEmpty: Boolean
        get() = phase == MiniAppDirectoryPhase.Ready && rows.isEmpty() && !loadingMore

    /** 首次加载与筛选切换共用一个 spinner，追加页用行尾的进度。 */
    val isInitialLoading: Boolean
        get() = phase == MiniAppDirectoryPhase.Loading

    /** 搜索或收藏过滤生效时，空状态的文案要说清"是筛选的结果"。 */
    val isFiltered: Boolean
        get() = search.isNotBlank() || favoriteOnly
}

/** 广场事件。所有状态变化都经过 [MiniAppDirectoryReducer]。 */
sealed interface MiniAppDirectoryEvent {
    data object Load : MiniAppDirectoryEvent

    data object Refresh : MiniAppDirectoryEvent

    data object LoadMore : MiniAppDirectoryEvent

    data class SortChanged(val sort: MiniAppSort) : MiniAppDirectoryEvent

    data class SearchChanged(val query: String) : MiniAppDirectoryEvent

    data object ToggleFavorite : MiniAppDirectoryEvent

    data class Loaded(
        val rows: List<MiniAppRow>,
        val nextToken: String?,
        val totalCount: Long?,
    ) : MiniAppDirectoryEvent

    data class PageLoaded(
        val rows: List<MiniAppRow>,
        val nextToken: String?,
        val totalCount: Long?,
    ) : MiniAppDirectoryEvent

    data class Failed(val message: String) : MiniAppDirectoryEvent

    data class PageFailed(val message: String) : MiniAppDirectoryEvent

    data class Unsupported(val message: String) : MiniAppDirectoryEvent

    data class OpenApp(val appId: String) : MiniAppDirectoryEvent
}

/** 广场副作用；只有 store 执行它们。 */
sealed interface MiniAppDirectoryEffect {
    data class Load(
        val sourceId: String,
        val sort: MiniAppSort,
        val search: String,
        val favoriteOnly: Boolean,
        val token: String?,
    ) : MiniAppDirectoryEffect

    data class OpenApp(val sourceId: String, val appId: String) : MiniAppDirectoryEffect
}

@Immutable
data class MiniAppDirectoryReduction(
    val state: MiniAppDirectoryState,
    val effects: List<MiniAppDirectoryEffect> = emptyList(),
)

/** 运行时容器的状态：真机 WebView 是否可用、URL 是什么、为什么打不开。 */
enum class MiniAppRuntimePhase {
    /** 正在确认这个应用能不能在本机渲染。 */
    Checking,

    /** 可以内嵌渲染。 */
    Embedded,

    /** 本机没有可沙箱化的 WebView：只能交给系统浏览器。 */
    ExternalOnly,

    /** 应用或站点不存在。 */
    Unavailable,
}

/**
 * 运行时容器状态。
 *
 * [runtimeUrl] 只在 [phase] 为 [MiniAppRuntimePhase.Embedded] 时被渲染；
 * [browserUrl] 是给系统浏览器用的普通页面地址。[reason] 是
 * [MiniAppRuntimePhase.ExternalOnly] / [MiniAppRuntimePhase.Unavailable] 的说明，
 * 必须如实写清是哪一种情况，不能用一个空容器糊过去。
 */
@Immutable
data class MiniAppRuntimeState(
    val sourceId: String,
    val appId: String,
    val phase: MiniAppRuntimePhase = MiniAppRuntimePhase.Checking,
    val title: String = "",
    val runtimeUrl: String? = null,
    val browserUrl: String? = null,
    val discussionTopicId: String? = null,
    val reason: String? = null,
)
