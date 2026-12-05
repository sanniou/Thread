package ai.saniou.coreui.v2.content

import ai.saniou.coreui.v2.ThreadV2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A Discourse spoiler (`<details><summary>…</summary>…</details>`) is a collapsed block:
 * the summary is always visible, the body only after the reader expands it, and the
 * plain-text projection (search previews, quotes) must never leak the hidden body.
 */
@OptIn(ExperimentalTestApi::class)
class SpoilerBlockV2Test {

    @Test
    fun aSpoilerRendersCollapsedAndExpandsOnTap() = runComposeUiTest {
        setContent {
            ThreadV2TestTheme {
                ThreadRichBodyV2(source = SPOILER_HTML)
            }
        }

        // Summary visible, body hidden.
        onNodeWithText("剧透标题").assertExists()
        onNodeWithText(SECRET).assertDoesNotExist()
        onNodeWithContentDescription(SPOILER_EXPAND_LABEL).assertExists()

        onNodeWithContentDescription(SPOILER_EXPAND_LABEL).performClick()

        onNodeWithText(SECRET).assertExists()
        onNodeWithContentDescription(SPOILER_COLLAPSE_LABEL).assertExists()
        // Collapsing hides it again.
        onNodeWithContentDescription(SPOILER_COLLAPSE_LABEL).performClick()
        onNodeWithText(SECRET).assertDoesNotExist()
    }

    @Test
    fun thePlainTextProjectionKeepsTheSummaryAndDropsTheBody() {
        val plain = BodyMarkupV2.toPlainText(SPOILER_HTML)

        assertTrue(plain.contains("[剧透] 剧透标题"), plain)
        assertFalse(plain.contains(SECRET), "the hidden body must not leak into a preview: $plain")
    }

    @Test
    fun theSingleTextRunParseAlsoDropsTheHiddenBody() {
        val text = BodyMarkupV2.parse(SPOILER_HTML).text

        assertTrue(text.contains("剧透标题"), text)
        assertFalse(text.contains(SECRET), "parse() must not expose a collapsed body: $text")
    }

    @Test
    fun surroundingParagraphsSurviveTheSpoilerSplit() {
        val html = "<p>before</p><details><summary>more</summary><p>$SECRET</p></details><p>after</p>"

        val segments = splitBodySegmentsV2(html)

        assertEquals(3, segments.size, segments.toString())
        assertTrue((segments[0] as BodySegmentV2.Text).text.contains("before"))
        assertTrue(segments[1] is BodySegmentV2.Spoiler)
        assertTrue((segments[2] as BodySegmentV2.Text).text.contains("after"))
        val plain = BodyMarkupV2.toPlainText(html)
        assertTrue(plain.contains("before"), plain)
        assertTrue(plain.contains("after"), plain)
        assertFalse(plain.contains(SECRET), plain)
    }

    @Test
    fun aDetailsBlockWithoutSummaryIsStillCollapsible() {
        val html = "<details><p>$SECRET</p></details>"

        val segments = splitBodySegmentsV2(html)

        assertTrue(segments.single() is BodySegmentV2.UntitledSpoiler, segments.toString())
        val plain = BodyMarkupV2.toPlainText(html)
        assertTrue(plain.contains(SPOILER_FALLBACK_SUMMARY), plain)
        assertFalse(plain.contains(SECRET), plain)
    }

    private companion object {
        const val SECRET = "隐藏的剧透正文"
        const val SPOILER_HTML = "<p>开头</p>" +
            "<details><summary>剧透标题</summary><p>$SECRET</p></details>"
    }
}
