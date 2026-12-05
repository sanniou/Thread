package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun SettingsSourcesV2(
    state: SettingsStateV2,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        when {
            state.sourcesLoading -> SettingsSourceNoteV2("正在读取来源目录…")
            state.sourceError != null -> SettingsSourceNoteV2(
                "来源目录读取失败：${state.sourceError}",
                error = true,
            )

            state.sources.isEmpty() -> SettingsSourceNoteV2("没有已启用的来源")
            else -> state.sources.forEachIndexed { index, source ->
                if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
                SourceSettingRowV2(source)
            }
        }
    }
}

@Composable
private fun SettingsSourceNoteV2(text: String, error: Boolean = false) {
    val colors = ThreadThemeV2.colors
    Text(
        text = text,
        style = ThreadThemeV2.typography.meta,
        color = if (error) colors.danger else colors.inkMuted,
        modifier = Modifier.padding(
            horizontal = ThreadThemeV2.spacing.s5,
            vertical = ThreadThemeV2.spacing.s4,
        ),
    )
}

@Composable
private fun SourceSettingRowV2(source: SourceSettingV2) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = spacing.s5, vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = source.name,
                style = typography.rowTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sourceMetaLine(source),
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ThreadBadge(
            text = if (source.enabled) "已启用" else "未启用",
            tone = if (source.enabled) ThreadBadgeTone.Ok else ThreadBadgeTone.Neutral,
        )
    }
}

private fun sourceMetaLine(source: SourceSettingV2): String = buildList {
    add(source.id)
    if (source.capabilities.isNotEmpty()) {
        add(source.capabilities.joinToString(" · "))
    } else {
        add("无额外能力标记")
    }
}.joinToString(" · ")