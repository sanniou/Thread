package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.shell.WorkbenchShortcutChord
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * Key capture for one shortcut row.
 *
 * Escape cancels (so Esc itself stays reserved for back/close); a modifier-only
 * press is ignored; a key outside [WorkbenchShortcuts.supportedKeys] stays in the
 * sheet with an explanation instead of persisting a binding that cannot round-trip.
 * The emitted spec is the stable `none+K` form, never a platform key code.
 */
internal data class ShortcutCaptureTarget(
    val actionId: String,
    val slot: Int?,
    val title: String,
)

@Composable
internal fun SettingsShortcutCaptureSheet(
    target: ShortcutCaptureTarget,
    onDismiss: () -> Unit,
    onCaptured: (String) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    var unsupported by remember(target) { mutableStateOf<String?>(null) }
    LaunchedEffect(target) { runCatching { focusRequester.requestFocus() } }
    ThreadSheetScaffold(
        title = "更改快捷键",
        subtitle = target.title,
        onDismiss = onDismiss,
        dismissContentDescription = "取消更改快捷键",
        modifier = Modifier.testTag("settings-shortcut-capture"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .padding(ThreadTheme.spacing.s6)
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val key = event.key
                        when (key) {
                            Key.Escape -> {
                                onDismiss()
                                true
                            }

                            Key.ShiftLeft, Key.ShiftRight, Key.CtrlLeft, Key.CtrlRight,
                            Key.AltLeft, Key.AltRight, Key.MetaLeft, Key.MetaRight,
                            -> false

                            else -> {
                                val chord = WorkbenchShortcutChord(
                                    key = key,
                                    primaryModifier = event.isCtrlPressed || event.isMetaPressed,
                                    shift = event.isShiftPressed,
                                    alt = event.isAltPressed,
                                )
                                if (key !in WorkbenchShortcuts.supportedKeys) {
                                    unsupported =
                                        "${WorkbenchShortcuts.keyLabel(key)} 不能保存为全局快捷键"
                                    false
                                } else {
                                    onCaptured(chord.encode())
                                    true
                                }
                            }
                        }
                    }
                    .testTag("settings-shortcut-capture-target"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = unsupported ?: "按下新的组合键…（Esc 取消）",
                    style = ThreadTheme.typography.uiBody,
                    color = if (unsupported != null) {
                        ThreadTheme.colors.danger
                    } else {
                        ThreadTheme.colors.inkSecondary
                    },
                )
            }
        }
    }
}
