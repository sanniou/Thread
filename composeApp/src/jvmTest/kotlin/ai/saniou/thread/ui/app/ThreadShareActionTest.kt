package ai.saniou.thread.ui.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 分享 without a platform sheet must still do something real. The app root falls back to
 * copying the link; a clipboard that refuses propagates, so the store can say 分享失败
 * instead of reporting a share that never happened.
 */
class ThreadShareActionTest {

    @Test
    fun noPlatformSheetCopiesTheLink() {
        var copied = ""
        val share = threadShareAction(null) { text ->
            copied = text
            Result.success(Unit)
        }

        share("标题", "https://example.test/t/1")

        assertEquals("https://example.test/t/1", copied)
    }

    @Test
    fun aRefusedClipboardFailsInsteadOfPretending() {
        val share = threadShareAction(null) {
            Result.failure(IllegalStateException("剪贴板不可用"))
        }

        val result = runCatching { share("标题", "https://example.test/t/1") }

        assertTrue(result.isFailure)
        assertEquals("剪贴板不可用", result.exceptionOrNull()?.message)
    }

    @Test
    fun aPlatformSheetIsUsedWhenTheHostHasOne() {
        var shared: Pair<String, String>? = null
        val share = threadShareAction({ title, link -> shared = title to link }) {
            error("the clipboard must not be used when a sheet exists")
        }

        share("标题", "https://example.test/t/1")

        assertEquals("标题" to "https://example.test/t/1", shared)
    }

    /** The viewer must stay on its own honest copy fallback when no sheet exists. */
    @Test
    fun viewerShareIsAbsentWithoutAPlatformSheet() {
        assertNull(threadImageViewerShare(null))
    }

    @Test
    fun viewerShareHandsTheImageUrlToTheRealSheet() {
        var shared: Pair<String, String>? = null
        val share = threadImageViewerShare({ title, link -> shared = title to link })

        assertNotNull(share)
        share("https://example.test/photos/one.jpg")

        assertEquals("分享图片" to "https://example.test/photos/one.jpg", shared)
    }
}
