package ai.saniou.thread.v2.intake

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import ai.saniou.thread.v2.V2TestTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The clipboard read itself: the switch must really gate access, and a link in
 * the clipboard must produce exactly one offer.
 *
 * The reader is injected, so no real system clipboard is touched — but it is the
 * same suspend lambda the desktop host fills with `LocalClipboardManager`.
 */
@OptIn(ExperimentalTestApi::class)
class ClipboardIntakeEffectV2Test {

    @Test
    fun aDisabledIntakeNeverReadsTheClipboard() = runComposeUiTest {
        var reads = 0
        setContent {
            V2TestTheme {
                ClipboardIntakeEffectV2(
                    enabled = false,
                    onLink = {},
                    read = {
                        reads += 1
                        "https://linux.do/t/topic/1"
                    },
                )
            }
        }
        waitForIdle()

        assertEquals(0, reads, "a host with intake off must not touch the clipboard")
    }

    @Test
    fun anEnabledIntakeOffersTheLinkFoundOnTheClipboard() = runComposeUiTest {
        val offered = mutableListOf<String>()
        setContent {
            V2TestTheme {
                ClipboardIntakeEffectV2(
                    enabled = true,
                    onLink = { offered += it },
                    read = { "看看这个 https://linux.do/t/topic/1 挺有意思" },
                )
            }
        }
        waitForIdle()

        assertEquals(listOf("https://linux.do/t/topic/1"), offered)
    }

    @Test
    fun clipboardTextWithoutALinkOffersNothing() = runComposeUiTest {
        val offered = mutableListOf<String>()
        setContent {
            V2TestTheme {
                ClipboardIntakeEffectV2(
                    enabled = true,
                    onLink = { offered += it },
                    read = { "一段没有链接的文字" },
                )
            }
        }
        waitForIdle()

        assertTrue(offered.isEmpty())
    }

    @Test
    fun anUnreadableClipboardIsASkippedOfferNotACrash() = runComposeUiTest {
        val offered = mutableListOf<String>()
        setContent {
            V2TestTheme {
                ClipboardIntakeEffectV2(
                    enabled = true,
                    onLink = { offered += it },
                    read = { error("clipboard locked") },
                )
            }
        }
        waitForIdle()

        assertTrue(offered.isEmpty())
    }

    @Test
    fun turningIntakeOffStopsFurtherReads() = runComposeUiTest {
        var reads = 0
        var enabled by mutableStateOf(true)
        setContent {
            V2TestTheme {
                ClipboardIntakeEffectV2(
                    enabled = enabled,
                    onLink = {},
                    read = {
                        reads += 1
                        null
                    },
                )
            }
        }
        waitForIdle()
        val afterFirstRead = reads
        assertTrue(afterFirstRead >= 1)

        runOnUiThread { enabled = false }
        waitForIdle()
        val afterDisable = reads

        // Give the focus poll a chance to run again; it must not, because disabled.
        Thread.sleep(600)
        waitForIdle()

        assertEquals(afterDisable, reads, "disabling must stop the clipboard poll")
    }
}
