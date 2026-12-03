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
    fun desktopRendersEverySectionAndTheThemeSegments() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp, FakeSettingsDependenciesV2()) }
        waitForIdle()

        onNodeWithTag("v2-settings-page").assertExists()
        onNodeWithText("外观").assertExists()
        onNodeWithText("主题").assertExists()
        onNodeWithText("Paper").assertExists()
        onNodeWithText("Graphite").assertExists()
        onNodeWithText("AMOLED").assertExists()
        onNodeWithText("密度").assertExists()
        onNodeWithText("舒适").assertExists()
        onNodeWithText("字号").assertExists()
        onNodeWithTag("settings-motion").assertExists()
        onNodeWithText("阅读宽度").assertExists()
        onNodeWithText("760 dp").assertExists()
        onNodeWithText("行高").assertExists()
        onNodeWithText("1.65").assertExists()
        onNodeWithText("来源").assertExists()
        onNodeWithText("贴吧").assertExists()
        onNodeWithText("Linux.do").assertExists()
        onNodeWithText("关于").assertExists()
        onNodeWithText(ThreadBuildInfoV2.VERSION).assertExists()
        onNodeWithText(ThreadBuildInfoV2.BUILD).assertExists()

        // Network section: real rows, an explicit honesty note, and the diagnostic.
        onNodeWithTag("settings-network").performScrollTo().assertExists()
        onNodeWithText("网络").assertExists()
        onNodeWithText("DoH 解析服务").assertExists()
        onNodeWithText("Cloudflare").assertExists()
        onNodeWithText("自定义").assertExists()
        onNodeWithTag("settings-doh-test").assertExists()
        onNodeWithTag("settings-image-cdn").assertExists()
        onNodeWithText("图片 CDN 加速").assertExists()
        // Engine-backed rows: proxy controls and the real resolution diagnostics.
        onNodeWithTag("settings-proxy-type").performScrollTo().assertExists()
        onNodeWithText("代理").assertExists()
        onNodeWithTag("settings-network-engine-health").assertExists()
        onNodeWithText("引擎解析").assertExists()
        // The notice must state what is wired and what the engines cannot do.
        onNodeWithText(
            "DoH 已接入 HTTP 引擎（JVM/Android）",
            substring = true,
        ).assertExists()
    }

    @Test
    fun phoneRendersTheSameSectionsAsOneScrollableColumn() = runComposeUiTest {
        setContent { Host(390.dp, 844.dp, FakeSettingsDependenciesV2()) }
        waitForIdle()

        onNodeWithTag("v2-settings-page").assertExists()
        onNodeWithText("主题").assertExists()
        onNodeWithText("AMOLED").assertExists()
        onNodeWithText("阅读宽度").assertExists()
        onNodeWithText("行高").assertExists()
        onNodeWithText("来源").assertExists()
        onNodeWithText("A岛").assertExists()
        onNodeWithText("关于").assertExists()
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
        onNodeWithText("恢复默认外观？").assertExists()

        onNodeWithText("取消").performClick()
        waitForIdle()
        onNodeWithText("恢复默认外观？").assertDoesNotExist()

        onNodeWithTag("settings-reset").performScrollTo().performClick()
        waitForIdle()
        onNodeWithTag("settings-reset-confirm").performClick()
        waitForIdle()

        assertEquals(1, dependencies.resetCount)
        onNodeWithText("已恢复默认外观").assertExists()
    }

    /* --------------------------------------------------------------------- */
    /* Network section                                                       */
    /* --------------------------------------------------------------------- */

    @Test
    fun choosingADohProviderPersistsItImmediately() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()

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

        onNodeWithTag("settings-doh-test").performScrollTo().performClick()
        waitForIdle()

        onNodeWithText("DoH provider Google returned HTTP 503").assertExists()
    }

    @Test
    fun theCdnToggleSavesImmediatelyAndRevealsTheOptionalBase() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()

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

        onNodeWithTag("settings-image-cdn-base-input").performScrollTo()
            .performTextInput("cdn.example.test")
        waitForIdle()

        onNodeWithText("地址必须以 https:// 开头").assertExists()
        onNodeWithTag("settings-image-cdn-base-save").performScrollTo().performClick()
        waitForIdle()

        assertTrue(dependencies.savedNetwork.isEmpty(), "an invalid base must not be persisted")
    }
}
