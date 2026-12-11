package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.components.primitives.ThreadToastHostState
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.ThreadHeader
import ai.saniou.thread.feature.thread.ThreadPageData
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.ui.pilot.WorkspaceThreadDependencies
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * In-body `>>No.N` chips of the Channels reader.
 *
 * NMB's number is a post id, not a floor: the chip must resolve through the reference
 * endpoint and reveal the loaded row, never ask the page validator for page 65-million.
 * A reference that cannot be resolved says so instead of guessing a position.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadReaderReferenceTest {

    private fun nmbCapabilities() = SourceCapabilities(
        supportsReplies = true,
        hasPageJump = true,
    )

    /** 25 floors, the second one quoting `>>No.42`; floor 20 is the resolved target. */
    private fun nmbPage() = ThreadPageData(
        header = ThreadHeader(
            topicId = "t1",
            sourceId = "nmb",
            sourceName = "A岛",
            accent = ThreadSource.Nmbxd,
            channelId = "c1",
            channelName = "综合版",
            title = "真实主题标题",
            authorName = "阿岛",
            replyCount = 24,
        ),
        capabilities = nmbCapabilities(),
        posts = buildList {
            add(
                ThreadPost(
                    id = "op-t1",
                    topicId = "t1",
                    kind = PostKind.Original,
                    floor = 1,
                    authorName = "阿岛",
                    timeLabel = "3 小时前",
                    body = "楼主正文。",
                ),
            )
            for (floor in 2..25) {
                add(
                    ThreadPost(
                        id = "t1-r$floor",
                        topicId = "t1",
                        kind = PostKind.Reply,
                        floor = floor.toLong(),
                        authorName = "岛友",
                        timeLabel = "1 小时前",
                        body = if (floor == 2) "回复 >>No.42" else "第 $floor 楼正文。",
                        postLabel = "No.$floor",
                    ),
                )
            }
        },
        totalItems = 25,
    )

    private fun nmbDependencies() = WorkspaceThreadDependencies(
        page = { Result.success(nmbPage()) },
    ).apply { resolvesReferences = true }

    private fun resolvedTarget() = Comment(
        id = "t1-r20",
        topicId = "t1",
        author = Author(id = "u2", name = "bob"),
        createdAt = Instant.fromEpochMilliseconds(0),
        title = null,
        content = "第 20 楼正文。",
        isAdmin = false,
        floor = 0,
        postLabel = "No.42",
    )

    @Test
    fun aBodyRefResolvesThroughTheReferencePortAndRevealsThePost() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val threads = nmbDependencies()
            threads.reference = Result.success(resolvedTarget())
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadReaderHost(
                        topicId = "t1",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        accent = ThreadSource.Nmbxd,
                        capabilities = nmbCapabilities(),
                        channelName = "综合版",
                        dependencies = threads,
                    )
                }
            }
            waitForIdle()
            // Floor 20 is below the fold: only RevealPost can bring it into the list.
            onNodeWithText("第 20 楼正文。").assertDoesNotExist()

            onNodeWithText("回复 >>No.42")
                .onChildren()
                .filterToOne(hasClickAction())
                .performClick()
            waitForIdle()

            assertEquals(listOf(42L), threads.referenceIds)
            // A page jump would have issued a request with a JumpRequest; RevealPost does not.
            assertTrue(threads.requests.none { it.jump != null })
            onNodeWithText("第 20 楼正文。").assertIsDisplayed()
        }

    @Test
    fun anUnresolvableBodyRefShowsTheHonestNoticeInsteadOfAPageJump() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val threads = nmbDependencies()
            threads.reference = Result.failure(IllegalStateException("回复不存在"))
            val toast = ThreadToastHostState()
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadReaderHost(
                        topicId = "t1",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        accent = ThreadSource.Nmbxd,
                        capabilities = nmbCapabilities(),
                        channelName = "综合版",
                        dependencies = threads,
                        toastHost = toast,
                    )
                }
            }
            waitForIdle()

            onNodeWithText("回复 >>No.42")
                .onChildren()
                .filterToOne(hasClickAction())
                .performClick()
            waitForIdle()

            assertEquals(listOf(42L), threads.referenceIds)
            assertTrue(threads.requests.none { it.jump != null })
            assertTrue(toast.toasts.single().message.startsWith("引用不可用"))
        }

    @Test
    fun aReferenceToAPostOutsideTheLoadedWindowSaysSoInsteadOfJumping() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val threads = nmbDependencies()
            // Resolves, but the row is not in the loaded window: the reader must not guess a page.
            threads.reference = Result.success(resolvedTarget().copy(id = "t1-r99"))
            val toast = ThreadToastHostState()
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadReaderHost(
                        topicId = "t1",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        accent = ThreadSource.Nmbxd,
                        capabilities = nmbCapabilities(),
                        channelName = "综合版",
                        dependencies = threads,
                        toastHost = toast,
                    )
                }
            }
            waitForIdle()

            onNodeWithText("回复 >>No.42")
                .onChildren()
                .filterToOne(hasClickAction())
                .performClick()
            waitForIdle()

            assertEquals(listOf(42L), threads.referenceIds)
            assertTrue(threads.requests.none { it.jump != null })
            assertTrue(toast.toasts.single().message.startsWith("引用不可用"))
        }
}
