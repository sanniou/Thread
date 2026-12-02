package ai.saniou.thread.app

import ai.saniou.coreui.interaction.ThreadClipboard
import ai.saniou.reader.workflow.reader.ReaderPage
import ai.saniou.thread.domain.model.activity.ProductActionDanger
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.content.LinkResolution
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.operations.ProductCommandAction
import ai.saniou.thread.domain.model.operations.ProductCommandDescriptor
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.feature.settings.SyncSettingsPage
import ai.saniou.thread.feature.social.SocialDetailPage
import ai.saniou.reader.workflow.articledetail.ArticleDetailPage
import ai.saniou.forum.workflow.post.PostPage
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_2855f9d4e8
import thread.composeapp.generated.resources.s_93d5a89429

/**
 * Destination-intent handling for the shell, moved out of the composable body.
 *
 * It owns *where* an intent goes (workspace root, detail push, external open)
 * and delegates *what happens around it* to callbacks: session persistence,
 * snackbars, confirmation dialogs and external URL opening. The navigator stays
 * a composition-scoped Voyager object passed in by the shell.
 */
class ShellNavigator(
    private val navigator: Navigator,
    private val scope: CoroutineScope,
    private val contentLinks: ContentLinkRepository,
    private val executeProductAction: ExecuteProductActionUseCase,
    private val clipboard: ThreadClipboard,
    private val onDestinationSelected: (WorkspaceDestination) -> Unit,
    private val openExternalUrl: (String) -> Unit,
    private val showMessage: (String) -> Unit,
    private val requestConfirmation: (ProductCommandDescriptor) -> Unit,
) {

    /** Switches workspace and replaces the back stack with [screen]. */
    fun open(destination: WorkspaceDestination, screen: Screen) {
        onDestinationSelected(destination)
        navigator.replaceAll(screen)
    }

    /** Switches workspace to its root screen. */
    fun open(destination: WorkspaceDestination) {
        open(destination, Destination.fromWorkspace(destination).screen())
    }

    fun openContentUrl(url: String) {
        scope.launch {
            val normalized = url.trim()
            if (normalized.equals("thread://inbox", ignoreCase = true) ||
                normalized.equals("thread://inbox/", ignoreCase = true)
            ) {
                open(WorkspaceDestination.INBOX)
                return@launch
            }
            if (normalized.equals("thread://feed", ignoreCase = true) ||
                normalized.equals("thread://feed/", ignoreCase = true)
            ) {
                open(WorkspaceDestination.FEED)
                return@launch
            }
            when (val resolution = contentLinks.resolveUrl(normalized)) {
                is LinkResolution.External -> openExternalUrl(resolution.url)
                is LinkResolution.Unsupported -> showMessage(resolution.reason)
                is LinkResolution.Internal -> when (resolution.reference.kind) {
                    ContentReferenceKind.TOPIC -> {
                        open(WorkspaceDestination.FORUM)
                        navigator.push(
                            FeedTopicRoute(
                                checkNotNull(resolution.reference.sourceId),
                                resolution.reference.id,
                            ),
                        )
                    }

                    ContentReferenceKind.COMMENT -> {
                        open(WorkspaceDestination.FORUM)
                        navigator.push(
                            FeedTopicRoute(
                                checkNotNull(resolution.reference.sourceId),
                                checkNotNull(resolution.reference.parentId),
                            ),
                        )
                    }

                    ContentReferenceKind.ARTICLE -> {
                        open(WorkspaceDestination.READER)
                        navigator.push(ArticleDetailPage(resolution.reference.id))
                    }

                    ContentReferenceKind.SOCIAL_POST -> {
                        open(WorkspaceDestination.FEED)
                        navigator.push(
                            SocialDetailPage(
                                sourceId = checkNotNull(resolution.reference.sourceId),
                                postId = resolution.reference.id,
                            ),
                        )
                    }

                    ContentReferenceKind.EXTERNAL_URL -> resolution.reference.canonicalUrl
                        ?.let(openExternalUrl)
                }
            }
        }
    }

    fun openSearchResult(result: GlobalSearchResult) {
        when (result.type) {
            GlobalSearchType.ARTICLE -> {
                open(WorkspaceDestination.READER)
                navigator.push(ArticleDetailPage(result.id))
            }

            GlobalSearchType.TOPIC -> {
                open(WorkspaceDestination.FORUM)
                navigator.push(FeedTopicRoute(result.sourceId, result.id))
            }

            GlobalSearchType.COMMENT -> {
                open(WorkspaceDestination.FORUM)
                navigator.push(FeedTopicRoute(result.sourceId, result.contextId ?: result.id))
            }

            GlobalSearchType.SOCIAL -> openContentUrl("thread://social/${result.sourceId}/${result.id}")
        }
    }

    fun performProductCommand(command: ProductCommandDescriptor, confirmed: Boolean = false) {
        if (!confirmed && command.action == ProductCommandAction.EXECUTE_PRODUCT_ACTION &&
            command.danger != ProductActionDanger.NORMAL
        ) {
            requestConfirmation(command)
            return
        }
        when (command.action) {
            ProductCommandAction.OPEN_ACTIVITY_CENTER ->
                open(WorkspaceDestination.ACTIVITY)

            ProductCommandAction.OPEN_SOURCE_LOGIN -> {
                val sourceId = command.sourceId ?: return
                open(WorkspaceDestination.FORUM)
                navigator.push(ForumUserRoute(sourceId))
            }

            ProductCommandAction.EXECUTE_PRODUCT_ACTION -> scope.launch {
                val request = command.request ?: return@launch
                executeProductAction(request).fold(
                    onSuccess = { result ->
                        result.output?.let(clipboard::copyText)
                        showMessage(
                            result.message +
                                if (result.output == null) "" else getString(Res.string.s_93d5a89429),
                        )
                    },
                    onFailure = {
                        showMessage(it.message ?: getString(Res.string.s_2855f9d4e8, command.label))
                    },
                )
            }

            ProductCommandAction.OPEN_READER_IMPORT ->
                open(WorkspaceDestination.READER, ReaderPage(command.request?.readerFormat))

            ProductCommandAction.OPEN_USER_DATA_IMPORT ->
                open(WorkspaceDestination.SETTINGS, SyncSettingsPage(showImportOnOpen = true))

            ProductCommandAction.RESUME_DRAFT -> {
                val key = command.draftKey ?: return
                open(WorkspaceDestination.FORUM)
                navigator.push(
                    PostPage(
                        sourceId = key.sourceId,
                        channelId = key.targetId.takeIf {
                            key.targetKind == PostDraftTargetKind.CHANNEL
                        },
                        topicId = key.targetId.takeIf {
                            key.targetKind == PostDraftTargetKind.TOPIC
                        },
                    ),
                )
            }
        }
    }
}
