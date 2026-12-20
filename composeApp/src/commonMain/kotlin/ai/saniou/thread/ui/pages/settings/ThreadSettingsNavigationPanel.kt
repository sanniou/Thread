package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadSegmented
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.components.theme.ThreadNavLayout
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.feature.settings.SettingsEvent
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchStrings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** 导航: layout + order of the five primary destinations, then the shortcut table. */
@Composable
internal fun SettingsNavigationPanel(
    stored: AppearancePreferences,
    onEvent: ((SettingsEvent) -> Unit)?,
    repository: AppearanceRepository,
) {
    val ordered = WorkbenchDestination.orderedPrimary(stored.navOrder)
    Column(modifier = Modifier.fillMaxWidth()) {
        PanelTitle("导航", "目的地的位置、顺序与快捷键")

        SettingsControlBlock(
            title = "导航布局",
            summary = "自动：宽窗口用左侧栏、窄窗口用底部栏。选择只移动导航，不改变窗格数量——桌面三栏仍然完整。",
        ) {
            ThreadSegmented(
                items = listOf(
                    ThreadTabItem("auto", "自动"),
                    ThreadTabItem("rail", "左侧栏"),
                    ThreadTabItem("bottom", "底部栏"),
                ),
                selectedId = when (stored.navLayout.name) {
                    "RAIL" -> "rail"
                    "BOTTOM_BAR" -> "bottom"
                    else -> "auto"
                },
                onSelect = { id ->
                    val layout = when (id) {
                        "rail" -> ThreadNavLayout.Rail
                        "bottom" -> ThreadNavLayout.BottomBar
                        else -> ThreadNavLayout.Auto
                    }
                    onEvent?.invoke(SettingsEvent.NavLayoutSelected(layout))
                },
                modifier = Modifier.testTag("settings-nav-layout"),
            )
        }

        ThreadHairline()
        SettingsLabel("导航顺序")
        SettingsNote("顺序同时决定左侧栏、底部栏、命令面板与 Ctrl+1…5 的目的地。")
        ordered.forEachIndexed { index, destination ->
            val label = WorkbenchStrings.Default.label(destination)
            SettingsActionRow(
                title = label,
                summary = "第 ${index + 1} 位",
                enabled = onEvent != null,
                modifier = Modifier.testTag("settings-nav-order-${destination.id}"),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8)) {
                    ThreadButton(
                        text = "上移",
                        onClick = { onEvent?.invoke(SettingsEvent.NavOrderMoved(destination.id, -1)) },
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                        enabled = onEvent != null && index > 0,
                        contentDescription = "上移 $label",
                        modifier = Modifier.testTag("settings-nav-up-${destination.id}"),
                    )
                    ThreadButton(
                        text = "下移",
                        onClick = { onEvent?.invoke(SettingsEvent.NavOrderMoved(destination.id, 1)) },
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                        enabled = onEvent != null && index < ordered.lastIndex,
                        contentDescription = "下移 $label",
                        modifier = Modifier.testTag("settings-nav-down-${destination.id}"),
                    )
                }
            }
        }

        ThreadHairline()
        SettingsLabel("键盘快捷键")
        SettingsNote("点「更改」后按下新组合键。Esc 取消；两个动作不能共用同一个组合键，冲突会被拒绝。")
        ShortcutSettingsSection(
            overrides = stored.shortcutOverrides,
            repository = repository,
        )
    }
}
