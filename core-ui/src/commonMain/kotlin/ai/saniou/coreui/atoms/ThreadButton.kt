package ai.saniou.coreui.atoms

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import ai.saniou.coreui.foundation.threadRadius
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Emphasis level of a [ThreadButton]. */
enum class ThreadButtonVariant { Primary, Secondary, Tertiary, Ghost, Danger }

/** Height and paddings of a [ThreadButton]. */
enum class ThreadButtonSize(
    val minHeight: Dp,
    internal val horizontalPadding: Dp,
    internal val verticalPadding: Dp,
    internal val progressSize: Dp,
) {
    Sm(minHeight = 36.dp, horizontalPadding = 12.dp, verticalPadding = 6.dp, progressSize = 16.dp),
    Md(minHeight = 40.dp, horizontalPadding = 16.dp, verticalPadding = 8.dp, progressSize = 18.dp),
    Lg(minHeight = 48.dp, horizontalPadding = 24.dp, verticalPadding = 10.dp, progressSize = 20.dp),
    ;

    internal val contentPadding: PaddingValues
        get() = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding)

    @Composable
    internal fun textStyle(): TextStyle = when (this) {
        Sm -> MaterialTheme.typography.labelMedium
        Md -> MaterialTheme.typography.labelLarge
        Lg -> MaterialTheme.typography.titleMedium
    }
}

/**
 * The single button of the product.
 *
 * Two overloads exist on purpose: either the caller passes [text], or a custom
 * [content] slot, so an empty button cannot be produced by a null label.
 * [loading] disables interaction and replaces the label with a progress ring.
 */
@Composable
fun ThreadButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    variant: ThreadButtonVariant = ThreadButtonVariant.Primary,
    size: ThreadButtonSize = ThreadButtonSize.Md,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    ThreadButtonContent(
        onClick = onClick,
        modifier = modifier,
        variant = variant,
        size = size,
        enabled = enabled,
        loading = loading,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
    ) {
        Text(text = text, style = size.textStyle(), maxLines = 1)
    }
}

/**
 * Custom-content overload of [ThreadButton]; use when the label needs richer
 * markup than a single string (badges, counts, keyboard hints).
 */
@Composable
fun ThreadButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ThreadButtonVariant = ThreadButtonVariant.Primary,
    size: ThreadButtonSize = ThreadButtonSize.Md,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    ThreadButtonContent(
        onClick = onClick,
        modifier = modifier,
        variant = variant,
        size = size,
        enabled = enabled,
        loading = loading,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        content = content,
    )
}

@Composable
private fun ThreadButtonContent(
    onClick: () -> Unit,
    modifier: Modifier,
    variant: ThreadButtonVariant,
    size: ThreadButtonSize,
    enabled: Boolean,
    loading: Boolean,
    leadingIcon: (@Composable () -> Unit)?,
    trailingIcon: (@Composable () -> Unit)?,
    content: @Composable RowScope.() -> Unit,
) {
    val clickable = enabled && !loading
    val buttonModifier = modifier
        .heightIn(min = size.minHeight)
        .then(if (loading) Modifier.semantics { disabled() } else Modifier)
    val slot: @Composable RowScope.() -> Unit = {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(size.progressSize),
                strokeWidth = 2.dp,
                color = loadingIndicatorColor(variant),
            )
        } else {
            leadingIcon?.invoke()
        }
        if (loading || leadingIcon != null) {
            Spacer(Modifier.width(8.dp))
        }
        content()
        if (!loading && trailingIcon != null) {
            Spacer(Modifier.width(8.dp))
            trailingIcon()
        }
    }

    when (variant) {
        ThreadButtonVariant.Primary -> Button(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = clickable,
            shape = MaterialTheme.threadRadius.cardShape(),
            colors = ButtonDefaults.buttonColors(),
            contentPadding = size.contentPadding,
            content = slot,
        )

        ThreadButtonVariant.Secondary -> OutlinedButton(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = clickable,
            shape = MaterialTheme.threadRadius.cardShape(),
            colors = ButtonDefaults.outlinedButtonColors(),
            contentPadding = size.contentPadding,
            content = slot,
        )

        ThreadButtonVariant.Tertiary -> FilledTonalButton(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = clickable,
            shape = MaterialTheme.threadRadius.cardShape(),
            contentPadding = size.contentPadding,
            content = slot,
        )

        ThreadButtonVariant.Ghost -> TextButton(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = clickable,
            shape = MaterialTheme.threadRadius.cardShape(),
            contentPadding = size.contentPadding,
            content = slot,
        )

        ThreadButtonVariant.Danger -> Button(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = clickable,
            shape = MaterialTheme.threadRadius.cardShape(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
            contentPadding = size.contentPadding,
            content = slot,
        )
    }
}

@Composable
private fun loadingIndicatorColor(variant: ThreadButtonVariant): Color = when (variant) {
    ThreadButtonVariant.Primary -> MaterialTheme.colorScheme.onPrimary
    ThreadButtonVariant.Secondary, ThreadButtonVariant.Ghost -> MaterialTheme.colorScheme.primary
    ThreadButtonVariant.Tertiary -> MaterialTheme.colorScheme.onSecondaryContainer
    ThreadButtonVariant.Danger -> MaterialTheme.colorScheme.onError
}
