package ai.saniou.coreui.v2.primitives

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
class MediaViewerReducerV2Test {

    private val withThumbnails = listOf(
        ThreadMediaItemV2(
            url = "https://h.test/uploads/first.png?token=abc",
            thumbnailUrl = "https://h.test/uploads/first_thumb.png",
            description = "First",
        ),
        ThreadMediaItemV2(
            url = "https://h.test/uploads/second.webp",
            description = "Second",
        ),
    )

    private fun state(
        items: List<ThreadMediaItemV2> = withThumbnails,
        page: Int = 0,
    ) = MediaViewerUiStateV2(items = items, page = page)

    @Test
    fun theViewerStartsOnTheOriginal() {
        assertEquals(MediaViewerSourceV2.Original, state().source)
        assertEquals(withThumbnails[0].url, state().displayUrl(withThumbnails[0]))
        assertTrue(state().canToggleSource)
    }

    @Test
    fun theToggleIsViewerWideAndPagesWithoutAThumbnailKeepTheirOriginal() {
        val toggled = MediaViewerReducerV2.reduce(state(), MediaViewerEventV2.ToggleSource).state
        assertEquals(MediaViewerSourceV2.Thumbnail, toggled.source)
        assertEquals(withThumbnails[0].thumbnailUrl, toggled.displayUrl(withThumbnails[0]))
        assertEquals(withThumbnails[1].url, toggled.displayUrl(withThumbnails[1]))

        val back = MediaViewerReducerV2.reduce(toggled, MediaViewerEventV2.ToggleSource).state
        assertEquals(MediaViewerSourceV2.Original, back.source)
        assertEquals(withThumbnails[0].url, back.displayUrl(withThumbnails[0]))
    }

    @Test
    fun theToggleIsAbsentAndInertWithoutARealSecondUrl() {
        val single = state(listOf(ThreadMediaItemV2(url = "https://h.test/a.png")))
        assertFalse(single.canToggleSource)
        val reduction = MediaViewerReducerV2.reduce(single, MediaViewerEventV2.ToggleSource)
        assertEquals(MediaViewerSourceV2.Original, reduction.state.source)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun saveAsksForTheOriginalUrlEvenWhileTheThumbnailIsShown() {
        val thumbnails = MediaViewerReducerV2.reduce(state(), MediaViewerEventV2.ToggleSource).state
        val reduction = MediaViewerReducerV2.reduce(thumbnails, MediaViewerEventV2.Save)

        val effect = assertIs<MediaViewerEffectV2.SaveImage>(reduction.effects.single())
        assertEquals("https://h.test/uploads/first.png?token=abc", effect.url)
        assertEquals("first.png", effect.fileName)
        assertEquals(MediaViewerStatusV2.Working("正在保存图片…"), reduction.state.status)
    }

    @Test
    fun aSecondSaveWhileBusyDoesNotStartAnotherWrite() {
        val saving = MediaViewerReducerV2.reduce(state(), MediaViewerEventV2.Save).state
        val reduction = MediaViewerReducerV2.reduce(saving, MediaViewerEventV2.Save)
        assertTrue(reduction.effects.isEmpty())
        assertEquals(saving.status, reduction.state.status)
    }

    @Test
    fun saveAndCopyReportTheirOutcome() {
        val saved = MediaViewerReducerV2.reduce(
            MediaViewerReducerV2.reduce(state(), MediaViewerEventV2.Save).state,
            MediaViewerEventV2.SaveSucceeded("/home/u/Pictures/first.png"),
        ).state
        assertEquals(
            MediaViewerStatusV2.Message("已保存到 /home/u/Pictures/first.png", true),
            saved.status,
        )

        val failed = MediaViewerReducerV2.reduce(
            MediaViewerReducerV2.reduce(state(), MediaViewerEventV2.Save).state,
            MediaViewerEventV2.SaveFailed("已取消保存"),
        ).state
        assertEquals(MediaViewerStatusV2.Message("保存失败：已取消保存", false), failed.status)

        val copied = MediaViewerReducerV2.reduce(state(), MediaViewerEventV2.CopyImage)
        assertIs<MediaViewerEffectV2.CopyImage>(copied.effects.single())
        assertEquals(
            MediaViewerStatusV2.Message("已复制图片到剪贴板", true),
            MediaViewerReducerV2.reduce(copied.state, MediaViewerEventV2.CopySucceeded).state.status,
        )
        assertEquals(
            MediaViewerStatusV2.Message("复制失败：剪贴板被占用", false),
            MediaViewerReducerV2.reduce(copied.state, MediaViewerEventV2.CopyFailed("剪贴板被占用")).state.status,
        )
    }

    @Test
    fun clearingTheStatusReturnsToIdle() {
        val saved = MediaViewerReducerV2.reduce(state(), MediaViewerEventV2.SaveSucceeded("x.png")).state
        assertEquals(
            MediaViewerStatusV2.Idle,
            MediaViewerReducerV2.reduce(saved, MediaViewerEventV2.ClearStatus).state.status,
        )
    }

    @Test
    fun pageChangesAreClampedAndAnEmptyViewerIgnoresThem() {
        assertEquals(1, MediaViewerReducerV2.reduce(state(), MediaViewerEventV2.PageChanged(9)).state.page)
        assertEquals(0, MediaViewerReducerV2.reduce(state(), MediaViewerEventV2.PageChanged(-4)).state.page)

        val empty = MediaViewerReducerV2.reduce(
            MediaViewerUiStateV2(),
            MediaViewerEventV2.PageChanged(3),
        )
        assertEquals(0, empty.state.page)
        assertTrue(MediaViewerReducerV2.reduce(MediaViewerUiStateV2(), MediaViewerEventV2.Save).effects.isEmpty())
    }

    @Test
    fun emptyViewerHasNoSaveAction() {
        assertFalse(MediaViewerUiStateV2().canSave)
        assertTrue(state().canSave)
    }

    @Test
    fun saveNamesUseTheOriginalExtensionAndFallBackWhenTheUrlHasNone() {
        assertEquals(
            "first.png",
            MediaSaveNamingV2.fileNameFor(withThumbnails[0], pageIndex = 0),
        )
        assertEquals(
            "second.webp",
            MediaSaveNamingV2.fileNameFor(withThumbnails[1], pageIndex = 1),
        )
        assertEquals(
            "abc.jpg",
            MediaSaveNamingV2.fileNameFor(ThreadMediaItemV2(url = "https://h.test/uploads/short-url/abc"), pageIndex = 2),
        )
        assertEquals(
            "thread-media-1.jpg",
            MediaSaveNamingV2.fileNameFor(ThreadMediaItemV2(url = "https://h.test/uploads/"), pageIndex = 0),
        )
    }

    @Test
    fun unsafeUrlSegmentsBecomeAPlainStem() {
        assertEquals(
            "hello-world.png",
            MediaSaveNamingV2.fileNameFor(
                ThreadMediaItemV2(url = "https://h.test/uploads/hello world.png"),
                pageIndex = 0,
            ),
        )
        assertEquals(
            "clip.mp4",
            MediaSaveNamingV2.fileNameFor(ThreadMediaItemV2(url = "https://h.test/a/clip.mp4?token=1#t=2")),
        )
    }
}