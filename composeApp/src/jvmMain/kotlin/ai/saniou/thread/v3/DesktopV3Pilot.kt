package ai.saniou.thread.v3

import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.thread.DesktopAttachmentPicker
import ai.saniou.thread.createAppDi
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.platform.DesktopShareService
import ai.saniou.thread.v2.app.resolveThreadV2Repositories
import ai.saniou.thread.v2.app.shareLink
import ai.saniou.thread.v2.desktop.runExitStorageCleanupV2
import ai.saniou.thread.v2.wiring.DomainChannelDependenciesV2
import ai.saniou.thread.v2.wiring.DomainContentBlockFilterV2
import ai.saniou.thread.v2.wiring.DomainFeedDependenciesV2
import ai.saniou.thread.v2.wiring.DomainThreadDependenciesV2
import ai.saniou.thread.v2.wiring.PostBookmarkWriterV2
import ai.saniou.thread.v3.app.ThreadV3Pilot
import ai.saniou.thread.v3.shell.ThreadV3Destination
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Frame
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import org.kodein.di.direct
import org.kodein.di.instance

/**
 * Desktop host of the v3 Stage 1 pilot (`--ui=v3`).
 *
 * It builds the same `createAppDi()` graph the v2 desktop entry builds and adapts it
 * with the same domain ports the v2 Channels and reader pages use, so every pane reads
 * and writes real data. The window is undecorated: the shell draws the 44dp title bar
 * (contract §8) and this file supplies the drag handler and the window controls, while
 * Compose keeps the window resizable through its own decoration resizers.
 */
fun runThreadV3PilotWindow() = application {
    val di = remember { createAppDi() }
    val repositories = remember(di) { resolveThreadV2Repositories(di) }
    val shareService = remember { DesktopShareService() }
    val attachmentPicker = remember { DesktopAttachmentPicker() }

    val windowState = rememberWindowState(width = 1440.dp, height = 900.dp)
    Window(
        onCloseRequest = {
            // Same teardown the v2 window runs: clear-on-exit may still block on the delete.
            runExitStorageCleanupV2(di)
            exitApplication()
        },
        title = "Thread 3.0",
        state = windowState,
        undecorated = true,
        resizable = true,
    ) {
        val clipboard = rememberThreadClipboard()
        val channelDependencies = remember(repositories, shareService) {
            DomainChannelDependenciesV2(
                sourceRepository = repositories.sourceRepository,
                registry = repositories.connectorRegistry,
                settings = repositories.settingsRepository,
                onShare = { title, link -> shareService.shareLink(title, link) },
            )
        }
        val threadDependencies = remember(repositories, shareService, attachmentPicker, clipboard) {
            DomainThreadDependenciesV2(
                topicRepository = repositories.topicRepository,
                sourceRepository = repositories.sourceRepository,
                postRepository = repositories.postRepository,
                historyRepository = repositories.historyRepository,
                registry = repositories.connectorRegistry,
                bookmarkRepository = repositories.bookmarkRepository,
                contentBlockRepository = repositories.contentBlockRepository,
                postDraftRepository = runCatching {
                    di.direct.instance<PostDraftRepository>()
                }.getOrNull(),
                attachmentPicker = attachmentPicker,
                onCopy = clipboard::copyText,
                onShare = { title, link -> shareService.shareLink(title, link) },
                currentUserIdFor = { sourceId ->
                    repositories.accountRepository.getCurrentAccount(sourceId).first()
                        ?.let { account -> account.uid ?: account.id }
                },
            )
        }
        // The same adapter the v2 feed page builds: the aggregate read, per-source
        // bookmarks, the local visit marker and the reader's block rules. `onOpen` is
        // left at its default because v3 opens the reader inline instead of routing.
        val feedDependencies = remember(repositories, shareService, clipboard) {
            DomainFeedDependenciesV2(
                sourceRepository = repositories.sourceRepository,
                onCopy = clipboard::copyText,
                onShare = { title, link -> shareService.shareLink(title, link) },
                // 「不感兴趣」 is the server-side dislike: a source without a reaction
                // connector fails instead of hiding the row locally.
                onNotInterested = { item ->
                    repositories.reactionRepository.submitNotInterested(
                        sourceId = item.sourceId,
                        topicId = item.id.substringAfter(':'),
                        channelId = null,
                    ).map { }
                },
                bookmarkWriter = PostBookmarkWriterV2(
                    bookmarkRepository = repositories.bookmarkRepository,
                    registry = repositories.connectorRegistry,
                ),
                topicRepository = repositories.topicRepository,
                registry = repositories.connectorRegistry,
                blockFilter = DomainContentBlockFilterV2(repositories.contentBlockRepository),
                settings = repositories.settingsRepository,
            )
        }
        // Real unread total for the rail badge; an inbox that is empty paints no badge.
        val unread by produceState(initialValue = 0) {
            runCatching {
                repositories.inboxRepository.observeSummary().collect { summary ->
                    value = summary.unread
                }
            }
        }
        val badges = remember(unread) {
            if (unread > 0) mapOf(ThreadV3Destination.Inbox to unread) else emptyMap()
        }

        ThreadV3Pilot(
            channelDependencies = channelDependencies,
            threadDependencies = threadDependencies,
            feedDependencies = feedDependencies,
            unreadBadges = badges,
            titleBarModifier = Modifier.v3PilotWindowDrag(window),
            windowControls = {
                val colors = ThreadV3Theme.colors
                val typography = ThreadV3Theme.typography
                V3IconButton(
                    contentDescription = "最小化窗口",
                    onClick = { window.minimize() },
                    variant = V3IconButtonVariant.Plain,
                    size = V3IconButtonSize.Small,
                ) {
                    BasicText("—", style = typography.bodyStrong.copy(color = colors.inkSecondary))
                }
                V3IconButton(
                    contentDescription = "最大化或还原窗口",
                    onClick = { window.toggleMaximized() },
                    variant = V3IconButtonVariant.Plain,
                    size = V3IconButtonSize.Small,
                ) {
                    BasicText("□", style = typography.bodyStrong.copy(color = colors.inkSecondary))
                }
                V3IconButton(
                    contentDescription = "关闭窗口",
                    onClick = {
                        runExitStorageCleanupV2(di)
                        exitApplication()
                    },
                    variant = V3IconButtonVariant.Plain,
                    size = V3IconButtonSize.Small,
                ) {
                    BasicText("×", style = typography.bodyStrong.copy(color = colors.inkSecondary))
                }
            },
        )
    }
}

/**
 * Drag handler for the undecorated window.
 *
 * Applied to the shell's 44dp title bar only, so dragging a row in the workspace never
 * moves the window. The drag delta is applied to the frame's current location, which is
 * what keeps the pointer anchored while the window follows it.
 */
internal fun Modifier.v3PilotWindowDrag(window: java.awt.Window): Modifier = pointerInput(window) {
    detectDragGestures { change, dragAmount ->
        change.consume()
        val origin = window.location
        window.setLocation(
            origin.x + dragAmount.x.roundToInt(),
            origin.y + dragAmount.y.roundToInt(),
        )
    }
}.pointerInput(window) {
    detectTapGestures(
        onDoubleTap = {
            (window as? Frame)?.let { frame -> frame.toggleMaximized() }
        },
    )
}

/** Minimizes through the frame's own extended state; `Frame` has no iconified getter. */
private fun Frame.minimize() {
    extendedState = extendedState or Frame.ICONIFIED
}

/** Toggles MAXIMIZED_BOTH on the live frame; Compose's WindowState does not track it. */
private fun Frame.toggleMaximized() {
    extendedState = if (extendedState and Frame.MAXIMIZED_BOTH != 0) {
        extendedState and Frame.MAXIMIZED_BOTH.inv()
    } else {
        extendedState or Frame.MAXIMIZED_BOTH
    }
}
