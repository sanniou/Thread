package ai.saniou.coreui.design.primitives

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme

/** Contract §4: single line / multiline / search. Label above, helper below. */
enum class ThreadFieldType { SingleLine, Multiline, Search }

/**
 * The thread text field.
 *
 * [errorMessage] replaces [helper] in `danger` and adds a 1dp `danger` outline;
 * both occupy the same one-line meta slot, so showing or clearing an error never
 * moves the layout. Built on `BasicTextField` so it inherits no Material colours.
 */
@Composable
fun ThreadField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    type: ThreadFieldType = ThreadFieldType.SingleLine,
    label: String? = null,
    placeholder: String? = null,
    helper: String? = null,
    errorMessage: String? = null,
    enabled: Boolean = true,
    onClear: (() -> Unit)? = null,
    /**
     * Credential mode: masks the value with Compose's [PasswordVisualTransformation] and asks
     * the IME for a password keyboard. It is orthogonal to [type], because a multiline pasted
     * key or cookie is still a secret; caret movement and selection keep working because the
     * transformation only changes the painted glyphs, never the field's text value.
     */
    secret: Boolean = false,
    fieldContentDescription: String? = null,
    /** Slot after the text, e.g. the board's `⌘K` keycap. Never a control. */
    trailing: (@Composable () -> Unit)? = null,
    /**
     * Submit handler for the IME Search/Done action (and Enter in a single-line field).
     *
     * A search field without this had `ImeAction.Search` but no action, so pressing Enter
     * did nothing on both desktop and mobile. Null keeps the field inert (no submit).
     */
    onSearch: (() -> Unit)? = null,
    /**
     * Focus target of the text itself. Callers that own a chord (`⌘K`) pass one here;
     * focusing the outer column would not move the caret.
     */
    fieldFocusRequester: FocusRequester? = null,
    /**
     * Modifier on the editable node itself (test tag, key handlers). The [modifier] above
     * wraps label + field + supporting text, so a tag there would not carry the text action.
     */
    fieldModifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val radii = ThreadTheme.radius
    val spacing = ThreadTheme.spacing
    val shape = RoundedCornerShape(radii.md)
    var focused by remember { mutableStateOf(false) }
    // Global single-key shortcuts (`/`, digits, `?`) must stand down while this field holds
    // focus; the shell's key handler reads the same tracker through the composition local.
    val textInputFocus = rememberThreadTextInputFocusTracker()
    // The disposed effect must release exactly what it acquired. Reading the delegated
    // `focused` inside `onDispose` would see the *new* value (the property is a snapshot
    // read, not a captured local), so blur would release nothing and the counter would
    // never fall back to zero — every later chord would stand down forever.
    DisposableEffect(focused) {
        val active = focused
        if (active) textInputFocus.acquire()
        onDispose { if (active) textInputFocus.release() }
    }
    val keyboardFocus = threadKeyboardFocusVisible(focused)
    val multiline = type == ThreadFieldType.Multiline
    val outline = when {
        !enabled -> colors.hairline
        errorMessage != null -> colors.danger
        focused -> colors.focusRing
        else -> colors.hairline
    }
    val textColor = if (enabled) colors.ink else colors.inkDisabled
    val fieldBoxModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = if (multiline) ThreadLayout.multilineFieldMin else ThreadLayout.minTouchTarget)
        .threadFocusRing(keyboardFocus, radii.md, colors.focusRing)
        .clip(shape)
        .background(if (enabled) colors.surfaceRaised else colors.surfaceSunken)
        .border(1.dp, outline, shape)
        .padding(
            horizontal = spacing.s12,
            vertical = when (type) {
                ThreadFieldType.Multiline -> spacing.s12
                // A 44dp clear-search target must fit inside the 44dp field.
                ThreadFieldType.Search -> 0.dp
                ThreadFieldType.SingleLine -> spacing.s8
            },
        )

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.s4)) {
        if (label != null) {
            BasicText(
                text = label,
                style = typography.label.copy(
                    color = if (enabled) colors.inkSecondary else colors.inkDisabled,
                ),
            )
        }
        Box(modifier = fieldBoxModifier) {
            Row(
                verticalAlignment = if (multiline) Alignment.Top else Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                if (type == ThreadFieldType.Search) {
                    ThreadSearchGlyph(
                        color = if (enabled) colors.inkMuted else colors.inkDisabled,
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty() && placeholder != null) {
                        BasicText(
                            text = placeholder,
                            style = typography.body.copy(color = colors.inkMuted),
                            maxLines = if (multiline) Int.MAX_VALUE else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(fieldModifier)
                            .then(
                                if (fieldFocusRequester == null) {
                                    Modifier
                                } else {
                                    Modifier.focusRequester(fieldFocusRequester)
                                },
                            )
                            .onFocusChanged { focused = it.isFocused }
                            .then(
                                if (onSearch == null || multiline) {
                                    Modifier
                                } else {
                                    Modifier.onPreviewKeyEvent { event ->
                                        val enter = event.type == KeyEventType.KeyDown &&
                                            (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                                            !event.isShiftPressed
                                        if (!enter) {
                                            false
                                        } else {
                                            onSearch()
                                            true
                                        }
                                    }
                                },
                            )
                            .semantics {
                                if (!enabled) disabled()
                                if (errorMessage != null) error(errorMessage)
                                if (fieldContentDescription != null) {
                                    this.contentDescription = fieldContentDescription
                                }
                            },
                        enabled = enabled,
                        textStyle = typography.body.copy(color = textColor),
                        cursorBrush = SolidColor(colors.accent),
                        singleLine = !multiline,
                        minLines = if (multiline) 3 else 1,
                        maxLines = if (multiline) Int.MAX_VALUE else 1,
                        visualTransformation = if (secret) {
                            PasswordVisualTransformation()
                        } else {
                            VisualTransformation.None
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text,
                            imeAction = if (type == ThreadFieldType.Search) ImeAction.Search else ImeAction.Default,
                        ),
                        keyboardActions = KeyboardActions(
                            onSearch = { onSearch?.invoke() },
                            onDone = { onSearch?.invoke() },
                        ),
                    )
                }
                if (trailing != null) trailing()
                if (type == ThreadFieldType.Search && value.isNotEmpty() && onClear != null) {
                    ThreadIconButton(
                        contentDescription = "Clear search",
                        onClick = onClear,
                        variant = ThreadIconButtonVariant.Plain,
                        size = ThreadIconButtonSize.Small,
                        enabled = enabled,
                    ) {
                        BasicText(
                            text = "×",
                            style = typography.heading.copy(color = colors.inkMuted),
                        )
                    }
                }
            }
        }
        val supporting = errorMessage ?: helper
        if (supporting != null) {
            BasicText(
                text = supporting,
                style = typography.meta.copy(
                    color = if (errorMessage != null) colors.danger else colors.inkMuted,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 20dp / 1.5dp-stroke magnifier, matching the contract's line-icon spec. */
@Composable
private fun ThreadSearchGlyph(color: androidx.compose.ui.graphics.Color) {
    Canvas(modifier = Modifier.size(ThreadLayout.icon)) {
        val stroke = 1.5.dp.toPx()
        val radius = size.minDimension * 0.30f
        val center = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(color = color, radius = radius, center = center, style = Stroke(stroke))
        drawLine(
            color = color,
            start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f),
            end = Offset(size.width * 0.86f, size.height * 0.86f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}
