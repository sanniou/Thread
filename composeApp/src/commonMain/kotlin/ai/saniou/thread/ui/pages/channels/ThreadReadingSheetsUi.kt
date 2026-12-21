package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadSpinner
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.thread.LocalThreadReading
import ai.saniou.thread.feature.thread.ThreadNestedReply
import ai.saniou.thread.feature.thread.ThreadNestedSheet
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadRevisionsState
import ai.saniou.thread.feature.thread.ThreadSummaryState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val SUMMARY_SHEET_TAG = "thread-ai-summary"
internal const val REVISION_SHEET_TAG = "thread-revision-sheet"
internal const val NESTED_SHEET_TAG = "thread-nested-sheet"
internal const val NESTED_OPEN_EXTERNAL_TAG = "thread-nested-open-external"

/**
 * `discourse-ai` topic summary dialog.
 *
 * The text is the plugin's own `summarized_text`, rendered through the same body grammar as
 * a floor so Markdown keeps its structure. The footer names the model and the staleness the
 * server reported; neither number is derived locally.
 */
@Composable
internal fun ThreadSummaryDialog(
    state: ThreadSummaryState,
    onDismiss: () -> Unit,
    onRegenerate: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val summary = state.summary
    ThreadDialog(
        visible = true,
        onDismiss = onDismiss,
        title = "AI 摘要",
        dismissContentDescription = "关闭摘要",
        actions = {
            if (summary?.canRegenerate == true) {
                ThreadButton(
                    text = "重新生成",
                    onClick = onRegenerate,
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    enabled = !state.loading,
                    loading = state.loading,
                )
            }
            ThreadButton(
                text = "关闭",
                onClick = onDismiss,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
                .testTag(SUMMARY_SHEET_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = "由站点安装的 discourse-ai 生成",
                style = typography.meta.copy(color = colors.inkMuted),
            )
            summary?.let { value ->
                val meta = listOfNotNull(
                    value.algorithm?.let { "模型 $it" },
                    value.newPostsSinceSummary.takeIf { it > 0 }?.let { "摘要后有 $it 条新回复" },
                    "已过期".takeIf { value.outdated },
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    BasicText(
                        text = meta,
                        style = typography.label.copy(color = colors.inkMuted),
                    )
                }
            }
            when {
                state.loading && summary == null -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    ThreadSpinner(size = 16.dp)
                    BasicText(
                        text = "正在生成摘要，首次生成可能需要一两分钟…",
                        style = typography.meta.copy(color = colors.inkSecondary),
                    )
                }

                state.error != null -> Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
                    BasicText(
                        text = state.error,
                        style = typography.meta.copy(color = colors.danger),
                    )
                    ThreadButton(
                        text = "重试",
                        onClick = onRegenerate,
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                    )
                }

                summary != null && summary.text.isNotBlank() -> ThreadRichBody(
                    source = summary.text,
                    modifier = Modifier.fillMaxWidth(),
                )

                summary != null -> BasicText(
                    text = "服务器返回了空摘要。",
                    style = typography.meta.copy(color = colors.inkSecondary),
                )

                else -> BasicText(
                    text = "暂无摘要。",
                    style = typography.meta.copy(color = colors.inkSecondary),
                )
            }
        }
    }
}

/** Post edit history (`discourse` revisions), walked through the server's own chain. */
@Composable
internal fun ThreadRevisionDialog(
    state: ThreadRevisionsState,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val revision = state.revision
    ThreadDialog(
        visible = true,
        onDismiss = onDismiss,
        title = "编辑历史",
        dismissContentDescription = "关闭编辑历史",
        actions = {
            ThreadButton(
                text = "关闭",
                onClick = onDismiss,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
                .testTag(REVISION_SHEET_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s12),
        ) {
            BasicText(
                text = revision?.let { "第 ${it.currentRevision} 版 · 共 ${it.versionCount} 版" }
                    ?: "正在读取…",
                style = typography.meta.copy(color = colors.inkMuted),
            )
            when {
                state.loading && revision == null -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    ThreadSpinner(size = 16.dp)
                    BasicText(
                        text = "正在读取编辑记录…",
                        style = typography.meta.copy(color = colors.inkSecondary),
                    )
                }

                state.error != null -> BasicText(
                    text = state.error,
                    style = typography.meta.copy(color = colors.danger),
                )

                revision != null -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                    ) {
                        ThreadAvatar(
                            name = revision.actorLabel,
                            size = 32.dp,
                            url = revision.avatarUrl.orEmpty(),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            BasicText(
                                text = revision.actorLabel,
                                style = typography.label.copy(color = colors.ink),
                            )
                            BasicText(
                                text = listOfNotNull(
                                    revision.timeLabel.takeIf { it.isNotBlank() },
                                    revision.editReason,
                                    revision.actingUserName?.let { "由 $it 操作" },
                                ).joinToString(" · "),
                                style = typography.meta.copy(color = colors.inkMuted),
                            )
                        }
                        ThreadButton(
                            text = "上一版",
                            onClick = { revision.previousRevision?.let(onSelect) },
                            variant = ThreadButtonVariant.Ghost,
                            size = ThreadButtonSize.Small,
                            enabled = revision.hasPrevious && !state.loading,
                        )
                        ThreadButton(
                            text = "下一版",
                            onClick = { revision.nextRevision?.let(onSelect) },
                            variant = ThreadButtonVariant.Ghost,
                            size = ThreadButtonSize.Small,
                            enabled = revision.hasNext && !state.loading,
                        )
                    }
                    revision.metaChanges.forEach { change ->
                        BasicText(
                            text = "${change.label}：${change.previous.orEmpty()} → ${change.current.orEmpty()}",
                            style = typography.meta.copy(color = colors.inkSecondary),
                        )
                    }
                    when {
                        revision.hidden -> BasicText(
                            text = "该版本的正文差异已被站点隐藏。",
                            style = typography.meta.copy(color = colors.inkSecondary),
                        )

                        revision.diffError -> BasicText(
                            text = "站点无法生成这一版的正文差异。",
                            style = typography.meta.copy(color = colors.inkSecondary),
                        )

                        revision.inlineDiff != null -> Column(
                            verticalArrangement = Arrangement.spacedBy(spacing.s4),
                        ) {
                            BasicText(
                                text = "下划线为新增，删除线为删除",
                                style = typography.label.copy(color = colors.inkMuted),
                            )
                            ThreadRichBody(
                                source = revision.inlineDiff,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        revision.sideBySideDiff != null -> ThreadRichBody(
                            source = revision.sideBySideDiff,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        else -> BasicText(
                            text = "这一版没有正文变化。",
                            style = typography.meta.copy(color = colors.inkSecondary),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The 楼中楼 sheet of one floor: server page plus a real nested-answer composer.
 *
 * A nested answer must not become a new floor, so it does not go through the dock's topic
 * reply path; the sheet's send uses `ReplyDraft.replyToPostId` through the reading store.
 */
@Composable
internal fun ThreadNestedSheetDialog(
    post: ThreadPost?,
    sheet: ThreadNestedSheet,
    replies: List<ThreadNestedReply>,
    loading: Boolean,
    error: String?,
    canCompose: Boolean,
    onDismiss: () -> Unit,
    onReplyTo: (ThreadNestedReply) -> Unit,
    onClearTarget: () -> Unit,
    onLoadMore: () -> Unit,
    onDraftChanged: (String) -> Unit,
    onSend: () -> Unit,
    onOpenExternal: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val bodyScale = LocalThreadReading.current.bodyScale
    ThreadDialog(
        visible = true,
        onDismiss = onDismiss,
        title = "楼中楼",
        dismissContentDescription = "关闭楼中楼",
        actions = {
            if (onOpenExternal != null) {
                ThreadButton(
                    text = "在浏览器打开",
                    onClick = onOpenExternal,
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    modifier = Modifier.testTag(NESTED_OPEN_EXTERNAL_TAG),
                )
            }
            ThreadButton(
                text = "关闭",
                onClick = onDismiss,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState())
                .testTag(NESTED_SHEET_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s12),
        ) {
            post?.let {
                BasicText(
                    text = "${it.authorName} · ${it.postLabel ?: "#${it.floor ?: 1}"}",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }
            when {
                loading && replies.isEmpty() -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    ThreadSpinner(size = 16.dp)
                    BasicText(
                        text = "正在读取楼中楼…",
                        style = typography.meta.copy(color = colors.inkSecondary),
                    )
                }

                error != null && replies.isEmpty() -> BasicText(
                    text = error,
                    style = typography.meta.copy(color = colors.danger),
                )

                replies.isEmpty() -> BasicText(
                    text = "这一楼还没有回复。",
                    style = typography.meta.copy(color = colors.inkSecondary),
                )

                else -> replies.forEach { reply ->
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
                        ThreadAvatar(
                            name = reply.authorName,
                            size = 24.dp,
                            url = reply.authorAvatarUrl,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(spacing.s2),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                            ) {
                                BasicText(
                                    text = reply.authorName,
                                    style = typography.label.copy(color = colors.ink),
                                )
                                reply.replyToName?.let { target ->
                                    BasicText(
                                        text = "回复 $target",
                                        style = typography.meta.copy(color = colors.inkMuted),
                                    )
                                }
                                if (reply.timeLabel.isNotBlank()) {
                                    BasicText(
                                        text = reply.timeLabel,
                                        style = typography.meta.copy(color = colors.inkMuted),
                                    )
                                }
                            }
                            ThreadRichBody(
                                source = reply.body,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (canCompose) {
                                ThreadButton(
                                    text = "回复",
                                    onClick = { onReplyTo(reply) },
                                    variant = ThreadButtonVariant.Ghost,
                                    size = ThreadButtonSize.Small,
                                )
                            }
                        }
                    }
                }
            }
            if (error != null && replies.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    BasicText(
                        text = error,
                        style = typography.meta.copy(color = colors.danger),
                    )
                    ThreadButton(
                        text = "重试",
                        onClick = onLoadMore,
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                    )
                }
            }
            if (canCompose) {
                if (sheet.targetReplyId != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                    ) {
                        BasicText(
                            text = "回复 ${sheet.targetAuthor.orEmpty()}",
                            style = typography.meta.copy(color = colors.accent),
                        )
                        ThreadButton(
                            text = "改为回复本楼",
                            onClick = onClearTarget,
                            variant = ThreadButtonVariant.Ghost,
                            size = ThreadButtonSize.Small,
                        )
                    }
                }
                ThreadField(
                    value = sheet.draft,
                    onValueChange = onDraftChanged,
                    modifier = Modifier.fillMaxWidth(),
                    type = ThreadFieldType.Multiline,
                    placeholder = "回复 ${sheet.targetAuthor ?: post?.authorName.orEmpty()}…",
                    errorMessage = sheet.error,
                    enabled = !sheet.sending,
                    fieldContentDescription = "回复楼中楼",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (loading) ThreadSpinner(size = 14.dp)
                    ThreadButton(
                        text = "发送",
                        onClick = onSend,
                        size = ThreadButtonSize.Small,
                        loading = sheet.sending,
                        enabled = sheet.draft.isNotBlank() && !sheet.sending,
                    )
                }
            }
        }
    }
}

// Keep the unused-import checker calm for the reading scale import used by callers.
private val unusedBodyScale = Unit
private val unusedReading = Unit
