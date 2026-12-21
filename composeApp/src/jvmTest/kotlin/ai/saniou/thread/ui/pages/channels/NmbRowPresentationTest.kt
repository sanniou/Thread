package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.ThreadHeader
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * G5a: NMB rows show the author hash and no portrait disc; Tieba floors keep their avatar.
 * The placeholder 无名氏 never reaches the screen.
 */
@OptIn(ExperimentalTestApi::class)
class NmbRowPresentationTest {

    private val nmbCapabilities = SourceCapabilities(
        supportsReplies = true,
        hasPageJump = true,
        authorIdentityIsId = true,
        supportsAuthorAvatars = false,
        quotesByReference = true,
        usesPlaceholderSentinels = true,
    )

    private fun nmbPost() = ThreadPost(
        id = "12345",
        topicId = "1001",
        kind = PostKind.Reply,
        floor = 0,
        postLabel = "No.12345",
        authorId = "hash-12345",
        authorName = "hash-12345",
        body = "正文",
    )

    @Test
    fun anNmbFloorDrawsTheHashAndNoAvatarDisc() = runDesktopComposeUiTest {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                PostFloor(
                    post = nmbPost(),
                    supportsLike = false,
                    likeLabel = "赞",
                    identityLabel = "No.12345",
                    showsAuthorAvatar = false,
                    onEvent = {},
                )
            }
        }
        waitForIdle()

        onNodeWithText("hash-12345").assertExists()
        onNodeWithText("无名氏").assertDoesNotExist()
        onNodeWithTag(ThreadPostAvatarTag).assertDoesNotExist()
        onNodeWithText("No.12345").assertExists()
    }

    @Test
    fun aFloorSourceStillDrawsItsAuthorAvatar() = runDesktopComposeUiTest {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                PostFloor(
                    post = nmbPost().copy(floor = 2, postLabel = null, authorName = "bob"),
                    supportsLike = false,
                    likeLabel = "赞",
                    onEvent = {},
                )
            }
        }
        waitForIdle()

        onNodeWithText("bob").assertExists()
        onNodeWithTag(ThreadPostAvatarTag).assertExists()
    }

    @Test
    fun theNmbTitleBlockHidesTheUntitledSentinel() = runDesktopComposeUiTest {
        val state = ThreadState(
            header = ThreadHeader(
                topicId = "1001",
                sourceId = "nmb",
                sourceName = "A岛",
                accent = ThreadSource.Nmbxd,
                title = "",
                authorName = "po-hash",
            ),
            dialect = threadDialect(nmbCapabilities),
        )
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ReaderTitleBlock(state = state, onEvent = {})
            }
        }
        waitForIdle()

        onNodeWithText("无标题").assertDoesNotExist()
        onNodeWithText("po-hash").assertExists()
    }

    @Test
    fun theNmbActivePostHeaderDrawsTheHashAndNoAvatar() = runDesktopComposeUiTest {
        val post = nmbPost()
        val state = ThreadState(
            header = ThreadHeader(
                topicId = "1001",
                sourceId = "nmb",
                sourceName = "A岛",
                accent = ThreadSource.Nmbxd,
            ),
            dialect = threadDialect(nmbCapabilities),
            posts = listOf(post),
        )
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                PostFloor(
                    post = post,
                    supportsLike = false,
                    likeLabel = "赞",
                    identityLabel = state.identityLabel(post),
                    showsAuthorAvatar = false,
                    state = state,
                    onEvent = {},
                )
            }
        }
        waitForIdle()

        onNodeWithText("hash-12345").assertExists()
        onNodeWithText("No.12345").assertExists()
        onNodeWithContentDescription("hash-12345 的头像").assertDoesNotExist()
        assertEquals("No.12345", state.identityLabel(post))
    }
}
