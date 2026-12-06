package ai.saniou.thread.v2.library

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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

internal const val LIBRARY_DETAIL_SHEET_TAG = "v2-library-detail-sheet"
internal const val LIBRARY_UNDO_TAG = "v2-library-undo"

/**
 * Remove confirmation. The copy names exactly what happens: the local bookmark
 * row (and, for a Reader article, the article's bookmark flag) is removed; the
 * source content is untouched.
 */
@Composable
internal fun LibraryRemoveSheetV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val pending = state.pendingRemovalId?.let(state::item) ?: return
    ThreadSheetScaffold(
        title = "移除收藏？",
        subtitle = pending.title,
        onDismiss = { onEvent(LibraryEventV2.CancelRemove) },
        dismissContentDescription = "取消移除",
        actions = {
            ThreadButton(
                onClick = { onEvent(LibraryEventV2.CancelRemove) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(LibraryEventV2.ConfirmRemove) },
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
            style = ThreadThemeV2.typography.uiBody,
            color = ThreadThemeV2.colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = ThreadThemeV2.spacing.s6,
                vertical = ThreadThemeV2.spacing.s4,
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
internal fun LibraryUndoBarV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    if (state.lastRemoved == null && state.lastBulkRemoved.isNotEmpty()) {
        LibraryBulkUndoBarV2(state, onEvent)
        return
    }
    val removed = state.lastRemoved ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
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
            onClick = { onEvent(LibraryEventV2.UndoRemove) },
            text = "撤销",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
        ThreadIconButton(
            contentDescription = "关闭撤销提示",
            onClick = { onEvent(LibraryEventV2.DismissUndo) },
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Icon(Icons.Outlined.Close, contentDescription = null)
        }
    }
}

/** Undo bar for the last bulk delete, naming the real row count. */
@Composable
private fun LibraryBulkUndoBarV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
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
            onClick = { onEvent(LibraryEventV2.UndoBulkRemove) },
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
internal fun LibraryDetailSheetV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val item = state.detailItem ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val bookmark = item.bookmark

    ThreadSheetScaffold(
        title = item.title,
        subtitle = "${item.type.label} · ${item.absoluteTimeLabel}",
        onDismiss = { onEvent(LibraryEventV2.CloseDetail) },
        dismissContentDescription = "关闭收藏详情",
        modifier = Modifier.testTag(LIBRARY_DETAIL_SHEET_TAG),
        actions = {
            if (bookmark is Bookmark.Quote) {
                ThreadButton(
                    onClick = { onEvent(LibraryEventV2.OpenMeta(item.id)) },
                    text = "名称/提醒",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
            if (item.opensLink) {
                ThreadButton(
                    onClick = { onEvent(LibraryEventV2.CopyLink) },
                    text = "复制链接",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
            if (item.canOpenContent) {
                ThreadButton(
                    onClick = { onEvent(LibraryEventV2.OpenContent) },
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
                    DetailFieldV2(label = "笔记", value = bookmark.content)
                }

                is Bookmark.Quote -> {
                    bookmark.name?.takeIf { it.isNotBlank() }?.let {
                        DetailFieldV2(label = "名称", value = it)
                    }
                    DetailFieldV2(label = "摘录", value = bookmark.content)
                    DetailFieldV2(label = "来源类型", value = bookmark.sourceType)
                    DetailFieldV2(label = "来源 id", value = bookmark.sourceId)
                    if (bookmark.floor != null) {
                        DetailFieldV2(label = "收藏楼层", value = "#${bookmark.floor} 楼")
                    }
                    if (item.reminderDue) {
                        DetailFieldV2(label = "提醒", value = "已到期")
                    }
                    if (item.opensArticle) {
                        DetailFieldV2(label = "阅读状态", value = if (item.read) "已读" else "未读")
                    }
                }

                is Bookmark.Link -> {
                    DetailFieldV2(label = "链接", value = bookmark.url)
                    bookmark.description?.takeIf { it.isNotBlank() }?.let {
                        DetailFieldV2(label = "描述", value = it)
                    }
                    bookmark.favicon?.takeIf { it.isNotBlank() }?.let {
                        DetailFieldV2(label = "图标", value = it)
                    }
                }

                is Bookmark.Image -> {
                    DetailFieldV2(label = "图片地址", value = bookmark.url)
                    val size = bookmark.width?.let { width ->
                        bookmark.height?.let { height -> "$width × $height" }
                    }
                    if (size != null) DetailFieldV2(label = "尺寸", value = size)
                }

                is Bookmark.Media -> {
                    DetailFieldV2(label = "媒体地址", value = bookmark.url)
                    DetailFieldV2(label = "类型", value = bookmark.mimeType)
                    bookmark.duration?.let { seconds ->
                        DetailFieldV2(label = "时长", value = "$seconds 秒")
                    }
                }
            }

            DetailFieldV2(label = "来源", value = item.sourceLabel)
            DetailFieldV2(label = "收藏时间", value = item.absoluteTimeLabel)
            if (item.tags.isNotEmpty()) {
                DetailFieldV2(label = "标签", value = item.tags.joinToString("、"))
            }
            DetailFieldV2(label = "书签 id", value = item.id)
            if (item.opensThread && item.topicId != null) {
                DetailFieldV2(label = "主题 id", value = item.topicId)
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
private fun DetailFieldV2(label: String, value: String) {
    if (value.isBlank()) return
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    Column(Modifier.fillMaxWidth()) {
        Text(text = label, style = typography.micro, color = colors.inkMuted)
        Text(
            text = value,
            style = typography.uiBody,
            color = colors.ink,
            modifier = Modifier.padding(top = 2.dp),
        )
        ThreadDivider(modifier = Modifier.padding(top = ThreadThemeV2.spacing.s2))
    }
}

/**
 * Human label for the row's origin. Forum quotes name their source id (the
 * bookmark row does not store the display name), reader articles are "订阅",
 * and local note/link rows are "本机".
 */
private val LibraryItemV2.sourceLabel: String
    get() = when {
        opensThread -> "来源 $topicSourceId"
        opensArticle -> "订阅文章"
        else -> "本机收藏"
    }
