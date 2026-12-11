package ai.saniou.thread.feature.library

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.bookmark.Bookmark
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val LIBRARY_DETAIL_SHEET_TAG = "thread-library-detail-sheet"
internal const val LIBRARY_UNDO_TAG = "thread-library-undo"

/**
 * Remove confirmation. The copy names exactly what happens: the local bookmark
 * row (and, for a Reader article, the article's bookmark flag) is removed; the
 * source content is untouched.
 */
@Composable
internal fun LibraryRemoveSheet(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
) {
    val pending = state.pendingRemovalId?.let(state::item) ?: return
    ThreadSheetScaffold(
        title = "移除收藏？",
        subtitle = pending.title,
        onDismiss = { onEvent(LibraryEvent.CancelRemove) },
        dismissContentDescription = "取消移除",
        actions = {
            ThreadButton(
                onClick = { onEvent(LibraryEvent.CancelRemove) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(LibraryEvent.ConfirmRemove) },
                text = "移除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = if (pending.opensArticle) {
                "收藏会从本机资料库移除，文章会同时标为未收藏；原文不会被删除。"
            } else {
                "收藏会从本机资料库移除，来源内容不会被删除。"
            },
            style = ThreadTheme.typography.uiBody,
            color = ThreadTheme.colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = ThreadTheme.spacing.s6,
                vertical = ThreadTheme.spacing.s4,
            ),
        )
    }
}

/**
 * Undo bar for the last removal (single row or bulk).
 *
 * Both undo paths re-create the stored rows through the repository; neither only
 * re-inserts a UI row.
 */
@Composable
internal fun LibraryUndoBar(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
) {
    if (state.lastRemoved == null && state.lastBulkRemoved.isNotEmpty()) {
        LibraryBulkUndoBar(state, onEvent)
        return
    }
    val removed = state.lastRemoved ?: return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.surfaceSunken)
            .testTag(LIBRARY_UNDO_TAG)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = "已移除「${removed.item.title}」",
            style = typography.uiBody,
            color = colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = { onEvent(LibraryEvent.UndoRemove) },
            text = "撤销",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
        ThreadIconButton(
            contentDescription = "关闭撤销提示",
            onClick = { onEvent(LibraryEvent.DismissUndo) },
            size = ThreadIconButtonSize.Compact,
        ) {
            Icon(Icons.Outlined.Close, contentDescription = null)
        }
    }
}

/** Undo bar for the last bulk delete, naming the real row count. */
@Composable
private fun LibraryBulkUndoBar(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.surfaceSunken)
            .testTag(LIBRARY_UNDO_TAG)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = "已移除 ${state.lastBulkRemoved.size} 条收藏",
            style = typography.uiBody,
            color = colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = { onEvent(LibraryEvent.UndoBulkRemove) },
            text = "撤销",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
    }
}

/**
 * Real bookmark detail. Every field is the stored repository row: note text,
 * link + description, image dimensions, media mime/duration, quote source and
 * the created time. Reader article rows also show the article's read state.
 */
@Composable
internal fun LibraryDetailSheet(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
) {
    val item = state.detailItem ?: return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val bookmark = item.bookmark

    ThreadSheetScaffold(
        title = item.title,
        subtitle = "${item.type.label} · ${item.absoluteTimeLabel}",
        onDismiss = { onEvent(LibraryEvent.CloseDetail) },
        dismissContentDescription = "关闭收藏详情",
        modifier = Modifier.testTag(LIBRARY_DETAIL_SHEET_TAG),
        actions = {
            if (bookmark is Bookmark.Quote) {
                ThreadButton(
                    onClick = { onEvent(LibraryEvent.OpenMeta(item.id)) },
                    text = "名称/提醒",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
            if (item.opensLink) {
                ThreadButton(
                    onClick = { onEvent(LibraryEvent.CopyLink) },
                    text = "复制链接",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
            if (item.canOpenContent) {
                ThreadButton(
                    onClick = { onEvent(LibraryEvent.OpenContent) },
                    text = when {
                        item.opensThread -> "打开帖子"
                        item.opensArticle -> "阅读文章"
                        else -> "打开链接"
                    },
                    size = ThreadButtonSize.Compact,
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s6, vertical = spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            when (bookmark) {
                is Bookmark.Text -> {
                    DetailField(label = "笔记", value = bookmark.content)
                }

                is Bookmark.Quote -> {
                    bookmark.name?.takeIf { it.isNotBlank() }?.let {
                        DetailField(label = "名称", value = it)
                    }
                    DetailField(label = "摘录", value = bookmark.content)
                    DetailField(label = "来源类型", value = bookmark.sourceType)
                    DetailField(label = "来源 id", value = bookmark.sourceId)
                    floorBadgeLabel(item.postLabel, item.floor)?.let { label ->
                        DetailField(label = "收藏楼层", value = label)
                    }
                    if (item.reminderDue) {
                        DetailField(label = "提醒", value = "已到期")
                    }
                    if (item.opensArticle) {
                        DetailField(label = "阅读状态", value = if (item.read) "已读" else "未读")
                    }
                }

                is Bookmark.Link -> {
                    DetailField(label = "链接", value = bookmark.url)
                    bookmark.description?.takeIf { it.isNotBlank() }?.let {
                        DetailField(label = "描述", value = it)
                    }
                    bookmark.favicon?.takeIf { it.isNotBlank() }?.let {
                        DetailField(label = "图标", value = it)
                    }
                }

                is Bookmark.Image -> {
                    DetailField(label = "图片地址", value = bookmark.url)
                    val size = bookmark.width?.let { width ->
                        bookmark.height?.let { height -> "$width × $height" }
                    }
                    if (size != null) DetailField(label = "尺寸", value = size)
                }

                is Bookmark.Media -> {
                    DetailField(label = "媒体地址", value = bookmark.url)
                    DetailField(label = "类型", value = bookmark.mimeType)
                    bookmark.duration?.let { seconds ->
                        DetailField(label = "时长", value = "$seconds 秒")
                    }
                }
            }

            DetailField(label = "来源", value = item.sourceLabel)
            DetailField(label = "收藏时间", value = item.absoluteTimeLabel)
            if (item.tags.isNotEmpty()) {
                DetailField(label = "标签", value = item.tags.joinToString("、"))
            }
            DetailField(label = "书签 id", value = item.id)
            if (item.opensThread && item.topicId != null) {
                DetailField(label = "主题 id", value = item.topicId)
            }
            Text(
                text = "以上内容来自本机收藏记录；来源服务器上的内容不会被这里修改。",
                style = typography.micro,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun DetailField(label: String, value: String) {
    if (value.isBlank()) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Column(Modifier.fillMaxWidth()) {
        Text(text = label, style = typography.micro, color = colors.inkMuted)
        Text(
            text = value,
            style = typography.uiBody,
            color = colors.ink,
            modifier = Modifier.padding(top = 2.dp),
        )
        ThreadDivider(modifier = Modifier.padding(top = ThreadTheme.spacing.s2))
    }
}

/**
 * Human label for the row's origin. Forum quotes name their source id (the
 * bookmark row does not store the display name), reader articles are "订阅",
 * and local note/link rows are "本机".
 */
private val LibraryItem.sourceLabel: String
    get() = when {
        opensThread -> "来源 $topicSourceId"
        opensArticle -> "订阅文章"
        else -> "本机收藏"
    }
