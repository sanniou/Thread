package ai.saniou.thread.v2.miniapp

import ai.saniou.thread.domain.source.MiniAppSort

/**
 * 广场的窄端口。
 *
 * [available] 同时检查能力位与已注册的连接器：入口只能由它决定，页面不自己猜
 * "这个站点大概有广场吧"。所有读取都返回 [Result] 并原样带出连接器的错误文本。
 */
interface MiniAppDependenciesV2 {
    /** 当前来源是否既有 `supportsMiniApps` 又有真实连接器。 */
    fun available(sourceId: String): Boolean

    /**
     * 读一页广场。[token] 为 null 表示第一页；非 null 时是不透明令牌，适配器解码后
     * 交给连接器，页面永远不知道页码。
     */
    suspend fun directory(
        sourceId: String,
        sort: MiniAppSort,
        query: String,
        favoriteOnly: Boolean,
        token: String?,
    ): Result<MiniAppDirectoryPageV2>

    suspend fun detail(sourceId: String, appId: String): Result<MiniAppDetailV2>

    /** 应用页面地址（给系统浏览器用），由适配器按来源的 baseUrl 拼出来。 */
    fun pageUrl(sourceId: String, appId: String): String?

    /**
     * 运行时的内嵌地址，null 表示本机没有可用的沙箱化 WebView。
     *
     * 平台决定，不是猜测：桌面端 CEF 只能渲染顶层页面，无法把一个应用限制在
     * 子 frame 里，所以这里返回 null，页面退化成"在浏览器中打开"。
     */
    fun runtimeUrl(sourceId: String, appId: String): String?

    fun openApp(sourceId: String, appId: String) = Unit

    fun openDiscussion(sourceId: String, topicId: String) = Unit

    fun openInBrowser(url: String) = Unit

    /** 诚实空端口：入口永远不可用，每次读取都带原因失败。 */
    object Unavailable : MiniAppDependenciesV2 {
        override fun available(sourceId: String): Boolean = false

        override suspend fun directory(
            sourceId: String,
            sort: MiniAppSort,
            query: String,
            favoriteOnly: Boolean,
            token: String?,
        ): Result<MiniAppDirectoryPageV2> = Result.failure(MiniAppUnsupportedExceptionV2())

        override suspend fun detail(
            sourceId: String,
            appId: String,
        ): Result<MiniAppDetailV2> = Result.failure(MiniAppUnsupportedExceptionV2())

        override fun pageUrl(sourceId: String, appId: String): String? = null

        override fun runtimeUrl(sourceId: String, appId: String): String? = null
    }
}

/** 当前来源没有应用广场（未装插件，或连接器没注册）。 */
class MiniAppUnsupportedExceptionV2(
    message: String = "该来源没有应用广场",
) : IllegalStateException(message)

/** 一页广场：行 + 不透明续页令牌 + 服务端报告的总数。 */
data class MiniAppDirectoryPageV2(
    val rows: List<MiniAppRowV2>,
    val nextToken: String? = null,
    val totalCount: Long? = null,
)
