package ai.saniou.thread.feature.compose

import ai.saniou.thread.feature.TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test

/**
 * The 409 sheet only offers what it can honestly do.
 *
 * A conflict with no baseline (opened offline, first save returns 409) has nothing to
 * merge against, so 合并 must not appear and the sheet must not claim that unedited
 * fields keep the server text. 保留本地 / 用服务器版本 remain because both are decidable
 * without a base.
 */
@OptIn(ExperimentalTestApi::class)
class ComposeDraftConflictSheetTest {

    private val remote = ComposeDraft(title = "远端标题", body = "远端正文")
    private val local = ComposeDraft(title = "本机标题", body = "本机正文")

    @Test
    fun aConflictWithoutABaselineHidesMergeAndItsClaim() = runComposeUiTest {
        setContent {
            TestTheme {
                ComposeDraftConflictSheet(
                    conflict = ComposeDraftConflict(
                        base = null,
                        local = local,
                        remote = remote,
                        remoteSequence = 3,
                        canForce = true,
                    ),
                    onEvent = {},
                )
            }
        }
        waitForIdle()

        onNodeWithTag(COMPOSE_DRAFT_CONFLICT_TAG).assertExists()
        onNodeWithTag(COMPOSE_CONFLICT_MERGE_TAG).assertDoesNotExist()
        onNodeWithTag(COMPOSE_CONFLICT_KEEP_LOCAL_TAG).assertIsDisplayed()
        onNodeWithTag(COMPOSE_CONFLICT_USE_REMOTE_TAG).assertIsDisplayed()
        onNodeWithText("无法只取未改动的字段", substring = true).assertExists()
        onNodeWithText("「合并」保留本机改过的字段", substring = true).assertDoesNotExist()
    }

    @Test
    fun aConflictWithABaselineStillOffersMerge() = runComposeUiTest {
        setContent {
            TestTheme {
                ComposeDraftConflictSheet(
                    conflict = ComposeDraftConflict(
                        base = ComposeDraft(title = "基线标题", body = "基线正文"),
                        local = local,
                        remote = remote,
                        remoteSequence = 3,
                        canForce = true,
                    ),
                    onEvent = {},
                )
            }
        }
        waitForIdle()

        onNodeWithTag(COMPOSE_CONFLICT_MERGE_TAG).assertIsDisplayed()
        onNodeWithText("「合并」保留本机改过的字段", substring = true).assertExists()
    }
}
