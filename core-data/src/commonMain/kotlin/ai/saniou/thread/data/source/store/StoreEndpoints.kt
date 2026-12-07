package ai.saniou.thread.data.source.store

/**
 * 商城的主机常量与"这个站点是不是 linux.do"的判断。
 *
 * 商城是 **linux.do 自己的**第三方站点（`ldcstore.com` 前端、`api2.ldspro.qzz.io`
 * 接口），不是 Discourse 的插件能力。参考客户端也是这么接的：只有
 * `SiteContext.isLinuxDo` 时才注册商城服务、才把 `ldcstore.com` 链接交给原生页
 * （`CFluxDo/lib/pages/ld_store/ld_store_links.dart` 的第一行）。
 *
 * 所以组合根只在 linux.do 这个 source 上注册 [StoreConnectorImpl] 并声明
 * `SourceCapabilities.supportsStore`；其它 Discourse 站点既不声明能力也不注册连接器，
 * 入口根本不会出现，而不是"点开才发现是别人家的店"。
 */
object StoreEndpoints {
    /** 商城前端（网页）地址；支付完成后的回跳页也在这里。 */
    const val SITE_BASE: String = "https://ldcstore.com/"

    /** 商城 API 地址（`/api/shop/...` 路由族）。 */
    const val API_BASE: String = "https://api2.ldspro.qzz.io/"

    /** 商城所属论坛的 host；精确相等，不做后缀匹配。 */
    const val FORUM_HOST: String = "linux.do"
}

/**
 * [baseUrl] 是不是 linux.do 本身。
 *
 * 只认精确 host：`linux.do.evil.com`、`evil-linux.do`、带 userinfo 的地址都不是。
 * 参考客户端用 `ForumSite.fromHost` 做同样的事（`CFluxDo/lib/config/forum_site.dart`），
 * 端口按 scheme 的默认端口校验，避免一个 `https://linux.do:8443` 的伪站点拿到商城入口。
 */
fun isLinuxDoForumBase(baseUrl: String?): Boolean {
    val text = baseUrl?.trim().orEmpty()
    if (text.isEmpty()) return false
    val lower = text.lowercase()
    val scheme = when {
        lower.startsWith("https://") -> "https"
        lower.startsWith("http://") -> "http"
        else -> return false
    }
    val authority = text.substringAfter("://")
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
    if (authority.isEmpty() || authority.contains('@')) return false
    val host = authority.substringBefore(':').lowercase()
    val port = if (authority.contains(':')) authority.substringAfter(':') else ""
    val expectedPort = if (scheme == "https") "443" else "80"
    if (port.isNotEmpty() && port != expectedPort) return false
    return host == StoreEndpoints.FORUM_HOST
}
