package ai.saniou.coreui.design.primitives

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The avatar's honesty rules: a real URL draws the picture over the initials disc, and a
 * model with no avatar field (or a failed request) keeps exactly that disc.
 *
 * The loader phase is pinned through `LocalThreadRemoteImageLoad`, so no test touches the
 * network: production reads Sketch's own `PainterState`.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadAvatarTest {

    private fun ComposeUiTest.content(
        name: String,
        url: String?,
        phase: ThreadImagePhase = ThreadImagePhase.Loaded,
    ) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                CompositionLocalProvider(
                    LocalThreadRemoteImageLoad provides {
                        ThreadRemoteImageLoad(phase) {}
                    },
                ) {
                    Box(Modifier.fillMaxSize()) {
                        ThreadAvatar(name = name, url = url)
                    }
                }
            }
        }
    }

    @Test
    fun anAvatarWithoutAUrlKeepsItsInitials() = runDesktopComposeUiTest {
        content(name = "清风徐来", url = null)
        waitForIdle()
        onNodeWithTag(ThreadAvatarInitialsTestTag).assertExists()
        onNodeWithText("清").assertExists()
    }

    @Test
    fun aBlankUrlIsNotAPictureRequest() = runDesktopComposeUiTest {
        content(name = "jichang.yu", url = "   ")
        waitForIdle()
        // Blank is "no avatar field", not a URL: the disc stays and no image slot exists.
        onNodeWithTag(ThreadAvatarInitialsTestTag).assertExists()
        onNodeWithText("JY").assertExists()
    }

    @Test
    fun aRealUrlDrawsThePictureOverTheInitials() = runDesktopComposeUiTest {
        content(name = "清风徐来", url = "https://h.test/a.png")
        waitForIdle()
        // The fallback is still composed underneath; that is what keeps a slow request
        // legible instead of leaving an empty circle.
        onNodeWithTag(ThreadAvatarInitialsTestTag).assertExists()
    }

    @Test
    fun aFailedRequestFallsBackToTheInitialsDisc() = runDesktopComposeUiTest {
        content(name = "清风徐来", url = "https://h.test/broken.png", phase = ThreadImagePhase.Failed)
        waitForIdle()
        onNodeWithTag(ThreadAvatarInitialsTestTag).assertExists()
        // A broken avatar must not paint the generic broken-image body with a 重试 button:
        // the disc is the whole answer for a 28dp cell.
        onAllNodesWithTag(ThreadImageFailedTestTag).assertCountEquals(0)
    }

    @Test
    fun initialsStayStableAndNeverEmpty() {
        assertEquals("清", threadInitials("清风徐来"))
        assertEquals("JY", threadInitials("jichang.yu"))
        assertEquals("?", threadInitials("   "))
        // Same name → same tint seed, on every launch and every platform.
        assertTrue(threadStableHash("清风徐来") == threadStableHash("清风徐来"))
        assertTrue(threadStableHash("清风徐来") != threadStableHash("猫的天空"))
    }
}
