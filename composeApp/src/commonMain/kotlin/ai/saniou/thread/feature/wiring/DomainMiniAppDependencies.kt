package ai.saniou.thread.feature.wiring

import ai.saniou.thread.data.paging.ConnectorPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.MiniAppConnector
import ai.saniou.thread.domain.source.MiniAppDetail as DomainMiniAppDetail
import ai.saniou.thread.domain.source.MiniAppSort
import ai.saniou.thread.domain.source.MiniAppSummary
import ai.saniou.thread.feature.miniapp.MiniAppDependencies
import ai.saniou.thread.feature.miniapp.MiniAppDetail
import ai.saniou.thread.feature.miniapp.MiniAppDirectoryPage
import ai.saniou.thread.feature.miniapp.MiniAppRow
import ai.saniou.thread.feature.miniapp.MiniAppUnsupportedException
import ai.saniou.thread.feature.miniapp.miniAppRuntimeAvailable
import kotlinx.coroutines.CancellationException

/**
 * 广场的生产适配器：能力位 + 已注册连接器 + 分页令牌，三者都在这里。
 *
 * 页码换算只发生在本文件：`ConnectorPageTokens` 把不透明令牌解成 native 页码，
 * 页面拿到的是 `Page.next` 编出来的令牌，永远不知道是第几页。查询指纹把排序、
 * 关键词与收藏过滤绑进令牌，所以切换筛选后旧令牌会被判过期而不是继续下一页。
 */
class DomainMiniAppDependencies(
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry,
    /**
     * 本机是否能渲染运行时页面。
     *
     * 隔离来自站点：`discourse-mini-app` 把应用装在 `/mini-app-api/.../runtime` 的
     * sandbox 子 frame 里，宿主只需要打开 `/apps/<id>?embed_mode=true`。所以这个开关
     * 等价于"平台有没有 WebView"，由 [miniAppRuntimeAvailable] 的平台实现回答
     * （桌面 CEF / Android WebView / WKWebView 都有）。返回 false 的平台会退化成
     * "在浏览器中打开"并说明原因，而不是一个空白容器。
     */
    private val embeddedRuntimeSupported: Boolean = miniAppRuntimeAvailable(),
    private val onOpenApp: (sourceId: String, appId: String) -> Unit = { _, _ -> },
    private val onOpenDiscussion: (sourceId: String, topicId: String) -> Unit = { _, _ -> },
    private val onOpenInBrowser: (url: String) -> Unit = {},
) : MiniAppDependencies {

    override fun available(sourceId: String): Boolean {
        if (sourceId.isBlank()) return false
        val source = sourceRepository.getSource(sourceId) ?: return false
        return source.capabilities.supportsMiniApps && registry.miniApps(sourceId) != null
    }

    override suspend fun directory(
        sourceId: String,
        sort: MiniAppSort,
        query: String,
        favoriteOnly: Boolean,
        token: String?,
    ): Result<MiniAppDirectoryPage> {
        val connector = connector(sourceId)
            ?: return Result.failure(MiniAppUnsupportedException())
        return try {
            val tokens = miniAppTokens(sourceId, sort, query, favoriteOnly)
            val anchor = token?.let { PageAnchor.After(PageToken(it)) }
                ?: PageAnchor.Start
            connector.directory(
                sort = sort,
                query = query,
                favoriteOnly = favoriteOnly,
                request = tokens.request(anchor),
            ).map { page ->
                MiniAppDirectoryPage(
                    rows = page.items.map { it.toRow() },
                    // The connector already decided whether another page exists; the
                    // adapter only re-encodes its token, it never invents one.
                    nextToken = page.next?.value,
                    totalCount = page.totalItems,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun detail(sourceId: String, appId: String): Result<MiniAppDetail> {
        val connector = connector(sourceId)
            ?: return Result.failure(MiniAppUnsupportedException())
        if (appId.isBlank()) {
            return Result.failure(IllegalArgumentException("应用 id 不能为空"))
        }
        return try {
            connector.detail(appId).map { it.toDetail() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override fun pageUrl(sourceId: String, appId: String): String? {
        val base = baseUrlOf(sourceId) ?: return null
        val id = appId.trim().takeIf { it.isNotEmpty() } ?: return null
        return "${base.trimEnd('/')}/apps/${encodeMiniAppPathSegment(id)}"
    }

    /**
     * 内嵌运行时地址；本机无法沙箱化时返回 null。
     *
     * 地址形状来自参考客户端 `lib/pages/mini_app/mini_app_page.dart` 的
     * `embedUrl`：普通页面地址 + `?embed_mode=true`，由站点自己把应用装进子 frame。
     */
    override fun runtimeUrl(sourceId: String, appId: String): String? {
        if (!embeddedRuntimeSupported) return null
        return pageUrl(sourceId, appId)?.let { "$it?embed_mode=true" }
    }

    override fun openApp(sourceId: String, appId: String) = onOpenApp(sourceId, appId)

    override fun openDiscussion(sourceId: String, topicId: String) =
        onOpenDiscussion(sourceId, topicId)

    override fun openInBrowser(url: String) = onOpenInBrowser(url)

    private fun connector(sourceId: String): MiniAppConnector? {
        if (!available(sourceId)) return null
        return registry.miniApps(sourceId)
    }

    private fun baseUrlOf(sourceId: String): String? =
        sourceRepository.getSource(sourceId)?.publicBaseUrl?.trim()?.takeIf { it.isNotBlank() }
}

/** 一个 surface × 一种筛选组合 = 一条查询指纹；换条件即换令牌。 */
internal fun miniAppTokens(
    sourceId: String,
    sort: MiniAppSort,
    query: String,
    favoriteOnly: Boolean,
): ConnectorPageTokens = ConnectorPageTokens(
    family = PagingFamily.of(sourceId, SourceType.DISCOURSE),
    surface = PagingSurfaces.MINI_APPS,
    query = buildString {
        append(sourceId)
        append('|')
        append(sort.wireValue)
        append('|')
        append(query.trim())
        append('|')
        append(favoriteOnly)
    },
)

internal fun MiniAppSummary.toRow(): MiniAppRow = MiniAppRow(
    appId = appId,
    name = name,
    description = description,
    iconUrl = iconUrl,
    version = version,
    ratingAverage = ratingAverage,
    ratingCount = ratingCount,
    usageCount = usageCount,
    isFavorited = isFavorited,
    authorName = author?.name?.takeIf { it.isNotBlank() } ?: author?.username,
)

internal fun DomainMiniAppDetail.toDetail(): MiniAppDetail = MiniAppDetail(
    row = summary.toRow(),
    discussionTopicId = discussionTopicId,
)

/**
 * 路径段编码（RFC 3986 unreserved 之外的字节一律 `%XX`）。
 *
 * 应用 id 可能是 slug，也可能是普通字符串；`/`、`?`、`#` 必须转义，否则一个恶意 id
 * 会把链接指到另一个路径上。`.` `-` `_` `~` 与 ASCII 字母数字保持原样。
 */
internal fun encodeMiniAppPathSegment(value: String): String = buildString {
    value.encodeToByteArray().forEach { byte ->
        val code = byte.toInt() and 0xFF
        val char = code.toChar()
        val unreserved = char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' ||
            char == '-' || char == '.' || char == '_' || char == '~'
        if (unreserved) {
            append(char)
        } else {
            append('%')
            append(HEX_DIGITS[(code shr 4) and 0x0F])
            append(HEX_DIGITS[code and 0x0F])
        }
    }
}

private const val HEX_DIGITS = "0123456789ABCDEF"
