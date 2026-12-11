package ai.saniou.coreui.components.patterns

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult

/**
 * The one desktop pointer vocabulary of the list grammar.
 *
 * Feed rows used to hand-roll `isSecondaryPressed` in a private `pointerInput`;
 * every other row had no secondary click at all. This modifier is the shared
 * implementation so a row cannot "support menus" by accident on one page only:
 *
 * - secondary (right) press → [onSecondaryClick] (context menu)
 * - tertiary (middle) press → [onMiddleClick] (open in the reading pane)
 * - back button (mouse button 4) → [onBackButton] (`LocalThreadBackAction`)
 * - primary press → [onPrimaryPress] with the keyboard modifiers, so
 *   Shift/Ctrl-click range selection keeps working without a second listener
 *
 * It runs in [PointerEventPass.Initial] and consumes only the buttons it handled,
 * which is why a right/middle press never also fires the row's `clickable`.
 */
fun Modifier.threadPointerActions(
    onSecondaryClick: (() -> Unit)? = null,
    onMiddleClick: (() -> Unit)? = null,
    onBackButton: (() -> Unit)? = null,
    onPrimaryPress: ((shift: Boolean, ctrl: Boolean) -> Unit)? = null,
): Modifier {
    if (onSecondaryClick == null &&
        onMiddleClick == null &&
        onBackButton == null &&
        onPrimaryPress == null
    ) {
        return this
    }
    return pointerInput(onSecondaryClick, onMiddleClick, onBackButton, onPrimaryPress) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Press) continue
                when (
                    threadPointerButton(
                        secondary = event.buttons.isSecondaryPressed,
                        tertiary = event.buttons.isTertiaryPressed,
                        back = event.buttons.isBackPressed,
                    )
                ) {
                    ThreadPointerButton.Back -> {
                        val action = onBackButton ?: continue
                        event.changes.forEach { it.consume() }
                        action()
                    }

                    ThreadPointerButton.Tertiary -> {
                        val action = onMiddleClick ?: continue
                        event.changes.forEach { it.consume() }
                        action()
                    }

                    ThreadPointerButton.Secondary -> {
                        val action = onSecondaryClick ?: continue
                        event.changes.forEach { it.consume() }
                        action()
                    }

                    null -> if (onPrimaryPress != null && event.buttons.isPrimaryPressedSafe()) {
                        onPrimaryPress(
                            event.keyboardModifiers.isShiftPressed,
                            event.keyboardModifiers.isCtrlPressed ||
                                event.keyboardModifiers.isMetaPressed,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Touch long-press for a whole row.
 *
 * Desktop rows reach their menu through [threadPointerActions]'s secondary click; a touch
 * reader has no secondary button, so the same menu must be reachable by press-and-hold. Only
 * the hold is claimed: `detectTapGestures` waits for an unconsumed down, so a tap that a child
 * (button, link, selectable text) already handled never opens the row menu as a side effect.
 *
 * A row that owns its own tap as well can pass [onTap] and let this detector own both: the hold
 * then never also fires the tap, while a child control's press still wins because the child
 * consumes its down first.
 */
fun Modifier.threadLongPress(
    onTap: (() -> Unit)? = null,
    onLongClick: (() -> Unit)?,
): Modifier {
    if (onLongClick == null && onTap == null) return this
    return pointerInput(onLongClick, onTap) {
        detectTapGestures(
            onTap = onTap?.let { tap -> { tap() } },
            onLongPress = onLongClick?.let { long -> { long() } },
        )
    }
}

/**
 * Long-press for a rendered body that must not steal a link or an already-claimed press.
 *
 * Unlike [threadLongPress] this detector never consumes: text selection, a link handler or a
 * child control that consumed the gesture wins. The callback runs only when the press is
 * still unconsumed and the offset under the pointer carries no
 * [androidx.compose.ui.text.LinkAnnotation]. [layout] is the text's latest layout, which the
 * caller captures with `onTextLayout`.
 */
fun Modifier.threadBodyLongPress(
    text: AnnotatedString,
    layout: () -> TextLayoutResult?,
    onLongPress: (() -> Unit)?,
): Modifier {
    if (onLongPress == null) return this
    return pointerInput(text, onLongPress) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.isConsumed) return@awaitEachGesture
            val longPress = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            if (longPress.isConsumed) return@awaitEachGesture
            val result = layout() ?: return@awaitEachGesture
            val offset = result.getOffsetForPosition(longPress.position)
                .coerceIn(0, text.length)
            val end = (offset + 1).coerceAtMost(text.length)
            if (offset < end && text.getLinkAnnotations(offset, end).isNotEmpty()) {
                return@awaitEachGesture
            }
            onLongPress()
        }
    }
}

/**
 * Which non-primary button a press carried, if any.
 *
 * Back wins over middle, middle wins over secondary: a platform may report both
 * a "tertiary" and a named back bit for the same physical button, and Back is the
 * action users expect from the side button.
 */
enum class ThreadPointerButton { Secondary, Tertiary, Back }

fun threadPointerButton(
    secondary: Boolean,
    tertiary: Boolean,
    back: Boolean,
): ThreadPointerButton? = when {
    back -> ThreadPointerButton.Back
    tertiary -> ThreadPointerButton.Tertiary
    secondary -> ThreadPointerButton.Secondary
    else -> null
}

/**
 * A row-level Back action, installed once by the workbench shell.
 *
 * Rows do not know the navigation stack; the shell provides the same `Back`
 * action it dispatches for Esc, so mouse button 4 and Esc cannot diverge.
 */
val LocalThreadBackAction = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * `PointerButtons` has `isPrimaryPressed` in newer Compose releases but the
 * import is easy to miss; a press that carried no other button *is* the primary
 * press, which keeps this file compiling against both API shapes.
 */
private fun androidx.compose.ui.input.pointer.PointerButtons.isPrimaryPressedSafe(): Boolean =
    threadPointerButton(
        secondary = isSecondaryPressed,
        tertiary = isTertiaryPressed,
        back = isBackPressed,
    ) == null
