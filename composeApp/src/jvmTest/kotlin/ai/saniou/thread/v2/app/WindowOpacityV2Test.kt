package ai.saniou.thread.v2.app

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.settings.LocalWindowTranslucencyV2
import ai.saniou.thread.v2.settings.WindowTranslucencyV2
import ai.saniou.thread.v2.settings.windowOpacityAlphaV2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 外观 -> 窗口不透明度 reaches the real host through [WindowTranslucencyV2]; when the
 * port refuses (the decorated-window case on several platforms) the content takes
 * the documented opaque fallback instead of leaving the slider inert.
 */
@OptIn(ExperimentalTestApi::class)
class WindowOpacityV2Test {

    private class FakePort(
        initiallySupported: Boolean,
        private val accept: Boolean,
    ) : WindowTranslucencyV2 {
        override var supported: Boolean by mutableStateOf(initiallySupported)
            private set
        var applied: Float? = null
            private set

        override fun apply(opacity: Float): Boolean {
            applied = opacity
            supported = accept
            return accept
        }
    }

    @Test
    fun thePortReceivesTheStoredOpacity() = runComposeUiTest {
        val port = FakePort(initiallySupported = true, accept = true)
        setContent {
            CompositionLocalProvider(LocalWindowTranslucencyV2 provides port) {
                V2TestTheme {
                    WindowOpacityHostV2(opacity = 0.8f) {
                        Box(Modifier.size(10.dp))
                    }
                }
            }
        }
        waitForIdle()

        assertEquals(0.8f, port.applied)
        // Native translucency owns the compositing; the content stays fully opaque.
        onNodeWithTag("app-window-opacity-1.0").assertExists()
    }

    @Test
    fun aRefusingWindowFallsBackToTheContentOpacity() = runComposeUiTest {
        val port = FakePort(initiallySupported = true, accept = false)
        setContent {
            CompositionLocalProvider(LocalWindowTranslucencyV2 provides port) {
                V2TestTheme {
                    WindowOpacityHostV2(opacity = 0.8f) {
                        Box(Modifier.size(10.dp))
                    }
                }
            }
        }
        waitForIdle()

        assertFalse(port.supported)
        onNodeWithTag("app-window-opacity-0.8").assertExists()
    }

    @Test
    fun aHostWithoutAPortPaintsOpaque() = runComposeUiTest {
        setContent {
            V2TestTheme {
                WindowOpacityHostV2(opacity = 0.8f) {
                    Box(Modifier.size(10.dp))
                }
            }
        }
        waitForIdle()

        onNodeWithTag("app-window-opacity-1.0").assertExists()
    }

    @Test
    fun theFallbackAlphaIsClampedToTheContract() {
        assertEquals(0.7f, windowOpacityAlphaV2(0.1f, nativeSupported = false))
        assertEquals(1f, windowOpacityAlphaV2(1f, nativeSupported = false))
        assertEquals(1f, windowOpacityAlphaV2(0.8f, nativeSupported = true))
        assertTrue(windowOpacityAlphaV2(0.85f, nativeSupported = false) == 0.85f)
    }
}
