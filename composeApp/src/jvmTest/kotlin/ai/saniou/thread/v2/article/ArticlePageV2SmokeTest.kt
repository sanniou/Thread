package ai.saniou.thread.v2.article

import ai.saniou.coreui.v2.theme.LocalReadingMeasureV2
import ai.saniou.coreui.v2.theme.ReadingMeasureV2
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ArticlePageV2SmokeTest {

    private class Harness(initial: ArticleStateV2) {
        var state by mutableStateOf(initial)
        val events = mutableListOf<ArticleEventV2>()
        val onEvent: (ArticleEventV2) -> Unit = { event ->
            events += event
            state = ArticleReducerV2.reduce(state, event).state
        }
    }

    @Composable
    private fun Host(harness: Harness, width: Dp, height: Dp) {
        V2TestTheme(width = width, height = height) {
            ArticlePageV2(
                state = harness.state,
                onEvent = harness.onEvent,
                onBack = {},
                onOpenRelated = {},
            )
        }
    }

    private fun shortArticle(imageUrl: String? = "https://example.test/hero.jpg"): ArticleV2 =
        testArticleV2(
            blocks = listOf(
                ArticleBlockV2(
                    ArticleBlockKindV2.Paragraph,
                    "阅读应该慢下来，段落是作者和读者之间的节奏约定。",
                ),
            ),
            imageUrl = imageUrl,
        )

    private fun stateFor(article: ArticleV2): ArticleStateV2 =
        ArticleStateV2(
            articleId = article.id,
            article = article,
            phase = ArticlePhaseV2.Ready,
            read = true,
            readReported = true,
            related = listOf(testArticleSummary("a2"), testArticleSummary("a3")),
        )

    @Test
    fun rendersTheReadingColumnOnDesktop() = runComposeUiTest {
        val harness = Harness(stateFor(shortArticle()))
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithTag(ARTICLE_PAGE_TAG).assertExists()
        onNodeWithText("Slow reading in a fast feed").assertIsDisplayed()
        onNodeWithText("阅读应该慢下来，段落是作者和读者之间的节奏约定。").assertIsDisplayed()
        onNodeWithText("Ada").assertExists()
        onNodeWithText("约 4 分钟阅读").assertExists()
        onNodeWithTag(ARTICLE_HERO_TAG).assertExists()
        onNodeWithText("收藏").assertIsDisplayed()
        onNodeWithText("打开原文").assertIsDisplayed()
        onNodeWithText("标记未读").assertIsDisplayed()
        onNodeWithText("相关阅读").assertExists()
        onNodeWithText("相关文章 a2").assertExists()
    }

    @Test
    fun rendersTheReadingColumnOnPhone() = runComposeUiTest {
        val harness = Harness(stateFor(shortArticle()))
        setContent { Host(harness, 390.dp, 844.dp) }
        waitForIdle()

        onNodeWithTag(ARTICLE_PAGE_TAG).assertExists()
        onNodeWithText("Slow reading in a fast feed").assertIsDisplayed()
        onNodeWithText("收藏").assertExists()
        onNodeWithText("相关阅读").assertExists()
    }

    @Test
    fun persistedReadingMeasureSetsTheParagraphMeasureAndLineHeight() = runComposeUiTest {
        val harness = Harness(stateFor(shortArticle(imageUrl = null)))
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                CompositionLocalProvider(
                    LocalReadingMeasureV2 provides ReadingMeasureV2.of(
                        maxWidthDp = 520,
                        lineHeightMultiplier = 2.2f,
                    ),
                ) {
                    ArticlePageV2(
                        state = harness.state,
                        onEvent = harness.onEvent,
                        onBack = {},
                        onOpenRelated = {},
                    )
                }
            }
        }
        waitForIdle()

        val paragraph = onNodeWithText("阅读应该慢下来，段落是作者和读者之间的节奏约定。")
            .fetchSemanticsNode()
        // 520dp measure minus the 24dp wide gutter on each side.
        assertTrue(
            paragraph.size.width <= 472,
            "paragraph ignored the 520dp measure: width ${paragraph.size.width}",
        )

        val layouts = mutableListOf<TextLayoutResult>()
        paragraph.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val lineHeight = layouts.first().multiParagraph.getLineHeight(0)
        // 28sp base line height at 2.2 vs the 1.65 baseline is ~37px.
        assertTrue(
            lineHeight >= 36f,
            "paragraph ignored the 2.2 line height: rendered $lineHeight",
        )
    }

    @Test
    fun theHeroBoxOnlyExistsWhenTheArticleHasAnImage() = runComposeUiTest {
        val harness = Harness(stateFor(shortArticle(imageUrl = null)))
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithTag(ARTICLE_HERO_TAG).assertDoesNotExist()
    }

    @Test
    fun bookmarkTogglesOptimisticallyOnClick() = runComposeUiTest {
        val harness = Harness(stateFor(shortArticle()))
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithText("收藏").performClick()
        waitForIdle()

        assertTrue(harness.state.bookmarked)
        onNodeWithText("已收藏").assertExists()
    }

    @Test
    fun errorStateRetriesAndStaysOnThePage() = runComposeUiTest {
        val harness = Harness(
            ArticleStateV2(
                articleId = "a1",
                phase = ArticlePhaseV2.Error,
                errorMessage = "offline",
            ),
        )
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithText("文章加载失败").assertExists()
        onNodeWithText("offline").assertExists()
        onNodeWithText("重试").performClick()
        waitForIdle()

        assertTrue(harness.events.contains(ArticleEventV2.Retry))
        assertEquals(ArticlePhaseV2.Loading, harness.state.phase)
    }

    @Test
    fun emptyArticleExplainsTheMissingBodyAndOpensTheOriginal() = runComposeUiTest {
        val empty = testArticleV2(
            title = "",
            excerpt = "",
            blocks = emptyList(),
            imageUrl = null,
        )
        val harness = Harness(
            ArticleStateV2(
                articleId = empty.id,
                article = empty,
                phase = ArticlePhaseV2.Empty,
            ),
        )
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithText("这篇文章没有正文").assertExists()
        onNodeWithText("打开原文").performClick()
        waitForIdle()

        assertTrue(harness.events.contains(ArticleEventV2.OpenOriginal))
    }

    @Test
    fun markUnreadIsDisabledWhenTheArticleIsAlreadyUnread() = runComposeUiTest {
        val article = shortArticle()
        val harness = Harness(stateFor(article).copy(read = false))
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithText("标记未读").performClick()
        waitForIdle()

        assertEquals(emptyList(), harness.events)
    }
}
