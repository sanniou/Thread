@file:Suppress("DEPRECATION")

package ai.saniou.coreui.atoms

import ai.saniou.coreui.foundation.threadRadius
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.core_ui.generated.resources.Res
import thread.core_ui.generated.resources.s_84fcd70d42

/** Visual appearance of a [ThreadTextField]. */
enum class ThreadTextFieldAppearance { Outlined, Filled, Borderless, Search }

/**
 * The single text input of the product.
 *
 * Appearance is a parameter instead of four separate components, so focus,
 * padding, error state and supporting text never drift. Labels are plain
 * parameters; the component adds no copy of its own.
 *
 * [readOnly] keeps the field focusable and selectable (copy/paste, dropdown
 * anchors) while refusing edits; it is distinct from [enabled] = false, which
 * removes focus and dims the container. A read-only field starts no IME
 * session, so it never covers a dropdown menu with a keyboard.
 */
@Composable
fun ThreadTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    appearance: ThreadTextFieldAppearance = ThreadTextFieldAppearance.Outlined,
    label: String? = null,
    placeholder: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    shape: Shape? = null,
) {
    val resolvedShape = shape ?: MaterialTheme.threadRadius.inputShape()
    val supporting: (@Composable () -> Unit)? = supportingText?.let { text ->
        { Text(text = text, style = MaterialTheme.typography.bodySmall) }
    }
    val labelSlot: (@Composable () -> Unit)? = label?.let { text ->
        { Text(text = text) }
    }
    val placeholderSlot: (@Composable () -> Unit)? = placeholder?.let { text ->
        { Text(text = text) }
    }

    if (appearance == ThreadTextFieldAppearance.Filled) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier.fillMaxWidth(),
            enabled = enabled,
            readOnly = readOnly,
            isError = isError,
            singleLine = singleLine,
            textStyle = textStyle,
            shape = resolvedShape,
            label = labelSlot,
            placeholder = placeholderSlot,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            supportingText = supporting,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                errorIndicatorColor = MaterialTheme.colorScheme.error,
            ),
        )
    } else {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier.fillMaxWidth(),
            enabled = enabled,
            readOnly = readOnly,
            isError = isError,
            singleLine = singleLine,
            textStyle = textStyle,
            shape = resolvedShape,
            label = labelSlot,
            placeholder = placeholderSlot,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            supportingText = supporting,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = if (appearance == ThreadTextFieldAppearance.Borderless) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.primary
                },
                unfocusedBorderColor = if (appearance == ThreadTextFieldAppearance.Borderless) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                },
                disabledBorderColor = if (appearance == ThreadTextFieldAppearance.Borderless) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
                },
                focusedContainerColor = if (appearance == ThreadTextFieldAppearance.Filled ||
                    appearance == ThreadTextFieldAppearance.Search
                ) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    Color.Transparent
                },
                unfocusedContainerColor = if (appearance == ThreadTextFieldAppearance.Filled ||
                    appearance == ThreadTextFieldAppearance.Search
                ) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    Color.Transparent
                },
                disabledContainerColor = Color.Transparent,
            ),
        )
    }
}

/**
 * Search input: pill shape, search glyph, and a clear affordance once the query
 * is non-empty. The IME exposes a Search key (not the neutral default action),
 * and that key press is forwarded through [onSearch].
 */
@Composable
fun ThreadSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    onSearch: (() -> Unit)? = null,
) {
    val clearLabel = stringResource(Res.string.s_84fcd70d42)
    ThreadTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        appearance = ThreadTextFieldAppearance.Search,
        placeholder = placeholder,
        enabled = enabled,
        shape = MaterialTheme.threadRadius.chipShape(),
        // ImeAction.Search is what makes `onSearch` reachable: with the default
        // (ImeAction.Default) the IME only ever dispatches onDone/onNext and the
        // onSearch branch below stays dead.
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = { onSearch?.invoke() },
        ),
        leadingIcon = {
            Box(Modifier.size(20.dp)) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        trailingIcon = if (value.isNotEmpty() && enabled) {
            {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = clearLabel,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            null
        },
    )
}
