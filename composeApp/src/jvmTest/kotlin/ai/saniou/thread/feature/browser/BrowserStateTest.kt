package ai.saniou.thread.feature.browser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowserAddressTest {

    @Test
    fun anHttpUrlIsKeptAsTyped() {
        assertEquals("https://forum.example/t/1", normalizeBrowserAddress("https://forum.example/t/1"))
        assertEquals("http://forum.example/t/1", normalizeBrowserAddress("http://forum.example/t/1"))
    }

    @Test
    fun aBareHostIsUpgradedToHttps() {
        assertEquals("https://forum.example", normalizeBrowserAddress("forum.example"))
        assertEquals("https://forum.example/t/1", normalizeBrowserAddress("  forum.example/t/1  "))
    }

    @Test
    fun aNonHttpSchemeIsRefusedSoTheAddressBarCannotExecuteAnything() {
        listOf(
            "javascript:alert(1)",
            "file:///etc/passwd",
            "thread://thread/1",
            "data:text/html,<script>",
            "about:blank",
        ).forEach { address ->
            assertNull(normalizeBrowserAddress(address), "$address must be refused")
        }
    }

    @Test
    fun anEmptyAddressIsRefused() {
        assertNull(normalizeBrowserAddress("   "))
    }
}

class BrowserReducerTest {

    private val state = BrowserState(url = "https://forum.example/t/1")

    @Test
    fun theDraftFollowsTheUrlUntilTheUserStartsEditing() {
        assertEquals("https://forum.example/t/1", state.draft)
        assertFalse(state.editing)

        val editing = BrowserReducer.reduce(state, BrowserEvent.EditAddress("forum.example"))
        assertTrue(editing.editing)
        assertEquals("forum.example", editing.draft)
        // Editing never navigates on its own.
        assertEquals("https://forum.example/t/1", editing.url)
    }

    @Test
    fun submittingAValidAddressNavigatesAndLeavesEditMode() {
        val editing = BrowserReducer.reduce(state, BrowserEvent.EditAddress("other.example/t/2"))
        val submitted = BrowserReducer.reduce(editing, BrowserEvent.SubmitAddress)
        assertEquals("https://other.example/t/2", submitted.url)
        assertEquals(submitted.url, submitted.draft)
        assertFalse(submitted.editing)
    }

    @Test
    fun submittingARefusedAddressDoesNotNavigate() {
        val editing = BrowserReducer.reduce(state, BrowserEvent.EditAddress("javascript:alert(1)"))
        val submitted = BrowserReducer.reduce(editing, BrowserEvent.SubmitAddress)
        assertEquals("https://forum.example/t/1", submitted.url)
    }

    @Test
    fun cancellingRestoresTheDraftToTheCurrentUrl() {
        val editing = BrowserReducer.reduce(state, BrowserEvent.EditAddress("nonsense"))
        val cancelled = BrowserReducer.reduce(editing, BrowserEvent.CancelEditing)
        assertEquals("https://forum.example/t/1", cancelled.draft)
        assertFalse(cancelled.editing)
    }

    @Test
    fun aFailedLoadIsRecordedButTheUrlIsKept() {
        val failed = BrowserReducer.reduce(
            state,
            BrowserEvent.LoadFailed("https://forum.example/t/1"),
        )
        assertTrue(failed.failed)
        assertEquals("https://forum.example/t/1", failed.url)
    }

    @Test
    fun aBrowserStateCannotBeConstructedFromANonHttpUrl() {
        assertFailsWith<IllegalArgumentException> { BrowserState(url = "javascript:alert(1)") }
    }
}
