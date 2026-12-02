package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ThreadSkeletonTest {

    private val flatBrush = SolidColor(Color.Gray)

    @Test
    fun lineDefaultsToFourteenDp() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Column {
                    ThreadSkeleton(
                        modifier = Modifier.testTag("line"),
                        brush = flatBrush,
                    )
                    ThreadSkeleton(
                        modifier = Modifier.testTag("line-wide"),
                        width = 120.dp,
                        brush = flatBrush,
                    )
                }
            }
        }

        onNodeWithTag("line").assertHeightIsEqualTo(14.dp)
        onNodeWithTag("line-wide").assertHeightIsEqualTo(14.dp)
        onNodeWithTag("line-wide").assertWidthIsEqualTo(120.dp)
    }

    @Test
    fun blockAndCircleUseTheirDefaultSizes() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Column {
                    ThreadSkeleton(
                        modifier = Modifier.testTag("block"),
                        shape = ThreadSkeletonShape.Block,
                        brush = flatBrush,
                    )
                    ThreadSkeleton(
                        modifier = Modifier.testTag("circle"),
                        shape = ThreadSkeletonShape.Circle,
                        brush = flatBrush,
                    )
                }
            }
        }

        onNodeWithTag("block").assertHeightIsEqualTo(72.dp)
        onNodeWithTag("circle").assertHeightIsEqualTo(40.dp)
        onNodeWithTag("circle").assertWidthIsEqualTo(40.dp)
    }

    @Test
    fun explicitSizesOverrideShapeDefaults() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Column {
                    ThreadSkeleton(
                        modifier = Modifier.testTag("block"),
                        shape = ThreadSkeletonShape.Block,
                        height = 96.dp,
                        width = 48.dp,
                        brush = flatBrush,
                    )
                    ThreadSkeleton(
                        modifier = Modifier.testTag("circle"),
                        shape = ThreadSkeletonShape.Circle,
                        height = 24.dp,
                        brush = flatBrush,
                    )
                }
            }
        }

        onNodeWithTag("block").assertHeightIsEqualTo(96.dp)
        onNodeWithTag("block").assertWidthIsEqualTo(48.dp)
        onNodeWithTag("circle").assertHeightIsEqualTo(24.dp)
        onNodeWithTag("circle").assertWidthIsEqualTo(24.dp)
    }
}
