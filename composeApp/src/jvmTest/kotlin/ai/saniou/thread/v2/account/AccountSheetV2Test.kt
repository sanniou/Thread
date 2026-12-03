package ai.saniou.thread.v2.account

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Render smoke + raster proofs for the account sheet at both shell widths. The
 * assertions are structural (not pixel goldens): fonts and Skia versions differ
 * across machines, so each PNG only has to be opaque and non-flat.
 */
@OptIn(ExperimentalTestApi::class)
class AccountSheetV2Test {

    @Composable
    private fun Host(
        state: AccountStateV2,
        width: Dp,
        height: Dp,
        onEvent: (AccountEventV2) -> Unit = {},
    ) {
        V2TestTheme(width = width, height = height) {
            AccountSheetV2(state = state, onEvent = onEvent)
        }
    }

    @Test
    fun desktopSheetShowsSourceTabsCurrentMarkerAndActions() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent {
            Host(state = loadedAccountState(), width = 1280.dp, height = 800.dp)
        }
        waitForIdle()

        onNodeWithTag(AccountSheetTagV2).assertExists()
        onNodeWithText("账户").assertExists()
        onNodeWithText("旧账号").assertExists()
        onNodeWithText("当前").assertExists()
        onNodeWithTag("account-source-tieba").assertExists()
        onNodeWithTag("account-source-nmb").assertExists()
        onNodeWithTag("account-add").assertExists()
        onNodeWithText("退出").assertExists()

        writePng(onNodeWithTag(AccountSheetTagV2).captureToImage(), "account-desktop.png")
    }

    @Test
    fun phoneSheetShowsEveryAccountOfTheSelectedSource() =
        runDesktopComposeUiTest(width = 390, height = 844) {
        setContent {
            Host(
                state = loadedAccountState(selectedSourceId = "nmb", strategy = testManualStrategy),
                width = 390.dp,
                height = 844.dp,
            )
        }
        waitForIdle()

        onNodeWithTag(AccountSheetTagV2).assertExists()
        onNodeWithText("测试昵称").assertExists()
        onNodeWithText("备用昵称").assertExists()
        onNodeWithText("切换").assertExists()
        onNodeWithText("添加账户").assertExists()

        writePng(onNodeWithTag(AccountSheetTagV2).captureToImage(), "account-phone.png")
    }

    @Test
    fun aSourceWithoutAccountsShowsAnEmptyStateWithARealLoginAction() = runComposeUiTest {
        val state = loadedAccountState().copy(
            accountsBySource = mapOf("tieba" to emptyList(), "nmb" to emptyList()),
        )
        setContent { Host(state = state, width = 1280.dp, height = 800.dp) }

        waitForIdle()
        onNodeWithTag("account-empty").assertExists()
        onNodeWithTag("account-login").assertExists()
        onNodeWithText("「贴吧」还没有账户").assertExists()
    }

    @Test
    fun sourceTabsReportTheSelectedSource() = runComposeUiTest {
        var events = emptyList<AccountEventV2>()
        setContent {
            Host(
                state = loadedAccountState(),
                width = 1280.dp,
                height = 800.dp,
                onEvent = { events = events + it },
            )
        }
        waitForIdle()

        onNodeWithTag("account-source-nmb").performClick()
        waitForIdle()

        assertEquals(listOf(AccountEventV2.SelectSource("nmb")), events)
    }

    @Test
    fun pendingSignOutRendersTheDestructiveConfirm() = runComposeUiTest {
        val account = testAccount("t1", "tieba", "旧账号", isCurrent = true)
        val state = loadedAccountState().copy(pendingSignOut = account)
        setContent { Host(state = state, width = 1280.dp, height = 800.dp) }

        waitForIdle()
        onNodeWithText("退出登录？").assertExists()
        onNodeWithText("这会删除「贴吧」在本机保存的登录凭据。服务器上的帖子不会被删除。")
            .assertExists()
        onNodeWithTag("account-sign-out-confirm").assertExists()
    }

    @Test
    fun escapeClosesTheSheet() = runComposeUiTest {
        var events = emptyList<AccountEventV2>()
        setContent {
            Host(
                state = loadedAccountState(),
                width = 1280.dp,
                height = 800.dp,
                onEvent = { events = events + it },
            )
        }
        waitForIdle()

        onNodeWithTag(AccountSheetTagV2).performKeyInput { pressKey(Key.Escape) }
        waitForIdle()

        assertTrue(events.contains(AccountEventV2.Close))
    }

    private fun writePng(image: ImageBitmap, name: String) {
        val pixels = image.toPixelMap()
        val colors = HashSet<Int>()
        var opaque = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val argb = pixels[x, y].toArgb()
                colors += argb
                if (argb ushr 24 != 0) opaque++
            }
        }
        assertTrue(opaque > 0, "$name is fully transparent")
        assertTrue(colors.size > 1, "$name is a flat fill; the sheet did not render")

        val directory = File("build/reports/v2-screenshots")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
