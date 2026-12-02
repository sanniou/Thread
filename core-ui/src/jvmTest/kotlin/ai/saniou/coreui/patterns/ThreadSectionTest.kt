package ai.saniou.coreui.patterns

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ThreadSectionTest {

    @Test
    fun titleDescriptionAndContentRender() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadSection(
                    title = "Account",
                    description = "Synced across sources",
                ) {
                    androidx.compose.material3.Text("row-one")
                    androidx.compose.material3.Text("row-two")
                }
            }
        }

        onNodeWithText("Account").assertIsDisplayed()
        onNodeWithText("Synced across sources").assertIsDisplayed()
        onNodeWithText("row-one").assertIsDisplayed()
        onNodeWithText("row-two").assertIsDisplayed()
    }

    @Test
    fun optionalDescriptionIsAbsentWhenNull() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadSection(title = "Account") {
                    androidx.compose.material3.Text("row")
                }
            }
        }

        onNodeWithText("Account").assertIsDisplayed()
        onNodeWithText("Synced across sources").assertDoesNotExist()
    }

    @Test
    fun showDividerChangesTheSectionHeight() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Box(Modifier.width(240.dp)) {
                    androidx.compose.foundation.layout.Column {
                        ThreadSection(
                            title = "With divider",
                            modifier = Modifier.testTag("with-divider"),
                        ) {
                            androidx.compose.material3.Text("same-body")
                        }
                        ThreadSection(
                            title = "Without divider",
                            modifier = Modifier.testTag("without-divider"),
                            showDivider = false,
                        ) {
                            androidx.compose.material3.Text("same-body")
                        }
                    }
                }
            }
        }

        val withDivider = onNodeWithTag("with-divider").getUnclippedBoundsInRoot()
        val withoutDivider = onNodeWithTag("without-divider").getUnclippedBoundsInRoot()
        assertTrue(
            (withDivider.bottom - withDivider.top) > (withoutDivider.bottom - withoutDivider.top),
            "showDivider should add the divider + top inset: $withDivider vs $withoutDivider",
        )
    }
}
