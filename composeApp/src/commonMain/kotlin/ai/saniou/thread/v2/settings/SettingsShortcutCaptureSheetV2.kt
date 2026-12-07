package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.shell.WorkbenchShortcutChordV2
import ai.saniou.thread.v2.shell.WorkbenchShortcutsV2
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
 * press is ignored; a key outside [WorkbenchShortcutsV2.supportedKeys] stays in the
 * sheet with an explanation instead of persisting a binding that cannot round-trip.
 * The emitted spec is the stable `none+K` form, never a platform key code.
 */
@Composable
internal fun SettingsShortcutCaptureSheetV2(
    target: ShortcutCaptureTargetV2,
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
                    .padding(ThreadThemeV2.spacing.s6)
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
                                val chord = WorkbenchShortcutChordV2(
                                    key = key,
                                    primaryModifier = event.isCtrlPressed || event.isMetaPressed,
                                    shift = event.isShiftPressed,
                                    alt = event.isAltPressed,
                                )
                                if (key !in WorkbenchShortcutsV2.supportedKeys) {
                                    unsupported =
                                        "${WorkbenchShortcutsV2.keyLabel(key)} 不能保存为全局快捷键"
                                    false
                                } else {
                                    onCaptured(chord.encodeV2())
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
                    style = ThreadThemeV2.typography.uiBody,
                    color = if (unsupported != null) {
                        ThreadThemeV2.colors.danger
                    } else {
                        ThreadThemeV2.colors.inkSecondary
                    },
                )
            }
        }
    }
}
