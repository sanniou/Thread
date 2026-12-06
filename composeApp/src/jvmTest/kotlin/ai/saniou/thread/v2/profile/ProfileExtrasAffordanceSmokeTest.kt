package ai.saniou.thread.v2.profile

import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Render proof for the two new affordances: the owner-only moderation queue and the local
 * stat-chip editor.
 *
 * The old gap was structural, not cosmetic: there was no queue surface at all, and the activity
 * chips were a fixed list that included a "已解决" filter the connector could not answer. These
 * tests fail if either surface disappears or starts offering something the source cannot serve.
 */
@OptIn(ExperimentalTestApi::class)
class ProfileExtrasAffordanceSmokeTest {

    @Test
    fun theOwnerSeesTheQueueAndOnlyTheChipsTheSourceCanServe() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val dependencies = FakeProfileDependencies(
                loadResult = Result.success(
                    testProfileV2(
                        isCurrentUser = true,
                        canEditProfile = true,
                        supportsActionFilters = true,
                        activitySlices = listOf(UserHistorySlice.Reactions, UserHistorySlice.Solved),
                        canViewPendingPosts = true,
                    ),
                ),
                actionsResult = Result.success(ProfileActionPageV2(testProfileActions())),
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
                onAllNodesWithText("待审内容").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag(PROFILE_PENDING_TAG).performClick()
            waitUntil(timeoutMillis = 5_000) {
                dependencies.pendingRequests > 0
            }

            // Only the advertised slices become chips; Boost and Votes were not declared.
            onNodeWithTag("profile-tabs").assertExists()
            // The chips live in the activity tab, so open it first.
            onNodeWithText("动态").performClick()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("表情回应").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("表情回应").assertExists()
            onNodeWithText("已解决").assertExists()
            val boostNodes = onAllNodesWithText("Boost").fetchSemanticsNodes()
            assertTrue(
                boostNodes.isEmpty(),
                "a slice the connector did not advertise must not render a chip; " +
                    "found ${boostNodes.size} node(s) with that label",
            )
            assertTrue(onAllNodesWithText("投票").fetchSemanticsNodes().isEmpty())
        }

    @Test
    fun anotherUsersProfileHasNoQueueSurface() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val dependencies = FakeProfileDependencies(
                loadResult = Result.success(
                    // The capability is on, but this is not the signed-in user.
                    testProfileV2(canViewPendingPosts = true, isCurrentUser = false),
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
                onAllNodesWithText("Alice").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(
                onAllNodesWithText("待审内容").fetchSemanticsNodes().isEmpty(),
                "the server refuses another user's queue, so the section must not exist",
            )
            assertEquals(0, dependencies.pendingRequests)
        }

    @Test
    fun theTrustNoteStaysAndNoRequirementsOrWatchSurfaceExists() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val dependencies = FakeProfileDependencies(
                loadResult = Result.success(testProfileV2()),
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
                onAllNodesWithText("信任等级 3").fetchSemanticsNodes().isNotEmpty()
            }
            // The level is shown with the honest note; there is no public route for the
            // requirements, so no panel may pretend to have them.
            onNodeWithTag("profile-trust-note").assertExists()
            for (invented in listOf("信任等级要求", "晋升要求", "监控用户", "追觅", "关注列表设置")) {
                assertTrue(
                    onAllNodesWithText(invented).fetchSemanticsNodes().isEmpty(),
                    "no reference client has a server route for '$invented'; the page must not " +
                        "offer it",
                )
            }
            assertEquals(0, dependencies.pendingRequests)
        }

    @Test
    fun theStatsEditorOpensFromTheMenuAndWritesTheLocalPreference() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val dependencies = FakeProfileDependencies(
                loadResult = Result.success(testProfileV2()),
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
                onAllNodesWithText("Alice").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("profile-overflow").performClick()
            onNodeWithText("统计项显示…").performClick()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("仅改变本机的显示；服务器不保存这项设置。")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            onNodeWithTag(PROFILE_STATS_SHEET_TAG).assertExists()

            // Hide one hero stat, then save: the fake records exactly the new preference.
            // The chip is addressed inside the sheet's hero group, because the same label also
            // appears in the hero card behind the sheet.
            onNodeWithTag("profile-stats-group-Hero").assertExists()
            onAllNodesWithText("获赞")[1].performClick()
            onNodeWithText("保存").performClick()
            waitUntil(timeoutMillis = 5_000) { dependencies.savedStats != null }

            val saved = dependencies.savedStats
            assertTrue(saved != null)
            assertTrue(
                ProfileStatKeyV2.LikesReceived !in saved.hero,
                "the tapped chip must be excluded from the saved hero group",
            )
            assertEquals(
                ProfileStatKeyV2.of(ProfileStatGroupV2.Summary),
                saved.summary,
                "a hero toggle must not touch the summary group",
            )
        }
}
