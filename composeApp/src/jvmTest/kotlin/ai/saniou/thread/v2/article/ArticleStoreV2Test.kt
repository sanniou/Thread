package ai.saniou.thread.v2.article

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The article page must never claim a share/copy that the platform refused.
 *
 * Both directions are pinned through the real store: a success reaches the reader with
 * 已分享/已复制链接, and a throwing port produces the platform's own failure message
 * instead of that success text.
 */
class ArticleStoreV2Test {

    private fun createStore(
        dependencies: FakeArticleDependencies,
        scope: CoroutineScope,
    ): ArticleStoreV2 = ArticleStoreV2(
        dependencies = dependencies,
        scope = scope,
        initialState = ArticleStateV2(articleId = "a1"),
    )

    @Test
    fun shareIsClaimedOnlyAfterTheSurfaceAcceptedIt() = runTest {
        val dependencies = FakeArticleDependencies()
        val store = createStore(dependencies, backgroundScope)

        store.start()
        runCurrent()
        store.dispatch(ArticleEventV2.Share)
        runCurrent()

        assertEquals(
            listOf("Slow reading in a fast feed" to "https://example.test/articles/a1"),
            dependencies.sharedLinks,
        )
        assertEquals("已分享", store.state.value.bannerMessage)
    }

    @Test
    fun aFailedShareReportsThePlatformMessageAndNeverClaimsSuccess() = runTest {
        val dependencies = FakeArticleDependencies().also {
            it.shareFailure = IllegalStateException("no share handler")
        }
        val store = createStore(dependencies, backgroundScope)

        store.start()
        runCurrent()
        store.dispatch(ArticleEventV2.Share)
        runCurrent()

        val banner = store.state.value.bannerMessage
        assertEquals("分享失败：no share handler", banner)
        assertFalse(banner!!.contains("已分享"))
    }

    @Test
    fun copyLinkIsClaimedOnlyAfterTheClipboardTookIt() = runTest {
        val dependencies = FakeArticleDependencies()
        val store = createStore(dependencies, backgroundScope)

        store.start()
        runCurrent()
        store.dispatch(ArticleEventV2.CopyLink)
        runCurrent()

        assertEquals(listOf("https://example.test/articles/a1"), dependencies.copiedLinks)
        assertEquals("已复制链接", store.state.value.bannerMessage)
    }

    @Test
    fun aFailedCopyLinkReportsThePlatformMessageAndNeverClaimsSuccess() = runTest {
        val dependencies = FakeArticleDependencies().also {
            it.copyFailure = IllegalStateException("剪贴板被占用")
        }
        val store = createStore(dependencies, backgroundScope)

        store.start()
        runCurrent()
        store.dispatch(ArticleEventV2.CopyLink)
        runCurrent()

        val banner = store.state.value.bannerMessage
        assertEquals("复制失败：剪贴板被占用", banner)
        assertFalse(banner!!.contains("已复制链接"))
    }

    @Test
    fun aFailedOpenOriginalIsReportedInsteadOfSilentlyDropped() = runTest {
        val dependencies = FakeArticleDependencies().also {
            it.openFailure = IllegalStateException("没有浏览器")
        }
        val store = createStore(dependencies, backgroundScope)

        store.start()
        runCurrent()
        store.dispatch(ArticleEventV2.OpenOriginal)
        runCurrent()

        assertEquals(listOf("https://example.test/articles/a1"), dependencies.openedLinks)
        assertTrue(store.state.value.bannerMessage!!.contains("没有浏览器"))
    }
}
