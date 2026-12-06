package ai.saniou.thread.network.tieba

import ai.saniou.thread.network.SaniouKtorfit
import ai.saniou.thread.network.toHttpStatusException
import de.jensklingenberg.ktorfit.Ktorfit
import ai.saniou.thread.network.NetworkPolicyProvider
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.isSuccess

/**
 * Converts non-2xx Tieba responses into a [ai.saniou.thread.network.HttpStatusException]
 * before the body is mapped onto a response bean.
 *
 * The generic Ktorfit path decodes whatever body matches the bean shape, so a 5xx HTML/error
 * payload that happens to look like the success model would otherwise be reported as success.
 *
 * Deliberately Tieba-scoped and opt-in via [SaniouTiebaKtorfit]; other sources keep their
 * existing status handling (e.g. `SaniouResult` mapping) unchanged.
 */
val TiebaHttpStatusValidationPlugin = createClientPlugin("TiebaHttpStatusValidationPlugin") {
    onResponse { response ->
        if (!response.status.isSuccess()) {
            throw response.toHttpStatusException()
        }
    }
}

/**
 * Shared Tieba client wrapper: the standard Saniou client configuration plus
 * [TiebaHttpStatusValidationPlugin]. Used by the Tieba Web/Official API bindings.
 */
fun SaniouTiebaKtorfit(
    baseUrl: String,
    networkPolicy: NetworkPolicyProvider? = null,
    sourceId: String? = null,
    clientConfig: HttpClientConfig<*>.() -> Unit = {},
): Ktorfit = SaniouKtorfit(baseUrl, networkPolicy, sourceId) {
    install(TiebaHttpStatusValidationPlugin)
    clientConfig()
}
