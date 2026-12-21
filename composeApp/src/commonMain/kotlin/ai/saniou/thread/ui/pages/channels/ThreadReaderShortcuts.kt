package ai.saniou.thread.ui.pages.channels

import ai.saniou.thread.feature.thread.OpenExternalUrl
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.thread.threadFloorChord
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * 阅读栏快捷键。
 *
 * J/K 与 ↑/↓ 移动楼层光标，Home/End 到首尾，Enter 展开光标所在楼层，G / ⇧3 打开跳楼，
 * ⇧L 跳到首条未读，O 在浏览器打开，⌘/Ctrl+L 打开 AI 摘要；R/Q/L/S/⇧S/F/B/E/D/⇧1 给出
 * 焦点楼层的操作。输入框有焦点时全部放行，否则会吞掉正在输入的字符。
 *
 * Every chord is gated on the capability the source actually declared; a chord whose action
 * is unavailable stays unconsumed so the shell can keep handling it.
 */
internal fun threadReaderShortcuts(
    state: ThreadState,
    event: KeyEvent,
    onEvent: (ThreadEvent) -> Unit,
    textInputFocused: Boolean,
    onOpenSummary: (() -> Unit)? = null,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (textInputFocused) return false
    if (event.isCtrlPressed || event.isMetaPressed) {
        val summaryChord = event.key == Key.L && !event.isShiftPressed && !event.isAltPressed
        return if (summaryChord && onOpenSummary != null && state.dialect.supportsTopicSummary) {
            onOpenSummary()
            true
        } else {
            false
        }
    }
    return when {
        event.key == Key.J || event.key == Key.DirectionDown -> {
            onEvent(ThreadEvent.FocusAdjacentPost(delta = 1))
            true
        }

        event.key == Key.K || event.key == Key.DirectionUp -> {
            onEvent(ThreadEvent.FocusAdjacentPost(delta = -1))
            true
        }

        event.key == Key.MoveHome -> {
            onEvent(ThreadEvent.FocusFirstPost)
            true
        }

        event.key == Key.MoveEnd -> {
            onEvent(ThreadEvent.FocusLastPost)
            true
        }

        (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
            state.focusPostId != null -> {
            onEvent(ThreadEvent.ToggleBodyExpanded(state.focusPostId))
            true
        }

        (event.key == Key.G && !event.isShiftPressed) ||
            (event.key == Key.Three && event.isShiftPressed) -> {
            if (!state.dialect.supportsJump) return false
            onEvent(ThreadEvent.OpenJumpDialog)
            true
        }

        event.key == Key.L && event.isShiftPressed -> {
            if (state.firstUnreadPostId == null) return false
            onEvent(ThreadEvent.JumpToFirstUnread)
            true
        }

        event.key == Key.O && !event.isShiftPressed && !event.isAltPressed -> {
            val link = state.header?.link?.takeIf { it.isNotBlank() } ?: return false
            onEvent(OpenExternalUrl(link))
            true
        }

        else -> {
            val chord = threadFloorChord(
                state = state,
                key = event.key,
                shift = event.isShiftPressed,
                ctrl = event.isCtrlPressed,
                alt = event.isAltPressed,
            ) ?: return false
            onEvent(chord)
            true
        }
    }
}
