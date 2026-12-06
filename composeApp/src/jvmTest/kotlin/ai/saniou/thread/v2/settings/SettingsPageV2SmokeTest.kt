package ai.saniou.thread.v2.settings

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.domain.model.settings.ThemeMode
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Render smoke for the real Settings page with the fake port. Both requested
 * widths are exercised; assertions are about controls being present and wired,
 * not pixel goldens.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsPageV2SmokeTest {

    private fun androidx.compose.ui.test.ComposeUiTest.openSection(
        section: SettingsSectionIdV2,
    ) {
        onNodeWithTag("settings-hub-section-${section.name}").performClick()
        waitForIdle()
    }

    @Composable
    private fun Host(
        width: Dp,
        height: Dp,
        dependencies: SettingsDependenciesV2,
    ) {
        V2TestTheme(width = width, height = height) {
            SettingsScreenV2(dependencies = dependencies)
        }
    }

    @Test
    fun desktopRendersTheSearchableIndexAndTheDefaultSection() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp, FakeSettingsDependenciesV2()) }
        waitForIdle()

        onNodeWithTag("v2-settings-page").assertExists()
        onNodeWithTag("settings-hub-search").assertExists()
        SettingsSectionIdV2.entries.forEach { section ->
            onNodeWithTag("settings-hub-section-${section.name}").assertExists()
        }

        // Master-detail defaults to 外观 without a click.
        onNodeWithText("主题").assertExists()
        onNodeWithText("跟随系统").assertExists()
        onNodeWithText("Paper").assertExists()
        onNodeWithText("Graphite").assertExists()
        onNodeWithText("AMOLED").assertExists()
        onNodeWithText("密度").assertExists()
        onNodeWithText("字号").assertExists()
        onNodeWithTag("settings-font-scale-preview").assertExists()
        onNodeWithTag("settings-motion").assertExists()

        openSection(SettingsSectionIdV2.Reading)
        onNodeWithText("阅读宽度").assertExists()
        onNodeWithText("760 dp").assertExists()
        onNodeWithText("行高").assertExists()
        onNodeWithText("1.65").assertExists()

        openSection(SettingsSectionIdV2.Network)
        onNodeWithTag("settings-network").assertExists()
        onNodeWithText("DoH 解析服务").assertExists()
        onNodeWithTag("settings-doh-test").assertExists()
        onNodeWithTag("settings-image-cdn").assertExists()
        onNodeWithTag("settings-proxy-type").assertExists()
        onNodeWithTag("settings-network-engine-health").assertExists()

        openSection(SettingsSectionIdV2.Sources)
        onNodeWithText("贴吧").assertExists()
        onNodeWithText("Linux.do").assertExists()

        openSection(SettingsSectionIdV2.About)
        onNodeWithText(ThreadBuildInfoV2.VERSION).assertExists()
        onNodeWithText(ThreadBuildInfoV2.BUILD).assertExists()
        onNodeWithTag("settings-licenses-open").assertExists()
        onNodeWithTag("settings-diagnostics-open").assertExists()
        onNodeWithTag("settings-releases-open").assertExists()
    }

    @Test
    fun phoneDrillsFromTheIndexIntoOneSectionAndBack() = runComposeUiTest {
        setContent { Host(390.dp, 844.dp, FakeSettingsDependenciesV2()) }
        waitForIdle()

        onNodeWithTag("v2-settings-page").assertExists()
        onNodeWithTag("settings-hub-search").assertExists()
        // The index is a list of sections, not the appearance rows.
        onNodeWithText("主题").assertDoesNotExist()

        onNodeWithTag("settings-hub-section-Appearance").performClick()
        waitForIdle()
        onNodeWithText("主题").assertExists()
        onNodeWithText("AMOLED").assertExists()

        // Back returns to the index, not out of Settings.
        onNodeWithTag("settings-hub-back").performClick()
        waitForIdle()
        onNodeWithTag("settings-hub-section-Reading").performClick()
        waitForIdle()
        onNodeWithTag("settings-line-height").performScrollTo().assertExists()
    }

    @Test
    fun searchingSettingsFiltersRowsAndNavigatesToTheirSection() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp, FakeSettingsDependenciesV2()) }
        waitForIdle()

        onNodeWithTag("settings-hub-search-input").performTextInput("行高")
        waitForIdle()
        // Only the matching row is listed; section names alone do not match "行高".
        onNodeWithTag("settings-hub-result-Reading-行高").assertExists()
        onNodeWithTag("settings-hub-result-Appearance-主题").assertDoesNotExist()

        onNodeWithTag("settings-hub-result-Reading-行高").performClick()
        waitForIdle()

        onNodeWithTag("settings-line-height").performScrollTo().assertExists()
        // Selecting a result clears the query so the index returns to its tree.
        onNodeWithText("没有匹配的设置").assertDoesNotExist()
    }

    @Test
    fun searchingAnUnknownSettingSaysSo() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp, FakeSettingsDependenciesV2()) }
        waitForIdle()

        onNodeWithTag("settings-hub-search-input").performTextInput("zzz-not-a-setting")
        waitForIdle()
        onNodeWithTag("settings-hub-empty").assertExists()
    }

    @Test
    fun choosingAmoledPersistsAmoledAndKeepsTheSegmentSelected() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()

        onNodeWithText("AMOLED").performClick()
        waitForIdle()

        assertEquals(ThemeMode.AMOLED, dependencies.saved.last().themeMode)
        onNodeWithText("AMOLED").assertIsSelected()
        onNodeWithText("设置已保存").assertExists()
    }

    @Test
    fun resetAsksForConfirmationAndCallsThePort() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(initial = DarkPreferences)
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()

        onNodeWithTag("settings-reset").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("恢复默认配置？").assertExists()

        onNodeWithText("取消").performClick()
        waitForIdle()
        onNodeWithText("恢复默认配置？").assertDoesNotExist()

        onNodeWithTag("settings-reset").performScrollTo().performClick()
        waitForIdle()
        onNodeWithTag("settings-reset-confirm").performClick()
        waitForIdle()

        assertEquals(1, dependencies.resetCount)
        onNodeWithText("已恢复默认配置").assertExists()
    }

    /* --------------------------------------------------------------------- */
    /* Network section                                                       */
    /* --------------------------------------------------------------------- */

    @Test
    fun choosingADohProviderPersistsItImmediately() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()
        openSection(SettingsSectionIdV2.Network)

        onNodeWithTag("settings-doh-cloudflare").performScrollTo().performClick()
        waitForIdle()

        assertEquals(NetworkDohProviderV2.Cloudflare, dependencies.savedNetwork.last().provider)
        onNodeWithText("网络设置已保存").assertExists()
    }

    @Test
    fun customProviderRevealsTheEndpointFieldAndItsValidation() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()
        openSection(SettingsSectionIdV2.Network)

        onNodeWithTag("settings-doh-custom").performScrollTo().performClick()
        waitForIdle()

        onNodeWithTag("settings-doh-custom-field").assertExists()
        // An empty custom endpoint is invalid, so the inline error is already visible.
        onNodeWithText("请输入自定义 DoH 地址").assertExists()

        onNodeWithTag("settings-doh-custom-input")
            .performTextInput("dns.example/dns-query")
        waitForIdle()
        onNodeWithText("地址必须以 https:// 开头").assertExists()
        onNodeWithTag("settings-doh-custom-save").assertIsNotEnabled()

        onNodeWithTag("settings-doh-custom-input").performTextClearance()
        onNodeWithTag("settings-doh-custom-input")
            .performTextInput("https://dns.example/dns-query")
        waitForIdle()

        onNodeWithText("地址必须以 https:// 开头").assertDoesNotExist()
        onNodeWithTag("settings-doh-custom-save").assertIsEnabled()
    }

    @Test
    fun savingACustomEndpointWritesItThroughThePort() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()
        openSection(SettingsSectionIdV2.Network)

        onNodeWithTag("settings-doh-custom").performScrollTo().performClick()
        waitForIdle()
        onNodeWithTag("settings-doh-custom-input")
            .performTextInput("https://dns.example/dns-query")
        waitForIdle()
        onNodeWithTag("settings-doh-custom-save").performScrollTo().performClick()
        waitForIdle()

        assertEquals(
            "https://dns.example/dns-query",
            dependencies.savedNetwork.last().customUrl,
        )
        onNodeWithText("网络设置已保存").assertExists()
    }

    @Test
    fun theResolutionTestShowsTheRealAddresses() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()
        openSection(SettingsSectionIdV2.Network)

        onNodeWithTag("settings-doh-cloudflare").performScrollTo().performClick()
        waitForIdle()
        onNodeWithTag("settings-doh-test").performScrollTo().performClick()
        waitForIdle()

        assertEquals(
            listOf(NetworkDohProviderV2.Cloudflare to ""),
            dependencies.testedDoh,
        )
        onNodeWithTag("settings-doh-result").assertExists()
        onNodeWithText("Cloudflare · linux.do → 104.21.16.1, 172.67.160.1 · 42 ms")
            .assertExists()
    }

    @Test
    fun theResolutionTestShowsTheProviderError() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialNetwork = NetworkSettingsV2(provider = NetworkDohProviderV2.Google),
            dohTestResult = Result.failure(
                IllegalStateException("DoH provider Google returned HTTP 503"),
            ),
        )
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()
        openSection(SettingsSectionIdV2.Network)

        onNodeWithTag("settings-doh-test").performScrollTo().performClick()
        waitForIdle()

        onNodeWithText("DoH provider Google returned HTTP 503").assertExists()
    }

    @Test
    fun theCdnToggleSavesImmediatelyAndRevealsTheOptionalBase() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()
        openSection(SettingsSectionIdV2.Network)

        onNodeWithTag("settings-image-cdn").performScrollTo()
        onNodeWithText("开启").performScrollTo().performClick()
        waitForIdle()

        assertTrue(dependencies.savedNetwork.last().imageCdnEnabled)
        onNodeWithTag("settings-image-cdn-base-field").performScrollTo().assertExists()
    }

    @Test
    fun anInvalidCdnBaseIsRejectedInline() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialNetwork = NetworkSettingsV2(imageCdnEnabled = true),
        )
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()
        openSection(SettingsSectionIdV2.Network)

        onNodeWithTag("settings-image-cdn-base-input").performScrollTo()
            .performTextInput("cdn.example.test")
        waitForIdle()

        onNodeWithText("地址必须以 https:// 开头").assertExists()
        onNodeWithTag("settings-image-cdn-base-save").performScrollTo().performClick()
        waitForIdle()

        assertTrue(dependencies.savedNetwork.isEmpty(), "an invalid base must not be persisted")
    }

    /* --------------------------------------------------------------------- */
    /* Storage / About                                                       */
    /* --------------------------------------------------------------------- */

    @Test
    fun clearOnExitToggleWritesTheStoredPreference() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()
        openSection(SettingsSectionIdV2.Storage)

        onNodeWithTag("settings-storage-clear-on-exit").performScrollTo().assertExists()
        onNodeWithText("开启").performScrollTo().performClick()
        waitForIdle()

        assertEquals(
            true,
            dependencies.savedStoragePrefs.last().clearImageCacheOnExit,
        )
        onNodeWithText("退出时将清空图片缓存").assertExists()
    }

    @Test
    fun licensesSheetListsTheDeclaredDependencies() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp, FakeSettingsDependenciesV2()) }
        waitForIdle()
        openSection(SettingsSectionIdV2.About)

        onNodeWithTag("settings-licenses-open").performScrollTo().performClick()
        waitForIdle()

        onNodeWithTag("settings-licenses-sheet").assertExists()
        onNodeWithText("Kodein DI").assertExists()
        onNodeWithText("MPL-2.0").assertExists()
    }

    @Test
    fun diagnosticsSheetRendersTheRealSnapshot() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp, FakeSettingsDependenciesV2()) }
        waitForIdle()
        openSection(SettingsSectionIdV2.About)

        onNodeWithTag("settings-diagnostics-open").performScrollTo().performClick()
        waitForIdle()

        onNodeWithTag("settings-diagnostics-sheet").assertExists()
        onNodeWithTag("settings-diagnostics-0").assertExists()
        onNodeWithTag("settings-diagnostics-9").assertExists()
        onNodeWithTag("settings-diagnostics-copy").assertExists()
    }
}
