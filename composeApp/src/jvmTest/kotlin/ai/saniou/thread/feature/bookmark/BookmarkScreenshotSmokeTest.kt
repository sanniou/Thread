package ai.saniou.thread.feature.bookmark

import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.TagRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.StaticPagingSource
import ai.saniou.thread.feature.staticFlow
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.PagingSource
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.stringResource
import org.kodein.di.DI
import org.kodein.di.bindProvider
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_e6f497d8b4

/**
 * Golden-free screenshot gate: rasterizes one stable page (Bookmark, empty state) and
 * asserts the captured surface is non-empty and not a flat background fill.
 *
 * Deliberately *not* a pixel-comparison golden test: font rendering and Skia versions
 * differ across machines, so the assertions only prove that the desktop/Skiko render
 * path actually produced pixels for real page content.
 */
@OptIn(ExperimentalTestApi::class)
class BookmarkScreenshotSmokeTest {

    @Test
    fun emptyStateRasterizesContentBeyondBackground() = runComposeUiTest {
        val di = emptyBookmarkDi()
        var screenTitle = ""
        setContent {
            PageTestHost(di = di, page = BookmarkPage) {
                screenTitle = stringResource(Res.string.s_e6f497d8b4)
            }
        }
        waitForIdle()
        // The scaffold title proves the real page composed; the empty paging source makes
        // this the deterministic (non-loading, non-scrolling) state of the page.
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText(screenTitle).fetchSemanticsNodes().isNotEmpty()
        }
        waitForIdle()

        val image: ImageBitmap = onRoot().captureToImage()

        assertTrue(
            image.width > 0 && image.height > 0,
            "captureToImage returned an empty bitmap: ${image.width}x${image.height}",
        )
        val pixels = image.toPixelMap()
        assertTrue(
            pixels.width == image.width && pixels.height == image.height,
            "pixel map ${pixels.width}x${pixels.height} does not match bitmap ${image.width}x${image.height}",
        )

        // The most frequent ARGB value is the page background; real content (text,
        // icons, scaffold bars) must paint at least one pixel in another color.
        val histogram = HashMap<Int, Int>(pixels.width * 2)
        var opaquePixels = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val argb = pixels[x, y].toArgb()
                histogram[argb] = (histogram[argb] ?: 0) + 1
                if (argb ushr 24 != 0) opaquePixels++
            }
        }
        val background = histogram.maxByOrNull { it.value }!!.key
        val backgroundPixels = histogram.getValue(background)
        val otherPixels = pixels.width * pixels.height - backgroundPixels

        assertTrue(
            opaquePixels > 0,
            "captured bitmap is fully transparent (${pixels.width}x${pixels.height})",
        )
        assertTrue(
            histogram.size > 1,
            "captured bitmap is a single flat color 0x${background.toUInt().toString(16)} " +
                "(${pixels.width}x${pixels.height}); the page did not render",
        )
        assertTrue(
            otherPixels > 0,
            "no non-background pixel in ${pixels.width}x${pixels.height} capture " +
                "(background 0x${background.toUInt().toString(16)} covers $backgroundPixels pixels)",
        )
    }

    private fun emptyBookmarkDi(): DI = testAppDi {
        bindProvider<BookmarkRepository>(overrides = true) { EmptyBookmarkRepository }
        bindProvider<TagRepository>(overrides = true) {
            object : TagRepository {
                override fun getAllTags(): Flow<List<Tag>> = staticFlow(emptyList())
            }
        }
    }

    private object EmptyBookmarkRepository : BookmarkRepository {
        override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> =
            StaticPagingSource(emptyList())

        override suspend fun addBookmark(bookmark: Bookmark) = Unit

        override suspend fun removeBookmark(id: String) = Unit

        override fun isBookmarked(id: String): Flow<Boolean> = staticFlow(false)
    }
}
