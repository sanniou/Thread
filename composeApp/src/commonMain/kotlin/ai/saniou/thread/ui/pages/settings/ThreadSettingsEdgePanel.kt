package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadSegmented
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.settings.EdgeEvent
import ai.saniou.thread.feature.settings.NetworkDiagnostics
import ai.saniou.thread.feature.settings.NetworkState
import ai.saniou.thread.feature.settings.SettingsEvent
import ai.saniou.thread.network.edge.EdgeOrderSnapshot
import ai.saniou.thread.network.edge.MeasuredEdgeSelector
import ai.saniou.thread.network.networkEngineCapabilities
import ai.saniou.thread.network.vpn.VpnGuardSnapshot
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** 网络 → 边缘与隧道: measured ordering and the VPN guard, both real engine switches. */
@Composable
internal fun SettingsNetworkEdgePanel(
    network: NetworkState,
    diagnostics: NetworkDiagnostics,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val capabilities = networkEngineCapabilities
    LaunchedEffect(Unit) {
        onEvent(EdgeEvent.EdgeOrdersRequested)
        onEvent(EdgeEvent.VpnCheckRequested)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        SettingsLabel(
            title = "边缘与隧道",
            summary = "解析到多个地址时按实测延迟排序；VPN 隧道建立时暂停排序，避免测到隧道而不是边缘。",
            enabled = enabled,
        )
        SettingsControlBlock(title = "实测排序", summary = edgeSummary()) {
            ThreadSegmented(
                items = listOf(ThreadTabItem("off", "关闭排序"), ThreadTabItem("on", "开启排序")),
                selectedId = if (network.settings.edgeSelectionEnabled) "on" else "off",
                onSelect = { id -> onEvent(EdgeEvent.EdgeSelectionToggled(id == "on")) },
                modifier = Modifier.testTag("settings-edge-select"),
            )
        }
        if (capabilities.edgeSelection) {
            EdgeOrdersBlock(diagnostics, onEvent)
        }

        ThreadHairline()
        SettingsControlBlock(
            title = "VPN 隧道保护",
            summary = vpnSummary(diagnostics.vpn, capabilities.vpnDetection),
        ) {
            ThreadSegmented(
                items = listOf(ThreadTabItem("off", "关闭保护"), ThreadTabItem("on", "开启保护")),
                selectedId = if (network.settings.vpnGuardEnabled) "on" else "off",
                onSelect = { id -> onEvent(EdgeEvent.VpnGuardToggled(id == "on")) },
                modifier = Modifier.testTag("settings-vpn-guard"),
            )
        }
        VpnStatusRow(diagnostics, capabilities.vpnDetection, onEvent)
        diagnostics.edgeNotice?.let { message ->
            SettingsNote(message, modifier = Modifier.testTag("settings-edge-notice"))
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
private fun EdgeOrdersBlock(
    diagnostics: NetworkDiagnostics,
    onEvent: (SettingsEvent) -> Unit,
) {
    SettingsActionRow(
        title = "当前顺序",
        summary = "每个主机最近一次实测的地址顺序与延迟；有效期过后或 DoH 服务变化会重新测。",
    ) {
        ThreadButton(
            text = "刷新",
            onClick = { onEvent(EdgeEvent.EdgeOrdersRequested) },
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
            enabled = !diagnostics.edgeOrdersLoading,
            loading = diagnostics.edgeOrdersLoading,
            modifier = Modifier.testTag("settings-edge-orders-refresh"),
        )
        ThreadButton(
            text = "清除",
            onClick = { onEvent(EdgeEvent.ClearEdgeOrdersRequested) },
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
            enabled = !diagnostics.edgeOrdersLoading && diagnostics.edgeOrders.isNotEmpty(),
            modifier = Modifier.testTag("settings-edge-orders-clear"),
        )
    }
    if (diagnostics.edgeOrdersLoading && diagnostics.edgeOrders.isEmpty()) {
        SettingsNote("正在读取实测排序…")
    }
    diagnostics.edgeOrders.forEach { order ->
        SettingsNote(
            order.toLine(),
            modifier = Modifier.testTag("settings-edge-order-${order.host}"),
        )
    }
    if (diagnostics.edgeOrders.isEmpty() && !diagnostics.edgeOrdersLoading) {
        SettingsNote("还没有实测记录；开启实测排序并打开任一页面后，这里会显示真实顺序。")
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
private fun VpnStatusRow(
    diagnostics: NetworkDiagnostics,
    supported: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    SettingsActionRow(
        title = "最近检测",
        summary = vpnStatusLine(diagnostics.vpn, supported),
    ) {
        ThreadButton(
            text = "重新检测",
            onClick = { onEvent(EdgeEvent.VpnCheckRequested) },
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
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
