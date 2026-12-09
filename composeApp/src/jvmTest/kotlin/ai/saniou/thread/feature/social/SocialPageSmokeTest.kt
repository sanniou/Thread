package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.feature.SocialPostScreen
import ai.saniou.thread.feature.SocialScreen
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.wiring.DomainSocialDependencies
import ai.saniou.thread.feature.wiring.FakeSocialRepository
import ai.saniou.thread.feature.wiring.post
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The social surface driven end to end by a real page + store + adapter over a
 * fake `SocialRepository`: rows come from the repository read, interactions and
 * syncs reach the repository, and navigation is handed to the host.
 */
@OptIn(ExperimentalTestApi::class)
class SocialPageSmokeTest {

    private val now = 1_700_100_000_000L
    private val mastodon = SocialSourceDescriptor(
        "mastodon",
        "Mastodon 实例",
        "https://social.example",
    )
    private val another = SocialSourceDescriptor("another", "另一个实例", "https://another.example")
    private val body = "这是一条真实动态"

    private fun repository(
        posts: List<ai.saniou.thread.domain.model.social.SocialPost> = listOf(post("a", body = "<p>$body</p>")),
    ): FakeSocialRepository = FakeSocialRepository(
        sources = listOf(mastodon, another),
        posts = posts,
    )

    @Composable
    private fun Host(
        repository: FakeSocialRepository,
        width: Dp = 1280.dp,
        height: Dp = 800.dp,
        opened: MutableList<String> = mutableListOf(),
        external: MutableList<String> = mutableListOf(),
    ) {
        val remembered = remember(repository) { repository }
        val dependencies = remember(remembered) {
            DomainSocialDependencies(
                socialRepository = remembered,
                onOpenItem = { opened += it.id },
                onOpenExternal = { external += it },
                nowMs = { now },
            )
        }
        TestTheme(width = width, height = height) {
            SocialScreen(dependencies = dependencies)
        }
    }

    @Test
    fun rendersRowsFromTheRealRepository() = runComposeUiTest {
        val repo = repository()
        setContent { Host(repo) }
        waitForIdle()

        onNodeWithTag(SOCIAL_PAGE_TAG).assertExists()
        onNodeWithText("社交").assertExists()
        onAllNodesWithText(body)[0].assertExists()
        onAllNodesWithText("岛民甲")[0].assertExists()
        // The adapter read the whole scope (null source filter) from Start.
        val query = repo.pageRequests.single()
        assertEquals(null, query.first)
        assertEquals(PageAnchor.Start, query.third.anchor)
        assertEquals(SocialPageSize, query.third.limit)
    }

    @Test
    fun likeReachesTheRepositoryAndFlipsTheButtonState() = runComposeUiTest {
        val repo = repository().apply {
            interactionResult = post(
                "a",
                body = "<p>$body</p>",
                counts = mapOf(SocialInteraction.LIKE to 4),
                active = setOf(SocialInteraction.LIKE),
            )
        }
        setContent { Host(repo) }
        waitForIdle()

        onAllNodesWithText(body)[0].assertExists()
        onNodeWithContentDescription("赞，3 次").performClick()
        waitForIdle()

        assertEquals(
            listOf(Triple("mastodon", "a", SocialInteraction.LIKE to true)),
            repo.interactions,
        )
        onNodeWithContentDescription("取消赞，4 次").assertExists()
    }

    @Test
    fun refreshAsksTheConnectorForANewerPage() = runComposeUiTest {
        val repo = repository()
        setContent { Host(repo) }
        waitForIdle()

        onNodeWithContentDescription("刷新社交动态").performClick()
        waitForIdle()

        assertEquals(
            listOf(null as Set<String>? to ai.saniou.thread.domain.model.social.CursorDirection.NEWER),
            repo.refreshCalls,
        )
    }

    @Test
    fun aRowOpensTheHostRouteForThatPost() = runComposeUiTest {
        val repo = repository()
        val opened = mutableListOf<String>()
        setContent { Host(repo, opened = opened) }
        waitForIdle()

        onAllNodesWithText(body)[0].performClick()
        waitForIdle()

        assertEquals(listOf("a"), opened)
    }

    @Test
    fun theSourceScopeIsARealRepositoryFilter() = runComposeUiTest {
        val repo = repository()
        setContent { Host(repo) }
        waitForIdle()

        onNodeWithText("全部社交来源 ▾").performClick()
        waitForIdle()
        onNodeWithText("另一个实例").performClick()
        waitForIdle()

        assertEquals(setOf("another"), repo.pageRequests.last().first)
    }

    @Test
    fun aGraphWithoutSocialSourcesShowsTheHonestEmptyState() = runComposeUiTest {
        val repo = FakeSocialRepository()
        setContent { Host(repo) }
        waitForIdle()

        onNodeWithText("还没有社交来源").assertExists()
        assertTrue(repo.pageRequests.isEmpty() && repo.cachedQueries.isEmpty())
    }

    @Test
    fun aConnectorFailureOverCachedRowsBecomesABannerInsteadOfAnEmptyPane() = runComposeUiTest {
        val repo = repository().apply {
            report = SocialRefreshReport(
                failures = mapOf("mastodon" to "unauthorized"),
            )
        }
        setContent { Host(repo) }
        waitForIdle()

        onNodeWithContentDescription("刷新社交动态").performClick()
        waitForIdle()

        onAllNodesWithText(body)[0].assertExists()
        onNodeWithText("1 个来源刷新失败").assertExists()
        onNodeWithText("Mastodon 实例：unauthorized").assertDoesNotExist()
        onNodeWithText("详情").performClick()
        waitForIdle()
        onNodeWithText("Mastodon 实例：unauthorized").assertExists()
    }

    @Test
    fun theManagementSheetAddsASourceThroughTheRealAdapter() = runComposeUiTest {
        val repo = FakeSocialRepository(sources = listOf(mastodon))
        setContent { Host(repo) }
        waitForIdle()

        onNodeWithTag(SOCIAL_SOURCES_OPEN_TAG).performClick()
        waitForIdle()
        onNodeWithTag(SOCIAL_SOURCES_SHEET_TAG).assertExists()
        onNodeWithText("管理社交来源").assertExists()

        onNodeWithTag(SOCIAL_SOURCES_ADD_TAG).performClick()
        waitForIdle()
        onNodeWithTag(SOCIAL_SOURCE_NAME_TAG).performTextInput("新实例")
        onNodeWithTag(SOCIAL_SOURCE_BASE_URL_TAG).performTextInput("https://new.example")
        onNodeWithTag(SOCIAL_SOURCE_TOKEN_TAG).performTextInput("token-2")
        waitForIdle()
        onNodeWithTag(SOCIAL_SOURCE_SAVE_TAG).performClick()
        waitForIdle()

        val expected: List<Pair<SocialSourceDescriptor, String?>> = listOf(
            SocialSourceDescriptor(
                "new-example",
                "新实例",
                "https://new.example",
                enabled = true,
            ) to "token-2",
        )
        assertEquals(expected, repo.upserts)
        // The sheet reloaded the real repository list after the save.
        onNodeWithText("新实例").assertExists()
        onNodeWithText("https://new.example").assertExists()
    }

    @Test
    fun editingASourceThroughTheSheetKeepsTheStoredTokenWhenTheFieldIsBlank() = runComposeUiTest {
        val repo = repository()
        setContent { Host(repo) }
        waitForIdle()

        onNodeWithTag(SOCIAL_SOURCES_OPEN_TAG).performClick()
        waitForIdle()
        onNodeWithTag(socialSourceEditTag("mastodon")).performClick()
        waitForIdle()
        onNodeWithTag(SOCIAL_SOURCE_SAVE_TAG).performClick()
        waitForIdle()

        val saved = repo.upserts.single()
        assertEquals("mastodon", saved.first.id)
        assertEquals("Mastodon 实例", saved.first.displayName)
        assertEquals(null, saved.second)
    }

    @Test
    fun disablingASourceRemovesItFromTheEnabledScope() = runComposeUiTest {
        val repo = repository()
        setContent { Host(repo) }
        waitForIdle()

        onNodeWithTag(SOCIAL_SOURCES_OPEN_TAG).performClick()
        waitForIdle()
        onNodeWithTag(socialSourceToggleTag("mastodon")).performClick()
        waitForIdle()

        val upsert = repo.upserts.single()
        assertEquals("mastodon", upsert.first.id)
        assertEquals(false, upsert.first.enabled)
        // Toggling must never write a token.
        assertEquals(null, upsert.second)
        // The disabled source's cached row is no longer part of the enabled scope.
        onAllNodesWithText(body).assertCountEquals(0)

        onNodeWithText("关闭").performClick()
        waitForIdle()
        onNodeWithText("全部社交来源 ▾").performClick()
        waitForIdle()
        onNodeWithText("Mastodon 实例").assertDoesNotExist()
        onNodeWithText("另一个实例").assertExists()
    }

    @Test
    fun removingTheSelectedSourceFallsBackToAllSources() = runComposeUiTest {
        val repo = repository()
        setContent { Host(repo) }
        waitForIdle()

        onNodeWithText("全部社交来源 ▾").performClick()
        waitForIdle()
        onNodeWithText("Mastodon 实例").performClick()
        waitForIdle()
        assertEquals(setOf("mastodon"), repo.pageRequests.last().first)

        onNodeWithTag(SOCIAL_SOURCES_OPEN_TAG).performClick()
        waitForIdle()
        onNodeWithTag(socialSourceRemoveTag("mastodon")).performClick()
        waitForIdle()
        onNodeWithTag(socialSourceConfirmRemoveTag("mastodon")).performClick()
        waitForIdle()

        assertEquals(listOf("mastodon"), repo.removals)
        // The selected source disappeared, so the timeline re-read the whole scope.
        assertEquals(null, repo.pageRequests.last().first)
        onNodeWithText("全部社交来源 ▾").assertExists()
    }

    @Test
    fun detailRendersTheCachedPostAndItsParent() = runComposeUiTest {
        val parent = post("parent", body = "<p>父帖正文</p>")
        val repo = repository().apply {
            byId = mapOf(
                ("mastodon" to "a") to post("a", body = "<p>$body</p>", replyToId = "parent"),
                ("mastodon" to "parent") to parent,
            )
        }
        val external = mutableListOf<String>()
        val dependencies = DomainSocialDependencies(
            socialRepository = repo,
            onOpenExternal = { external += it },
            nowMs = { now },
        )
        setContent {
            TestTheme {
                SocialPostScreen(
                    sourceId = "mastodon",
                    postId = "a",
                    dependencies = dependencies,
                )
            }
        }
        waitForIdle()

        onNodeWithTag(SOCIAL_DETAIL_TAG).assertExists()
        onAllNodesWithText(body)[0].assertExists()
        onNodeWithText("回复给").assertExists()
        onAllNodesWithText("父帖正文")[0].assertExists()

        onNodeWithContentDescription("打开原帖").performClick()
        waitForIdle()
        assertEquals(listOf("https://social.example/@jia/a"), external)
    }
}
