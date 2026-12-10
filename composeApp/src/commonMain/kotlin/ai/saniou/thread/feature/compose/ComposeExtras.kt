package ai.saniou.thread.feature.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme

internal const val COMPOSE_OPTIONS_TAG = "thread-compose-options"
internal const val COMPOSE_WARNING_TAG = "thread-compose-warning"
internal const val COMPOSE_DRAFTS_TAG = "thread-compose-drafts"
internal const val COMPOSE_DRAFT_CONFLICT_TAG = "thread-compose-draft-conflict"
internal const val COMPOSE_CONFLICT_KEEP_LOCAL_TAG = "thread-compose-conflict-keep-local"
internal const val COMPOSE_CONFLICT_USE_REMOTE_TAG = "thread-compose-conflict-use-remote"
internal const val COMPOSE_CONFLICT_MERGE_TAG = "thread-compose-conflict-merge"
internal const val COMPOSE_CONFLICT_CANCEL_TAG = "thread-compose-conflict-cancel"
internal const val COMPOSE_FULLSCREEN_TAG = "thread-compose-fullscreen"

/** Test tag for the 原图 row, so a smoke test can press it without matching the label. */
internal const val COMPOSE_ORIGINAL_TAG: String = "compose-original"

/**
 * Per-post options the source really has fields for.
 *
 * The watermark toggle exists only where `supportsWatermark`; the author field only where
 * `supportsAnonymousAuthor`. Both values travel in `PostDraft.water` / `PostDraft.name` and
 * are persisted with the draft.
 */
@Composable
internal fun ComposeOptionsSection(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    if (!state.supportsWatermark && !state.supportsOriginalImage &&
        !state.supportsAnonymousAuthor
    ) {
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag(COMPOSE_OPTIONS_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (state.supportsWatermark) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadChip(
                    label = "添加水印",
                    selected = state.water,
                    onClick = { onEvent(ComposeEvent.WaterChanged(!state.water)) },
                    enabled = !state.submitting,
                )
                Text(
                    text = if (state.water) "图片会带站点水印" else "图片不带水印",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
        if (state.supportsOriginalImage) {
            Row(
                modifier = Modifier.fillMaxWidth().testTag(COMPOSE_ORIGINAL_TAG),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadChip(
                    label = "原图",
                    selected = state.original,
                    onClick = { onEvent(ComposeEvent.OriginalChanged(!state.original)) },
                    enabled = !state.submitting,
                )
                Text(
                    text = if (state.original) {
                        "上传原图，不重新压缩"
                    } else {
                        "服务端会压缩图片"
                    },
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
        if (state.supportsAnonymousAuthor) {
            ThreadTextField(
                value = state.authorName,
                onValueChange = { onEvent(ComposeEvent.AuthorChanged(it)) },
                label = "作者（可选）",
                placeholder = "留空则使用当前账号",
                enabled = !state.submitting,
                maxLength = 40,
                helper = "该名字只出现在这条内容上",
            )
        }
    }
}

/**
 * The risk notice shown before the first send on a source that requires it (Tieba).
 *
 * It is a gate, not a banner: the reducer holds the submit until 继续发送, and 取消 keeps
 * the whole draft. The copy names the real consequence instead of a vague warning.
 */
@Composable
internal fun ComposeWarningSheet(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    ThreadSheetScaffold(
        title = "第三方客户端提示",
        subtitle = "首次发送前确认",
        onDismiss = onDismiss,
        modifier = Modifier.testTag(COMPOSE_WARNING_TAG),
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = onConfirm,
                text = "继续发送",
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "当前内容通过第三方客户端发送。使用第三方客户端发帖可能违反站点的用户协议，" +
                "并可能被风控限制。继续即表示你了解这一风险；也可以改用官方客户端发布。",
            style = typography.uiBody,
            color = colors.inkSecondary,
        )
    }
}

/**
 * 草稿版本冲突: the server advanced the sequence under this draft.
 *
 * The dialog shows every version it actually has. [ComposeDraftConflict.base] is null when
 * this session never synced that key, and the sheet says so rather than inventing a third
 * text. 保留本地 needs a connector that accepts `force_save`; 合并 needs that and a
 * baseline, because without one there is nothing to merge against. Without `force_save`
 * the only safe action is taking the server version (plus 取消, which keeps the local text).
 */
@Composable
internal fun ComposeDraftConflictSheet(
    conflict: ComposeDraftConflict,
    onEvent: (ComposeEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "草稿版本冲突",
        subtitle = "服务器上的草稿已在别处更新",
        onDismiss = { onEvent(ComposeEvent.DraftConflictDismissed) },
        modifier = Modifier.testTag(COMPOSE_DRAFT_CONFLICT_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ComposeEvent.DraftConflictDismissed) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                modifier = Modifier.testTag(COMPOSE_CONFLICT_CANCEL_TAG),
            )
            if (conflict.canForce) {
                ThreadButton(
                    onClick = { onEvent(ComposeEvent.DraftConflictKeepLocal) },
                    text = "保留本地",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag(COMPOSE_CONFLICT_KEEP_LOCAL_TAG),
                )
            }
            ThreadButton(
                onClick = { onEvent(ComposeEvent.DraftConflictUseServer) },
                text = "用服务器版本",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                modifier = Modifier.testTag(COMPOSE_CONFLICT_USE_REMOTE_TAG),
            )
            if (conflict.canMerge) {
                ThreadButton(
                    onClick = { onEvent(ComposeEvent.DraftConflictMerge) },
                    text = "合并",
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag(COMPOSE_CONFLICT_MERGE_TAG),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.s6),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            conflict.base?.let { base ->
                DraftConflictVersion("上次同步的服务器版本", base)
            } ?: Text(
                text = "本次会话没有同步过服务器版本，无法显示基线。",
                style = ThreadTheme.typography.meta,
                color = ThreadTheme.colors.inkMuted,
            )
            DraftConflictVersion("本机版本", conflict.local)
            DraftConflictVersion("服务器当前版本", conflict.remote)
            Text(
                text = when {
                    conflict.canMerge ->
                        "「保留本地」会用本机内容覆盖服务器版本；「合并」保留本机改过的字段，" +
                            "未改动的字段取服务器版本。"
                    conflict.canForce ->
                        "「保留本地」会用本机内容覆盖服务器版本；本次会话没有基线，" +
                            "无法只取未改动的字段，只能整体覆盖或改用服务器版本。"
                    else ->
                        "当前来源不支持强制覆盖服务器草稿，只能改用服务器版本或取消。"
                },
                style = ThreadTheme.typography.meta,
                color = ThreadTheme.colors.inkMuted,
            )
        }
    }
}

@Composable
private fun DraftConflictVersion(label: String, draft: ComposeDraft) {
    Text(
        text = label,
        style = ThreadTheme.typography.label,
        color = ThreadTheme.colors.ink,
    )
    Text(
        text = buildString {
            draft.title.takeIf(String::isNotBlank)?.let { append(it).append("\n") }
            append(draft.body.trim().take(240).ifBlank { "（无正文）" })
            if (draft.attachments.isNotEmpty()) {
                append(" · ").append("${draft.attachments.size} 个附件")
            }
            if (draft.poll != null) append(" · 含投票")
        },
        style = ThreadTheme.typography.meta,
        color = ThreadTheme.colors.inkSecondary,
    )
}

/**
 * Local draft manager: list, resume, delete.
 *
 * Only the composer's own channel drafts are listed (a topic reply draft belongs to the
 * thread dock). Resume restores source/channel and the stored payload; delete removes the
 * stored copy through the same repository key the autosave wrote.
 */
@Composable
internal fun ComposeDraftManagerSheet(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    ThreadSheetScaffold(
        title = "草稿",
        subtitle = "本机保存，仅这个客户端可见",
        onDismiss = { onEvent(ComposeEvent.CloseDraftList) },
        modifier = Modifier.testTag(COMPOSE_DRAFTS_TAG),
    ) {
        when {
            state.draftListLoading && state.draftRecords.isEmpty() -> Text(
                text = "正在读取草稿…",
                style = typography.meta,
                color = colors.inkMuted,
            )

            state.draftListError != null && state.draftRecords.isEmpty() -> Text(
                text = state.draftListError,
                style = typography.uiBody,
                color = colors.danger,
            )

            state.draftRecords.isEmpty() -> Text(
                text = "还没有保存的草稿",
                style = typography.meta,
                color = colors.inkMuted,
            )

            else -> state.draftRecords.forEach { record ->
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = record.title.ifBlank { record.bodyPreview.ifBlank { "（空白草稿）" } },
                            style = typography.uiBody,
                            color = colors.ink,
                            maxLines = 1,
                        )
                        Text(
                            text = "${record.sourceName} · ${record.channelName} · ${record.metaLabel}",
                            style = typography.meta,
                            color = colors.inkMuted,
                            maxLines = 1,
                        )
                    }
                    ThreadButton(
                        onClick = { onEvent(ComposeEvent.DraftRestored(record)) },
                        text = "继续",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                    )
                    ThreadButton(
                        onClick = {
                            onEvent(
                                ComposeEvent.DraftDeleted(record.sourceId, record.channelId),
                            )
                        },
                        text = "删除",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }
        }
    }
}

/**
 * Full-height editor.
 *
 * A real `Dialog` so the page behind it keeps its scroll position and the buffer is the same
 * [ComposerTextState]; 退出全屏 (or Esc handled by the dialog) returns to the inline form.
 */
@Composable
internal fun ComposeFullscreenOverlay(
    state: ComposeState,
    textState: ComposerTextState,
    onEvent: (ComposeEvent) -> Unit,
    onTool: (ComposerTool) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
                .testTag(COMPOSE_FULLSCREEN_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "全屏编辑",
                    style = typography.sectionTitle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                ComposerFullscreenButton(fullscreen = true, onClick = onDismiss)
            }
            if (state.showsTitleField) {
                ComposeTitleField(state = state, onEvent = onEvent)
            }
            ComposerField(
                state = textState,
                onTextChange = { onEvent(ComposeEvent.BodyChanged(it)) },
                modifier = Modifier.weight(1f),
                placeholder = "写点什么…",
                enabled = !state.submitting,
                appearance = ComposerFieldAppearance.Boxed,
                error = state.validation.body,
                minHeight = 200,
                maxHeight = 5_000,
                contentDescription = "正文",
                fieldModifier = Modifier.testTag(COMPOSE_BODY_FIELD_TAG),
            )
            ComposerToolRail(
                availability = state.toolAvailability,
                onTool = onTool,
            ) {
                Text(
                    text = state.characterCountLabel,
                    style = typography.numeric,
                    color = if (state.overLimit) colors.danger else colors.inkMuted,
                )
            }
        }
    }
}

/** Local-date block dialog: the date is typed, never guessed from the wall clock. */
@Composable
internal fun ComposeDateSheet(
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf("") }
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "本地时间",
        subtitle = "读者看到的是自己时区的时间",
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = { onInsert(value.trim()) },
                text = "插入",
                size = ThreadButtonSize.Compact,
                enabled = DATE_PATTERN.matches(value.trim()),
            )
        },
    ) {
        ThreadTextField(
            value = value,
            onValueChange = { value = it },
            label = "日期",
            placeholder = "2026-01-31",
            helper = "格式 YYYY-MM-DD",
            singleLine = true,
            appearance = ThreadTextFieldAppearance.Boxed,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "插入后可在正文里补充时间与时区参数。",
            style = ThreadTheme.typography.meta,
            color = ThreadTheme.colors.inkMuted,
            modifier = Modifier.padding(top = spacing.s2),
        )
    }
}

private val DATE_PATTERN = Regex("\\d{4}-\\d{2}-\\d{2}")
