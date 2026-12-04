package ai.saniou.thread.v2.profile

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ProfilePageV2SmokeTest {

    @Test
    fun profilePageLoadsHeaderSummaryAndTabs() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val dependencies = FakeProfileDependencies()
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ProfileScreenV2(
                    sourceId = "discourse",
                    userId = "alice",
                    dependencies = dependencies,
                )
            }
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("社区数据").fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithTag("v2-profile-page").assertExists()
        onNodeWithTag("profile-bio").assertExists()
        onNodeWithTag("profile-stats").assertExists()
        onNodeWithTag("profile-tabs").assertExists()
        onNodeWithText("访问天数").assertExists()
        onNodeWithText("阅读帖子").assertExists()
        assertEquals(0, dependencies.topicPageRequests)
    }

    @Test
    fun followButtonUpdatesOptimisticallyAndReachesThePort() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val dependencies = FakeProfileDependencies()
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ProfileScreenV2(
                    sourceId = "discourse",
                    userId = "alice",
                    dependencies = dependencies,
                )
            }
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("社区数据").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithContentDescription("关注该用户").performClick()
        waitForIdle()

        onNodeWithContentDescription("取消关注").assertExists()
        waitUntil(timeoutMillis = 5_000) { dependencies.follows == listOf("alice") }
        assertTrue(onAllNodesWithText("已关注").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun relationOnlyProfileHidesUnavailableTabs() = runDesktopComposeUiTest(width = 390, height = 844) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.success(testRelationProfileV2()),
        )
        setContent {
            V2TestTheme(width = 390.dp, height = 844.dp) {
                ProfileScreenV2(
                    sourceId = "tieba",
                    userId = "778899",
                    dependencies = dependencies,
                )
            }
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("该来源仅提供关注资料").fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithTag("profile-tabs").assertDoesNotExist()
        assertTrue(onAllNodesWithText("贴吧用户").fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("@778899").assertDoesNotExist()
        assertEquals(0, dependencies.topicPageRequests)
        assertEquals(0, dependencies.actionPageRequests)
    }

    @Test
    fun unsupportedSourceIsAnHonestPage() = runDesktopComposeUiTest(width = 390, height = 844) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.failure(ProfileUnsupportedExceptionV2()),
        )
        setContent {
            V2TestTheme(width = 390.dp, height = 844.dp) {
                ProfileScreenV2(
                    sourceId = "nmb",
                    userId = "anon",
                    dependencies = dependencies,
                )
            }
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("该来源不提供用户主页").fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithText("该来源不提供用户主页").assertExists()
        onNodeWithTag("profile-tabs").assertDoesNotExist()
        onNodeWithTag("profile-bio").assertDoesNotExist()
        assertFalse(dependencies.loadResult.isSuccess)
    }

    @Test
    fun errorStateRetriesTheProfileRead() = runDesktopComposeUiTest(width = 390, height = 844) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.failure(IllegalStateException("网络不可用")),
        )
        setContent {
            V2TestTheme(width = 390.dp, height = 844.dp) {
                ProfileScreenV2(
                    sourceId = "discourse",
                    userId = "alice",
                    dependencies = dependencies,
                )
            }
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("加载用户主页失败").fetchSemanticsNodes().isNotEmpty()
        }

        dependencies.loadResult = Result.success(testProfileV2())
        onNodeWithText("重试").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("社区数据").fetchSemanticsNodes().isNotEmpty()
        }

        assertTrue(dependencies.loadResult.isSuccess)
    }

    @Test
    fun activityFilterChipsReloadTheStreamWithTheRealConnectorFilter() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val dependencies = FakeProfileDependencies(
                loadResult = Result.success(testProfileV2(supportsActionFilters = true)),
            )
            setContent {
                V2TestTheme(width = 1280.dp, height = 800.dp) {
                    ProfileScreenV2(
                        sourceId = "discourse",
                        userId = "alice",
                        dependencies = dependencies,
                    )
                }
            }

            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("社区数据").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("动态").performClick()
            waitUntil(timeoutMillis = 5_000) { dependencies.actionRequests.isNotEmpty() }
            // The chip row only appears once the declared filter capability is present.
            onNodeWithTag("profile-activity-filters").assertExists()
            assertEquals(
                ProfileActionRequestV2(
                    "discourse",
                    "alice",
                    filter = null,
                    anchor = PageAnchor.Start,
                ),
                dependencies.actionRequests.last(),
            )

            onNodeWithText("点赞").performClick()
            waitUntil(timeoutMillis = 5_000) {
                dependencies.actionRequests.lastOrNull()?.filter == "1"
            }
            assertEquals(
                ProfileActionRequestV2(
                    "discourse",
                    "alice",
                    filter = "1",
                    anchor = PageAnchor.Start,
                ),
                dependencies.actionRequests.last(),
            )
            // The header survives a filter switch; only the activity rows reload.
            onNodeWithTag("profile-bio").assertExists()
            onNodeWithTag("profile-stats").assertExists()
            assertTrue(onAllNodesWithText("Alice").fetchSemanticsNodes().isNotEmpty())
        }

    @Test
    fun activityFiltersStayHiddenForSourcesWithoutTheCapability() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val dependencies = FakeProfileDependencies()
            setContent {
                V2TestTheme(width = 1280.dp, height = 800.dp) {
                    ProfileScreenV2(
                        sourceId = "discourse",
                        userId = "alice",
                        dependencies = dependencies,
                    )
                }
            }

            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("社区数据").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("动态").performClick()
            waitUntil(timeoutMillis = 5_000) { dependencies.actionRequests.isNotEmpty() }

            onNodeWithTag("profile-activity-filters").assertDoesNotExist()
            onNodeWithText("点赞").assertDoesNotExist()
            assertEquals(1, dependencies.actionRequests.size)
            assertEquals(null, dependencies.actionRequests.single().filter)
        }

    @Test
    fun trustLevelShowsTheCurrentLevelAndAnHonestNoteInsteadOfARequirementsButton() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                V2TestTheme(width = 1280.dp, height = 800.dp) {
                    ProfileScreenV2(
                        sourceId = "discourse",
                        userId = "alice",
                        dependencies = FakeProfileDependencies(),
                    )
                }
            }

            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("社区数据").fetchSemanticsNodes().isNotEmpty()
            }

            onNodeWithText("信任等级 3").assertExists()
            onNodeWithTag("profile-trust-note").assertExists()
            // Discourse exposes only the current level; there is no requirements payload
            // to open, so no button may pretend otherwise.
            onNodeWithText("信任等级要求").assertDoesNotExist()
            onNodeWithText("查看晋升条件").assertDoesNotExist()
        }
}
