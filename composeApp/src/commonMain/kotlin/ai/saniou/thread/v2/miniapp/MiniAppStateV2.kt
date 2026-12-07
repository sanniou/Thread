package ai.saniou.thread.v2.miniapp

import androidx.compose.runtime.Immutable
import ai.saniou.thread.domain.source.MiniAppSort

/** 广场当前的读取阶段。 */
enum class MiniAppDirectoryPhaseV2 { Loading, Ready, Error, Unsupported }

/**
 * 广场里的一行，已经是展示形态。
 *
 * 每个计数都保持可空：`null` 表示服务端没有报告，页面显示"未提供"而不是 `0`。
 * [ratingLabel] 与 [usageLabel] 都在这里算好，页面不重复判断 null。
 */
@Immutable
data class MiniAppRowV2(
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
    val row: MiniAppRowV2,
    val discussionTopicId: String? = null,
)

/** 详情的读取阶段。 */
enum class MiniAppDetailPhaseV2 { Loading, Ready, Error }

/**
 * 广场的单一不可变状态。
 *
 * [rows] 只在 [phase] 为 Ready 时有意义；[loadingMore] 与 [pageError] 是追加页的
 * 独立状态，追加失败不清空已经读到的行。[nextToken] 是不透明令牌，页面只回传，
 * 不做任何页码算术。
 */
@Immutable
data class MiniAppDirectoryStateV2(
    val sourceId: String,
    val sourceName: String = "",
    val phase: MiniAppDirectoryPhaseV2 = MiniAppDirectoryPhaseV2.Loading,
    val rows: List<MiniAppRowV2> = emptyList(),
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
        get() = phase == MiniAppDirectoryPhaseV2.Ready && rows.isEmpty() && !loadingMore

    /** 首次加载与筛选切换共用一个 spinner，追加页用行尾的进度。 */
    val isInitialLoading: Boolean
        get() = phase == MiniAppDirectoryPhaseV2.Loading

    /** 搜索或收藏过滤生效时，空状态的文案要说清"是筛选的结果"。 */
    val isFiltered: Boolean
        get() = search.isNotBlank() || favoriteOnly
}

/** 广场事件。所有状态变化都经过 [MiniAppDirectoryReducerV2]。 */
sealed interface MiniAppDirectoryEventV2 {
    data object Load : MiniAppDirectoryEventV2

    data object Refresh : MiniAppDirectoryEventV2

    data object LoadMore : MiniAppDirectoryEventV2

    data class SortChanged(val sort: MiniAppSort) : MiniAppDirectoryEventV2

    data class SearchChanged(val query: String) : MiniAppDirectoryEventV2

    data object ToggleFavorite : MiniAppDirectoryEventV2

    data class Loaded(
        val rows: List<MiniAppRowV2>,
        val nextToken: String?,
        val totalCount: Long?,
    ) : MiniAppDirectoryEventV2

    data class PageLoaded(
        val rows: List<MiniAppRowV2>,
        val nextToken: String?,
        val totalCount: Long?,
    ) : MiniAppDirectoryEventV2

    data class Failed(val message: String) : MiniAppDirectoryEventV2

    data class PageFailed(val message: String) : MiniAppDirectoryEventV2

    data class Unsupported(val message: String) : MiniAppDirectoryEventV2

    data class OpenApp(val appId: String) : MiniAppDirectoryEventV2
}

/** 广场副作用；只有 store 执行它们。 */
sealed interface MiniAppDirectoryEffectV2 {
    data class Load(
        val sourceId: String,
        val sort: MiniAppSort,
        val search: String,
        val favoriteOnly: Boolean,
        val token: String?,
    ) : MiniAppDirectoryEffectV2

    data class OpenApp(val sourceId: String, val appId: String) : MiniAppDirectoryEffectV2
}

@Immutable
data class MiniAppDirectoryReductionV2(
    val state: MiniAppDirectoryStateV2,
    val effects: List<MiniAppDirectoryEffectV2> = emptyList(),
)

/** 运行时容器的状态：真机 WebView 是否可用、URL 是什么、为什么打不开。 */
enum class MiniAppRuntimePhaseV2 {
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
 * [runtimeUrl] 只在 [phase] 为 [MiniAppRuntimePhaseV2.Embedded] 时被渲染；
 * [browserUrl] 是给系统浏览器用的普通页面地址。[reason] 是
 * [MiniAppRuntimePhaseV2.ExternalOnly] / [MiniAppRuntimePhaseV2.Unavailable] 的说明，
 * 必须如实写清是哪一种情况，不能用一个空容器糊过去。
 */
@Immutable
data class MiniAppRuntimeStateV2(
    val sourceId: String,
    val appId: String,
    val phase: MiniAppRuntimePhaseV2 = MiniAppRuntimePhaseV2.Checking,
    val title: String = "",
    val runtimeUrl: String? = null,
    val browserUrl: String? = null,
    val discussionTopicId: String? = null,
    val reason: String? = null,
)
