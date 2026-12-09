package ai.saniou.thread.feature.profile

import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Render proof for the profile at the two required sizes. PNGs land in
 * `build/reports/screenshots/`; assertions only require a non-empty,
 * multi-colour bitmap and never compare pixel goldens.
 */
@OptIn(ExperimentalTestApi::class)
class ProfileScreenshotTest {

    @Composable
    private fun Host(width: Int, height: Int) {
        val dependencies = remember { FakeProfileDependencies() }
        TestTheme(width = width.dp, height = height.dp) {
            ProfileScreen(
                sourceId = "discourse",
                userId = "alice",
                dependencies = dependencies,
                onBack = {},
            )
        }
    }

    @Composable
    private fun ExtrasHost(
        width: Int,
        height: Int,
        dependencies: FakeProfileDependencies,
    ) {
        TestTheme(width = width.dp, height = height.dp) {
            ProfileScreen(
                sourceId = "discourse",
                userId = "alice",
                dependencies = dependencies,
                onBack = {},
            )
        }
    }

    @Test
    fun profileDesktopScreenshot() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { Host(1280, 800) }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("社区数据").fetchSemanticsNodes().isNotEmpty()
        }
        val image = onNodeWithTag("thread-profile-page").captureToImage()
        writePng(image, "profile-desktop.png")
    }

    @Test
    fun profilePhoneScreenshot() = runDesktopComposeUiTest(width = 390, height = 844) {
        setContent { Host(390, 844) }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("社区数据").fetchSemanticsNodes().isNotEmpty()
        }
        val image = onNodeWithTag("thread-profile-page").captureToImage()
        writePng(image, "profile-phone.png")
    }

    @Test
    fun profileBadgesDesktopScreenshot() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.success(
                testProfile(supportsBadges = true, supportsFollowLists = true),
            ),
            badgesResult = Result.success(testProfileBadges()),
        )
        setContent { ExtrasHost(1280, 900, dependencies) }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("资深读者").fetchSemanticsNodes().isNotEmpty()
        }
        val image = onNodeWithTag("thread-profile-page").captureToImage()
        writePng(image, "profile-badges-desktop.png")
    }

    @Test
    fun profileBadgeCatalogDesktopScreenshot() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.success(
                testProfile(supportsBadges = true, supportsBadgeCatalog = true),
            ),
            badgesResult = Result.success(testProfileBadges().take(1)),
            badgeCatalogResult = Result.success(
                ProfileBadgeCatalog(
                    items = testProfileBadges() + ProfileBadge(
                        id = "99",
                        name = "首次引用",
                        description = "第一次被引用",
                        badgeTypeId = 1,
                    ),
                    phase = ProfileSectionPhase.Ready,
                    total = 3,
                ),
            ),
        )
        setContent { ExtrasHost(1280, 900, dependencies) }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("全部徽章").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("全部徽章").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("徽章目录").fetchSemanticsNodes().isNotEmpty()
        }
        val image = onNodeWithTag("thread-profile-page").captureToImage()
        writePng(image, "profile-badge-catalog-desktop.png")
    }

    @Test
    fun profileFollowersDesktopScreenshot() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val dependencies = FakeProfileDependencies(
            loadResult = Result.success(testProfile(supportsFollowLists = true)),
            followersResult = Result.success(
                ProfileFollowPage(
                    users = testProfileFollowUsers(),
                    nextToken = PageToken("followers-page-1"),
                ),
            ),
        )
        setContent { ExtrasHost(1280, 900, dependencies) }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("关注者").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithContentDescription("打开关注者列表").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("Bob").fetchSemanticsNodes().isNotEmpty()
        }
        val image = onNodeWithTag("thread-profile-page").captureToImage()
        writePng(image, "profile-followers-desktop.png")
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
