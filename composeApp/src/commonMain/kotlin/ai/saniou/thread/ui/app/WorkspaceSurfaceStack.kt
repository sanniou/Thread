package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.ui.pages.account.ThreadLoginDependencies
import ai.saniou.thread.ui.pages.account.ThreadLoginPage
import ai.saniou.thread.ui.pages.profile.ThreadProfileLoader
import ai.saniou.thread.ui.pages.search.ThreadSearchDependencies
import ai.saniou.thread.ui.pages.search.ThreadSearchPage
import ai.saniou.thread.ui.pages.sources.ThreadSourcesDependencies
import ai.saniou.thread.ui.pages.sources.ThreadSourcesPage
import ai.saniou.thread.ui.pages.tag.ThreadTagPage
import ai.saniou.thread.ui.pages.browser.ThreadBrowserPage
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.feed.ThreadTagTarget
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * The workspace's overlay layer: login, sources, search and profile, one at a time.
 *
 * Extracted from [ThreadWorkspace] so the workspace reads as state plus layers. The scrim
 * dismisses; the inner box swallows clicks so a tap inside a surface never closes it. A
 * surface whose dependency the host did not wire composes nothing — the scrim would have
 * nothing to show, and an empty overlay is worse than no overlay.
 */
@Composable
internal fun WorkspaceSurfaceStack(
    surface: WorkspaceSurface?,
    onDismiss: () -> Unit,
    loginDependencies: ThreadLoginDependencies?,
    sourcesDependencies: ThreadSourcesDependencies?,
    searchDependencies: ThreadSearchDependencies?,
    profileLoader: ThreadProfileLoader?,
    profileSourceId: String?,
    /** Another reader to show on [profileSourceId]; null keeps the signed-in account. */
    profileUserId: String? = null,
    onChooseProfileAccount: (String?) -> Unit,
    /** 标签页的目标；null 时不渲染标签面。 */
    tagTarget: ThreadTagTarget? = null,
    feedDependencies: FeedDependencies? = null,
    /** 标签页里点一行就开话题；宿主负责关 overlay 并切到 Channels。 */
    onOpenTagTopic: (String, FeedItem) -> Unit = { _, _ -> },
    onCloseTag: () -> Unit = {},
    /** Browser overlay hands its URL to the OS; null keeps the page's own best effort. */
    onOpenExternal: ((String) -> Unit)? = null,
    /** Outbound-link policy opener for pages that leave the app (login registration). */
    onOpenUri: ((String) -> Unit)? = null,
) {
    val open = surface ?: return
    // Every surface fills the window, so there is no visible scrim strip to click: the
    // old outer scrim clickable sat under the inner full-size clickable and could never
    // fire. Each surface carries its own visible close control instead.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ThreadTheme.colors.scrim.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            when (open) {
                WorkspaceSurface.Login -> loginDependencies?.let {
                    ThreadLoginPage(dependencies = it, onClose = onDismiss, onOpenUri = onOpenUri)
                }

                WorkspaceSurface.Sources -> sourcesDependencies?.let {
                    ThreadSourcesPage(dependencies = it, onClose = onDismiss)
                }

                WorkspaceSurface.Search -> searchDependencies?.let {
                    ThreadSearchPage(dependencies = it)
                }

                WorkspaceSurface.Profile -> profileLoader?.let { loader ->
                    ProfileSurface(
                        loader = loader,
                        sourceId = profileSourceId,
                        userId = profileUserId,
                        onClose = onDismiss,
                        onChooseAccount = onChooseProfileAccount,
                    )
                }

                is WorkspaceSurface.Browser -> ThreadBrowserPage(
                    initialUrl = open.url,
                    onOpenExternal = { url -> onOpenExternal?.invoke(url) },
                    onClose = onDismiss,
                )

                WorkspaceSurface.Tag -> {
                    val target = tagTarget
                    val feeds = feedDependencies
                    if (target != null && feeds != null) {
                        ThreadTagPage(
                            target = target,
                            dependencies = feeds,
                            onOpenTopic = onOpenTagTopic,
                            onClose = onCloseTag,
                        )
                    }
                }
            }
        }
    }
}
