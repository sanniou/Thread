package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.operations.SourceHealth
import ai.saniou.thread.domain.model.operations.SourceOperationalState
import ai.saniou.thread.network.networkEngineCapabilities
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

private const val LOG_PREVIEW_LINES = 6
private const val CACHE_PREVIEW_ENTRIES = 4

/**
 * Settings → 网络 → 诊断.
 *
 * Three real sources, no synthesized state:
 * - the bounded request log the transport plugin writes (copy/clear act on that log);
 * - the resolver's live DoH cache (count and entries come from the same map that answers
 *   lookups, clearing calls the resolver);
 * - per-source health from `OperationsRepository`, with the same retry/clear actions Home's
 *   activity rows use. A repair is never marked done locally: the row changes only when the
 *   repository emits a new snapshot.
 */
@Composable
internal fun SettingsNetworkDiagnosticsSectionV2(
    diagnostics: NetworkDiagnosticsV2,
    sources: List<SourceSettingV2>,
    canCopy: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadThemeV2.spacing
    val colors = ThreadThemeV2.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = buildString {
                append("传输 ")
                append(networkEngineCapabilities.engineName)
                append(" · 请求日志 ")
                append(diagnostics.log.size)
                append(" 条 · DNS 缓存 ")
                append(diagnostics.cache.size)
                append(" 条")
            },
            style = ThreadThemeV2.typography.meta,
            color = colors.inkMuted,
            modifier = Modifier
                .padding(horizontal = spacing.s5, vertical = spacing.s2)
                .testTag("settings-diagnostics-summary"),
        )
        diagnostics.notice?.let { message ->
            Text(
                text = message,
                style = ThreadThemeV2.typography.meta,
                color = colors.inkSecondary,
                modifier = Modifier
                    .padding(horizontal = spacing.s5, vertical = spacing.s2)
                    .testTag("settings-diagnostics-notice"),
            )
        }

        TransportRowsV2(sources = sources)

        ThreadDivider(inset = ThreadDividerInset.Start16)
        LogBlockV2(
            diagnostics = diagnostics,
            canCopy = canCopy,
            onEvent = onEvent,
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        CacheBlockV2(diagnostics = diagnostics, onEvent = onEvent)

        if (diagnostics.operations.sources.isNotEmpty()) {
            ThreadDivider(inset = ThreadDividerInset.Start16)
            Text(
                text = "来源健康",
                style = ThreadThemeV2.typography.uiBody,
                color = colors.ink,
                modifier = Modifier.padding(
                    start = spacing.s5,
                    end = spacing.s5,
                    top = spacing.s4,
                    bottom = spacing.s2,
                ),
            )
            diagnostics.operations.sources.forEachIndexed { index, health ->
                if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
                SourceHealthRowV2(
                    health = health,
                    busy = diagnostics.busySourceId == health.id,
                    onEvent = onEvent,
                )
            }
        }
    }
}

/**
 * One line per catalog source. All production clients share the OkHttp engine; the line names
 * it (from `networkEngineCapabilities`, not a hardcoded string) plus the DoH/proxy capability,
 * so the transport kind is visible instead of assumed.
 */
@Composable
private fun TransportRowsV2(sources: List<SourceSettingV2>) {
    val spacing = ThreadThemeV2.spacing
    val capabilities = networkEngineCapabilities
    val meta = buildString {
        append(capabilities.engineName)
        if (capabilities.dohDns) append(" · DoH")
        if (capabilities.proxy) append(" · 代理")
    }
    Column(modifier = Modifier.fillMaxWidth().testTag("settings-diagnostics-transport")) {
        Text(
            text = "传输",
            style = ThreadThemeV2.typography.uiBody,
            color = ThreadThemeV2.colors.ink,
            modifier = Modifier.padding(
                start = spacing.s5,
                end = spacing.s5,
                top = spacing.s4,
                bottom = spacing.s2,
            ),
        )
        val rows = sources.map { it.id to it.name } + ("reader" to "RSS 阅读")
        rows.forEach { (id, name) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s5, vertical = spacing.s1),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                // One text run, so the row cannot be mistaken for the source list's row
                // (and a UI test can still find exactly one "贴吧" node on the page).
                Text(
                    text = "$name · $id",
                    style = ThreadThemeV2.typography.meta,
                    color = ThreadThemeV2.colors.inkSecondary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    style = ThreadThemeV2.typography.meta,
                    color = ThreadThemeV2.colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LogBlockV2(
    diagnostics: NetworkDiagnosticsV2,
    canCopy: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Column(modifier = Modifier.fillMaxWidth().testTag("settings-diagnostics-log")) {
        SettingsActionRowV2(
            title = "请求记录",
            summary = "最近 ${diagnostics.log.size} 条（上限 200，已去除查询参数与凭据）；每行含方法、主机、路径、状态与耗时。",
            enabled = true,
        ) {
            ThreadButton(
                onClick = { onEvent(DiagnosticsEventV2.CopyNetworkLogRequested) },
                text = "复制",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = canCopy && diagnostics.log.isNotEmpty(),
                modifier = Modifier.testTag("settings-diagnostics-log-copy"),
            )
            ThreadButton(
                onClick = { onEvent(DiagnosticsEventV2.ClearNetworkLogRequested) },
                text = "清空",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = diagnostics.log.isNotEmpty(),
                modifier = Modifier.testTag("settings-diagnostics-log-clear"),
            )
        }
        diagnostics.log.take(LOG_PREVIEW_LINES).forEach { entry ->
            Text(
                text = entry.toLine(),
                style = ThreadThemeV2.typography.meta,
                color = if (entry.succeeded) {
                    ThreadThemeV2.colors.inkMuted
                } else {
                    ThreadThemeV2.colors.danger
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s1),
            )
        }
        if (diagnostics.log.isEmpty()) {
            Text(
                text = "还没有请求记录；打开任意页面后这里会显示真实请求。",
                style = ThreadThemeV2.typography.meta,
                color = ThreadThemeV2.colors.inkMuted,
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s2),
            )
        }
    }
}

@Composable
private fun CacheBlockV2(
    diagnostics: NetworkDiagnosticsV2,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Column(modifier = Modifier.fillMaxWidth().testTag("settings-diagnostics-dns")) {
        SettingsActionRowV2(
            title = "DNS 缓存",
            summary = "引擎正在使用的 DoH 缓存；清空后下一次连接重新解析。",
            enabled = true,
        ) {
            ThreadButton(
                onClick = { onEvent(DiagnosticsEventV2.DohCacheRequested) },
                text = "刷新",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !diagnostics.cacheLoading,
                loading = diagnostics.cacheLoading,
                modifier = Modifier.testTag("settings-diagnostics-dns-refresh"),
            )
            ThreadButton(
                onClick = { onEvent(DiagnosticsEventV2.ClearDohCacheRequested) },
                text = "清空",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !diagnostics.cacheLoading,
                modifier = Modifier.testTag("settings-diagnostics-dns-clear"),
            )
        }
        diagnostics.cache.take(CACHE_PREVIEW_ENTRIES).forEach { entry ->
            Text(
                text = "${entry.hostname} ${entry.recordType} · " +
                    "${entry.addresses.joinToString(", ")} · ${entry.remainingTtlMillis / 1_000}s",
                style = ThreadThemeV2.typography.meta,
                color = ThreadThemeV2.colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s1),
            )
        }
        if (diagnostics.cache.isEmpty()) {
            Text(
                text = "缓存为空（未开启 DoH，或尚无命中）。",
                style = ThreadThemeV2.typography.meta,
                color = ThreadThemeV2.colors.inkMuted,
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s2),
            )
        }
    }
}

@Composable
private fun SourceHealthRowV2(
    health: SourceHealth,
    busy: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s3)
            .testTag("settings-diagnostics-source-${health.id}"),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Text(
                text = health.name,
                style = ThreadThemeV2.typography.uiBody,
                color = ThreadThemeV2.colors.ink,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ThreadBadge(text = stateLabel(health.state), tone = stateTone(health.state))
        }
        val detail = buildString {
            append("缓存 ${health.primaryItemCount}")
            health.consecutiveFailureCount.takeIf { it > 0 }?.let {
                append(" · 连续失败 ").append(it)
            }
            health.message?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
        }
        Text(
            text = detail,
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadButton(
                onClick = { onEvent(DiagnosticsEventV2.RetrySourceRequested(health)) },
                text = "重试",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = !busy,
                loading = busy,
                modifier = Modifier.testTag("settings-diagnostics-retry-${health.id}"),
            )
            ThreadButton(
                onClick = { onEvent(DiagnosticsEventV2.ClearSourceDiagnosticRequested(health)) },
                text = "清除诊断",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !busy,
                modifier = Modifier.testTag("settings-diagnostics-clear-${health.id}"),
            )
        }
    }
}

private fun stateLabel(state: SourceOperationalState): String = when (state) {
    SourceOperationalState.READY -> "正常"
    SourceOperationalState.DISABLED -> "已停用"
    SourceOperationalState.REFRESHING -> "刷新中"
    SourceOperationalState.OFFLINE -> "离线"
    SourceOperationalState.AUTHENTICATION_REQUIRED -> "需要登录"
    SourceOperationalState.RATE_LIMITED -> "被限流"
    SourceOperationalState.DEGRADED -> "降级"
}

private fun stateTone(state: SourceOperationalState): ThreadBadgeTone = when (state) {
    SourceOperationalState.READY -> ThreadBadgeTone.Ok
    SourceOperationalState.REFRESHING -> ThreadBadgeTone.Accent
    SourceOperationalState.DISABLED -> ThreadBadgeTone.Neutral
    SourceOperationalState.RATE_LIMITED,
    SourceOperationalState.DEGRADED,
    -> ThreadBadgeTone.Warn
    SourceOperationalState.OFFLINE,
    SourceOperationalState.AUTHENTICATION_REQUIRED,
    -> ThreadBadgeTone.Danger
}
