package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * The hidden 实验性 group. It is rendered only after seven taps on 版本, and each
 * switch here is read by the Settings page itself (see [SettingsExperimental]);
 * an unlocked flag that painted nothing would be exactly the dead control the
 * audit forbids.
 */
@Composable
internal fun SettingsExperimentalSection(
    state: SettingsExperimental,
    onEvent: (SettingsExperimentalEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val enabled = state.controlsEnabled
    Column(modifier = modifier.fillMaxWidth()) {
        ThreadSectionHeader(title = "实验性")
        SettingsChoiceRow(
            title = "窄窗口并排目录",
            summary = "宽度不足时也让目录与内容并排，省掉返回目录的一步；布局会很挤，仅供试验",
            options = SettingsExperimentalOptions,
            selected = state.forceSplitIndex,
            label = ::experimentalToggleLabel,
            onSelect = { onEvent(SettingsExperimentalEvent.ForceSplitChanged(it)) },
            enabled = enabled,
            testTag = "settings-experimental-split",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRow(
            title = "保存提示带修订号",
            summary = "「设置已保存」后面附上本次确认的修订号，方便定位一次修改",
            options = SettingsExperimentalOptions,
            selected = state.verboseFeedback,
            label = ::experimentalToggleLabel,
            onSelect = { onEvent(SettingsExperimentalEvent.VerboseFeedbackChanged(it)) },
            enabled = enabled,
            testTag = "settings-experimental-verbose",
        )
        state.error?.let { message ->
            Text(
                text = message,
                style = typography.meta,
                color = colors.danger,
                modifier = Modifier
                    .padding(horizontal = spacing.s5, vertical = spacing.s2)
                    .testTag("settings-experimental-error"),
            )
        }
        Text(
            text = "这两项只改变设置页自身的行为；关闭即恢复。版本行连续点击 7 次可再次进入。",
            style = typography.meta,
            color = colors.inkMuted,
            modifier = Modifier
                .padding(start = spacing.s5, end = spacing.s5, bottom = spacing.s4)
                .testTag("settings-experimental-note"),
        )
    }
}

/** The inline hint shown while the tap counter climbs toward seven. */
@Composable
internal fun SettingsExperimentalHint(
    state: SettingsExperimental,
    modifier: Modifier = Modifier,
) {
    if (state.unlocked || state.tapCount == 0) return
    Text(
        text = "再点击 ${state.tapsRemaining} 次打开实验性设置",
        style = ThreadTheme.typography.meta,
        color = ThreadTheme.colors.accent,
        modifier = modifier
            .padding(horizontal = ThreadTheme.spacing.s5)
            .testTag("settings-experimental-hint"),
    )
}

internal val SettingsExperimentalOptions = listOf(false, true)

internal fun experimentalToggleLabel(enabled: Boolean): String = if (enabled) "开启" else "关闭"
