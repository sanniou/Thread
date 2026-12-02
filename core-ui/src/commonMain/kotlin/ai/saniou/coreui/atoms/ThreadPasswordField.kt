@file:Suppress("DEPRECATION")

package ai.saniou.coreui.atoms

import ai.saniou.coreui.foundation.ThreadBorders
import ai.saniou.coreui.foundation.threadRadius
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.core_ui.generated.resources.Res
import thread.core_ui.generated.resources.state_hide_password
import thread.core_ui.generated.resources.state_show_password

/**
 * Password input backed by [BasicSecureTextField].
 *
 * The plain value/onChange text-field overloads with `VisualTransformation` are
 * deprecated in Material 3 1.13, so secure input is state-based: the caller owns
 * a [TextFieldState] (`rememberTextFieldState()`), and this component only adds
 * the framed shell, label, supporting text, focus ring and visibility toggle.
 */
@Composable
fun ThreadPasswordField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    initiallyVisible: Boolean = false,
    showPasswordLabel: String = stringResource(Res.string.state_show_password),
    hidePasswordLabel: String = stringResource(Res.string.state_hide_password),
    keyboardOptions: KeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    onDone: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    var visible by remember { mutableStateOf(initiallyVisible) }
    val colors = MaterialTheme.colorScheme
    val borderColor = when {
        isError -> colors.error
        focused -> colors.primary
        else -> colors.outlineVariant.copy(alpha = ThreadBorders.softAlpha)
    }
    val textState = state.text

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.threadRadius.inputShape(),
        color = colors.surfaceContainerLow,
        border = BorderStroke(ThreadBorders.hairline, borderColor),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (label != null) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isError) colors.error else colors.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (textState.isEmpty() && placeholder != null) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    BasicSecureTextField(
                        state = state,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                        keyboardOptions = keyboardOptions,
                        onKeyboardAction = onDone?.let { done -> KeyboardActionHandler { _ -> done() } },
                        interactionSource = interactionSource,
                        textObfuscationMode = if (visible) {
                            TextObfuscationMode.Visible
                        } else {
                            TextObfuscationMode.Hidden
                        },
                        cursorBrush = SolidColor(colors.primary),
                    )
                }
                IconButton(
                    onClick = { visible = !visible },
                    enabled = enabled,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (visible) hidePasswordLabel else showPasswordLabel,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (supportingText != null) {
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) colors.error else colors.onSurfaceVariant,
                )
            }
        }
    }
}
