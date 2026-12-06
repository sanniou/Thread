package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.network.networkEngineCapabilities
import ai.saniou.thread.network.doh.DohHealthSnapshot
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

private const val PROXY_SEGMENT_MAX_WIDTH_DP = 280

/**
 * Settings -> 网络: proxy + engine diagnostics.
 *
 * Split out of [SettingsNetworkSectionV2] to keep both files under the product line
 * budget. Everything here is driven by real values: the proxy type/host/port are the
 * persisted keys the OkHttp engine reads per connection, and the engine line is the
 * resolver's own attempt log — there is no fabricated "connected" state.
 */
@Composable
internal fun SettingsNetworkProxySectionV2(
    network: NetworkStateV2,
    enabled: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        ThreadDivider(inset = ThreadDividerInset.Start16)
        ProxyControlV2(
            network = network,
            enabled = enabled,
            onEvent = onEvent,
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        EngineDiagnosticsV2(network.engineHealth)
    }
}

@Composable
private fun ProxyControlV2(
    network: NetworkStateV2,
    enabled: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    SettingsControlShellV2(
        title = "代理",
        summary = "HTTP/SOCKS5 代理只作用于 OkHttp 引擎（JVM、Android）；iOS 与浏览器引擎由系统接管，" +
            "该设置不会生效。保存后下一次连接即使用新代理，无需重启。",
    ) {
        ThreadSegmentedTabs(
            options = NetworkProxyTypeV2.options,
            selected = network.settings.proxyType,
            onSelect = { onEvent(SettingsEventV2.ProxyTypeSelected(it)) },
            label = { it.label },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings-proxy-type"),
        )
        if (!network.settings.proxyType.isEnabled) return@SettingsControlShellV2

        ThreadTextField(
            value = network.proxyHostDraft,
            onValueChange = { onEvent(SettingsEventV2.ProxyHostChanged(it)) },
            placeholder = "127.0.0.1",
            label = "主机",
            error = network.proxyHostError,
            helper = if (network.proxyHostDirty) "有未保存的修改" else "只填主机名或 IP",
            enabled = enabled,
            imeAction = ImeAction.Next,
            modifier = Modifier.testTag("settings-proxy-host"),
            fieldModifier = Modifier.testTag("settings-proxy-host-input"),
        )
        ThreadTextField(
            value = network.proxyUsernameDraft,
            onValueChange = { onEvent(SettingsEventV2.ProxyUsernameChanged(it)) },
            placeholder = "可选",
            label = "用户名",
            helper = "HTTP/SOCKS5 basic 认证；留空表示不认证",
            enabled = enabled,
            imeAction = ImeAction.Next,
            modifier = Modifier.testTag("settings-proxy-username"),
            fieldModifier = Modifier.testTag("settings-proxy-username-input"),
        )
        ThreadTextField(
            value = network.proxyPasswordDraft,
            onValueChange = { onEvent(SettingsEventV2.ProxyPasswordChanged(it)) },
            placeholder = "可选",
            label = "密码",
            helper = "只保存在本机设置仓库",
            enabled = enabled,
            imeAction = ImeAction.Next,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.testTag("settings-proxy-password"),
            fieldModifier = Modifier.testTag("settings-proxy-password-input"),
        )
        ThreadTextField(
            value = network.proxyPortDraft,
            onValueChange = { onEvent(SettingsEventV2.ProxyPortChanged(it)) },
            placeholder = "7890",
            label = "端口",
            error = network.proxyPortError,
            helper = if (network.proxyPortDirty) "有未保存的修改" else "1–65535",
            enabled = enabled,
            imeAction = ImeAction.Done,
            onImeAction = { onEvent(SettingsEventV2.ProxyCommitted) },
            modifier = Modifier.testTag("settings-proxy-port"),
            fieldModifier = Modifier.testTag("settings-proxy-port-input"),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            if (network.proxyDirty) {
                Text(
                    text = "尚未保存",
                    style = ThreadThemeV2.typography.meta,
                    color = ThreadThemeV2.colors.inkMuted,
                )
            }
            ThreadButton(
                onClick = { onEvent(SettingsEventV2.ProxyCommitted) },
                text = "保存代理",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = enabled && network.canSaveProxy,
                modifier = Modifier.testTag("settings-proxy-save"),
            )
            ThreadButton(
                onClick = { onEvent(SettingsEventV2.ProxyTestRequested) },
                text = "测试代理",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = enabled && network.canTestProxy,
                loading = network.proxyTestPhase == ProxyTestPhaseV2.Running,
                modifier = Modifier.testTag("settings-proxy-test"),
            )
        }
        ProxyTestLineV2(phase = network.proxyTestPhase)
    }
}

@Composable
private fun ProxyTestLineV2(phase: ProxyTestPhaseV2) {
    val text: String
    val isError: Boolean
    when (phase) {
        ProxyTestPhaseV2.Idle -> return
        ProxyTestPhaseV2.Running -> {
            text = "正在通过代理请求 ${ai.saniou.thread.network.ProxyProbeRequest.DEFAULT_PROBE_URL}…"
            isError = false
        }
        is ProxyTestPhaseV2.Success -> {
            val result = phase.result
            text = if (result.success) {
                "代理可用 · ${result.statusCode ?: "—"} · ${result.latencyMillis} ms"
            } else {
                "代理请求失败：${result.detail}"
            }
            isError = !result.success
        }
        is ProxyTestPhaseV2.Failure -> {
            text = phase.message
            isError = true
        }
    }
    Text(
        text = text,
        style = ThreadThemeV2.typography.meta,
        color = if (isError) ThreadThemeV2.colors.danger else ThreadThemeV2.colors.inkMuted,
        maxLines = 3,
        modifier = Modifier.testTag("settings-proxy-test-result"),
    )
}

@Composable
private fun EngineDiagnosticsV2(health: DohHealthSnapshot?) {
    val spacing = ThreadThemeV2.spacing
    val colors = ThreadThemeV2.colors
    val capabilities = networkEngineCapabilities
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag("settings-network-engine"),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        SettingsLabelV2(
            title = "引擎解析",
            summary = engineCapabilityLineV2(
                engineName = capabilities.engineName,
                dohDns = capabilities.dohDns,
                proxy = capabilities.proxy,
                ech = capabilities.ech,
            ),
        )
        Text(
            text = engineHealthLineV2(health),
            style = ThreadThemeV2.typography.meta,
            color = if (health?.last?.success == false) colors.danger else colors.inkMuted,
            modifier = Modifier.testTag("settings-network-engine-health"),
        )
    }
}

/**
 * One line per platform capability. ECH is spelled out as unsupported because Ktor
 * 3.6.2 / OkHttp 4.12.0 expose no ECH setting on any target — a switch would lie.
 */
internal fun engineCapabilityLineV2(
    engineName: String,
    dohDns: Boolean,
    proxy: Boolean,
    ech: Boolean,
): String = buildString {
    append(engineName)
    append(" · DoH ")
    append(if (dohDns) "已接入" else "由系统解析")
    append(" · 代理 ")
    append(if (proxy) "可配置" else "由系统接管")
    append(" · ECH ")
    append(if (ech) "可配置" else "不可配置（当前 Ktor/OkHttp 无此设置）")
}

/** Real attempt log; `null` means the engine has not resolved through DoH yet. */
internal fun engineHealthLineV2(health: DohHealthSnapshot?): String {
    val last = health?.last ?: return "尚未通过 DoH 解析；下一次请求会使用所选服务。"
    return if (last.success) {
        "${last.providerName} · ${last.hostname} · ${last.latencyMillis} ms"
    } else {
        "${last.providerName} 解析失败（${last.error ?: "未知错误"}），已回退系统解析"
    }
}
