package ai.saniou.coreui.v2.primitives

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Reader-level image display policy: which bytes an inline surface asks for.
 *
 * These are the decisions that used to be absent (the list always drew the thumbnail
 * except when it drew the original twice), so they are pinned without a UI.
 */
class ThreadImageDisplayV2Test {

    private val withThumb = ThreadMediaItemV2(
        url = "https://h.test/full/a.jpg",
        thumbnailUrl = "https://h.test/thumb/a.jpg",
    )

    private val withoutThumb = ThreadMediaItemV2(url = "https://h.test/full/b.jpg")

    private val sameUrlTwice = ThreadMediaItemV2(
        url = "https://h.test/full/c.jpg",
        thumbnailUrl = "https://h.test/full/c.jpg",
    )

    @Test
    fun smartPrefersTheThumbnailButNeverTheSameUrlTwice() {
        val display = ThreadImageDisplayV2(loadPolicy = ThreadImageLoadPolicyV2.Smart)
        assertEquals("https://h.test/thumb/a.jpg", display.listUrlFor(withThumb))
        assertEquals("https://h.test/full/b.jpg", display.listUrlFor(withoutThumb))
        // A source that repeats the original in the thumbnail field must not double
        // the request: the item is treated as having no thumbnail at all.
        assertEquals("https://h.test/full/c.jpg", display.listUrlFor(sameUrlTwice))
    }

    @Test
    fun originalModeAsksTheListForTheFullImage() {
        val display = ThreadImageDisplayV2(loadPolicy = ThreadImageLoadPolicyV2.Original)
        assertEquals("https://h.test/full/a.jpg", display.listUrlFor(withThumb))
        assertEquals("https://h.test/full/b.jpg", display.listUrlFor(withoutThumb))
        assertTrue(display.rawOriginal)
    }

    @Test
    fun neverIssuesNoRequestAtAll() {
        val display = ThreadImageDisplayV2(loadPolicy = ThreadImageLoadPolicyV2.Never)
        assertNull(display.listUrlFor(withThumb))
        assertNull(display.listUrlFor(withoutThumb))
        // 原图模式 is the Original arm, not a second switch.
        assertFalse(display.rawOriginal)
    }

    @Test
    fun aBlankUrlIsNeverRequested() {
        val blank = ThreadMediaItemV2(url = "")
        ThreadImageLoadPolicyV2.entries.forEach { policy ->
            assertNull(
                ThreadImageDisplayV2(loadPolicy = policy).listUrlFor(blank),
                "policy $policy must not request a blank url",
            )
        }
    }

    @Test
    fun theNightMaskOnlyAppliesToADarkPaletteAndOnlyWhenEnabled() {
        val on = ThreadImageDisplayV2(nightDim = true)
        val off = ThreadImageDisplayV2(nightDim = false)
        assertTrue(on.dimsAt(isDark = true))
        assertFalse(on.dimsAt(isDark = false))
        assertFalse(off.dimsAt(isDark = true))
    }

    @Test
    fun theDefaultIsStreamFriendlyAndDimsInTheDark() {
        val display = ThreadImageDisplayV2.Default
        assertEquals(ThreadImageLoadPolicyV2.Smart, display.loadPolicy)
        assertTrue(display.nightDim)
        assertFalse(display.rawOriginal)
    }
}
