package ai.saniou.thread.feature

import ai.saniou.coreui.v2.theme.ThreadWindowGeometryV2
import ai.saniou.thread.feature.home.WorkbenchHomePage
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Home is content-first: sections in a fixed order at every width, no KPI hero,
 * one compose affordance and a deterministic J/K focus walk across sections.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchHomePageTest {

    @Test
    fun desktopRendersAllFourSectionsAndCompose() = runComposeUiTest {
        setContent {
            WorkbenchTestTheme(ThreadWindowGeometryV2.Desktop) {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchHomePage(state = testHomeState())
                }
            }
        }
        waitForIdle()

        onNodeWithText("继续阅读").assertIsDisplayed()
        onNodeWithText("继续阅读：第一篇").assertIsDisplayed()
        onNodeWithText("未读").assertIsDisplayed()
        onNodeWithText("动态").assertExists()
        onNodeWithText("发现").assertExists()
        onNodeWithTag("workbench-home-compose").assertExists()
        // Desktop renders vertical continue rows, not the phone card rail.
        onNodeWithTag("workbench-home-continue-row").assertDoesNotExist()
    }

    @Test
    fun tabletRendersSectionsWithoutPhoneRail() = runComposeUiTest {
        setContent {
            WorkbenchTestTheme(ThreadWindowGeometryV2.Tablet) {
                Box(Modifier.size(1024.dp, 768.dp)) {
                    WorkbenchHomePage(state = testHomeState())
                }
            }
        }
        waitForIdle()

        onNodeWithText("继续阅读").assertIsDisplayed()
        onNodeWithText("未读").assertExists()
        onNodeWithText("动态").assertExists()
        onNodeWithText("发现").assertExists()
        onNodeWithTag("home-row-continue:c1").assertExists()
        onNodeWithTag("workbench-home-continue-row").assertDoesNotExist()
    }

    @Test
    fun phoneRendersHorizontalContinueCardsAndAllSections() = runComposeUiTest {
        setContent {
            WorkbenchTestTheme(ThreadWindowGeometryV2.Phone) {
                Box(Modifier.size(390.dp, 844.dp)) {
                    WorkbenchHomePage(state = testHomeState())
                }
            }
        }
        waitForIdle()

        onNodeWithTag("workbench-home-continue-row").assertExists()
        onNodeWithText("继续阅读").assertExists()
        onNodeWithText("未读").assertExists()
        onNodeWithText("动态").assertExists()
        onNodeWithText("发现").assertExists()
        onNodeWithTag("home-row-continue:c1").assertExists()
        onNodeWithTag("workbench-home-compose").assertExists()
    }

    @Test
    fun keyboardWalkFollowsVisualSectionOrder() = runComposeUiTest {
        setContent {
            WorkbenchTestTheme(ThreadWindowGeometryV2.Desktop) {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchHomePage(state = testHomeState())
                }
            }
        }
        waitForIdle()

        val root = onNodeWithTag("workbench-home")
        root.requestFocus()

        root.performKeyInput { pressKey(Key.J) }
        onNodeWithTag("home-row-continue:c1").assertIsFocused()

        root.performKeyInput { pressKey(Key.J) }
        onNodeWithTag("home-row-continue:c2").assertIsFocused()

        root.performKeyInput { pressKey(Key.J) }
        onNodeWithTag("home-row-unread:tieba").assertIsFocused()

        root.performKeyInput { pressKey(Key.K) }
        onNodeWithTag("home-row-continue:c2").assertIsFocused()

        root.performKeyInput { pressKey(Key.K) }
        root.performKeyInput { pressKey(Key.K) }
        onNodeWithTag("home-row-continue:c1").assertIsFocused()
    }

    @Test
    fun enterActivatesTheFocusedRow() = runComposeUiTest {
        var opened = ""
        setContent {
            WorkbenchTestTheme(ThreadWindowGeometryV2.Desktop) {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchHomePage(
                        state = testHomeState(),
                        onContinue = { opened = it.id },
                    )
                }
            }
        }
        waitForIdle()

        val root = onNodeWithTag("workbench-home")
        root.requestFocus()
        root.performKeyInput { pressKey(Key.J) }
        onNodeWithTag("home-row-continue:c1")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Enter) }

        assertEquals("c1", opened)
    }

    @Test
    fun loadingStateShowsSkeletonSectionsAndNoEmptyState() = runComposeUiTest {
        setContent {
            WorkbenchTestTheme(ThreadWindowGeometryV2.Desktop) {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchHomePage(state = testLoadingHomeState())
                }
            }
        }
        waitForIdle()

        onNodeWithTag("workbench-home-loading").assertExists()
        onNodeWithTag("workbench-home-empty").assertDoesNotExist()
        onNodeWithText("继续阅读").assertExists()
        onNodeWithTag("workbench-home-compose").assertDoesNotExist()
    }

    @Test
    fun firstRunStateShowsSetupEmptyState() = runComposeUiTest {
        setContent {
            WorkbenchTestTheme(ThreadWindowGeometryV2.Desktop) {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchHomePage(state = testEmptyHomeState())
                }
            }
        }
        waitForIdle()

        onNodeWithTag("workbench-home-empty").assertExists()
        onNodeWithText("还没有内容").assertExists()
        onNodeWithText("添加来源").assertExists()
        onNodeWithTag("workbench-home-compose").assertDoesNotExist()
    }

    @Test
    fun errorKeepsCachedSectionsAndShowsBanner() = runComposeUiTest {
        setContent {
            WorkbenchTestTheme(ThreadWindowGeometryV2.Desktop) {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchHomePage(state = testHomeState().copy(error = "refresh failed"))
                }
            }
        }
        waitForIdle()

        onNodeWithTag("workbench-home-error").assertExists()
        onNodeWithText("继续阅读：第一篇").assertExists()
        onNodeWithTag("workbench-home-empty").assertDoesNotExist()
    }
}
