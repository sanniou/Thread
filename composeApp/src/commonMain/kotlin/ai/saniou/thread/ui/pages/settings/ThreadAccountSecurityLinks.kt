package ai.saniou.thread.ui.pages.settings

import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository

/**
 * 账号安全入口：来源站点自己的网页，不是 Thread 自己实现的安全页。
 *
 * [Source] declares exactly one public address — [Source.publicBaseUrl]. It carries no
 * per-account security route, so opening a guessed `/settings/security` (or any other path)
 * would land the reader on a 404 of someone else's site. The rule therefore lives here, once:
 * use the declared root as-is, and answer null when the source has no web UI.
 *
 * Tieba/NMB connectors keep the default empty [publicBaseUrl]; their accounts get no security
 * rows at all (see `AccountPanel`), because "no page" is the honest answer.
 */
internal fun Source?.accountSecurityUrl(): String? = this
    ?.publicBaseUrl
    ?.trim()
    ?.takeIf { it.isNotBlank() }

/**
 * Builds the browser callback handed to the 账号安全 panel.
 *
 * Returning null (no source repository, or no browser) keeps every security row hidden, so a
 * host that cannot open a page never paints a control that would do nothing.
 *
 * The returned lambda is best-effort per click: a platform that refuses the URI is a real
 * failure with no banner host in this shell, and the row itself only exists for a source that
 * declared a URL.
 */
internal fun threadAccountSecurityOpener(
    sources: SourceRepository?,
    openUri: (url: String) -> Unit,
): ((sourceId: String) -> Unit)? {
    if (sources == null) return null
    return { sourceId ->
        sources.getSource(sourceId).accountSecurityUrl()?.let { url ->
            runCatching { openUri(url) }
        }
    }
}
