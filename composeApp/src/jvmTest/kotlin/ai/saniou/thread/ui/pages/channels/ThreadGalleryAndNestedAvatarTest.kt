package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.PostMedia
import ai.saniou.thread.feature.thread.ThreadNestedReply
import ai.saniou.thread.feature.thread.ThreadPost
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The two reader seams the board (and TiebaLite) define and Thread was missing:
 *
 * 1. the image viewer previews **the whole thread** — `threadInfo.media` in the reference —
 *    while a per-floor tap still lands on the picture that was clicked; and
 * 2. a 楼中楼 row paints its author's own portrait from `sub_post_list[].author.portrait`.
 *
 * Both are asserted through the real composition (the real `PostImages`, the real
 * `NestedReplyRow`), not through a helper that would keep passing if the wiring regressed.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadGalleryAndNestedAvatarTest {

    private fun post(
        id: String,
        images: List<PostMedia>,
        nested: List<ThreadNestedReply> = emptyList(),
    ): ThreadPost = ThreadPost(
        id = id,
        topicId = "t1",
        kind = PostKind.Reply,
        floor = id.removePrefix("r").toLongOrNull() ?: 2,
        authorId = "u-$id",
        authorName = "作者 $id",
        identityBadges = emptyList(),
        timeLabel = "刚刚",
        body = "正文 $id",
        images = images,
        nestedReplies = nested,
    )

    private fun media(id: String) = PostMedia(id = id, url = "https://h.test/$id.jpg", width = 1600, height = 900)

    @Test
    fun theCollectionListsEveryLoadedFloorInOrderAndDedupesByUrl() {
        val posts = listOf(
            post("r2", listOf(media("a"), media("b"))),
            post("r3", emptyList()),
            // The same picture quoted again must not appear twice in the gallery.
            post("r4", listOf(media("b"), media("c"))),
        )

        val collection = threadImageCollection(posts)

        assertEquals(listOf("a", "b", "c"), collection.items.map { it.url.substringAfterLast('/').removeSuffix(".jpg") })
        // Floor 2 keeps its two positions; floor 4's second picture is the third entry.
        assertEquals(listOf(0, 1), listOf(0, 1).map { collection.indexOf("r2", it) })
        assertEquals(2, collection.indexOf("r4", 1))
        assertNull(collection.indexOf("r3", 0), "a floor without images contributes no run")
    }

    @Test
    fun aFloorTapOpensTheWholeThreadAtTheClickedPicture() =
        runDesktopComposeUiTest(width = 900, height = 800) {
            var opened: Pair<List<ThreadImageItem>, Int>? = null
            val posts = listOf(
                post("r2", listOf(media("a"), media("b"))),
                post("r3", listOf(media("c"))),
            )
            val collection = threadImageCollection(posts)
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    CompositionLocalProvider(
                        LocalThreadImageOpener provides ThreadImageOpener { items, index ->
                            opened = items to index
                        },
                        LocalThreadImageCollection provides collection,
                    ) {
                        // Floor 3 renders its own single image, but the viewer must open the
                        // thread's list at that image's absolute position (index 2).
                        PostImages(images = posts[1].images, postId = "r3")
                    }
                }
            }
            waitForIdle()

            onAllNodesWithTag(ThreadPostImageTileTag)[0].performClick()
            waitForIdle()

            val (items, index) = opened ?: error("the tap did not open the viewer")
            assertEquals(3, items.size, "the viewer pages every loaded floor")
            assertEquals(2, index, "the tap lands on the clicked picture, not on floor 1's")
            assertEquals("https://h.test/c.jpg", items[index].url)
        }

    @Test
    fun withoutACollectionTheFloorStillOpensItsOwnPictures() =
        runDesktopComposeUiTest(width = 900, height = 800) {
            var opened: Pair<List<ThreadImageItem>, Int>? = null
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    CompositionLocalProvider(
                        LocalThreadImageOpener provides ThreadImageOpener { items, index ->
                            opened = items to index
                        },
                    ) {
                        // A standalone floor (a preview, a search hit) has no thread around it:
                        // its own list is the honest fallback and the index stays local.
                        PostImages(images = listOf(media("solo")), postId = "r9")
                    }
                }
            }
            waitForIdle()

            onAllNodesWithTag(ThreadPostImageTileTag)[0].performClick()
            waitForIdle()

            val (items, index) = opened ?: error("the tap did not open the viewer")
            assertEquals(1, items.size)
            assertEquals(0, index)
        }

    @Test
    fun aNestedReplyPaintsTheAuthorsOwnPortrait() = runDesktopComposeUiTest(width = 900, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                PostFloor(
                    post = post(
                        id = "r2",
                        images = emptyList(),
                        nested = listOf(
                            ThreadNestedReply(
                                id = "n1",
                                authorName = "楼中楼作者",
                                body = "带图标的回复",
                                authorAvatarUrl = "https://himg.bdimg.com/sys/portrait/item/tb.1.x",
                            ),
                            ThreadNestedReply(
                                id = "n2",
                                authorName = "没有头像的作者",
                                body = "来源没给 portrait",
                            ),
                        ),
                    ),
                    identityLabel = "#2",
                    supportsLike = false,
                    likeLabel = "赞",
                    canReply = false,
                    showsAuthorAvatar = true,
                    supportsPollVoting = false,
                    supportsReport = false,
                    supportsNestedActions = false,
                    nested = listOf(
                        ThreadNestedReply(
                            id = "n1",
                            authorName = "楼中楼作者",
                            body = "带图标的回复",
                            authorAvatarUrl = "https://himg.bdimg.com/sys/portrait/item/tb.1.x",
                        ),
                        ThreadNestedReply(
                            id = "n2",
                            authorName = "没有头像的作者",
                            body = "来源没给 portrait",
                        ),
                    ),
                    nestedTotal = 2,
                    canLoadNested = false,
                    onEvent = {},
                )
            }
        }
        waitForIdle()

        // Exactly one nested row carries a portrait; the row without a source avatar paints
        // no picture at all instead of borrowing one.
        onAllNodesWithContentDescription("楼中楼 楼中楼作者 的头像").assertCountEquals(1)
        onAllNodesWithContentDescription("楼中楼 没有头像的作者 的头像").assertCountEquals(0)
        onNodeWithText("楼中楼作者").assertExists()
        onNodeWithText("没有头像的作者").assertExists()
    }
}
