package ai.saniou.thread.v2.settings

import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.operations.SourceHealth
import ai.saniou.thread.domain.model.operations.SourceOperationalState
import ai.saniou.thread.network.NetworkRequestLogEntry
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The network rows are only `done` if a v2 control reaches them. These tests drive the actual
 * Settings page and assert the port received the value — a control that renders but does not
 * dispatch would fail here.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsNetworkSectionsSmokeTest {

    private val directory = CdnDirectoryV2(
        hosts = testHosts,
        currentBase = "https://image.nmb.best",
    )

    private fun androidx.compose.ui.test.ComposeUiTest.openNetwork() {
        onNodeWithTag("settings-hub-section-Network").performClick()
        waitForIdle()
    }

    @Test
    fun theConsentGateIsAskableAndAnsweringItReachesThePort() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialCdn = CdnPayloadV2(directory = directory),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 2000.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        openNetwork()

        onNodeWithTag("settings-cdn-consent").performScrollTo().assertExists()
        onNodeWithTag("settings-cdn-consent-accept").performScrollTo().performClick()
        waitForIdle()

        val saved = dependencies.savedCdn.last()
        assertTrue(saved.mirrorsConsented, "accepting must consent to mirrors")
        assertTrue(saved.asked, "the answer must be recorded so the prompt does not repeat")
    }

    @Test
    fun keepingTheOfficialHostIsAnExplicitDecline() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialCdn = CdnPayloadV2(directory = directory),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 2000.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        openNetwork()

        onNodeWithTag("settings-cdn-consent-decline").performScrollTo().performClick()
        waitForIdle()

        val saved = dependencies.savedCdn.last()
        assertTrue(!saved.mirrorsConsented)
        assertTrue(saved.asked)
    }

    @Test
    fun aPublishedMirrorCanBePinnedOnceConsentWasGiven() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialCdn = CdnPayloadV2(
                directory = directory,
                settings = CdnSettingsV2(mirrorsConsented = true, asked = true),
            ),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 2000.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        openNetwork()

        onNodeWithText("best-mirror.test").performScrollTo().performClick()
        waitForIdle()

        assertEquals("https://best-mirror.test", dependencies.savedCdn.last().overrideBase)
    }

    @Test
    fun aCustomHostIsValidatedThenSaved() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialCdn = CdnPayloadV2(directory = directory),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 2000.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        openNetwork()

        val field = onNodeWithTag("settings-cdn-override-input").performScrollTo()
        field.performTextInput("http://insecure.test")
        waitForIdle()
        onNodeWithTag("settings-cdn-override-save").assertExists()
        onNodeWithText("地址必须以 https:// 开头").assertExists()

        onNodeWithTag("settings-cdn-override-input").performTextClearance()
        onNodeWithTag("settings-cdn-override-input").performTextInput("https://pinned.test")
        waitForIdle()
        onNodeWithTag("settings-cdn-override-save").performScrollTo().performClick()
        waitForIdle()

        assertEquals("https://pinned.test", dependencies.savedCdn.last().overrideBase)
    }

    @Test
    fun theProxyTestUsesTheTypedCandidate() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent {
            V2TestTheme(width = 1280.dp, height = 2200.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        openNetwork()

        onNodeWithText("HTTP").performScrollTo().performClick()
        waitForIdle()
        onNodeWithTag("settings-proxy-host-input").performScrollTo()
            .performTextInput("127.0.0.1")
        onNodeWithTag("settings-proxy-port-input").performScrollTo()
            .performTextInput("7890")
        waitForIdle()
        onNodeWithTag("settings-proxy-test").performScrollTo().assertIsEnabled().performClick()
        waitForIdle()

        val probed = dependencies.probedProxies.single()
        assertEquals("127.0.0.1", probed.host)
        assertEquals(7890, probed.port)
    }

    @Test
    fun theEdgeAndVpnRowsReachThePort() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent {
            V2TestTheme(width = 1280.dp, height = 2400.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        openNetwork()

        onNodeWithText("开启排序").performScrollTo().performClick()
        waitForIdle()
        assertTrue(
            dependencies.savedNetwork.last().edgeSelectionEnabled,
            "turning measured ordering on must reach the repository",
        )

        onNodeWithText("开启保护").performScrollTo().performClick()
        waitForIdle()
        assertTrue(
            dependencies.savedNetwork.last().vpnGuardEnabled,
            "turning the VPN guard on must reach the repository",
        )
    }

    @Test
    fun theEdgeOrderListShowsMeasurementsAndSaysWhenNothingWasMeasured() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialEdgeOrders = listOf(
                ai.saniou.thread.network.edge.EdgeOrderSnapshot(
                    host = "linux.do",
                    entries = listOf(
                        ai.saniou.thread.network.edge.EdgeOrderEntry("10.0.0.2", 12),
                        ai.saniou.thread.network.edge.EdgeOrderEntry("10.0.0.1", null),
                    ),
                    measuredAtMillis = 1_000,
                    expiresAtMillis = 61_000,
                ),
            ),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 2400.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        openNetwork()

        onNodeWithTag("settings-edge-order-linux.do").performScrollTo().assertExists()
        onNodeWithText("linux.do: 10.0.0.2 12ms → 10.0.0.1 未测量").assertExists()
    }

    @Test
    fun theVpnRowReportsTheAdaptersTheDetectorFound() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialVpn = ai.saniou.thread.network.vpn.VpnGuardSnapshot(
                guardEnabled = true,
                edgeSelectionEnabled = true,
                checkedAtMillis = 1_000,
                tunnels = listOf(
                    ai.saniou.thread.network.vpn.TunnelAdapter(
                        name = "utun3",
                        displayName = null,
                        kind = ai.saniou.thread.network.vpn.TunnelKind.Utun,
                    ),
                ),
            ),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 2400.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        openNetwork()

        // Opening the section already scans once; the button must add exactly one more.
        val beforeClick = dependencies.vpnRefreshCount
        onNodeWithTag("settings-vpn-check").performScrollTo().performClick()
        waitForIdle()

        assertEquals(beforeClick + 1, dependencies.vpnRefreshCount)
        onNodeWithText("检测到 utun3（utun）。").performScrollTo().assertExists()
    }

    @Test
    fun theRequestLogCanBeCopiedFromTheDiagnosticsSection() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialLog = listOf(
                NetworkRequestLogEntry(
                    method = "GET",
                    host = "linux.do",
                    path = "latest.json",
                    status = 200,
                    durationMillis = 12,
                    atEpochMillis = 1,
                ),
            ),
            initialOperations = OperationsSnapshot(
                sources = listOf(
                    SourceHealth(
                        id = "discourse",
                        name = "Linux.do",
                        kind = ContentSourceKind.FORUM,
                        state = SourceOperationalState.OFFLINE,
                        enabled = true,
                        primaryItemCount = 3,
                    ),
                ),
            ),
        )
        dependencies.copyEnabled = true
        setContent {
            V2TestTheme(width = 1280.dp, height = 2400.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        openNetwork()

        onNodeWithTag("settings-diagnostics-log-copy").performScrollTo().performClick()
        waitForIdle()

        assertTrue(
            dependencies.copiedTexts.single().contains("GET linux.do/latest.json 200"),
        )

        onNodeWithTag("settings-diagnostics-retry-discourse").performScrollTo().performClick()
        waitForIdle()

        assertEquals(listOf("discourse"), dependencies.retriedSources)
    }
}
