package ai.saniou.thread.v2.browser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowserAddressV2Test {

    @Test
    fun anHttpUrlIsKeptAsTyped() {
        assertEquals("https://forum.example/t/1", normalizeBrowserAddressV2("https://forum.example/t/1"))
        assertEquals("http://forum.example/t/1", normalizeBrowserAddressV2("http://forum.example/t/1"))
    }

    @Test
    fun aBareHostIsUpgradedToHttps() {
        assertEquals("https://forum.example", normalizeBrowserAddressV2("forum.example"))
        assertEquals("https://forum.example/t/1", normalizeBrowserAddressV2("  forum.example/t/1  "))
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
            assertNull(normalizeBrowserAddressV2(address), "$address must be refused")
        }
    }

    @Test
    fun anEmptyAddressIsRefused() {
        assertNull(normalizeBrowserAddressV2("   "))
    }
}

class BrowserReducerV2Test {

    private val state = BrowserStateV2(url = "https://forum.example/t/1")

    @Test
    fun theDraftFollowsTheUrlUntilTheUserStartsEditing() {
        assertEquals("https://forum.example/t/1", state.draft)
        assertFalse(state.editing)

        val editing = BrowserReducerV2.reduce(state, BrowserEventV2.EditAddress("forum.example"))
        assertTrue(editing.editing)
        assertEquals("forum.example", editing.draft)
        // Editing never navigates on its own.
        assertEquals("https://forum.example/t/1", editing.url)
    }

    @Test
    fun submittingAValidAddressNavigatesAndLeavesEditMode() {
        val editing = BrowserReducerV2.reduce(state, BrowserEventV2.EditAddress("other.example/t/2"))
        val submitted = BrowserReducerV2.reduce(editing, BrowserEventV2.SubmitAddress)
        assertEquals("https://other.example/t/2", submitted.url)
        assertEquals(submitted.url, submitted.draft)
        assertFalse(submitted.editing)
    }

    @Test
    fun submittingARefusedAddressDoesNotNavigate() {
        val editing = BrowserReducerV2.reduce(state, BrowserEventV2.EditAddress("javascript:alert(1)"))
        val submitted = BrowserReducerV2.reduce(editing, BrowserEventV2.SubmitAddress)
        assertEquals("https://forum.example/t/1", submitted.url)
    }

    @Test
    fun cancellingRestoresTheDraftToTheCurrentUrl() {
        val editing = BrowserReducerV2.reduce(state, BrowserEventV2.EditAddress("nonsense"))
        val cancelled = BrowserReducerV2.reduce(editing, BrowserEventV2.CancelEditing)
        assertEquals("https://forum.example/t/1", cancelled.draft)
        assertFalse(cancelled.editing)
    }

    @Test
    fun aFailedLoadIsRecordedButTheUrlIsKept() {
        val failed = BrowserReducerV2.reduce(
            state,
            BrowserEventV2.LoadFailed("https://forum.example/t/1"),
        )
        assertTrue(failed.failed)
        assertEquals("https://forum.example/t/1", failed.url)
    }

    @Test
    fun aBrowserStateCannotBeConstructedFromANonHttpUrl() {
        assertFailsWith<IllegalArgumentException> { BrowserStateV2(url = "javascript:alert(1)") }
    }
}
