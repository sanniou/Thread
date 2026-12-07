package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.network.edge.EdgeOrderSnapshot
import ai.saniou.thread.network.edge.MeasuredEdgeSelector
import ai.saniou.thread.network.networkEngineCapabilities
import ai.saniou.thread.network.vpn.VpnGuardSnapshot
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val EdgeToggleOptionsV2: List<Boolean> = listOf(false, true)
private const val TOGGLE_MAX_WIDTH_DP = 240

/**
 * Settings → 网络 → 边缘与隧道.
 *
 * Two persisted switches with a real engine effect:
 * - 实测排序 (`network.edgeSelect`) makes `PolicyDohDns` race the resolved candidates and
 *   hand OkHttp the fastest first. The list below is the selector's own cache, so every
 *   number is a measurement and an unmeasured address says so.
 * - VPN 隧道保护 (`network.vpnGuard`) suspends that race while a tunnel adapter is up; the
 *   row states the adapter it found instead of claiming the guard "works".
 *
 * Nothing here is a timer: opening the section asks for the live cache and one adapter
 * scan, and both actions are the same port calls the engine uses.
 */
@Composable
internal fun SettingsNetworkEdgeSectionV2(
    network: NetworkStateV2,
    diagnostics: NetworkDiagnosticsV2,
    enabled: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val capabilities = networkEngineCapabilities
    LaunchedEffect(Unit) {
        onEvent(EdgeEventV2.EdgeOrdersRequested)
        onEvent(EdgeEventV2.VpnCheckRequested)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        SettingsLabelV2(
            title = "边缘与隧道",
            summary = "解析到多个地址时按实测延迟排序；VPN 隧道建立时暂停排序，避免测到隧道而不是边缘。",
            enabled = enabled,
        )
        SettingsControlShellV2(
            title = "实测排序",
            summary = edgeSummary(),
        ) {
            ThreadSegmentedTabs(
                options = EdgeToggleOptionsV2,
                selected = network.settings.edgeSelectionEnabled,
                onSelect = { onEvent(EdgeEventV2.EdgeSelectionToggled(it)) },
                label = { if (it) "开启排序" else "关闭排序" },
                enabled = enabled && capabilities.edgeSelection,
                modifier = Modifier
                    .widthIn(max = TOGGLE_MAX_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .testTag("settings-edge-select"),
            )
        }
        if (capabilities.edgeSelection) {
            EdgeOrdersBlockV2(diagnostics, onEvent)
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsControlShellV2(
            title = "VPN 隧道保护",
            summary = vpnSummary(diagnostics.vpn, capabilities.vpnDetection),
        ) {
            ThreadSegmentedTabs(
                options = EdgeToggleOptionsV2,
                selected = network.settings.vpnGuardEnabled,
                onSelect = { onEvent(EdgeEventV2.VpnGuardToggled(it)) },
                label = { if (it) "开启保护" else "关闭保护" },
                enabled = enabled && capabilities.vpnDetection,
                modifier = Modifier
                    .widthIn(max = TOGGLE_MAX_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .testTag("settings-vpn-guard"),
            )
        }
        VpnStatusRowV2(diagnostics, capabilities.vpnDetection, onEvent)
        diagnostics.edgeNotice?.let { message ->
            Text(
                text = message,
                style = ThreadThemeV2.typography.meta,
                color = ThreadThemeV2.colors.inkSecondary,
                modifier = Modifier
                    .padding(horizontal = ThreadThemeV2.spacing.s5, vertical = ThreadThemeV2.spacing.s2)
                    .testTag("settings-edge-notice"),
            )
        }
    }
}

private fun edgeSummary(): String = if (networkEngineCapabilities.edgeSelection) {
    "对解析结果做一次 TCP 443 连通测试（每主机缓存 " +
        "${MeasuredEdgeSelector.DEFAULT_TTL_MILLIS / 1_000}s）；测不到时保持原顺序。"
} else {
    "当前引擎（${networkEngineCapabilities.engineName}）不暴露解析结果，无法排序。"
}

private fun vpnSummary(snapshot: VpnGuardSnapshot?, supported: Boolean): String = when {
    !supported -> "当前平台无法枚举网卡，检测不可用。"
    snapshot == null -> "检测到 VPN/TUN 网卡时暂停实测排序；尚未检测。"
    snapshot.edgeSelectionSuspended -> "已暂停实测排序：${snapshot.tunnelList()}"
    snapshot.tunnelPresent && !snapshot.guardEnabled ->
        "检测到 ${snapshot.tunnelList()}；开启后将在隧道期间暂停实测排序。"
    else -> "未检测到隧道；开启后隧道出现时自动暂停实测排序。"
}

private fun VpnGuardSnapshot.tunnelList(): String =
    tunnels.joinToString("、") { "${it.name}（${it.kind.label}）" }

@Composable
private fun EdgeOrdersBlockV2(
    diagnostics: NetworkDiagnosticsV2,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    SettingsActionRowV2(
        title = "当前顺序",
        summary = "每个主机最近一次实测的地址顺序与延迟；有效期过后或 DoH 服务变化会重新测。",
        enabled = true,
    ) {
        ThreadButton(
            onClick = { onEvent(EdgeEventV2.EdgeOrdersRequested) },
            text = "刷新",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            enabled = !diagnostics.edgeOrdersLoading,
            loading = diagnostics.edgeOrdersLoading,
            modifier = Modifier.testTag("settings-edge-orders-refresh"),
        )
        ThreadButton(
            onClick = { onEvent(EdgeEventV2.ClearEdgeOrdersRequested) },
            text = "清除",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            enabled = !diagnostics.edgeOrdersLoading && diagnostics.edgeOrders.isNotEmpty(),
            modifier = Modifier.testTag("settings-edge-orders-clear"),
        )
    }
    if (diagnostics.edgeOrdersLoading && diagnostics.edgeOrders.isEmpty()) {
        Text(
            text = "正在读取实测排序…",
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
            modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s1),
        )
    }
    diagnostics.edgeOrders.forEach { order ->
        Text(
            text = order.toLine(),
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = spacing.s5, vertical = spacing.s1)
                .testTag("settings-edge-order-${order.host}"),
        )
    }
    if (diagnostics.edgeOrders.isEmpty() && !diagnostics.edgeOrdersLoading) {
        Text(
            text = "还没有实测记录；开启实测排序并打开任一页面后，这里会显示真实顺序。",
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
            modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s2),
        )
    }
}

/** `host: 1.2.3.4 34ms → 5.6.7.8 未测量` — never a fabricated latency. */
private fun EdgeOrderSnapshot.toLine(): String = buildString {
    append(host)
    append(": ")
    append(
        entries.joinToString(" → ") { entry ->
            val latency = entry.latencyMillis?.let { "${it}ms" } ?: "未测量"
            "${entry.address} $latency"
        },
    )
}

@Composable
private fun VpnStatusRowV2(
    diagnostics: NetworkDiagnosticsV2,
    supported: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
) {
    SettingsActionRowV2(
        title = "最近检测",
        summary = vpnStatusLine(diagnostics.vpn, supported),
        enabled = true,
    ) {
        ThreadButton(
            onClick = { onEvent(EdgeEventV2.VpnCheckRequested) },
            text = "重新检测",
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Compact,
            enabled = supported && !diagnostics.vpnChecking,
            loading = diagnostics.vpnChecking,
            modifier = Modifier.testTag("settings-vpn-check"),
        )
    }
}

private fun vpnStatusLine(snapshot: VpnGuardSnapshot?, supported: Boolean): String = when {
    !supported -> "本平台没有网卡枚举接口。"
    snapshot == null -> "尚未检测。"
    snapshot.checkedAtMillis == null -> "尚未检测。"
    snapshot.tunnelPresent -> "检测到 ${snapshot.tunnelList()}。"
    else -> "未检测到隧道网卡。"
}
