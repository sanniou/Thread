package ai.saniou.coreui.components.primitives

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.coreui.design.primitives.rememberThreadTextInputFocusTracker

/** The four text-field appearances from spec P07. */
enum class ThreadTextFieldAppearance { Inline, Boxed, Search, Composer }

/**
 * P07 TextField: static label above, input, helper/error, optional counter.
 *
 * All appearance variants keep a 44dp target. Focus paints an accent outline plus
 * a keyboard-only 2dp ring. [error] turns the outline `danger`, exposes an error
 * semantic and replaces help text. [loading] shows a spinner and blocks input.
 */
@Composable
fun ThreadTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    helper: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    loading: Boolean = false,
    singleLine: Boolean = true,
    appearance: ThreadTextFieldAppearance = ThreadTextFieldAppearance.Boxed,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    maxLength: Int? = null,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    contentDescription: String? = null,
    fieldModifier: Modifier = Modifier,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    /**
     * Credential mode: masks the value with [PasswordVisualTransformation] and asks the IME
     * for a password keyboard. Call sites should prefer this over passing a transformation, so
     * a secret input cannot be left in plaintext by accident.
     */
    secret: Boolean = false,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radii
    val motion = ThreadTheme.motion

    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    // Global single-key shortcuts must stand down while this field is focused.
    val textInputFocus = rememberThreadTextInputFocusTracker()
    // Capture the value: `onDispose` must release what this effect acquired, not what the
    // delegated `focused` reads at dispose time (that is already the new value).
    DisposableEffect(focused) {
        val active = focused
        if (active) textInputFocus.acquire()
        onDispose { if (active) textInputFocus.release() }
    }
    val focusedState by interactionSource.collectIsFocusedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    val keyboardFocus = threadKeyboardFocus(focusedState)
    val interactive = enabled && !loading

    val shape: Shape = when (appearance) {
        ThreadTextFieldAppearance.Search -> RoundedCornerShape(radii.full)
        ThreadTextFieldAppearance.Inline,
        ThreadTextFieldAppearance.Composer -> RoundedCornerShape(radii.sm)

        ThreadTextFieldAppearance.Boxed -> RoundedCornerShape(radii.sm)
    }
    val fill = when (appearance) {
        ThreadTextFieldAppearance.Search -> colors.surfaceSunken
        ThreadTextFieldAppearance.Boxed -> if (hovered && interactive) colors.surfaceSunken else colors.surface
        ThreadTextFieldAppearance.Inline,
        ThreadTextFieldAppearance.Composer -> if (hovered && interactive) colors.surfaceSunken else Color.Transparent
    }
    val borderColor = when {
        !enabled -> colors.hairline
        error != null -> colors.danger
        focused -> colors.accent
        appearance == ThreadTextFieldAppearance.Inline ||
            appearance == ThreadTextFieldAppearance.Composer -> Color.Transparent

        else -> colors.controlLine
    }
    val textStyle: TextStyle = when (appearance) {
        ThreadTextFieldAppearance.Composer -> typography.postBody
        else -> typography.uiBody
    }.copy(
        color = when {
            !enabled -> colors.inkDisabled
            else -> colors.ink
        },
    )
    val visualHeight = if (appearance == ThreadTextFieldAppearance.Search) 36.dp else 44.dp
    val verticalInset = ((ThreadMinTouchTarget - visualHeight) / 2).coerceAtLeast(0.dp)

    Column(modifier = modifier) {
        if (label != null) {
            Text(
                text = label,
                style = typography.meta,
                color = if (error != null) colors.danger else colors.inkSecondary,
                maxLines = 1,
            )
            Box(Modifier.size(spacing.s2))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadMinTouchTarget),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .hoverable(interactionSource = interactionSource, enabled = interactive)
                    .padding(vertical = verticalInset)
                    .threadFocusRing(
                        visible = keyboardFocus,
                        cornerRadius = if (appearance == ThreadTextFieldAppearance.Search) {
                            radii.full
                        } else {
                            radii.sm
                        },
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
                    .heightIn(min = visualHeight)
                    .padding(horizontal = if (appearance == ThreadTextFieldAppearance.Search) 12.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                leadingIcon?.invoke()
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(
                            text = placeholder,
                            style = textStyle.copy(color = colors.inkMuted),
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = { next ->
                            if (maxLength == null || next.length <= maxLength) {
                                onValueChange(next)
                            }
                        },
                        visualTransformation = if (secret) {
                            PasswordVisualTransformation()
                        } else {
                            visualTransformation
                        },
                        modifier = fieldModifier
                            .fillMaxWidth()
                            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                            .onFocusChanged { focused = it.isFocused }
                            .semantics {
                                if (!interactive) disabled()
                                if (error != null) error(error)
                                if (contentDescription != null) this.contentDescription = contentDescription
                            },
                        enabled = interactive,
                        readOnly = readOnly,
                        textStyle = textStyle,
                        singleLine = singleLine,
                        minLines = if (singleLine) 1 else 2,
                        maxLines = if (singleLine) 1 else 8,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (secret) KeyboardType.Password else KeyboardType.Unspecified,
                            imeAction = imeAction,
                        ),
                        keyboardActions = KeyboardActions(
                            onSearch = { onImeAction?.invoke() },
                            onGo = { onImeAction?.invoke() },
                            onDone = { onImeAction?.invoke() },
                            onSend = { onImeAction?.invoke() },
                        ),
                        interactionSource = interactionSource,
                        cursorBrush = SolidColor(colors.accent),
                    )
                }
                if (loading) {
                    ThreadSpinner(size = 16.dp, color = colors.accent)
                } else {
                    trailingIcon?.invoke()
                }
            }
        }
        val supporting = error ?: helper
        if (supporting != null || maxLength != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.s1),
                verticalAlignment = Alignment.Top,
            ) {
                if (supporting != null) {
                    Text(
                        text = supporting,
                        style = typography.meta,
                        color = if (error != null) colors.danger else colors.inkMuted,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Box(Modifier.weight(1f))
                }
                if (maxLength != null) {
                    Text(
                        text = "${value.length}/$maxLength",
                        style = typography.numeric,
                        color = if (value.length > maxLength) colors.danger else colors.inkMuted,
                    )
                }
            }
        }
    }
}

/**
 * P07 `search` appearance: 36dp pill inside a 44dp target, search glyph, clear
 * affordance and IME search action. `onSearch` fires on Enter/Search.
 */
@Composable
fun ThreadSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search",
    onSearch: (() -> Unit)? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    clearContentDescription: String = "Clear",
    focusRequester: FocusRequester? = null,
    fieldModifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    ThreadTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = placeholder,
        enabled = enabled,
        loading = loading,
        singleLine = true,
        appearance = ThreadTextFieldAppearance.Search,
        leadingIcon = { ThreadSearchGlyph(color = if (enabled) colors.inkMuted else colors.inkDisabled) },
        trailingIcon = if (value.isNotEmpty() && enabled) {
            {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = { onValueChange("") },
                        )
                        .semantics { contentDescription = clearContentDescription },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "×",
                        style = ThreadTheme.typography.label,
                        color = colors.inkMuted,
                    )
                }
            }
        } else {
            null
        },
        imeAction = ImeAction.Search,
        onImeAction = onSearch,
        focusRequester = focusRequester,
        fieldModifier = fieldModifier,
    )
}

/** Minimal magnifier glyph so the design system owns no icon dependency. */
@Composable
fun ThreadSearchGlyph(
    modifier: Modifier = Modifier,
    color: Color = ThreadTheme.colors.inkMuted,
    size: androidx.compose.ui.unit.Dp = 16.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val stroke = 1.6.dp.toPx()
        drawCircle(
            color = color,
            radius = this.size.minDimension * 0.30f,
            center = Offset(this.size.width * 0.42f, this.size.height * 0.42f),
            style = Stroke(width = stroke),
        )
        drawLine(
            color = color,
            start = Offset(this.size.width * 0.63f, this.size.height * 0.63f),
            end = Offset(this.size.width * 0.86f, this.size.height * 0.86f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}
