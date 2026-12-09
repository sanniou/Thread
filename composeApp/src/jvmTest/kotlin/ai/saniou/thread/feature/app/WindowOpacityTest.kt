package ai.saniou.thread.feature.app

import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.settings.LocalWindowTranslucency
import ai.saniou.thread.feature.settings.WindowTranslucency
import ai.saniou.thread.feature.settings.windowOpacityAlpha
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
 * 外观 -> 窗口不透明度 reaches the real host through [WindowTranslucency]; when the
 * port refuses (the decorated-window case on several platforms) the content takes
 * the documented opaque fallback instead of leaving the slider inert.
 */
@OptIn(ExperimentalTestApi::class)
class WindowOpacityTest {

    private class FakePort(
        initiallySupported: Boolean,
        private val accept: Boolean,
    ) : WindowTranslucency {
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
            CompositionLocalProvider(LocalWindowTranslucency provides port) {
                TestTheme {
                    WindowOpacityHost(opacity = 0.8f) {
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
            CompositionLocalProvider(LocalWindowTranslucency provides port) {
                TestTheme {
                    WindowOpacityHost(opacity = 0.8f) {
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
            TestTheme {
                WindowOpacityHost(opacity = 0.8f) {
                    Box(Modifier.size(10.dp))
                }
            }
        }
        waitForIdle()

        onNodeWithTag("app-window-opacity-1.0").assertExists()
    }

    @Test
    fun theFallbackAlphaIsClampedToTheContract() {
        assertEquals(0.7f, windowOpacityAlpha(0.1f, nativeSupported = false))
        assertEquals(1f, windowOpacityAlpha(1f, nativeSupported = false))
        assertEquals(1f, windowOpacityAlpha(0.8f, nativeSupported = true))
        assertTrue(windowOpacityAlpha(0.85f, nativeSupported = false) == 0.85f)
    }
}
