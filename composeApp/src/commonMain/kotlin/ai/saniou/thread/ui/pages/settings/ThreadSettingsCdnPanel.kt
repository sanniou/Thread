package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.settings.CdnEvent
import ai.saniou.thread.feature.settings.CdnProbePhase
import ai.saniou.thread.feature.settings.CdnState
import ai.saniou.thread.feature.settings.SettingsEvent
import ai.saniou.thread.feature.settings.SettingsFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow

/** 图片来源 CDN: consent, the published mirror list, override pins and a real probe. */
@Composable
internal fun SettingsNetworkCdnPanel(
    cdn: CdnState,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val controls = enabled && cdn.controlsEnabled
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsLabel(
            title = "图片来源 CDN",
            summary = "NMB 接口会返回多个图片镜像及其权重；镜像由第三方托管，默认只用官方主机。",
            enabled = controls,
        )
        SettingsNote(
            "当前：${cdn.directory.currentBase}",
            modifier = Modifier.testTag("settings-cdn-current"),
        )
        cdn.loadError?.let { message ->
            SettingsNote("图片来源读取失败：$message", error = true)
        }
        cdn.feedback?.let { feedback ->
            SettingsInlineBanner(
                message = when (feedback) {
                    SettingsFeedback.Saved -> "图片来源设置已保存"
                    SettingsFeedback.Reset -> "图片来源设置已重置"
                    is SettingsFeedback.Failed -> feedback.message
                },
                isError = feedback.isError,
                onDismiss = { onEvent(CdnEvent.DismissCdnFeedback) },
                modifier = Modifier.testTag("settings-cdn-feedback"),
            )
        }

        if (!cdn.settings.mirrorsConsented) {
            ConsentRow(
                asked = cdn.settings.asked,
                enabled = controls,
                onConsent = { onEvent(CdnEvent.CdnConsentChanged(true)) },
                onKeepOfficial = { onEvent(CdnEvent.CdnConsentChanged(false)) },
            )
        } else {
            SettingsActionRow(
                title = "使用镜像",
                summary = "已同意使用第三方图片镜像；可随时切回官方主机。",
                enabled = controls,
            ) {
                ThreadButton(
                    text = "切回官方",
                    onClick = { onEvent(CdnEvent.CdnConsentChanged(false)) },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    enabled = controls,
                    modifier = Modifier.testTag("settings-cdn-revoke"),
                )
            }
            ThreadHairline()
            MirrorList(cdn = cdn, enabled = controls, onEvent = onEvent)
        }

        ThreadHairline()
        CdnOverrideField(cdn = cdn, enabled = controls, onEvent = onEvent)
        ThreadHairline()
        CdnRefField(cdn = cdn, enabled = controls, onEvent = onEvent)
        ThreadHairline()
        CdnProbeRow(cdn = cdn, enabled = controls, onEvent = onEvent)
    }
}

@Composable
private fun ConsentRow(
    asked: Boolean,
    enabled: Boolean,
    onConsent: () -> Unit,
    onKeepOfficial: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings-cdn-consent"),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        SettingsNote(
            if (asked) {
                "上次选择了官方主机。使用镜像会把图片请求发给第三方，可随时改回。"
            } else {
                "是否允许使用来源提供的第三方图片镜像？选择「保持官方」后不再询问，也可以随时改。"
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            ThreadButton(
                text = "同意使用镜像",
                onClick = onConsent,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                enabled = enabled,
                modifier = Modifier.testTag("settings-cdn-consent-accept"),
            )
            ThreadButton(
                text = "保持官方",
                onClick = onKeepOfficial,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = enabled,
                modifier = Modifier.testTag("settings-cdn-consent-decline"),
            )
        }
    }
}

@Composable
private fun MirrorList(
    cdn: CdnState,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    if (cdn.directory.hosts.isEmpty()) {
        SettingsNote(
            "来源没有返回镜像列表；当前使用官方主机。",
            modifier = Modifier.testTag("settings-cdn-empty"),
        )
        return
    }
    cdn.directory.hosts.forEachIndexed { index, host ->
        if (index > 0) ThreadHairline()
        ThreadRow(
            title = host.url.removePrefix("https://"),
            meta = "权重 ${weightLabel(host.weight)}",
            selected = host.isCurrent,
            enabled = enabled,
            onClick = { onEvent(CdnEvent.CdnHostSelected(host.url)) },
            trailing = if (host.isCurrent) {
                { ThreadChip(label = "当前", variant = ThreadChipVariant.Tag) }
            } else {
                null
            },
            modifier = Modifier.testTag("settings-cdn-host-${host.url.hashCode()}"),
        )
    }
    ThreadHairline()
    ThreadRow(
        title = cdn.directory.officialBase.removePrefix("https://"),
        meta = "官方主机 · 不经过第三方",
        selected = cdn.directory.currentBase == cdn.directory.officialBase,
        enabled = enabled,
        onClick = { onEvent(CdnEvent.CdnHostSelected("")) },
        trailing = if (cdn.directory.currentBase == cdn.directory.officialBase) {
            { ThreadChip(label = "当前", variant = ThreadChipVariant.Tag) }
        } else {
            null
        },
        modifier = Modifier.testTag("settings-cdn-host-official"),
    )
}

@Composable
private fun CdnOverrideField(
    cdn: CdnState,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings-cdn-override"),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        SettingsLabel(
            title = "自定义图片主机",
            summary = "只填 https 主机名（可带端口），不要带路径；留空表示自动。",
            enabled = enabled,
        )
        ThreadField(
            value = cdn.overrideDraft,
            onValueChange = { onEvent(CdnEvent.CdnOverrideChanged(it)) },
            placeholder = "https://image.example.com",
            errorMessage = cdn.overrideError,
            helper = if (cdn.overrideDirty) "有未保存的修改" else "保存后立即用于图片加载",
            enabled = enabled,
            onSearch = { onEvent(CdnEvent.CdnOverrideCommitted) },
            modifier = Modifier.testTag("settings-cdn-override-field"),
        )
        ThreadButton(
            text = "保存主机",
            onClick = { onEvent(CdnEvent.CdnOverrideCommitted) },
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
            enabled = enabled && cdn.canSaveOverride,
            modifier = Modifier.testTag("settings-cdn-override-save"),
        )
    }
}

@Composable
private fun CdnRefField(
    cdn: CdnState,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings-cdn-ref"),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        SettingsLabel(
            title = "参考页面主机",
            summary = "引用内容 HTML 的独立主机，留空用默认；不影响图片与接口。",
            enabled = enabled,
        )
        ThreadField(
            value = cdn.refDraft,
            onValueChange = { onEvent(CdnEvent.CdnRefOverrideChanged(it)) },
            placeholder = "https://www.nmbxd1.com",
            errorMessage = cdn.refError,
            helper = if (cdn.refDirty) "有未保存的修改" else "保存后立即用于引用读取",
            enabled = enabled,
            onSearch = { onEvent(CdnEvent.CdnRefOverrideCommitted) },
            modifier = Modifier.testTag("settings-cdn-ref-field"),
        )
        ThreadButton(
            text = "保存主机",
            onClick = { onEvent(CdnEvent.CdnRefOverrideCommitted) },
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
            enabled = enabled && cdn.canSaveRef,
            modifier = Modifier.testTag("settings-cdn-ref-save"),
        )
    }
}

@Composable
private fun CdnProbeRow(
    cdn: CdnState,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    val phase = cdn.probePhase
    val running = phase is CdnProbePhase.Running
    val target = cdn.directory.currentBase
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsActionRow(
            title = "测试图片主机",
            summary = "对当前主机发一次真实请求，报告状态码与耗时；只读诊断，不改配置。",
            enabled = enabled,
        ) {
            ThreadButton(
                text = "测试",
                onClick = { onEvent(CdnEvent.CdnProbeRequested(target)) },
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                enabled = enabled && !running,
                loading = running,
                modifier = Modifier.testTag("settings-cdn-probe"),
            )
        }
        val line: Pair<String, Boolean>? = when (phase) {
            CdnProbePhase.Idle -> null
            is CdnProbePhase.Running -> "正在请求 ${phase.url}…" to false
            is CdnProbePhase.Success ->
                "${phase.url} → ${phase.statusCode} · ${phase.latencyMillis} ms" to false
            is CdnProbePhase.Failure -> "${phase.url} 失败：${phase.message}" to true
        }
        line?.let { (text, isError) ->
            SettingsNote(text, error = isError, modifier = Modifier.testTag("settings-cdn-probe-result"))
        }
    }
}

private fun weightLabel(weight: Double): String {
    val scaled = (weight * 100).toInt().coerceAtLeast(0)
    return "${scaled / 100}.${(scaled % 100).toString().padStart(2, '0')}"
}
