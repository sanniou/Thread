package ai.saniou.thread.v2.profile

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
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
import kotlin.test.assertTrue

/**
 * Render proof for the profile extras: badges, follower/following sheets and the
 * "unsupported stays hidden" contract. Connector reads are asserted through the
 * fake port, never through invented rows.
 */
@OptIn(ExperimentalTestApi::class)
class ProfileExtrasSmokeTest {

    @Test
    fun emptyBadgesAndEmptyFollowersShowHonestEmptyStates() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.success(
                testProfileV2(supportsBadges = true, supportsFollowLists = true),
            ),
            badgesResult = Result.success(emptyList()),
            followersResult = Result.success(ProfileFollowPageV2()),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 900.dp) {
                ProfileScreenV2(
                    sourceId = "discourse",
                    userId = "alice",
                    dependencies = dependencies,
                )
            }
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("还没有徽章").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithContentDescription("打开关注者列表").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("还没有关注者").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("连接器返回了空列表。").assertExists()
    }

    @Test
    fun badgeChipsRenderAndOpenTheDetailSheet() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.success(
                testProfileV2(supportsBadges = true, supportsFollowLists = true),
            ),
            badgesResult = Result.success(testProfileBadges()),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 900.dp) {
                ProfileScreenV2(
                    sourceId = "discourse",
                    userId = "alice",
                    dependencies = dependencies,
                )
            }
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("资深读者").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("profile-badges").assertExists()
        assertEquals(1, dependencies.badgeRequests)

        onNodeWithText("资深读者").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("在一个月内阅读超过 1000 个帖子。").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("profile-badge-sheet").assertExists()
        onNodeWithTag("profile-badge-description").assertExists()
        onNodeWithText("获得 3 次").assertExists()
        onNodeWithText("图标 hand-wave", substring = false).assertDoesNotExist()
        onNodeWithText("2 个月前").assertExists()
    }

    @Test
    fun badgeErrorKeepsThePageAndRetriesTheBadgeRead() = runDesktopComposeUiTest(width = 390, height = 844) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.success(testProfileV2(supportsBadges = true)),
            badgesResult = Result.failure(IllegalStateException("徽章接口超时")),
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
            onAllNodesWithText("加载徽章失败").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("徽章接口超时").assertExists()
        assertTrue(onAllNodesWithText("社区数据").fetchSemanticsNodes().isNotEmpty())

        dependencies.badgesResult = Result.success(testProfileBadges())
        onNodeWithText("重试").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("资深读者").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(2, dependencies.badgeRequests)
    }

    @Test
    fun badgeCatalogSheetShowsTheRealCatalogAndOwnership() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.success(
                testProfileV2(supportsBadges = true, supportsBadgeCatalog = true),
            ),
            badgesResult = Result.success(testProfileBadges().take(1)),
            badgeCatalogResult = Result.success(
                ProfileBadgeCatalogV2(
                    items = testProfileBadges() + ProfileBadgeV2(
                        id = "99",
                        name = "首次引用",
                        description = "第一次被引用",
                        badgeTypeId = 1,
                    ),
                    phase = ProfileSectionPhaseV2.Ready,
                    total = 3,
                ),
            ),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 900.dp) {
                ProfileScreenV2(sourceId = "discourse", userId = "alice", dependencies = dependencies)
            }
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("全部徽章").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("全部徽章").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("徽章目录").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("profile-badge-catalog-sheet").assertExists()
        onNodeWithText("当前信任等级：3").assertExists()
        onNodeWithText("首次引用").assertExists()
        assertEquals(1, dependencies.badgeCatalogRequests)
        assertTrue(onAllNodesWithText("已获得").fetchSemanticsNodes().isNotEmpty())
        assertTrue(onAllNodesWithText("未获得").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun followerSheetLoadsRealRowsAndPagination() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.success(
                testProfileV2(supportsFollowLists = true),
            ),
            followersResult = Result.success(
                ProfileFollowPageV2(
                    users = testProfileFollowUsers(),
                    nextToken = PageToken("followers-page-1"),
                ),
            ),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 900.dp) {
                ProfileScreenV2(
                    sourceId = "discourse",
                    userId = "alice",
                    dependencies = dependencies,
                )
            }
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("关注者").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("profile-follow-links").assertExists()
        onNodeWithContentDescription("打开关注者列表").performClick()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("加载更多").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("profile-follow-sheet").assertExists()
        onNodeWithText("Bob").assertExists()
        onNodeWithText("Carol").assertExists()
        assertEquals(
            listOf<Pair<ProfileFollowKindV2, PageAnchor>>(
                ProfileFollowKindV2.Followers to PageAnchor.Start,
            ),
            dependencies.followPageRequests,
        )

        onNodeWithText("加载更多").performClick()
        waitUntil(timeoutMillis = 5_000) {
            dependencies.followPageRequests.contains(
                ProfileFollowKindV2.Followers to
                    PageAnchor.After(PageToken("followers-page-1")),
            )
        }
    }

    @Test
    fun followRowOpensTheProfileRouteWithTheUsernameKey() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.success(testProfileV2(supportsFollowLists = true)),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 900.dp) {
                ProfileScreenV2(
                    sourceId = "discourse",
                    userId = "alice",
                    dependencies = dependencies,
                )
            }
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("关注者").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithContentDescription("打开关注者列表").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("Bob").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Bob").performClick()
        waitUntil(timeoutMillis = 5_000) {
            dependencies.openedUsers.isNotEmpty()
        }

        assertEquals(listOf("discourse" to "bob"), dependencies.openedUsers)
        onNodeWithTag("profile-follow-sheet").assertDoesNotExist()
    }

    @Test
    fun followSectionIsHiddenWhenTheSourceCannotListUsers() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.success(
                testProfileV2(supportsBadges = false, supportsFollowLists = false),
            ),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 900.dp) {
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
        onNodeWithTag("profile-badges").assertDoesNotExist()
        onNodeWithTag("profile-follow-links").assertDoesNotExist()
        assertEquals(0, dependencies.badgeRequests)
        assertTrue(dependencies.followPageRequests.isEmpty())
    }
}
