package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.theme.ThreadTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * About -> 诊断信息: a snapshot of values the app has actually read.
 *
 * Every line comes from [SettingsState] (persisted preferences, the loaded source
 * catalog, the measured storage snapshot, the bounded request log) or from
 * [SettingsAbout] (the version mirror checked by `SettingsBuildInfoTest`).
 * Nothing here is estimated; a value that has not loaded renders as 未加载 instead of
 * a plausible-looking default.
 */
internal fun diagnosticsLines(
    state: SettingsState,
    about: SettingsAbout,
): List<Pair<String, String>> {
    val preferences = state.preferences
    val network = state.network.settings
    return buildList {
        add("版本" to "${about.version} (${about.build})")
        add("主题" to "${themeLabel(state.themeSelection)} / ${themeSummary(state.themeSelection)}")
        add(
            "密度 / 字号" to
                "${densityLabel(SettingsAppearanceMapper.density(preferences.density))} / " +
                "${state.fontScalePercent}%",
        )
        add("阅读宽度 / 行高" to "${state.readerWidthDp} dp / ${lineHeightLabel(state.readerLineHeightPercent)}")
        add("来源" to if (state.sourcesLoaded) "${state.sources.size} 个已启用" else "未加载")
        add("DoH / 代理" to "${network.provider.label} / ${network.proxyType.label}")
        add(
            "图片来源" to if (network.imageCdnEnabled) {
                network.imageCdnBase.ifBlank { "已开启，未填自定义地址" }
            } else {
                "关闭"
            },
        )
        add("请求记录" to "${state.diagnostics.log.size} 条（进程内环形缓冲）")
        add(
            "存储" to "数据库 ${StorageFormat.bytes(state.storage.snapshot?.databaseBytes)} / " +
                "图片缓存 ${StorageFormat.bytes(state.storage.snapshot?.imageCacheBytes)}",
        )
        add("屏蔽规则" to "${state.block.rules.size} 条")
    }
}

/** Plain-text rendering used by the copy action; one `label: value` per line. */
internal fun diagnosticsText(lines: List<Pair<String, String>>): String =
    lines.joinToString(separator = "\n") { (label, value) -> "$label: $value" }

private const val DIAGNOSTICS_SHEET_TAG = "settings-diagnostics-sheet"

@Composable
internal fun SettingsDiagnosticsSheet(
    lines: List<Pair<String, String>>,
    canCopyText: Boolean,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "诊断信息",
        subtitle = if (canCopyText) "只读快照，可复制给开发者" else "只读快照（当前宿主没有剪贴板）",
        onDismiss = onDismiss,
        dismissContentDescription = "关闭诊断信息",
        modifier = Modifier.testTag(DIAGNOSTICS_SHEET_TAG),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            lines.forEachIndexed { index, (label, value) ->
                if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .padding(horizontal = spacing.s5, vertical = spacing.s2)
                        .testTag("settings-diagnostics-$index"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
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
                        style = typography.meta,
                        color = colors.inkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1.4f),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s5, vertical = spacing.s3),
                horizontalArrangement = Arrangement.End,
            ) {
                ThreadButton(
                    onClick = onCopy,
                    text = "复制",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = canCopyText,
                    contentDescription = "复制诊断信息",
                    modifier = Modifier.testTag("settings-diagnostics-copy"),
                )
            }
        }
    }
}
