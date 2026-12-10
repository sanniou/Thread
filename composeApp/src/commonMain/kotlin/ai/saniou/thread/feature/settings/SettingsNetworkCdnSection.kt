package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.primitives.ThreadTextField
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Settings → 网络 → 图片来源.
 *
 * The section is built around one rule the audit called out: mirrors are a privacy choice,
 * so the official host is used until the user says otherwise, and the mirror list the source
 * API returned is shown with the weights the API reported. Selecting a host or typing a pin
 * writes through `CdnManager.reloadPolicy`, so the very next image request uses it; the probe
 * is a real GET, and a host that has not been probed shows no health.
 */
@Composable
internal fun SettingsNetworkCdnSection(
    cdn: CdnState,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val colors = ThreadTheme.colors
    val controls = enabled && cdn.controlsEnabled
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsLabel(
            title = "图片来源 CDN",
            summary = "NMB 接口会返回多个图片镜像及其权重；镜像由第三方托管，默认只用官方主机。",
            enabled = controls,
        )
        Text(
            text = "当前：${cdn.directory.currentBase}",
            style = ThreadTheme.typography.meta,
            color = colors.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = spacing.s5, vertical = spacing.s2)
                .testTag("settings-cdn-current"),
        )
        cdn.loadError?.let { message ->
            Text(
                text = "图片来源读取失败：$message",
                style = ThreadTheme.typography.meta,
                color = colors.danger,
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s2),
            )
        }
        cdn.feedback?.let { feedback ->
            SettingsInlineBanner(
                message = feedback.cdnMessage(),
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
                    onClick = { onEvent(CdnEvent.CdnConsentChanged(false)) },
                    text = "切回官方",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = controls,
                    modifier = Modifier.testTag("settings-cdn-revoke"),
                )
            }
            ThreadDivider(inset = ThreadDividerInset.Start16)
            MirrorList(cdn = cdn, enabled = controls, onEvent = onEvent)
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
        CdnOverrideField(cdn = cdn, enabled = controls, onEvent = onEvent)
        ThreadDivider(inset = ThreadDividerInset.Start16)
        CdnRefField(cdn = cdn, enabled = controls, onEvent = onEvent)
        ThreadDivider(inset = ThreadDividerInset.Start16)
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
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s3)
            .testTag("settings-cdn-consent"),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = if (asked) {
                "上次选择了官方主机。使用镜像会把图片请求发给第三方，可随时改回。"
            } else {
                "是否允许使用来源提供的第三方图片镜像？选择「保持官方」后不再询问，也可以随时改。"
            },
            style = ThreadTheme.typography.meta,
            color = ThreadTheme.colors.inkSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadButton(
                onClick = onConsent,
                text = "同意使用镜像",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = enabled,
                modifier = Modifier.testTag("settings-cdn-consent-accept"),
            )
            ThreadButton(
                onClick = onKeepOfficial,
                text = "保持官方",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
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
        Text(
            text = "来源没有返回镜像列表；当前使用官方主机。",
            style = ThreadTheme.typography.meta,
            color = ThreadTheme.colors.inkMuted,
            modifier = Modifier
                .padding(horizontal = ThreadTheme.spacing.s5, vertical = ThreadTheme.spacing.s2)
                .testTag("settings-cdn-empty"),
        )
        return
    }
    cdn.directory.hosts.forEachIndexed { index, host ->
        if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
        ThreadListRow(
            title = host.url.removePrefix("https://"),
            meta = "权重 ${weightLabel(host.weight)}",
            onClick = { onEvent(CdnEvent.CdnHostSelected(host.url)) },
            enabled = enabled,
            selected = host.isCurrent,
            trailing = if (host.isCurrent) {
                { ThreadBadge(text = "当前", tone = ThreadBadgeTone.Ok) }
            } else {
                null
            },
            modifier = Modifier.testTag("settings-cdn-host-${host.url.hashCode()}"),
        )
    }
    ThreadListRow(
        title = cdn.directory.officialBase.removePrefix("https://"),
        meta = "官方主机 · 不经过第三方",
        onClick = { onEvent(CdnEvent.CdnHostSelected("")) },
        enabled = enabled,
        selected = cdn.directory.currentBase == cdn.directory.officialBase,
        trailing = if (cdn.directory.currentBase == cdn.directory.officialBase) {
            { ThreadBadge(text = "当前", tone = ThreadBadgeTone.Ok) }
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
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag("settings-cdn-override"),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        SettingsLabel(
            title = "自定义图片主机",
            summary = "只填 https 主机名（可带端口），不要带路径；留空表示自动。",
            enabled = enabled,
        )
        ThreadTextField(
            value = cdn.overrideDraft,
            onValueChange = { onEvent(CdnEvent.CdnOverrideChanged(it)) },
            placeholder = "https://image.example.com",
            error = cdn.overrideError,
            helper = if (cdn.overrideDirty) "有未保存的修改" else "保存后立即用于图片加载",
            enabled = enabled,
            imeAction = ImeAction.Done,
            onImeAction = { onEvent(CdnEvent.CdnOverrideCommitted) },
            modifier = Modifier.testTag("settings-cdn-override-field"),
            fieldModifier = Modifier.testTag("settings-cdn-override-input"),
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadButton(
                onClick = { onEvent(CdnEvent.CdnOverrideCommitted) },
                text = "保存主机",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = enabled && cdn.canSaveOverride,
                modifier = Modifier.testTag("settings-cdn-override-save"),
            )
        }
    }
}

@Composable
private fun CdnRefField(
    cdn: CdnState,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag("settings-cdn-ref"),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        SettingsLabel(
            title = "参考页面主机",
            summary = "引用内容 HTML 的独立主机，留空用默认；不影响图片与接口。",
            enabled = enabled,
        )
        ThreadTextField(
            value = cdn.refDraft,
            onValueChange = { onEvent(CdnEvent.CdnRefOverrideChanged(it)) },
            placeholder = "https://www.nmbxd1.com",
            error = cdn.refError,
            helper = if (cdn.refDirty) "有未保存的修改" else "保存后立即用于引用读取",
            enabled = enabled,
            imeAction = ImeAction.Done,
            onImeAction = { onEvent(CdnEvent.CdnRefOverrideCommitted) },
            modifier = Modifier.testTag("settings-cdn-ref-field"),
            fieldModifier = Modifier.testTag("settings-cdn-ref-input"),
        )
        ThreadButton(
            onClick = { onEvent(CdnEvent.CdnRefOverrideCommitted) },
            text = "保存主机",
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Compact,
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
    val spacing = ThreadTheme.spacing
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
                onClick = { onEvent(CdnEvent.CdnProbeRequested(target)) },
                text = "测试",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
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
            Text(
                text = text,
                style = ThreadTheme.typography.meta,
                color = if (isError) ThreadTheme.colors.danger else ThreadTheme.colors.inkMuted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = spacing.s5, vertical = spacing.s2)
                    .testTag("settings-cdn-probe-result"),
            )
        }
    }
}

private fun weightLabel(weight: Double): String {
    val scaled = (weight * 100).toInt().coerceAtLeast(0)
    return "${scaled / 100}.${(scaled % 100).toString().padStart(2, '0')}"
}

private fun SettingsFeedback.cdnMessage(): String = when (this) {
    SettingsFeedback.Saved -> "图片来源设置已保存"
    SettingsFeedback.Reset -> "图片来源设置已重置"
    is SettingsFeedback.Failed -> message
}
