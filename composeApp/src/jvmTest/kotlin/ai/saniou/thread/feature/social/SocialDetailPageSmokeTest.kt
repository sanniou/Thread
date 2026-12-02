package ai.saniou.thread.feature.social

import ai.saniou.coreui.theme.ThreadTheme
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.testAppDi
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import cafe.adriel.voyager.navigator.Navigator
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.compose.resources.stringResource
import org.kodein.di.bindProvider
import org.kodein.di.compose.withDI
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_retry
import thread.composeapp.generated.resources.s_acba1d0374
import thread.composeapp.generated.resources.s_d4efdb587a

/** Page-level smoke coverage for [SocialDetailPage] driven through the real DI graph. */
@OptIn(ExperimentalTestApi::class)
class SocialDetailPageSmokeTest {

    /**
     * Builds the real app graph and only replaces the repositories the page's use cases call.
     * [SocialDetailViewModel] itself must resolve from the production `appModule` factory.
     */
    private fun socialDi(
        repository: FakeSocialDetailRepository = FakeSocialDetailRepository(),
        graph: ContentGraphRepository = FakeContentGraphRepository(),
    ) = repository to testAppDi {
        bindProvider<SocialRepository>(overrides = true) { repository }
        bindProvider<ContentGraphRepository>(overrides = true) { graph }
    }

    @Test
    fun twoDifferentPostsGetIndependentViewModels() = runComposeUiTest {
        val repository = FakeSocialDetailRepository().apply {
            posts = mapOf(
                "post-1" to testSocialPost(id = "post-1", body = "first body"),
                "post-2" to testSocialPost(id = "post-2", body = "second body"),
            )
        }
        val (_, di) = socialDi(repository)
        setContent {
            ThreadTheme(darkTheme = false, reducedMotion = true) {
                withDI(di) {
                    Navigator(SocialDetailPage(TEST_SOCIAL_SOURCE_ID, "post-1")) {
                        Column {
                            SocialDetailPage(TEST_SOCIAL_SOURCE_ID, "post-1").Content()
                            SocialDetailPage(TEST_SOCIAL_SOURCE_ID, "post-2").Content()
                        }
                    }
                }
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            repository.getPostCalls.toSet() == setOf(
                TEST_SOCIAL_SOURCE_ID to "post-1",
                TEST_SOCIAL_SOURCE_ID to "post-2",
            )
        }

        // A shared ViewModel would only ever fetch the first post.
        assertEquals(2, repository.getPostCalls.size)
        onNodeWithText("first body").assertExists()
        onNodeWithText("second body").assertExists()
    }

    @Test
    fun rendersThePostHeaderBodyAndPermittedInteractions() = runComposeUiTest {
        val repository = FakeSocialDetailRepository().apply { post = testSocialPost() }
        val (_, di) = socialDi(repository)
        setContent {
            PageTestHost(
                di = di,
                page = SocialDetailPage(
                    sourceId = TEST_SOCIAL_SOURCE_ID,
                    postId = TEST_SOCIAL_POST_ID,
                ),
            )
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("hello world").fetchSemanticsNodes().isNotEmpty()
        }

        // The author name renders in the detail scaffold title and in the post header row.
        val authorNodes = onAllNodesWithText("Ada").fetchSemanticsNodes()
        kotlin.test.assertTrue(authorNodes.size >= 2, "expected title + header, got ${authorNodes.size}")
        onNodeWithText("@ada").assertIsDisplayed()
        onNodeWithText("hello world").assertIsDisplayed()
        onNodeWithContentDescription(SocialInteraction.LIKE.name).assertExists()
        onNodeWithContentDescription(SocialInteraction.REPLY.name).assertExists()
        assertEquals(
            listOf(TEST_SOCIAL_SOURCE_ID to TEST_SOCIAL_POST_ID),
            repository.getPostCalls,
        )
    }

    @Test
    fun tappingAnInteractionRoutesItThroughTheRepository() = runComposeUiTest {
        val repository = FakeSocialDetailRepository().apply { post = testSocialPost() }
        val (_, di) = socialDi(repository)
        setContent {
            PageTestHost(
                di = di,
                page = SocialDetailPage(
                    sourceId = TEST_SOCIAL_SOURCE_ID,
                    postId = TEST_SOCIAL_POST_ID,
                ),
            )
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("hello world").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithContentDescription(SocialInteraction.LIKE.name).performClick()
        waitUntil(timeoutMillis = 10_000) { repository.interactionCalls.isNotEmpty() }

        assertEquals(
            listOf(InteractionCall(TEST_SOCIAL_POST_ID, SocialInteraction.LIKE, true)),
            repository.interactionCalls,
        )
    }

    @Test
    fun aMissingPostRendersTheErrorSlotWithRetry() = runComposeUiTest {
        val (_, di) = socialDi()
        var errorTitle = ""
        var unavailableMessage = ""
        var retryLabel = ""
        setContent {
            PageTestHost(
                di = di,
                page = SocialDetailPage(
                    sourceId = TEST_SOCIAL_SOURCE_ID,
                    postId = TEST_SOCIAL_POST_ID,
                ),
            ) {
                errorTitle = stringResource(Res.string.s_d4efdb587a)
                unavailableMessage = stringResource(Res.string.s_acba1d0374)
                retryLabel = stringResource(Res.string.action_retry)
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText(errorTitle).fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithText(errorTitle).assertIsDisplayed()
        onNodeWithText(unavailableMessage).assertIsDisplayed()
        onNodeWithText(retryLabel).assertExists()
    }
}
