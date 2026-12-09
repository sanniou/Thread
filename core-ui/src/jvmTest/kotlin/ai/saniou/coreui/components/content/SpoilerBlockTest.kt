package ai.saniou.coreui.components.content

import ai.saniou.coreui.components.ThreadTestTheme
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
class SpoilerBlockTest {

    @Test
    fun aSpoilerRendersCollapsedAndExpandsOnTap() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadRichBody(source = SPOILER_HTML)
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
        val plain = BodyMarkup.toPlainText(SPOILER_HTML)

        assertTrue(plain.contains("[剧透] 剧透标题"), plain)
        assertFalse(plain.contains(SECRET), "the hidden body must not leak into a preview: $plain")
    }

    @Test
    fun theSingleTextRunParseAlsoDropsTheHiddenBody() {
        val text = BodyMarkup.parse(SPOILER_HTML).text

        assertTrue(text.contains("剧透标题"), text)
        assertFalse(text.contains(SECRET), "parse() must not expose a collapsed body: $text")
    }

    @Test
    fun surroundingParagraphsSurviveTheSpoilerSplit() {
        val html = "<p>before</p><details><summary>more</summary><p>$SECRET</p></details><p>after</p>"

        val segments = splitBodySegments(html)

        assertEquals(3, segments.size, segments.toString())
        assertTrue((segments[0] as BodySegment.Text).text.contains("before"))
        assertTrue(segments[1] is BodySegment.Spoiler)
        assertTrue((segments[2] as BodySegment.Text).text.contains("after"))
        val plain = BodyMarkup.toPlainText(html)
        assertTrue(plain.contains("before"), plain)
        assertTrue(plain.contains("after"), plain)
        assertFalse(plain.contains(SECRET), plain)
    }

    @Test
    fun aDetailsBlockWithoutSummaryIsStillCollapsible() {
        val html = "<details><p>$SECRET</p></details>"

        val segments = splitBodySegments(html)

        assertTrue(segments.single() is BodySegment.UntitledSpoiler, segments.toString())
        val plain = BodyMarkup.toPlainText(html)
        assertTrue(plain.contains(SPOILER_FALLBACK_SUMMARY), plain)
        assertFalse(plain.contains(SECRET), plain)
    }

    private companion object {
        const val SECRET = "隐藏的剧透正文"
        const val SPOILER_HTML = "<p>开头</p>" +
            "<details><summary>剧透标题</summary><p>$SECRET</p></details>"
    }
}
