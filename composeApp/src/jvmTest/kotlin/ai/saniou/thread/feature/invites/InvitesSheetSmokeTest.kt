package ai.saniou.thread.feature.invites

import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class InvitesSheetSmokeTest {

    @Composable
    private fun Host(dependencies: InvitesDependencies) {
        TestTheme(width = 1280.dp, height = 900.dp) {
            InvitesSheet(
                dependencies = dependencies,
                sourceId = "discourse",
                sourceName = "Linux.do",
                onDismiss = {},
            )
        }
    }

    @Test
    fun pendingInvitesRenderWithCopyAndRevoke() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeInvitesDependencies()
        setContent { Host(dependencies) }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("friend@example.com").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("invites-sheet").assertExists()
        onNodeWithText("已使用 0 / 1 · 27 天后过期").assertExists()
        assertEquals(listOf("discourse"), dependencies.listRequests)

        onNodeWithText("friend@example.com").performClick()
        waitUntil(timeoutMillis = 5_000) {
            dependencies.copied.isNotEmpty()
        }
        assertEquals("https://forum.example.com/invites/abc123", dependencies.copied.single())
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("已复制邀请链接").fetchSemanticsNodes().isNotEmpty()
        }

        onAllNodesWithTag("invites-revoke")[0].performClick()
        onNodeWithTag("invites-confirm-revoke").performClick()
        waitUntil(timeoutMillis = 5_000) {
            dependencies.revokeCalls.isNotEmpty()
        }
        assertEquals(listOf("discourse" to "invite-1"), dependencies.revokeCalls)
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("friend@example.com").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun createUsesTheDefaultDraftAndShowsTheNewInvite() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeInvitesDependencies()
        setContent { Host(dependencies) }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("待接受的邀请").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("invites-create").performClick()
        waitUntil(timeoutMillis = 5_000) {
            dependencies.createCalls.isNotEmpty()
        }

        assertEquals(
            listOf(InviteCreateCall("discourse", null, null, 30)),
            dependencies.createCalls,
        )
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("邀请链接已创建").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun malformedEmailIsRejectedBeforeAnyConnectorCall() = runDesktopComposeUiTest(width = 390, height = 844) {
        val dependencies = FakeInvitesDependencies()
        setContent { Host(dependencies) }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("待接受的邀请").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("invites-email").performTextInput("not-an-email")
        onNodeWithTag("invites-create").performClick()
        waitForIdle()

        onNodeWithText("请输入有效的邮箱地址，或留空创建公开链接").assertExists()
        assertTrue(dependencies.createCalls.isEmpty())
    }

    @Test
    fun loadFailureRetriesThroughTheSamePort() = runDesktopComposeUiTest(width = 390, height = 844) {
        val dependencies = FakeInvitesDependencies(
            listResult = Result.failure(IllegalStateException("需要登录")),
        )
        setContent { Host(dependencies) }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("加载邀请列表失败").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("需要登录").assertExists()

        dependencies.listResult = Result.success(testPendingInvites())
        onNodeWithTag("invites-sheet").assertExists()
        onNodeWithText("重试").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("friend@example.com").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(2, dependencies.listRequests.size)
    }
}
