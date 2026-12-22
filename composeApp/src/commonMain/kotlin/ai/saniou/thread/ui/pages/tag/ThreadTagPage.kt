package ai.saniou.thread.ui.pages.tag

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadSpinner
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.TopicNotificationLevel
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.wiring.listHeading
import ai.saniou.thread.feature.feed.ThreadTagTarget
import ai.saniou.thread.ui.app.ThreadListAutoLoad
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Stable test tags of the tag page; assertions never look at pixels. */
object ThreadTagTestTags {
    const val Page: String = "thread-tag-page"
    const val List: String = "thread-tag-list"
    const val Header: String = "thread-tag-header"
    const val Notification: String = "thread-tag-notification"
    const val Empty: String = "thread-tag-empty"
    const val Error: String = "thread-tag-error"

    fun row(itemId: String): String = "thread-tag-row-$itemId"
}

/**
 * 标签页: the real topics of one tag, paged by the server.
 *
 * Data comes from [FeedDependencies.loadTagPage], which reads `GET /tag/{tag}/l/latest.json`
 * (the reference's `_topics.dart:97`); the same projection as the feed makes the rows, so a
 * topic opens through the normal reader route. The bell is the real per-tag notification level
 * (`/tag/{tag}/notifications.json`), never a local toggle: a failed write keeps the sheet open
 * and reports the server's sentence.
 *
 * The page keeps its own page index because Discourse tag feeds are numbered; a read that
 * returns no next page sets [hasMore] false instead of looping forever.
 */
@Composable
fun ThreadTagPage(
    target: ThreadTagTarget,
    dependencies: FeedDependencies,
    onOpenTopic: (String, FeedItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    var items by remember(target) { mutableStateOf(emptyList<FeedItem>()) }
    var page by remember(target) { mutableIntStateOf(0) }
    var hasMore by remember(target) { mutableStateOf(true) }
    var loading by remember(target) { mutableStateOf(false) }
    var loadingMore by remember(target) { mutableStateOf(false) }
    var error by remember(target) { mutableStateOf<String?>(null) }
    var level by remember(target) { mutableStateOf<TopicNotificationLevel?>(null) }
    var levelError by remember(target) { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }

    suspend fun load(nextPage: Int, append: Boolean) {
        if (append) loadingMore = true else loading = true
        if (!append) error = null
        dependencies.loadTagPage(target.sourceId, target.tag, nextPage).fold(
            onSuccess = { data ->
                items = if (append) items + data.items else data.items
                page = nextPage
                hasMore = data.hasMore && data.items.isNotEmpty()
                error = null
            },
            onFailure = { failure ->
                error = failure.message?.takeIf(String::isNotBlank)
                    ?: if (append) "加载下一页失败" else "标签页加载失败"
            },
        )
        loading = false
        loadingMore = false
    }

    LaunchedEffect(target) {
        load(0, append = false)
        dependencies.tagNotificationLevel(target.sourceId, target.tag).fold(
            onSuccess = { level = it; levelError = null },
            onFailure = { levelError = it.message?.takeIf(String::isNotBlank) ?: "通知级别读取失败" },
        )
    }

    fun setLevel(next: TopicNotificationLevel) {
        menuOpen = false
        scope.launch {
            dependencies.setTagNotificationLevel(target.sourceId, target.tag, next).fold(
                onSuccess = { level = next; levelError = null },
                onFailure = {
                    levelError = it.message?.takeIf(String::isNotBlank) ?: "通知级别保存失败"
                },
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surface)
            .testTag(ThreadTagTestTags.Page),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s24, vertical = spacing.s16)
                .testTag(ThreadTagTestTags.Header),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = "#${target.tag}",
                style = typography.title.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (levelError == null) {
                ThreadPopoverMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    items = TopicNotificationLevel.entries.map { option ->
                        ThreadPopoverEntry.Item(
                            label = if (option == level) "✓ ${option.tagLabel}" else option.tagLabel,
                            onClick = { setLevel(option) },
                        )
                    },
                    anchor = {
                        ThreadIconButton(
                            contentDescription = "标签通知级别",
                            onClick = { menuOpen = true },
                            enabled = level != null,
                            size = ThreadIconButtonSize.Small,
                            variant = ThreadIconButtonVariant.Plain,
                            modifier = Modifier.testTag(ThreadTagTestTags.Notification),
                        ) {
                            ThreadIcon(
                                name = ThreadIconName.Notification,
                                size = ThreadLayout.iconSmall,
                                tint = colors.inkSecondary,
                            )
                        }
                    },
                )
            }
            ThreadButton(
                text = "关闭",
                onClick = onClose,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }

        level?.let { current ->
            Row(
                modifier = Modifier.padding(horizontal = spacing.s24),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
            ) {
                ThreadChip(
                    label = current.tagLabel,
                    variant = ThreadChipVariant.Filter,
                    // Read-only state chip: selected paints the accent fill, but no onClick
                    // means it is not a second, competing way to change the level.
                    selected = current != TopicNotificationLevel.REGULAR,
                )
                BasicText(
                    text = current.tagDescription,
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
            }
        }

        levelError?.let { message ->
            BasicText(
                text = "通知级别：$message",
                style = typography.meta.copy(color = colors.danger),
                maxLines = 2,
                modifier = Modifier
                    .padding(horizontal = spacing.s24, vertical = spacing.s4)
                    .testTag(ThreadTagTestTags.Error),
            )
        }

        val listState = rememberLazyListState()
        ThreadListAutoLoad(
            listState = listState,
            enabled = hasMore && !loading && !loadingMore && error == null,
            loadKey = target,
            onLoad = {
                if (!loading && !loadingMore) scope.launch { load(page + 1, append = true) }
            },
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag(ThreadTagTestTags.List),
            contentPadding = PaddingValues(
                start = spacing.s24,
                end = spacing.s24,
                top = spacing.s8,
                bottom = spacing.s24,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            items(items, key = { it.id }) { item ->
                ThreadRow(
                    title = listHeading(
                        item.title,
                        item.excerpt,
                        item.usesPlaceholderSentinels,
                    )?.text.orEmpty(),
                    meta = item.metaLine(),
                    unread = item.unread,
                    leading = {
                        if (item.showAuthorAvatar) {
                            ThreadAvatar(name = item.authorName, size = 32.dp)
                        } else {
                            // A source that sends no portrait keeps the title's left edge
                            // stable with an empty 32dp slot, like the home feed.
                            Spacer(Modifier.size(32.dp))
                        }
                    },
                    onClick = { onOpenTopic(item.sourceId, item) },
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .testTag(ThreadTagTestTags.row(item.id)),
                )
            }

            if (items.isEmpty() && !loading) {
                item {
                    ThreadEmpty(
                        title = if (error != null) "标签页加载失败" else "这个标签还没有帖子",
                        message = error ?: "换一个标签或稍后重试。",
                        kind = if (error != null) ThreadEmptyKind.Error else ThreadEmptyKind.Empty,
                        modifier = Modifier.testTag(ThreadTagTestTags.Empty),
                    )
                }
            }

            if (loading) {
                item {
                    BasicText(
                        text = "加载中…",
                        style = typography.meta.copy(color = colors.inkMuted),
                        modifier = Modifier.padding(vertical = spacing.s12),
                    )
                }
            }

            if (error != null && items.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.s8),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = error.orEmpty(),
                            style = typography.meta.copy(color = colors.danger),
                        )
                        ThreadButton(
                            text = "重试",
                            onClick = { scope.launch { load(page + 1, append = true) } },
                            variant = ThreadButtonVariant.Ghost,
                            size = ThreadButtonSize.Small,
                        )
                    }
                }
            }
            if (loadingMore || (hasMore && items.isNotEmpty() && error == null)) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.s8),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        ThreadSpinner(size = 14.dp)
                    }
                }
            }
        }
    }
}

/** Meta line of a tag row: author · board · replies · time, only the parts the read carried. */
private fun FeedItem.metaLine(): String = buildList {
    if (authorName.isNotBlank()) add(authorName)
    if (channelName.isNotBlank()) add(channelName)
    if (replyCountKnown) add("$replyCount 回复")
    if (timeLabel.isNotBlank()) add(timeLabel)
}.joinToString(" · ")

/** Tag subscription labels; the ids are Discourse `TagUser.notification_levels`. */
internal val TopicNotificationLevel.tagLabel: String
    get() = when (this) {
        TopicNotificationLevel.MUTED -> "静音"
        TopicNotificationLevel.REGULAR -> "常规"
        TopicNotificationLevel.TRACKING -> "跟踪"
        TopicNotificationLevel.WATCHING -> "关注"
        TopicNotificationLevel.WATCHING_FIRST_POST -> "关注首帖"
    }

private val TopicNotificationLevel.tagDescription: String
    get() = when (this) {
        TopicNotificationLevel.MUTED -> "不会收到这个标签的通知"
        TopicNotificationLevel.REGULAR -> "只在被提及时通知"
        TopicNotificationLevel.TRACKING -> "有新帖时在未读列表提示"
        TopicNotificationLevel.WATCHING -> "每个新帖都通知"
        TopicNotificationLevel.WATCHING_FIRST_POST -> "只通知每个新帖的首楼"
    }
