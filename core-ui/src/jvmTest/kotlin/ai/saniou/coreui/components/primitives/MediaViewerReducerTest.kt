package ai.saniou.coreui.components.primitives

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Viewer reducer: the original/thumbnail mode is viewer-wide, and every save/copy
 * request either produces an effect with the *original* URL or a real message —
 * never a silent no-op.
 */
class MediaViewerReducerTest {

    private val withThumbnails = listOf(
        ThreadMediaItem(
            url = "https://h.test/uploads/first.png?token=abc",
            thumbnailUrl = "https://h.test/uploads/first_thumb.png",
            description = "First",
        ),
        ThreadMediaItem(
            url = "https://h.test/uploads/second.webp",
            description = "Second",
        ),
    )

    private fun state(
        items: List<ThreadMediaItem> = withThumbnails,
        page: Int = 0,
    ) = MediaViewerUiState(items = items, page = page)

    @Test
    fun theViewerStartsOnTheOriginal() {
        assertEquals(MediaViewerSource.Original, state().source)
        assertEquals(withThumbnails[0].url, state().displayUrl(withThumbnails[0]))
        assertTrue(state().canToggleSource)
    }

    @Test
    fun theToggleIsViewerWideAndPagesWithoutAThumbnailKeepTheirOriginal() {
        val toggled = MediaViewerReducer.reduce(state(), MediaViewerEvent.ToggleSource).state
        assertEquals(MediaViewerSource.Thumbnail, toggled.source)
        assertEquals(withThumbnails[0].thumbnailUrl, toggled.displayUrl(withThumbnails[0]))
        assertEquals(withThumbnails[1].url, toggled.displayUrl(withThumbnails[1]))

        val back = MediaViewerReducer.reduce(toggled, MediaViewerEvent.ToggleSource).state
        assertEquals(MediaViewerSource.Original, back.source)
        assertEquals(withThumbnails[0].url, back.displayUrl(withThumbnails[0]))
    }

    @Test
    fun theToggleIsAbsentAndInertWithoutARealSecondUrl() {
        val single = state(listOf(ThreadMediaItem(url = "https://h.test/a.png")))
        assertFalse(single.canToggleSource)
        val reduction = MediaViewerReducer.reduce(single, MediaViewerEvent.ToggleSource)
        assertEquals(MediaViewerSource.Original, reduction.state.source)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun saveAsksForTheOriginalUrlEvenWhileTheThumbnailIsShown() {
        val thumbnails = MediaViewerReducer.reduce(state(), MediaViewerEvent.ToggleSource).state
        val reduction = MediaViewerReducer.reduce(thumbnails, MediaViewerEvent.Save)

        val effect = assertIs<MediaViewerEffect.SaveImage>(reduction.effects.single())
        assertEquals("https://h.test/uploads/first.png?token=abc", effect.url)
        assertEquals("first.png", effect.fileName)
        assertEquals(MediaViewerStatus.Working("正在保存图片…"), reduction.state.status)
    }

    @Test
    fun aSecondSaveWhileBusyDoesNotStartAnotherWrite() {
        val saving = MediaViewerReducer.reduce(state(), MediaViewerEvent.Save).state
        val reduction = MediaViewerReducer.reduce(saving, MediaViewerEvent.Save)
        assertTrue(reduction.effects.isEmpty())
        assertEquals(saving.status, reduction.state.status)
    }

    @Test
    fun saveAndCopyReportTheirOutcome() {
        val saved = MediaViewerReducer.reduce(
            MediaViewerReducer.reduce(state(), MediaViewerEvent.Save).state,
            MediaViewerEvent.SaveSucceeded("/home/u/Pictures/first.png"),
        ).state
        assertEquals(
            MediaViewerStatus.Message("已保存到 /home/u/Pictures/first.png", true),
            saved.status,
        )

        val failed = MediaViewerReducer.reduce(
            MediaViewerReducer.reduce(state(), MediaViewerEvent.Save).state,
            MediaViewerEvent.SaveFailed("已取消保存"),
        ).state
        assertEquals(MediaViewerStatus.Message("保存失败：已取消保存", false), failed.status)

        val copied = MediaViewerReducer.reduce(state(), MediaViewerEvent.CopyImage)
        assertIs<MediaViewerEffect.CopyImage>(copied.effects.single())
        assertEquals(
            MediaViewerStatus.Message("已复制图片到剪贴板", true),
            MediaViewerReducer.reduce(copied.state, MediaViewerEvent.CopySucceeded).state.status,
        )
        assertEquals(
            MediaViewerStatus.Message("复制失败：剪贴板被占用", false),
            MediaViewerReducer.reduce(copied.state, MediaViewerEvent.CopyFailed("剪贴板被占用")).state.status,
        )
    }

    @Test
    fun clearingTheStatusReturnsToIdle() {
        val saved = MediaViewerReducer.reduce(state(), MediaViewerEvent.SaveSucceeded("x.png")).state
        assertEquals(
            MediaViewerStatus.Idle,
            MediaViewerReducer.reduce(saved, MediaViewerEvent.ClearStatus).state.status,
        )
    }

    @Test
    fun pageChangesAreClampedAndAnEmptyViewerIgnoresThem() {
        assertEquals(1, MediaViewerReducer.reduce(state(), MediaViewerEvent.PageChanged(9)).state.page)
        assertEquals(0, MediaViewerReducer.reduce(state(), MediaViewerEvent.PageChanged(-4)).state.page)

        val empty = MediaViewerReducer.reduce(
            MediaViewerUiState(),
            MediaViewerEvent.PageChanged(3),
        )
        assertEquals(0, empty.state.page)
        assertTrue(MediaViewerReducer.reduce(MediaViewerUiState(), MediaViewerEvent.Save).effects.isEmpty())
    }

    @Test
    fun emptyViewerHasNoSaveAction() {
        assertFalse(MediaViewerUiState().canSave)
        assertTrue(state().canSave)
    }

    @Test
    fun saveNamesUseTheOriginalExtensionAndFallBackWhenTheUrlHasNone() {
        assertEquals(
            "first.png",
            MediaSaveNaming.fileNameFor(withThumbnails[0], pageIndex = 0),
        )
        assertEquals(
            "second.webp",
            MediaSaveNaming.fileNameFor(withThumbnails[1], pageIndex = 1),
        )
        assertEquals(
            "abc.jpg",
            MediaSaveNaming.fileNameFor(ThreadMediaItem(url = "https://h.test/uploads/short-url/abc"), pageIndex = 2),
        )
        assertEquals(
            "thread-media-1.jpg",
            MediaSaveNaming.fileNameFor(ThreadMediaItem(url = "https://h.test/uploads/"), pageIndex = 0),
        )
    }

    @Test
    fun unsafeUrlSegmentsBecomeAPlainStem() {
        assertEquals(
            "hello-world.png",
            MediaSaveNaming.fileNameFor(
                ThreadMediaItem(url = "https://h.test/uploads/hello world.png"),
                pageIndex = 0,
            ),
        )
        assertEquals(
            "clip.mp4",
            MediaSaveNaming.fileNameFor(ThreadMediaItem(url = "https://h.test/a/clip.mp4?token=1#t=2")),
        )
    }
}