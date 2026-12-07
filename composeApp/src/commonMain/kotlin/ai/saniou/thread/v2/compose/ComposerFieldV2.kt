package ai.saniou.thread.v2.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.primitives.ThreadMinTouchTargetV2
import ai.saniou.coreui.v2.primitives.threadFocusRingV2
import ai.saniou.coreui.v2.primitives.threadKeyboardFocusV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/** Field grammar: the dock is borderless, the full compose page is boxed. */
enum class ComposerFieldAppearanceV2 { Composer, Boxed }

/**
 * The composer's text buffer plus its caret.
 *
 * Why not `ThreadTextField`: every tool (bold, emoji, mention, phrase, dice, block) has to
 * act on the *real* caret. A `String`-only field has no selection, which is exactly the
 * defect the audit recorded for `composer.emoji` ("insertion appends to end, not at caret").
 * This holder keeps a [TextFieldValue] and offers [apply] for pure edits.
 */
@Stable
class ComposerTextStateV2(initialText: String = "") {
    var value by mutableStateOf(TextFieldValue(initialText))
        private set

    /**
     * The selection a tool must act on.
     *
     * A rail button or a sheet takes focus, and a `BasicTextField` collapses its selection to
     * the caret when that happens. Without this memory, "select a word, press 加粗" would wrap
     * the empty caret instead — the same class of bug as appending at the end. The memory is
     * refreshed on every real selection and dropped the moment the text changes, so it can
     * never wrap a range the reader has since typed over.
     */
    private var lastRange: TextRange? = null

    val text: String get() = value.text

    val selection: ComposerSelectionV2
        get() {
            val live = value.selection
            val range = if (live.collapsed) lastRange ?: live else live
            return ComposerSelectionV2(range.start, range.end)
        }

    fun onValueChange(next: TextFieldValue) {
        if (next.text != value.text) lastRange = null
        if (!next.selection.collapsed) lastRange = next.selection
        value = next
    }

    /** Applies one pure edit and places the caret where the edit said it belongs. */
    fun apply(edit: ComposerTextEditV2) {
        lastRange = null
        val selection = edit.selection.coerceIn(edit.text.length)
        value = TextFieldValue(
            text = edit.text,
            selection = TextRange(selection.start, selection.end),
        )
    }

    /**
     * Adopts a text the reducer changed (draft restore, clear, model edit).
     *
     * The caret is clamped rather than reset so an unrelated state update does not jump the
     * caret to the end while the reader is typing.
     */
    fun sync(text: String) {
        if (text == value.text) return
        lastRange = null
        val start = value.selection.start.coerceIn(0, text.length)
        val end = value.selection.end.coerceIn(0, text.length)
        value = TextFieldValue(text = text, selection = TextRange(start, end))
    }
}

@Composable
fun rememberComposerTextStateV2(text: String): ComposerTextStateV2 {
    val state = remember { ComposerTextStateV2(text) }
    LaunchedEffect(text) { state.sync(text) }
    return state
}

/**
 * One composer input with a real caret and selection.
 *
 * [onValueChange] receives the whole new value (text + selection) so the surface can decide
 * whether an autocomplete trigger opened; [onTextChange] is the plain text for the reducer's
 * draft autosave. Both are called together by the field.
 */
@Composable
fun ComposerFieldV2(
    state: ComposerTextStateV2,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    label: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    appearance: ComposerFieldAppearanceV2 = ComposerFieldAppearanceV2.Composer,
    error: String? = null,
    minHeight: Int = 44,
    maxHeight: Int = 160,
    imeAction: ImeAction = ImeAction.Default,
    contentDescription: String? = null,
    /** Extra modifiers for the inner text field (test tags, focus, IME actions). */
    fieldModifier: Modifier = Modifier,
    onValueChange: ((ComposerTextStateV2) -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val radii = ThreadThemeV2.radii
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    val keyboardFocus = threadKeyboardFocusV2(focused)
    val shape = RoundedCornerShape(radii.sm)
    val fill = when {
        !enabled -> Color.Transparent
        appearance == ComposerFieldAppearanceV2.Composer ->
            if (hovered) colors.surfaceSunken else Color.Transparent

        else -> if (hovered) colors.surfaceSunken else colors.surface
    }
    val borderColor = when {
        error != null -> colors.danger
        focused -> colors.accent
        appearance == ComposerFieldAppearanceV2.Composer -> Color.Transparent
        else -> colors.controlLine
    }
    val textStyle = typography.postBody.copy(
        color = if (enabled) colors.ink else colors.inkDisabled,
    )

    Column(modifier = modifier) {
        if (label != null) {
            Text(
                text = label,
                style = typography.meta,
                color = if (error != null) colors.danger else colors.inkSecondary,
                maxLines = 1,
                modifier = Modifier.padding(bottom = spacing.s1),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadMinTouchTargetV2)
                .padding(vertical = 1.dp)
                .threadFocusRingV2(
                    visible = keyboardFocus,
                    cornerRadius = radii.sm,
                    color = colors.focusRing,
                )
                .clip(shape)
                .background(fill)
                .then(
                    if (borderColor != Color.Transparent) {
                        Modifier.border(1.dp, borderColor, shape)
                    } else {
                        Modifier
                    },
                )
                .hoverable(interactionSource = interactionSource, enabled = enabled)
                .padding(horizontal = spacing.s3, vertical = spacing.s2),
        ) {
            if (state.text.isEmpty() && placeholder != null) {
                Text(
                    text = placeholder,
                    style = textStyle.copy(color = colors.inkMuted),
                    maxLines = if (singleLine) 1 else 2,
                )
            }
            BasicTextField(
                value = state.value,
                onValueChange = { next ->
                    state.onValueChange(next)
                    onTextChange(next.text)
                    onValueChange?.invoke(state)
                },
                modifier = fieldModifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight.dp, max = maxHeight.dp)
                    .semantics {
                        if (error != null) error(error)
                        if (contentDescription != null) this.contentDescription = contentDescription
                    },
                enabled = enabled,
                textStyle = textStyle,
                singleLine = singleLine,
                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                interactionSource = interactionSource,
                cursorBrush = SolidColor(colors.accent),
            )
        }
        if (error != null) {
            Text(
                text = error,
                style = typography.meta,
                color = colors.danger,
                modifier = Modifier.padding(top = spacing.s1),
            )
        }
    }
}
