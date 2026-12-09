package ai.saniou.thread.feature.article

import ai.saniou.coreui.components.theme.LocalReadingMeasure
import ai.saniou.coreui.components.theme.ReadingMeasure
import ai.saniou.thread.feature.TestTheme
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
class ArticlePageSmokeTest {

    private class Harness(initial: ArticleState) {
        var state by mutableStateOf(initial)
        val events = mutableListOf<ArticleEvent>()
        val onEvent: (ArticleEvent) -> Unit = { event ->
            events += event
            state = ArticleReducer.reduce(state, event).state
        }
    }

    @Composable
    private fun Host(harness: Harness, width: Dp, height: Dp) {
        TestTheme(width = width, height = height) {
            ArticlePage(
                state = harness.state,
                onEvent = harness.onEvent,
                onBack = {},
                onOpenRelated = {},
            )
        }
    }

    private fun shortArticle(imageUrl: String? = "https://example.test/hero.jpg"): Article =
        testArticle(
            blocks = listOf(
                ArticleBlock(
                    ArticleBlockKind.Paragraph,
                    "阅读应该慢下来，段落是作者和读者之间的节奏约定。",
                ),
            ),
            imageUrl = imageUrl,
        )

    private fun stateFor(article: Article): ArticleState =
        ArticleState(
            articleId = article.id,
            article = article,
            phase = ArticlePhase.Ready,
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
            TestTheme(width = 1280.dp, height = 800.dp) {
                CompositionLocalProvider(
                    LocalReadingMeasure provides ReadingMeasure.of(
                        maxWidthDp = 520,
                        lineHeightMultiplier = 2.2f,
                    ),
                ) {
                    ArticlePage(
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
            ArticleState(
                articleId = "a1",
                phase = ArticlePhase.Error,
                errorMessage = "offline",
            ),
        )
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithText("文章加载失败").assertExists()
        onNodeWithText("offline").assertExists()
        onNodeWithText("重试").performClick()
        waitForIdle()

        assertTrue(harness.events.contains(ArticleEvent.Retry))
        assertEquals(ArticlePhase.Loading, harness.state.phase)
    }

    @Test
    fun emptyArticleExplainsTheMissingBodyAndOpensTheOriginal() = runComposeUiTest {
        val empty = testArticle(
            title = "",
            excerpt = "",
            blocks = emptyList(),
            imageUrl = null,
        )
        val harness = Harness(
            ArticleState(
                articleId = empty.id,
                article = empty,
                phase = ArticlePhase.Empty,
            ),
        )
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithText("这篇文章没有正文").assertExists()
        onNodeWithText("打开原文").performClick()
        waitForIdle()

        assertTrue(harness.events.contains(ArticleEvent.OpenOriginal))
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
