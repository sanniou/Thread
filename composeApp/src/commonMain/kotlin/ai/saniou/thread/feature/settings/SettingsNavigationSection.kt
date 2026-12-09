package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.theme.ThreadNavLayout
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchShortcutEntry
import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import ai.saniou.thread.feature.shell.WorkbenchStrings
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
 * The section owns no projection logic: it writes [SettingsEvent]s and the shell
 * reads the same persisted object, so a layout/order/chord change paints the real
 * rail (or bottom bar) and the real dispatcher on the next composition.
 */
@Composable
internal fun SettingsNavigationSection(
    state: SettingsState,
    onEvent: (SettingsEvent) -> Unit,
    enabled: Boolean,
) {
    val overrides = state.preferences.shortcutOverrides
    var capture by remember { mutableStateOf<ShortcutCaptureTarget?>(null) }
    val ordered = WorkbenchDestination.orderedPrimary(state.preferences.navOrder)

    Column {
        ThreadSectionHeader(title = "导航")
        SettingsChoiceRow(
            title = "导航布局",
            summary = "自动：宽窗口用左侧栏、窄窗口用底部栏。选择只移动导航，不改变窗格数量——桌面三栏仍然完整。",
            options = ThreadNavLayout.entries,
            selected = state.appearance.navLayout,
            label = ::navLayoutLabel,
            onSelect = { onEvent(SettingsEvent.NavLayoutSelected(it)) },
            enabled = enabled,
            testTag = "settings-nav-layout",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        ThreadSectionHeader(title = "导航顺序")
        Text(
            text = "顺序同时决定左侧栏、底部栏、命令面板与 Ctrl+1…5 的目的地。",
            style = ai.saniou.coreui.components.theme.ThreadTheme.typography.meta,
            color = ai.saniou.coreui.components.theme.ThreadTheme.colors.inkMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = ai.saniou.coreui.components.theme.ThreadTheme.spacing.s5,
                    vertical = ai.saniou.coreui.components.theme.ThreadTheme.spacing.s2,
                ),
        )
        ordered.forEachIndexed { index, destination ->
            NavOrderRow(
                destination = destination,
                index = index,
                lastIndex = ordered.lastIndex,
                enabled = enabled,
                onMove = { direction ->
                    onEvent(SettingsEvent.NavOrderMoved(destination.id, direction))
                },
            )
        }
        ThreadDivider(inset = ThreadDividerInset.Start16)
        ThreadSectionHeader(title = "键盘快捷键")
        Text(
            text = "点「更改」后按下新组合键。Esc 取消；两个动作不能共用同一个组合键，冲突会被拒绝。",
            style = ai.saniou.coreui.components.theme.ThreadTheme.typography.meta,
            color = ai.saniou.coreui.components.theme.ThreadTheme.colors.inkMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = ai.saniou.coreui.components.theme.ThreadTheme.spacing.s5,
                    vertical = ai.saniou.coreui.components.theme.ThreadTheme.spacing.s2,
                ),
        )
        val effective = WorkbenchShortcuts.effectiveEntries(overrides)
        effective.forEach { entry ->
            if (entry.id == WorkbenchShortcutId.Destination) {
                entry.chords.forEachIndexed { slot, chord ->
                    val destination = ordered.getOrNull(slot)
                    ShortcutRow(
                        key = "destination#$slot",
                        title = destination?.let {
                            "切换到" + WorkbenchStrings.Default.label(it)
                        } ?: "目的地 ${slot + 1}",
                        keysLabel = chord.label,
                        overridden = overrides.containsKey("destination#$slot"),
                        enabled = enabled,
                        onChange = {
                            capture = ShortcutCaptureTarget(
                                actionId = entry.id.stableId,
                                slot = slot,
                                title = destination?.let { WorkbenchStrings.Default.label(it) }
                                    ?: "目的地 ${slot + 1}",
                            )
                        },
                        onReset = {
                            onEvent(
                                SettingsEvent.ShortcutResetRequested(
                                    actionId = entry.id.stableId,
                                    slot = slot,
                                ),
                            )
                        },
                    )
                }
            } else {
                ShortcutRow(
                    key = entry.id.stableId,
                    title = entry.action,
                    keysLabel = entry.keysLabel,
                    overridden = overrides.containsKey(entry.id.stableId),
                    enabled = enabled,
                    onChange = {
                        capture = ShortcutCaptureTarget(
                            actionId = entry.id.stableId,
                            slot = null,
                            title = entry.action,
                        )
                    },
                    onReset = {
                        onEvent(SettingsEvent.ShortcutResetRequested(entry.id.stableId))
                    },
                )
            }
        }
        if (overrides.isNotEmpty()) {
            SettingsActionRow(
                title = "恢复默认快捷键",
                summary = "清除全部自定义组合键，回到快捷键表的默认值",
                enabled = enabled,
                modifier = Modifier.testTag("settings-shortcuts-reset-all"),
            ) {
                ThreadButton(
                    onClick = { onEvent(SettingsEvent.ShortcutResetRequested(null)) },
                    text = "恢复",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag("settings-shortcuts-reset-all-button"),
                )
            }
        }
    }

    capture?.let { target ->
        SettingsShortcutCaptureSheet(
            target = target,
            onDismiss = { capture = null },
            onCaptured = { spec ->
                onEvent(
                    SettingsEvent.ShortcutRebindRequested(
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

internal data class ShortcutCaptureTarget(
    val actionId: String,
    val slot: Int?,
    val title: String,
)

@Composable
private fun NavOrderRow(
    destination: WorkbenchDestination,
    index: Int,
    lastIndex: Int,
    enabled: Boolean,
    onMove: (Int) -> Unit,
) {
    val label = WorkbenchStrings.Default.label(destination)
    SettingsActionRow(
        title = label,
        summary = "第 ${index + 1} 位",
        enabled = enabled,
        modifier = Modifier.testTag("settings-nav-order-${destination.id}"),
    ) {
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(
            ai.saniou.coreui.components.theme.ThreadTheme.spacing.s2,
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
private fun ShortcutRow(
    key: String,
    title: String,
    keysLabel: String,
    overridden: Boolean,
    enabled: Boolean,
    onChange: () -> Unit,
    onReset: () -> Unit,
) {
    SettingsActionRow(
        title = title,
        summary = keysLabel,
        enabled = enabled,
        modifier = Modifier.testTag("settings-shortcut-row-$key"),
    ) {
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(
            ai.saniou.coreui.components.theme.ThreadTheme.spacing.s2,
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

private fun navLayoutLabel(layout: ThreadNavLayout): String = when (layout) {
    ThreadNavLayout.Auto -> "自动"
    ThreadNavLayout.Rail -> "左侧栏"
    ThreadNavLayout.BottomBar -> "底部栏"
}
