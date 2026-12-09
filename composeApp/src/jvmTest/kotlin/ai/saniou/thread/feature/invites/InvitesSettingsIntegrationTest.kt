package ai.saniou.thread.feature.invites

import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.settings.FakeSettingsDependencies
import ai.saniou.thread.feature.settings.SettingsSectionId
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Settings owns the invite entry point. These tests prove the entry is gated by
 * the real capability answer and that the sheet can be opened from the page.
 */
@OptIn(ExperimentalTestApi::class)
class InvitesSettingsIntegrationTest {

    @Composable
    private fun Host(
        settings: FakeSettingsDependencies = FakeSettingsDependencies(),
        invites: InvitesDependencies,
        inviteSourceId: String? = "discourse",
    ) {
        TestTheme(width = 1280.dp, height = 900.dp) {
            ai.saniou.thread.feature.settings.SettingsScreen(
                dependencies = settings,
                invites = invites,
                inviteSourceId = inviteSourceId,
            )
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.openAccount() {
        onNodeWithTag("settings-hub-section-${SettingsSectionId.Account.name}").performClick()
        waitForIdle()
    }

    @Test
    fun settingsOpensTheInviteSheetOnlyForAvailableSources() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeInvitesDependencies()
        setContent { Host(invites = dependencies) }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("邀请链接").fetchSemanticsNodes().isNotEmpty()
        }
        openAccount()
        onNodeWithTag("settings-invites-open").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("friend@example.com").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("invites-sheet").assertExists()
        assertTrue(dependencies.listRequests.isNotEmpty())
    }

    @Test
    fun settingsHidesTheEntryWhenTheSourceCannotInvite() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeInvitesDependencies(availableSourceIds = emptySet())
        setContent { Host(invites = dependencies) }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("关于").fetchSemanticsNodes().isNotEmpty()
        }
        openAccount()
        onNodeWithTag("settings-invites-open").assertDoesNotExist()
        onNodeWithTag("settings-invites-unavailable").assertExists()
        assertTrue(dependencies.listRequests.isEmpty())
    }

    @Test
    fun invitesDesktopScreenshot() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeInvitesDependencies()
        setContent { Host(invites = dependencies) }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("邀请链接").fetchSemanticsNodes().isNotEmpty()
        }
        openAccount()
        onNodeWithTag("settings-invites-open").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("friend@example.com").fetchSemanticsNodes().isNotEmpty()
        }
        val image = onNodeWithTag("thread-settings-page").captureToImage()
        writePng(image, "invites-desktop.png")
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
        assertTrue(colors.size > 1, "$name is a flat fill; the page did not render")

        val directory = File("build/reports/screenshots")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
