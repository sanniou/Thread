package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadNavLayoutV2
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchShortcutEntryV2
import ai.saniou.thread.v2.shell.WorkbenchShortcutIdV2
import ai.saniou.thread.v2.shell.WorkbenchShortcutsV2
import ai.saniou.thread.v2.shell.WorkbenchStrings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * 导航: where the five destinations live, in which order, and which chord reaches them.
 *
 * The section owns no projection logic: it writes [SettingsEventV2]s and the shell
 * reads the same persisted object, so a layout/order/chord change paints the real
 * rail (or bottom bar) and the real dispatcher on the next composition.
 */
@Composable
internal fun SettingsNavigationSectionV2(
    state: SettingsStateV2,
    onEvent: (SettingsEventV2) -> Unit,
    enabled: Boolean,
) {
    val overrides = state.preferences.shortcutOverrides
    var capture by remember { mutableStateOf<ShortcutCaptureTargetV2?>(null) }
    val ordered = WorkbenchDestination.orderedPrimary(state.preferences.navOrder)

    Column {
        ThreadSectionHeader(title = "导航")
        SettingsChoiceRowV2(
            title = "导航布局",
            summary = "自动：宽窗口用左侧栏、窄窗口用底部栏。选择只移动导航，不改变窗格数量——桌面三栏仍然完整。",
            options = ThreadNavLayoutV2.entries,
            selected = state.appearance.navLayout,
            label = ::navLayoutLabelV2,
            onSelect = { onEvent(SettingsEventV2.NavLayoutSelected(it)) },
            enabled = enabled,
            testTag = "settings-nav-layout",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        ThreadSectionHeader(title = "导航顺序")
        Text(
            text = "顺序同时决定左侧栏、底部栏、命令面板与 Ctrl+1…5 的目的地。",
            style = ai.saniou.coreui.v2.theme.ThreadThemeV2.typography.meta,
            color = ai.saniou.coreui.v2.theme.ThreadThemeV2.colors.inkMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = ai.saniou.coreui.v2.theme.ThreadThemeV2.spacing.s5,
                    vertical = ai.saniou.coreui.v2.theme.ThreadThemeV2.spacing.s2,
                ),
        )
        ordered.forEachIndexed { index, destination ->
            NavOrderRowV2(
                destination = destination,
                index = index,
                lastIndex = ordered.lastIndex,
                enabled = enabled,
                onMove = { direction ->
                    onEvent(SettingsEventV2.NavOrderMoved(destination.id, direction))
                },
            )
        }
        ThreadDivider(inset = ThreadDividerInset.Start16)
        ThreadSectionHeader(title = "键盘快捷键")
        Text(
            text = "点「更改」后按下新组合键。Esc 取消；两个动作不能共用同一个组合键，冲突会被拒绝。",
            style = ai.saniou.coreui.v2.theme.ThreadThemeV2.typography.meta,
            color = ai.saniou.coreui.v2.theme.ThreadThemeV2.colors.inkMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = ai.saniou.coreui.v2.theme.ThreadThemeV2.spacing.s5,
                    vertical = ai.saniou.coreui.v2.theme.ThreadThemeV2.spacing.s2,
                ),
        )
        val effective = WorkbenchShortcutsV2.effectiveEntries(overrides)
        effective.forEach { entry ->
            if (entry.id == WorkbenchShortcutIdV2.Destination) {
                entry.chords.forEachIndexed { slot, chord ->
                    val destination = ordered.getOrNull(slot)
                    ShortcutRowV2(
                        key = "destination#$slot",
                        title = destination?.let {
                            "切换到" + WorkbenchStrings.Default.label(it)
                        } ?: "目的地 ${slot + 1}",
                        keysLabel = chord.label,
                        overridden = overrides.containsKey("destination#$slot"),
                        enabled = enabled,
                        onChange = {
                            capture = ShortcutCaptureTargetV2(
                                actionId = entry.id.stableId,
                                slot = slot,
                                title = destination?.let { WorkbenchStrings.Default.label(it) }
                                    ?: "目的地 ${slot + 1}",
                            )
                        },
                        onReset = {
                            onEvent(
                                SettingsEventV2.ShortcutResetRequested(
                                    actionId = entry.id.stableId,
                                    slot = slot,
                                ),
                            )
                        },
                    )
                }
            } else {
                ShortcutRowV2(
                    key = entry.id.stableId,
                    title = entry.action,
                    keysLabel = entry.keysLabel,
                    overridden = overrides.containsKey(entry.id.stableId),
                    enabled = enabled,
                    onChange = {
                        capture = ShortcutCaptureTargetV2(
                            actionId = entry.id.stableId,
                            slot = null,
                            title = entry.action,
                        )
                    },
                    onReset = {
                        onEvent(SettingsEventV2.ShortcutResetRequested(entry.id.stableId))
                    },
                )
            }
        }
        if (overrides.isNotEmpty()) {
            SettingsActionRowV2(
                title = "恢复默认快捷键",
                summary = "清除全部自定义组合键，回到快捷键表的默认值",
                enabled = enabled,
                modifier = Modifier.testTag("settings-shortcuts-reset-all"),
            ) {
                ThreadButton(
                    onClick = { onEvent(SettingsEventV2.ShortcutResetRequested(null)) },
                    text = "恢复",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag("settings-shortcuts-reset-all-button"),
                )
            }
        }
    }

    capture?.let { target ->
        SettingsShortcutCaptureSheetV2(
            target = target,
            onDismiss = { capture = null },
            onCaptured = { spec ->
                onEvent(
                    SettingsEventV2.ShortcutRebindRequested(
                        actionId = target.actionId,
                        slot = target.slot,
                        chordSpec = spec,
                    ),
                )
                capture = null
            },
        )
    }
}

internal data class ShortcutCaptureTargetV2(
    val actionId: String,
    val slot: Int?,
    val title: String,
)

@Composable
private fun NavOrderRowV2(
    destination: WorkbenchDestination,
    index: Int,
    lastIndex: Int,
    enabled: Boolean,
    onMove: (Int) -> Unit,
) {
    val label = WorkbenchStrings.Default.label(destination)
    SettingsActionRowV2(
        title = label,
        summary = "第 ${index + 1} 位",
        enabled = enabled,
        modifier = Modifier.testTag("settings-nav-order-${destination.id}"),
    ) {
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(
            ai.saniou.coreui.v2.theme.ThreadThemeV2.spacing.s2,
        )) {
            ThreadButton(
                onClick = { onMove(-1) },
                text = "上移",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = enabled && index > 0,
                contentDescription = "上移 $label",
                modifier = Modifier.testTag("settings-nav-up-${destination.id}"),
            )
            ThreadButton(
                onClick = { onMove(1) },
                text = "下移",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = enabled && index < lastIndex,
                contentDescription = "下移 $label",
                modifier = Modifier.testTag("settings-nav-down-${destination.id}"),
            )
        }
    }
}

@Composable
private fun ShortcutRowV2(
    key: String,
    title: String,
    keysLabel: String,
    overridden: Boolean,
    enabled: Boolean,
    onChange: () -> Unit,
    onReset: () -> Unit,
) {
    SettingsActionRowV2(
        title = title,
        summary = keysLabel,
        enabled = enabled,
        modifier = Modifier.testTag("settings-shortcut-row-$key"),
    ) {
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(
            ai.saniou.coreui.v2.theme.ThreadThemeV2.spacing.s2,
        )) {
            ThreadButton(
                onClick = onChange,
                text = "更改",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = enabled,
                contentDescription = "更改 $title 的快捷键",
                modifier = Modifier.testTag("settings-shortcut-change-$key"),
            )
            if (overridden) {
                ThreadButton(
                    onClick = onReset,
                    text = "恢复",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = enabled,
                    contentDescription = "恢复 $title 的默认快捷键",
                    modifier = Modifier.testTag("settings-shortcut-reset-$key"),
                )
            }
        }
    }
}

private fun navLayoutLabelV2(layout: ThreadNavLayoutV2): String = when (layout) {
    ThreadNavLayoutV2.Auto -> "自动"
    ThreadNavLayoutV2.Rail -> "左侧栏"
    ThreadNavLayoutV2.BottomBar -> "底部栏"
}
