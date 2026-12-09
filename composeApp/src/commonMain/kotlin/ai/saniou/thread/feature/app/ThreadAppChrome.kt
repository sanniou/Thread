package ai.saniou.thread.feature.app

import ai.saniou.coreui.platform.ShareService
import ai.saniou.coreui.components.patterns.ThreadBreadcrumbSegment
import ai.saniou.coreui.components.theme.ThreadSource as DesignThreadSource
import ai.saniou.thread.feature.account.AccountState
import ai.saniou.thread.feature.account.Account
import ai.saniou.thread.feature.shell.WorkbenchAccount
import ai.saniou.thread.feature.shell.WorkbenchChrome
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchNavState
import ai.saniou.thread.feature.shell.WorkbenchRoutes
import ai.saniou.thread.feature.shell.WorkbenchSource
import ai.saniou.thread.feature.shell.WorkbenchStatus
import ai.saniou.thread.feature.shell.WorkbenchStatusKind
import ai.saniou.thread.feature.shell.WorkbenchStrings
import ai.saniou.thread.feature.store.StoreEntry

/**
 * Chrome mapping: navigation + sources + account ⇒ [WorkbenchChrome].
 *
 * Pure functions on purpose — tests assert the chrome without composing the app,
 * and the breadcrumb/avatar rules are the part that must not drift from the real
 * route grammar.
 */

internal fun buildChrome(
    nav: WorkbenchNavState,
    sources: List<ThreadSource>,
    strings: WorkbenchStrings,
    refreshing: Boolean,
    account: WorkbenchAccount? = null,
    storeEntry: StoreEntry = StoreEntry.Hidden,
): WorkbenchChrome {
    val selected = sources.firstOrNull { it.id == nav.sourceId } ?: sources.firstOrNull()
    val unreadTotal = sources.sumOf { it.unread }
    val listTitle = when (nav.destination) {
        WorkbenchDestination.Home -> strings.home
        WorkbenchDestination.Channels -> strings.channels
        WorkbenchDestination.Feed -> strings.feed
        WorkbenchDestination.Library -> strings.library
        WorkbenchDestination.Inbox -> strings.inbox
        WorkbenchDestination.Chat -> strings.chat
    }
    val breadcrumb = when (nav.topRoute.name) {
        WorkbenchRoutes.Thread -> breadcrumbFor(selected, strings.threadPlaceholder)
        WorkbenchRoutes.Settings -> breadcrumbFor(selected, strings.settingsTitle)
        WorkbenchRoutes.Compose -> breadcrumbFor(selected, strings.composeHint)
        WorkbenchRoutes.Channel -> breadcrumbFor(selected, strings.channelPlaceholder)
        WorkbenchRoutes.Article -> breadcrumbFor(selected, strings.threadPlaceholder)
        WorkbenchRoutes.Reader -> breadcrumbFor(selected, "订阅")
        WorkbenchRoutes.Search -> breadcrumbFor(selected, strings.search)
        WorkbenchRoutes.User -> breadcrumbFor(selected, strings.userProfile)
        WorkbenchRoutes.Chat -> breadcrumbFor(selected, strings.chat)
        WorkbenchRoutes.Browser -> breadcrumbFor(selected, "内置浏览器")
        WorkbenchRoutes.MiniApps -> breadcrumbFor(selected, "应用广场")
        WorkbenchRoutes.MiniApp -> breadcrumbFor(selected, "应用")
        WorkbenchRoutes.Store -> breadcrumbFor(selected, "商城")
        WorkbenchRoutes.StoreProduct -> breadcrumbFor(selected, "商品")
        else -> emptyList()
    }
    return WorkbenchChrome(
        sourceId = selected?.id.orEmpty(),
        sourceName = selected?.name ?: strings.sources,
        sourceKind = selected?.accent ?: DesignThreadSource.Feed,
        sources = sources.map { source ->
            WorkbenchSource(
                id = source.id,
                name = source.name,
                kind = source.accent,
                unread = source.unread,
            )
        },
        account = account,
        status = WorkbenchStatus(WorkbenchStatusKind.Ok),
        chatSupported = selected?.capabilities?.supportsChat == true,
        miniAppsSupported = selected?.capabilities?.supportsMiniApps == true,
        storeEntry = storeEntry,
        listTitle = listTitle,
        breadcrumb = breadcrumb,
        unreadCounts = if (unreadTotal > 0) {
            mapOf(
                WorkbenchDestination.Channels to unreadTotal,
                WorkbenchDestination.Feed to unreadTotal,
                WorkbenchDestination.Inbox to unreadTotal,
            )
        } else {
            emptyMap()
        },
        refreshing = refreshing,
    )
}

/**
 * The chrome avatar shows a real stored account: the current account of the
 * viewed source, or any current account when this source is signed out. The
 * detail line names the account's own source, so the avatar never claims the
 * viewed source is logged in.
 */
internal fun AccountState.workbenchAccount(sourceId: String): WorkbenchAccount? {
    val account = chromeAccountFor(sourceId) ?: return null
    return WorkbenchAccount(
        name = account.displayName,
        detail = source(account.sourceId)?.name,
    )
}

/**
 * The account the chrome avatar represents: this source's current account, any
 * other account stored for this source, then another source's current account.
 * Never a synthesized row — when the account map is empty this returns null.
 */
internal fun AccountState.chromeAccountFor(sourceId: String): Account? =
    currentAccountFor(sourceId) ?: accountsFor(sourceId).firstOrNull() ?: currentAccounts.firstOrNull()

internal fun breadcrumbFor(
    source: ThreadSource?,
    last: String,
): List<ThreadBreadcrumbSegment> = if (source == null) {
    listOf(ThreadBreadcrumbSegment(last))
} else {
    listOf(
        ThreadBreadcrumbSegment(source.name, source = source.accent),
        ThreadBreadcrumbSegment(last),
    )
}

internal fun ShareService?.shareLink(title: String, link: String) {
    val text = listOf(title, link).filter { it.isNotBlank() }.joinToString("\n")
    if (text.isNotBlank()) {
        this?.shareText(text, title.ifBlank { null })
    }
}
