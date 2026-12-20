package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadSheet
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.settings.SettingsAbout
import ai.saniou.thread.feature.settings.SettingsExperimental
import ai.saniou.thread.feature.settings.SettingsExperimentalEvent
import ai.saniou.thread.feature.settings.SettingsExperimentalStore
import ai.saniou.thread.feature.settings.SettingsState
import ai.saniou.thread.feature.settings.StorageFormat
import ai.saniou.thread.feature.settings.densityLabel
import ai.saniou.thread.feature.settings.themeLabel
import ai.saniou.thread.feature.settings.themeSummary
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow

/** Third-party licences bundled with the app; versions live in the version catalog. */
internal object SettingsLicenses {

    data class LicenseEntry(
        val name: String,
        val license: String,
        val url: String,
    )

    val entries: List<LicenseEntry> = listOf(
        LicenseEntry(
            name = "Kotlin / kotlinx.coroutines / kotlinx.serialization / kotlinx-datetime",
            license = "Apache-2.0",
            url = "https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt",
        ),
        LicenseEntry(
            name = "Compose Multiplatform（runtime / foundation / ui / material3）",
            license = "Apache-2.0",
            url = "https://github.com/JetBrains/compose-multiplatform/blob/master/LICENSE.txt",
        ),
        LicenseEntry(
            name = "Ktor client",
            license = "Apache-2.0",
            url = "https://github.com/ktorio/ktor/blob/main/LICENSE",
        ),
        LicenseEntry(
            name = "Ktorfit",
            license = "Apache-2.0",
            url = "https://github.com/Foso/Ktorfit/blob/master/LICENSE",
        ),
        LicenseEntry(
            name = "Kodein DI",
            license = "MPL-2.0",
            url = "https://github.com/Kodein-Framework/Kodein-DI/blob/master/LICENSE.txt",
        ),
        LicenseEntry(
            name = "SQLDelight",
            license = "Apache-2.0",
            url = "https://github.com/sqldelight/sqldelight/blob/master/LICENSE.txt",
        ),
        LicenseEntry(
            name = "Coil 3（图片加载）",
            license = "Apache-2.0",
            url = "https://github.com/coil-kt/coil/blob/main/LICENSE.txt",
        ),
        LicenseEntry(
            name = "Voyager（导航）",
            license = "Apache-2.0",
            url = "https://github.com/adrielcafe/voyager/blob/main/LICENSE",
        ),
        LicenseEntry(
            name = "Compose WebView（KevinnZou）",
            license = "Apache-2.0",
            url = "https://github.com/KevinnZou/compose-webview-multiplatform/blob/main/LICENSE",
        ),
        LicenseEntry(
            name = "Wire（Protocol Buffers）",
            license = "Apache-2.0",
            url = "https://github.com/square/wire/blob/master/LICENSE.txt",
        ),
        LicenseEntry(
            name = "AndroidX（core / activity / lifecycle / paging）",
            license = "Apache-2.0",
            url = "https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt",
        ),
    )
}

private const val LICENSES_SHEET_TAG = "settings-licenses-sheet"

@Composable
internal fun SettingsLicensesSheet(
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ThreadSheet(
        visible = true,
        onDismiss = onDismiss,
        title = "开源许可",
        subtitle = "直接依赖与其许可证",
        dismissContentDescription = "关闭开源许可",
        modifier = Modifier.testTag(LICENSES_SHEET_TAG),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsLicenses.entries.forEachIndexed { index, entry ->
                if (index > 0) ThreadHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = ThreadTheme.spacing.s8)
                        .testTag("settings-license-$index"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = entry.name,
                            style = ThreadTheme.typography.body.copy(color = ThreadTheme.colors.ink),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        BasicText(
                            text = entry.license,
                            style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
                        )
                    }
                    ThreadButton(
                        text = "查看",
                        onClick = { onOpen(entry.url) },
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                        contentDescription = "查看 ${entry.name} 的许可证",
                    )
                }
            }
            SettingsNote("完整的许可证文本随各自依赖的发布包提供；此处的清单只做署名与链接。")
        }
    }
}

/** About -> 诊断信息: a snapshot of values the app has actually read. */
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
                "${densityLabel(state.appearance.density)} / ${state.fontScalePercent}%",
        )
        add("阅读宽度 / 行高" to "${state.readerWidthDp} dp / ${state.readerLineHeightPercent}%")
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
    ThreadSheet(
        visible = true,
        onDismiss = onDismiss,
        title = "诊断信息",
        subtitle = if (canCopyText) "只读快照，可复制给开发者" else "只读快照（当前宿主没有剪贴板）",
        dismissContentDescription = "关闭诊断信息",
        modifier = Modifier.testTag(DIAGNOSTICS_SHEET_TAG),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            lines.forEachIndexed { index, (label, value) ->
                if (index > 0) ThreadHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .padding(vertical = ThreadTheme.spacing.s4)
                        .testTag("settings-diagnostics-$index"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
                ) {
                    BasicText(
                        text = label,
                        style = ThreadTheme.typography.body.copy(color = ThreadTheme.colors.ink),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    BasicText(
                        text = value,
                        style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkSecondary),
                        modifier = Modifier.weight(1.4f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ThreadButton(
                    text = "复制",
                    onClick = onCopy,
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                    enabled = canCopyText,
                    contentDescription = "复制诊断信息",
                    modifier = Modifier.testTag("settings-diagnostics-copy"),
                )
            }
        }
    }
}

/**
 * About panel with version/build, the update entry, licence/diagnostics sheets, the
 * real repository links and the hidden experimental section behind seven taps.
 */
@Composable
internal fun ThreadAboutPanel(
    currentVersion: String,
    onCheckUpdate: (() -> Unit)?,
    onOpenUri: (String) -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    experimentalStore: SettingsExperimentalStore?,
    experimental: SettingsExperimental,
) {
    val about = SettingsAbout(
        version = currentVersion.ifBlank { SettingsAbout.Default.version },
    )
    PanelTitle("关于 Thread", "桌面优先的论坛与阅读工作台")
    SettingsNote(
        "Thread · 草稿预览版。参考项目：TiebaLite（GPLv3）、lightdao、CFluxDo；感谢原作者。",
    )

    ThreadHairline()
    AboutValueRow(
        label = "版本",
        value = about.version,
        testTag = "settings-version",
        onClick = { experimentalStore?.dispatch(SettingsExperimentalEvent.VersionTapped) },
    )
    if (!experimental.unlocked && experimental.tapCount > 0) {
        SettingsNote(
            "再点击 ${experimental.tapsRemaining} 次打开实验性设置",
            modifier = Modifier.testTag("settings-experimental-hint"),
        )
    }
    AboutValueRow(label = "构建", value = about.build)
    ThreadHairline()

    if (onCheckUpdate != null) {
        SettingsActionRow(
            title = "检查更新",
            summary = "读取发布页的最新版本，下载后交给系统安装",
            modifier = Modifier.testTag("settings-update-open"),
        ) {
            ThreadButton(
                text = "检查",
                onClick = onCheckUpdate,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                contentDescription = "检查更新",
            )
        }
        ThreadHairline()
    }

    SettingsActionRow(
        title = "开源许可",
        summary = "直接依赖与各自的许可证，可打开原文",
        modifier = Modifier.testTag("settings-licenses-open"),
    ) {
        ThreadButton(
            text = "查看",
            onClick = onOpenLicenses,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
            contentDescription = "查看开源许可",
            modifier = Modifier.testTag("settings-licenses-open-button"),
        )
    }
    ThreadHairline()
    SettingsActionRow(
        title = "诊断信息",
        summary = "版本、外观、来源、网络与存储的只读快照",
        modifier = Modifier.testTag("settings-diagnostics-open"),
    ) {
        ThreadButton(
            text = "查看",
            onClick = onOpenDiagnostics,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
            contentDescription = "查看诊断信息",
            modifier = Modifier.testTag("settings-diagnostics-open-button"),
        )
    }
    ThreadHairline()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        ThreadButton(
            text = "源代码",
            onClick = { onOpenUri(about.sourceUrl) },
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
        )
        ThreadButton(
            text = "问题反馈",
            onClick = { onOpenUri(about.issuesUrl) },
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
        )
        ThreadButton(
            text = "版本发布",
            onClick = { onOpenUri(about.releasesUrl) },
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
            modifier = Modifier.testTag("settings-releases-open"),
        )
    }

    if (experimental.unlocked) {
        ThreadHairline()
        SettingsExperimentalSection(experimental = experimental, store = experimentalStore)
    }

    SettingsNote("诊断快照只包含本机已读取的配置与计数，不包含账号凭据或消息正文。")
}

@Composable
private fun AboutValueRow(
    label: String,
    value: String,
    testTag: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = ThreadTheme.spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        BasicText(
            text = label,
            style = ThreadTheme.typography.body.copy(color = ThreadTheme.colors.ink),
            modifier = Modifier.weight(1f),
        )
        BasicText(
            text = value,
            style = ThreadTheme.typography.tabular(ThreadTheme.typography.body).copy(color = ThreadTheme.colors.inkSecondary),
        )
    }
}

@Composable
private fun SettingsExperimentalSection(
    experimental: SettingsExperimental,
    store: SettingsExperimentalStore?,
) {
    SettingsLabel("实验性")
    SettingsOptionRow(
        title = "窄窗口并排目录",
        summary = "宽度不足时也让目录与内容并排，省掉返回目录的一步；布局会很挤，仅供试验",
        options = listOf(false, true),
        selected = experimental.forceSplitIndex,
        label = { if (it) "开启" else "关闭" },
        onSelect = { store?.dispatch(SettingsExperimentalEvent.ForceSplitChanged(it)) },
        enabled = experimental.controlsEnabled,
        testTag = "settings-experimental-split",
    )
    ThreadHairline()
    SettingsOptionRow(
        title = "保存提示带修订号",
        summary = "「设置已保存」后面附上本次确认的修订号，方便定位一次修改",
        options = listOf(false, true),
        selected = experimental.verboseFeedback,
        label = { if (it) "开启" else "关闭" },
        onSelect = { store?.dispatch(SettingsExperimentalEvent.VerboseFeedbackChanged(it)) },
        enabled = experimental.controlsEnabled,
        testTag = "settings-experimental-verbose",
    )
    experimental.error?.let { message ->
        SettingsNote(message, error = true, modifier = Modifier.testTag("settings-experimental-error"))
    }
    SettingsNote(
        "这两项只改变设置页自身的行为；关闭即恢复。版本行连续点击 7 次可再次进入。",
        modifier = Modifier.testTag("settings-experimental-note"),
    )
}
