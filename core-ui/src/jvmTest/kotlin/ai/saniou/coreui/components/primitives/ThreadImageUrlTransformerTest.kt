package ai.saniou.coreui.components.primitives

import ai.saniou.coreui.components.ThreadTestTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The image-CDN seam: with no transformer provided (previews, tests, CDN off) the
 * loader must hand Sketch the original URL unchanged; with one provided it must be the
 * single expression Sketch sees.
 */
class ThreadImageUrlTransformerTest {

    @Test
    fun theDefaultTransformationIsIdentity() = runComposeUiTest {
        var resolved: String? = null
        setContent {
            ThreadTestTheme {
                resolved = resolveThreadImageUrl("https://i.imgur.com/a.jpg")
            }
        }
        waitForIdle()

        assertEquals("https://i.imgur.com/a.jpg", resolved)
    }

    @Test
    fun aProvidedTransformerIsAppliedToTheLoaderUrl() = runComposeUiTest {
        var resolved: String? = null
        setContent {
            ThreadTestTheme {
                CompositionLocalProvider(
                    LocalThreadImageUrlTransformer provides { url -> "cdn/$url" },
                ) {
                    resolved = resolveThreadImageUrl("https://i.imgur.com/a.jpg")
                }
            }
        }
        waitForIdle()

        assertEquals("cdn/https://i.imgur.com/a.jpg", resolved)
    }
}
