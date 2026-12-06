package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.app.ThreadV2ShellHost
import ai.saniou.thread.v2.testHomeState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Writes the two requested Settings screenshots through the real shell with
 * fake ports. Render-proof assertions only (opaque pixels + more than one color),
 * because font/Skia versions differ across machines.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsScreenshotTest {

    @Composable
    private fun Host(
        appearance: SettingsAppearanceV2,
        dependencies: FakeSettingsDependenciesV2,
        initialState: SettingsStateV2,
    ) {
        val scope = rememberCoroutineScope()
        val store = remember(dependencies, scope) {
            SettingsStoreV2(dependencies, scope, initialState)
        }
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            ThreadV2ShellHost(
                homeState = testHomeState(),
                sources = settingsShellSources,
                feedDependencies = SettingsShellFeedDependencies,
                threadDependencies = SettingsShellThreadDependencies,
                libraryDependencies = SettingsShellLibraryDependencies,
                inboxDependencies = SettingsShellInboxDependencies,
                initialNavState = settingsShellNavState(),
                appearance = appearance,
                settingsDependencies = dependencies,
                settingsStore = store,
            )
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.openSection(
        section: SettingsSectionIdV2,
    ) {
        onNodeWithTag("settings-hub-section-${section.name}").performClick()
        waitForIdle()
    }

    @Test
    fun settingsDesktopScreenshot() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent {
            Host(
                appearance = SettingsAppearanceV2(
                    themeMode = ThreadThemeModeV2.Paper,
                    density = ThreadDensityV2.Comfortable,
                ),
                dependencies = dependencies,
                initialState = SettingsStateV2(),
            )
        }
        waitForIdle()
        onNodeWithTag("v2-settings-page").assertExists()
        openSection(SettingsSectionIdV2.Appearance)
        onNodeWithText("主题").assertExists()
        onNodeWithText("AMOLED").assertExists()

        writePng(
            onNodeWithTag("workbench-shell").captureToImage(),
            "settings-desktop.png",
        )
    }

    @Test
    fun settingsAmoledScreenshot() = runComposeUiTest {
        val amoledPreferences = AppearancePreferences(themeMode = ThemeMode.AMOLED)
        val dependencies = FakeSettingsDependenciesV2(initial = amoledPreferences)
        setContent {
            Host(
                appearance = SettingsAppearanceV2(
                    themeMode = ThreadThemeModeV2.Amoled,
                    density = ThreadDensityV2.Comfortable,
                ),
                dependencies = dependencies,
                initialState = SettingsStateV2(
                    preferences = amoledPreferences,
                    themeSelection = ThemeChoiceV2.Amoled,
                    lastSaved = SettingsSnapshotV2(amoledPreferences, ThemeChoiceV2.Amoled),
                    loaded = true,
                    sources = testSettingsSources,
                    sourcesLoaded = true,
                ),
            )
        }
        waitForIdle()
        onNodeWithTag("v2-settings-page").assertExists()
        openSection(SettingsSectionIdV2.Appearance)
        onNodeWithText("AMOLED").assertExists()

        writePng(
            onNodeWithTag("workbench-shell").captureToImage(),
            "settings-amoled.png",
        )
    }

    @Test
    fun settingsNetworkScreenshot() = runComposeUiTest {
        val network = NetworkSettingsV2(
            provider = NetworkDohProviderV2.Cloudflare,
            customUrl = "https://doh.example/dns-query",
            imageCdnEnabled = true,
            imageCdnBase = "https://cdn.example.test",
        )
        val dependencies = FakeSettingsDependenciesV2(initialNetwork = network)
        setContent {
            Host(
                appearance = SettingsAppearanceV2(
                    themeMode = ThreadThemeModeV2.Paper,
                    density = ThreadDensityV2.Comfortable,
                ),
                dependencies = dependencies,
                initialState = SettingsStateV2(
                    loaded = true,
                    sources = testSettingsSources,
                    sourcesLoaded = true,
                    network = loadedNetworkState(network),
                ),
            )
        }
        waitForIdle()

        openSection(SettingsSectionIdV2.Network)
        // Run the diagnostic so the captured row shows a result instead of an empty state.
        onNodeWithTag("settings-doh-test").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("104.21.16.1", substring = true).assertExists()
        // Bring the measured result and the CDN controls into the captured viewport.
        onNodeWithTag("settings-image-cdn").performScrollTo()
        waitForIdle()

        writePng(
            onNodeWithTag("workbench-shell").captureToImage(),
            "settings-network-desktop.png",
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
        assertTrue(colors.size > 1, "$name is a flat fill; the page did not render")

        val directory = File("build/reports/v2-screenshots")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
