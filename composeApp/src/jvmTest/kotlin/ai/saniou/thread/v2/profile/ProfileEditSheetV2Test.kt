package ai.saniou.thread.v2.profile

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Render proof for the self-profile edit sheet at both required window sizes.
 * Screenshots land in `build/reports/v2-screenshots/`; assertions never compare
 * pixel goldens, they only require a real multi-colour render.
 */
@OptIn(ExperimentalTestApi::class)
class ProfileEditSheetV2Test {

    @Composable
    private fun Host(width: Int, height: Int) {
        V2TestTheme(width = width.dp, height = height.dp) {
            ProfilePageV2(
                state = editState(),
                onEvent = {},
            )
        }
    }

    @Test
    fun editSheetRendersAtDesktopSize() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { Host(1280, 800) }

        onNodeWithTag("profile-edit-sheet").assertExists()
        onNodeWithText("编辑资料").assertExists()
        onNodeWithText("更换头像").assertExists()
        onNodeWithTag("profile-edit-nickname").assertExists()
        onNodeWithTag("profile-edit-intro").assertExists()
        onNodeWithTag("profile-edit-sex").assertExists()
        onNodeWithTag("profile-edit-birthday").assertExists()
        onNodeWithTag("profile-edit-save").assertExists()

        val image = onNodeWithTag("profile-edit-sheet").captureToImage()
        writePng(image, "profile-edit-desktop.png")
    }

    @Test
    fun editSheetRendersAtPhoneSize() = runDesktopComposeUiTest(width = 390, height = 844) {
        setContent { Host(390, 844) }

        onNodeWithTag("profile-edit-sheet").assertExists()
        onNodeWithText("编辑资料").assertExists()
        onNodeWithText("更换头像").assertExists()
        onNodeWithTag("profile-edit-save").assertExists()

        val image = onNodeWithTag("profile-edit-sheet").captureToImage()
        writePng(image, "profile-edit-phone.png")
    }

    @Test
    fun headerOnlyOffersEditForTheWritableCurrentUser() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val dependencies = FakeProfileDependencies(
                loadResult = Result.success(
                    testProfileV2(isCurrentUser = true, canEditProfile = true),
                ),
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

            onNodeWithTag("profile-edit-action").performClick()
            onNodeWithTag("profile-edit-sheet").assertExists()
            onNodeWithTag("profile-edit-avatar").performClick()
            waitUntil(timeoutMillis = 5_000) { dependencies.avatarUploads == 1 }
            assertEquals(1, dependencies.avatarUploads)
        }

    @Test
    fun otherUsersNeverSeeTheEditAction() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val dependencies = FakeProfileDependencies(
                loadResult = Result.success(
                    testProfileV2(isCurrentUser = false, canEditProfile = false),
                ),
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

            onNodeWithTag("profile-edit-action").assertDoesNotExist()
            onNodeWithTag("profile-edit-sheet").assertDoesNotExist()
        }

    private fun editState(): ProfileStateV2 {
        val profile = testProfileV2(isCurrentUser = true, canEditProfile = true)
        return testLoadedProfileState(profile = profile).copy(
            edit = ProfileEditDraftV2(
                nickname = "Alice",
                intro = "写代码，也写字。",
                sex = 2,
                birthdayLabel = "1990-05-06",
            ),
        )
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
