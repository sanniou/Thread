package ai.saniou.thread.feature.reader

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Article row, pager footer and every empty/skeleton state of the list. */
@Composable
internal fun ReaderArticleRow(
    article: ReaderArticle,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    highlighted: Boolean = false,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    ThreadListRow(
        title = article.title,
        meta = article.excerpt.ifBlank { article.metaLabel },
        modifier = androidx.compose.ui.Modifier.testTag("reader-article-${article.id}"),
        onClick = onClick,
        onLongClick = onMenu,
        avatarName = article.sourceName,
        avatarSource = article.accent,
        unread = !article.read,
        highlighted = highlighted,
        badges = {
            ThreadBadge(text = article.sourceName, tone = ThreadBadgeTone.Neutral)
            if (article.bookmarked) {
                ThreadBadge(text = "收藏", tone = ThreadBadgeTone.Accent)
            }
        },
        trailing = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = article.publishedLabel,
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
                if (article.read) {
                    Text(
                        text = "已读",
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                }
            }
        },
        hoverActions = {
            ThreadIconButton(
                contentDescription = "文章操作",
                onClick = onMenu,
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("⋯", style = typography.label, color = colors.inkSecondary)
            }
        },
        minHeight = 72.dp,
        contentDescription = "${article.sourceName}：${article.title}",
    )
}

@Composable
internal fun ReaderListFooter(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when {
            state.loadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载更多…", style = typography.meta, color = colors.inkMuted)
            }

            state.hasMore -> ThreadButton(
                onClick = { onEvent(ReaderEvent.LoadMore) },
                text = "加载更多（已载 ${state.articles.size}/${state.totalCount}）",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
            )

            state.articles.isNotEmpty() -> Text(
                text = "已加载全部 ${state.totalCount} 篇",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
internal fun ReaderSkeleton() {
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = spacing.s3),
    ) {
        repeat(6) {
            ThreadSkeletonRow(Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun ReaderNoSources(onEvent: (ReaderEvent) -> Unit) {
    ThreadEmptyState(
        reason = ThreadEmptyReason.NoContent,
        title = "还没有订阅源",
        body = "添加 RSS 订阅地址，或导入 OPML / JSON 订阅文件；抓取到的文章会出现在这里。",
        primaryAction = {
            ThreadButton(
                onClick = { onEvent(ReaderEvent.ShowAddSource) },
                text = "添加订阅源",
                size = ThreadButtonSize.Compact,
            )
        },
        secondaryAction = {
            ThreadButton(
                onClick = { onEvent(ReaderEvent.ShowImport) },
                text = "导入订阅",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun ReaderEmpty(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
) {
    val filtered = state.hasActiveFilters
    val sourceName = state.selectedSource?.name
    val search = state.appliedSearch
    val title: String
    val body: String
    when {
        state.sources.isEmpty() -> {
            title = "还没有文章"
            body = "先添加订阅源，再刷新获取文章。"
        }

        search.isNotBlank() -> {
            title = "没有匹配的文章"
            body = "本地已缓存的文章里没有「$search」；换个关键词，或清除筛选查看全部。"
        }

        filtered && state.filter == ReaderFilter.Bookmarked -> {
            title = "没有收藏的文章"
            body = if (sourceName != null) {
                "「$sourceName」下还没有收藏；在文章页点收藏后会出现在这里。"
            } else {
                "还没有收藏；在文章页点收藏后会出现在这里。"
            }
        }

        filtered && state.filter == ReaderFilter.Unread -> {
            title = "没有未读文章"
            body = if (sourceName != null) {
                "「$sourceName」的文章都已读。"
            } else {
                "所有缓存文章都已读。"
            }
        }

        filtered && sourceName != null -> {
            title = "「$sourceName」暂无文章"
            body = "该订阅源还没有抓取到内容；刷新订阅后获取最新文章。"
        }

        else -> {
            title = "还没有文章"
            body = "订阅源还没有抓取到内容；刷新后获取最新文章。"
        }
    }

    ThreadEmptyState(
        reason = state.emptyReason ?: ThreadEmptyReason.NoContent,
        title = title,
        body = body,
        primaryAction = {
            Row(horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2)) {
                if (filtered) {
                    ThreadButton(
                        onClick = { onEvent(ReaderEvent.ClearFilters) },
                        text = "清除筛选",
                        size = ThreadButtonSize.Compact,
                    )
                } else {
                    ThreadButton(
                        onClick = { onEvent(ReaderEvent.RefreshAll) },
                        text = "刷新全部",
                        size = ThreadButtonSize.Compact,
                        enabled = state.sources.isNotEmpty() && !state.refreshingAll,
                        loading = state.refreshingAll,
                    )
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
