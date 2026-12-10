package ai.saniou.coreui.design.primitives

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/**
 * `secret = true` must paint bullets while leaving the field's value untouched.
 *
 * The regression: the login form used a plain single-line field, so a typed password was
 * painted verbatim. The protection must live in the primitive, not in a per-page habit.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadFieldSecretTest {

    private companion object {
        const val Field = "secret-field"
        const val MaskedField = "masked-field"
        const val BulletField = "bullet-field"
    }

    @Test
    fun aSecretFieldPaintsBulletsButKeepsTheTypedValue() = runComposeUiTest {
        var value by mutableStateOf("")
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier.size(width = 240.dp, height = 44.dp).testTag(Field),
                    secret = true,
                    fieldContentDescription = Field,
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription(Field).performTextInput("hunter2")
        waitForIdle()

        // The callback holds the real credential: masking is presentation only.
        assertEquals("hunter2", value)
        // Semantics carry the transformed text (bullets) and flag the node as a password.
        // `Text` is the painted content: bullets, never the typed characters. The raw
        // value stays in `EditableText` (the input pipeline needs it), so the pixel test
        // below is what proves the visible field carries no plaintext.
        onNodeWithContentDescription(Field)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
            .assertTextEquals("•••••••")
    }

    /**
     * Pixels, not just semantics: a secret field showing seven characters must be
     * indistinguishable from a field literally holding that many bullets.
     */
    @Test
    fun aSecretFieldRendersExactlyBullets() = runComposeUiTest {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                Column(Modifier.fillMaxSize()) {
                    ThreadField(
                        value = "hunter2",
                        onValueChange = {},
                        modifier = Modifier.size(width = 240.dp, height = 44.dp).testTag(MaskedField),
                        secret = true,
                    )
                    ThreadField(
                        value = "•••••••",
                        onValueChange = {},
                        modifier = Modifier.size(width = 240.dp, height = 44.dp).testTag(BulletField),
                    )
                }
            }
        }
        waitForIdle()

        val masked = onNodeWithTag(MaskedField).captureToImage().toAwtImage()
        val bullets = onNodeWithTag(BulletField).captureToImage().toAwtImage()
        assertEquals(bullets.width, masked.width)
        assertEquals(bullets.height, masked.height)
        assertContentEquals(
            bullets.getRGB(0, 0, bullets.width, bullets.height, null, 0, bullets.width),
            masked.getRGB(0, 0, masked.width, masked.height, null, 0, masked.width),
            "a secret field must paint mask glyphs, never the typed characters",
        )
    }

    @Test
    fun aPlainFieldStillPaintsItsValue() = runComposeUiTest {
        var value by mutableStateOf("")
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier.fillMaxSize().testTag(Field),
                    fieldContentDescription = Field,
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription(Field).performTextInput("hunter2")
        waitForIdle()

        onNodeWithContentDescription(Field).assertTextEquals("hunter2")
        onNodeWithContentDescription(Field)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Password))
    }
}
