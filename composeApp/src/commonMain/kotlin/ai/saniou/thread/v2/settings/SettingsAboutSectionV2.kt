package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * Settings -> 关于: version, build, licences, diagnostics, the shortcut reference and
 * the two repository links.
 *
 * Every entry opens a surface that exists. The shortcut sheet renders
 * `WorkbenchShortcutsV2.entries` — the same table the shell dispatches — and is also
 * reachable from `?` anywhere; this row is the discoverable path, not the only one.
 */
@Composable
internal fun SettingsAboutV2Content(
    about: SettingsAboutV2,
    onOpen: (String) -> Unit,
    onOpenShortcuts: () -> Unit,
    onOpenLicenses: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenNetwork: () -> Unit = {},
    onCheckUpdate: () -> Unit = {},
    /** False when the graph has no update port, so the row is not offered at all. */
    canCheckUpdate: Boolean = false,
    /** Hidden 实验性 slice; seven taps on 版本 unlock the section below. */
    experimental: SettingsExperimentalV2 = SettingsExperimentalV2(),
    onExperimentalEvent: (SettingsExperimentalEventV2) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsAboutRowV2(
            label = "版本",
            value = about.version,
            onTap = { onExperimentalEvent(SettingsExperimentalEventV2.VersionTapped) },
            testTag = "settings-version",
        )
        SettingsExperimentalHintV2(state = experimental)
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsAboutRowV2(label = "构建", value = about.build)
        ThreadDivider(inset = ThreadDividerInset.Start16)
        if (canCheckUpdate) {
            SettingsAboutLinkRowV2(
                title = "检查更新",
                summary = "读取发布页的最新版本，下载后交给系统安装",
                buttonText = "检查",
                contentDescription = "检查更新",
                testTag = "settings-update-open",
                onClick = onCheckUpdate,
            )
            ThreadDivider(inset = ThreadDividerInset.Start16)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = spacing.s5, vertical = spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                SettingsLabelV2(
                    title = "快捷键",
                    summary = "查看工作台真正注册的全局按键",
                )
            }
            ThreadButton(
                onClick = onOpenShortcuts,
                text = "查看",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                contentDescription = "查看快捷键",
                modifier = Modifier.testTag("settings-shortcuts-open"),
            )
        }
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsAboutLinkRowV2(
            title = "开源许可",
            summary = "直接依赖与各自的许可证，可打开原文",
            buttonText = "查看",
            contentDescription = "查看开源许可",
            testTag = "settings-licenses-open",
            onClick = onOpenLicenses,
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsAboutLinkRowV2(
            title = "诊断信息",
            summary = "版本、外观、来源、网络与存储的只读快照",
            buttonText = "查看",
            contentDescription = "查看诊断信息",
            testTag = "settings-diagnostics-open",
            onClick = onOpenDiagnostics,
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsAboutLinkRowV2(
            title = "网络请求日志",
            summary = "传输层写入的环形缓冲、DoH 缓存与来源健康",
            buttonText = "前往",
            contentDescription = "前往网络诊断",
            testTag = "settings-about-network",
            onClick = onOpenNetwork,
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadButton(
                onClick = { onOpen(about.sourceUrl) },
                text = "源代码",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onOpen(about.issuesUrl) },
                text = "问题反馈",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            // 版本比较属于 1.16 的更新能力；这里只提供真实的发布页入口。
            ThreadButton(
                onClick = { onOpen(about.releasesUrl) },
                text = "版本发布",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                modifier = Modifier.testTag("settings-releases-open"),
            )
        }
        if (experimental.unlocked) {
            ThreadDivider(inset = ThreadDividerInset.Start16)
            SettingsExperimentalSectionV2(
                state = experimental,
                onEvent = onExperimentalEvent,
                modifier = Modifier.testTag("settings-experimental"),
            )
        }
        Text(
            text = "诊断快照只包含本机已读取的配置与计数，不包含账号凭据或消息正文。",
            style = typography.meta,
            color = colors.inkMuted,
            modifier = Modifier.padding(
                start = spacing.s5,
                end = spacing.s5,
                bottom = spacing.s4,
            ),
        )
    }
}

@Composable
private fun SettingsAboutLinkRowV2(
    title: String,
    summary: String,
    buttonText: String,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s5, vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SettingsLabelV2(title = title, summary = summary)
        }
        ThreadButton(
            onClick = onClick,
            text = buttonText,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Compact,
            contentDescription = contentDescription,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun SettingsAboutRowV2(
    label: String,
    value: String,
    onTap: (() -> Unit)? = null,
    testTag: String? = null,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .then(if (onTap != null) Modifier.clickable(onClick = onTap) else Modifier)
            .padding(horizontal = spacing.s5, vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Text(
            text = label,
            style = typography.uiBody,
            color = colors.ink,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = typography.numeric,
            color = colors.inkSecondary,
            maxLines = 1,
        )
    }
}
