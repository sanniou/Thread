package ai.saniou.thread.network

import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders

/**
 * 极简的 Cookie 注入扩展。
 * 在请求发送前，执行 [getCookie] 并将其结果作为 Cookie 头添加到请求中。
 *
 * 已经显式带了 Cookie 头的请求不会被覆盖：登录探测需要用它自己那一串饼干去问站点
 * “这是谁”，若被已登录账号的旧饼干覆盖，就会用一个账号的身份去验证另一个账号的凭据。
 */
fun HttpClientConfig<*>.installCookieAuth(getCookie: suspend () -> String?) {
    install(createClientPlugin("SimpleCookieAuth") {
        onRequest { request, _ ->
            if (request.headers.contains(HttpHeaders.Cookie)) return@onRequest
            getCookie()?.let {
                request.headers.append("Cookie", it)
            }
        }
    })
}

/** Resolves an authentication header for every request so runtime login changes take effect. */
fun HttpClientConfig<*>.installDynamicHeader(
    name: String,
    getValue: suspend () -> String?,
) {
    install(createClientPlugin("DynamicHeaderAuth") {
        onRequest { request, _ ->
            getValue()?.takeIf(String::isNotBlank)?.let { request.headers[name] = it }
        }
    })
}
