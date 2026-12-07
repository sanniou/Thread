package ai.saniou.thread.v2.compose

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
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2

internal const val COMPOSE_OPTIONS_TAG = "v2-compose-options"
internal const val COMPOSE_WARNING_TAG = "v2-compose-warning"
internal const val COMPOSE_DRAFTS_TAG = "v2-compose-drafts"
internal const val COMPOSE_FULLSCREEN_TAG = "v2-compose-fullscreen"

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
internal fun ComposeOptionsSectionV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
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
                    onClick = { onEvent(ComposeEventV2.WaterChanged(!state.water)) },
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
                    onClick = { onEvent(ComposeEventV2.OriginalChanged(!state.original)) },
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
                onValueChange = { onEvent(ComposeEventV2.AuthorChanged(it)) },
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
internal fun ComposeWarningSheetV2(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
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
 * Local draft manager: list, resume, delete.
 *
 * Only the composer's own channel drafts are listed (a topic reply draft belongs to the
 * thread dock). Resume restores source/channel and the stored payload; delete removes the
 * stored copy through the same repository key the autosave wrote.
 */
@Composable
internal fun ComposeDraftManagerSheetV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    ThreadSheetScaffold(
        title = "草稿",
        subtitle = "本机保存，仅这个客户端可见",
        onDismiss = { onEvent(ComposeEventV2.CloseDraftList) },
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
                        onClick = { onEvent(ComposeEventV2.DraftRestored(record)) },
                        text = "继续",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                    )
                    ThreadButton(
                        onClick = {
                            onEvent(
                                ComposeEventV2.DraftDeleted(record.sourceId, record.channelId),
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
 * [ComposerTextStateV2]; 退出全屏 (or Esc handled by the dialog) returns to the inline form.
 */
@Composable
internal fun ComposeFullscreenOverlayV2(
    state: ComposeStateV2,
    textState: ComposerTextStateV2,
    onEvent: (ComposeEventV2) -> Unit,
    onTool: (ComposerToolV2) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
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
                ComposerFullscreenButtonV2(fullscreen = true, onClick = onDismiss)
            }
            if (state.showsTitleField) {
                ComposeTitleFieldV2(state = state, onEvent = onEvent)
            }
            ComposerFieldV2(
                state = textState,
                onTextChange = { onEvent(ComposeEventV2.BodyChanged(it)) },
                modifier = Modifier.weight(1f),
                placeholder = "写点什么…",
                enabled = !state.submitting,
                appearance = ComposerFieldAppearanceV2.Boxed,
                error = state.validation.body,
                minHeight = 200,
                maxHeight = 5_000,
                contentDescription = "正文",
                fieldModifier = Modifier.testTag(COMPOSE_BODY_FIELD_TAG),
            )
            ComposerToolRailV2(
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
internal fun ComposeDateSheetV2(
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf("") }
    val spacing = ThreadThemeV2.spacing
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
            appearance = ThreadTextFieldAppearanceV2.Boxed,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "插入后可在正文里补充时间与时区参数。",
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
            modifier = Modifier.padding(top = spacing.s2),
        )
    }
}

private val DATE_PATTERN = Regex("\\d{4}-\\d{2}-\\d{2}")
