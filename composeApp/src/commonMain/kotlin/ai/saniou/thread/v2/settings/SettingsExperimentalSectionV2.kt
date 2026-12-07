package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * The hidden 实验性 group. It is rendered only after seven taps on 版本, and each
 * switch here is read by the Settings page itself (see [SettingsExperimentalV2]);
 * an unlocked flag that painted nothing would be exactly the dead control the
 * audit forbids.
 */
@Composable
internal fun SettingsExperimentalSectionV2(
    state: SettingsExperimentalV2,
    onEvent: (SettingsExperimentalEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val enabled = state.controlsEnabled
    Column(modifier = modifier.fillMaxWidth()) {
        ThreadSectionHeader(title = "实验性")
        SettingsChoiceRowV2(
            title = "窄窗口并排目录",
            summary = "宽度不足时也让目录与内容并排，省掉返回目录的一步；布局会很挤，仅供试验",
            options = SettingsExperimentalOptionsV2,
            selected = state.forceSplitIndex,
            label = ::experimentalToggleLabel,
            onSelect = { onEvent(SettingsExperimentalEventV2.ForceSplitChanged(it)) },
            enabled = enabled,
            testTag = "settings-experimental-split",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRowV2(
            title = "保存提示带修订号",
            summary = "「设置已保存」后面附上本次确认的修订号，方便定位一次修改",
            options = SettingsExperimentalOptionsV2,
            selected = state.verboseFeedback,
            label = ::experimentalToggleLabel,
            onSelect = { onEvent(SettingsExperimentalEventV2.VerboseFeedbackChanged(it)) },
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
internal fun SettingsExperimentalHintV2(
    state: SettingsExperimentalV2,
    modifier: Modifier = Modifier,
) {
    if (state.unlocked || state.tapCount == 0) return
    Text(
        text = "再点击 ${state.tapsRemaining} 次打开实验性设置",
        style = ThreadThemeV2.typography.meta,
        color = ThreadThemeV2.colors.accent,
        modifier = modifier
            .padding(horizontal = ThreadThemeV2.spacing.s5)
            .testTag("settings-experimental-hint"),
    )
}

internal val SettingsExperimentalOptionsV2 = listOf(false, true)

internal fun experimentalToggleLabel(enabled: Boolean): String = if (enabled) "开启" else "关闭"
