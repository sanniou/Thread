package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val REVISION_SHEET_TAG = "thread-revision-sheet"

/**
 * Post edit history (`discourse` revisions).
 *
 * The sheet is a walk over the server's own neighbour chain: 上一版/下一版 carry the version
 * numbers the previous response reported, never `current - 1`. The body diff is the plugin's
 * inline HTML (`<ins>` underlined, `<del>` struck through by the shared body grammar), and a
 * hidden or uncomputable diff says so instead of showing an empty box.
 */
@Composable
internal fun ThreadRevisionSheet(
    state: ThreadRevisionsState,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val revision = state.revision
    ThreadSheetScaffold(
        title = "编辑历史",
        subtitle = revision?.let { "第 ${it.currentRevision} 版 · 共 ${it.versionCount} 版" }
            ?: "正在读取…",
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.s3)
                .testTag(REVISION_SHEET_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            when {
                state.loading && revision == null -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    ThreadSpinner(size = 16.dp)
                    Text("正在读取编辑记录…", style = typography.meta, color = colors.inkSecondary)
                }

                state.error != null -> Text(
                    text = state.error,
                    style = typography.meta,
                    color = colors.danger,
                )

                revision != null -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    ) {
                        ThreadAvatar(
                            name = revision.actorLabel,
                            size = ThreadAvatarSize.Sm,
                            contentDescription = "${revision.actorLabel} 的头像",
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = revision.actorLabel,
                                style = typography.label,
                                color = colors.ink,
                            )
                            Text(
                                text = listOfNotNull(
                                    revision.timeLabel.takeIf { it.isNotBlank() },
                                    revision.editReason,
                                    revision.actingUserName?.let { "由 $it 操作" },
                                ).joinToString(" · "),
                                style = typography.micro,
                                color = colors.inkMuted,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s1)) {
                            ThreadButton(
                                onClick = { revision.previousRevision?.let(onSelect) },
                                text = "上一版",
                                variant = ThreadButtonVariant.Quiet,
                                size = ThreadButtonSize.Compact,
                                enabled = revision.hasPrevious && !state.loading,
                            )
                            ThreadButton(
                                onClick = { revision.nextRevision?.let(onSelect) },
                                text = "下一版",
                                variant = ThreadButtonVariant.Quiet,
                                size = ThreadButtonSize.Compact,
                                enabled = revision.hasNext && !state.loading,
                            )
                        }
                    }
                    if (revision.metaChanges.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
                            revision.metaChanges.forEach { change ->
                                Text(
                                    text = "${change.label}：${change.previous.orEmpty()} → " +
                                        change.current.orEmpty(),
                                    style = typography.meta,
                                    color = colors.inkSecondary,
                                )
                            }
                        }
                    }
                    when {
                        revision.hidden -> Text(
                            text = "该版本的正文差异已被站点隐藏。",
                            style = typography.meta,
                            color = colors.inkSecondary,
                        )

                        revision.diffError -> Text(
                            text = "站点无法生成这一版的正文差异。",
                            style = typography.meta,
                            color = colors.inkSecondary,
                        )

                        revision.inlineDiff != null -> Column(
                            verticalArrangement = Arrangement.spacedBy(spacing.s1),
                        ) {
                            Text(
                                text = "下划线为新增，删除线为删除",
                                style = typography.micro,
                                color = colors.inkMuted,
                            )
                            ThreadRichBody(
                                source = revision.inlineDiff,
                                style = typography.postBody,
                                color = colors.ink,
                            )
                        }

                        revision.sideBySideDiff != null -> ThreadRichBody(
                            source = revision.sideBySideDiff,
                            style = typography.postBody,
                            color = colors.ink,
                        )

                        else -> Text(
                            text = "这一版没有正文变化。",
                            style = typography.meta,
                            color = colors.inkSecondary,
                        )
                    }
                }
            }
        }
    }
}
