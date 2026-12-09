package ai.saniou.thread.ui.pages.search

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.v2.format.compactCountLabelV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow

internal enum class SearchKind { Topic, Comment, User, Channel }

/** One display row. Only [kind]'s matching entity is non-null; the rest stay null. */
internal data class SearchRow(
    val kind: SearchKind,
    val sourceId: String,
    val key: String,
    val title: String,
    val excerpt: String,
    val meta: String,
    val avatarName: String?,
    val topic: Topic? = null,
    val comment: Comment? = null,
    val user: Author? = null,
    val channel: Channel? = null,
)

internal data class SourceFailure(
    val sourceId: String,
    val sourceName: String,
    val message: String,
)

private const val SEARCH_PAGE_SIZE = 20

/**
 * Three lines, like the board: title, one-line excerpt, then the source/meta line.
 * ThreadRow only renders one subline, so the result row composes its own body while
 * keeping the token paddings, hover paint and button role.
 */
@Composable
internal fun SearchResultRow(
    row: SearchRow,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val density = ThreadTheme.density
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .background(if (hovered) colors.surfaceSunken else colors.surface.copy(alpha = 0f))
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = density.rowPaddingHorizontal, vertical = spacing.s12),
        horizontalArrangement = Arrangement.spacedBy(density.rowIconGap),
    ) {
        ThreadAvatar(name = row.avatarName ?: row.title, size = ThreadLayout.avatarMedium)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            BasicText(
                text = row.title,
                style = typography.bodyStrong.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (row.excerpt.isNotBlank()) {
                BasicText(
                    text = row.excerpt,
                    style = typography.meta.copy(color = colors.inkSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicText(
                text = row.meta,
                style = typography.label.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Pre-search prompt.
 *
 * There is deliberately no hot-search or related-channel rail here: the app persists no
 * search-query history (`HistoryRepository` stores reads, not queries), the only real
 * suggestion source (`ForumSearchRepository.suggest`) needs a typed query and is not part
 * of these dependencies, and the dependencies expose connectors, not a catalog of
 * channels. Chips built from any of those would be fabricated, so the prompt only names
 * the sources that will really be queried.
 */
@Composable
internal fun SearchPrompt(sources: List<String>) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadSurface(level = ThreadSurfaceLevel.Sunken, contentPadding = spacing.s16) {
        BasicText(text = "搜索", style = typography.bodyStrong.copy(color = colors.ink))
        BasicText(
            text = if (sources.isEmpty()) {
                "当前没有配置可搜索的来源。连接 Discourse、NMB 或贴吧后再搜索。"
            } else {
                "输入关键词后点搜索，会在 ${sources.joinToString("、")} 中查找。"
            },
            style = typography.body.copy(color = colors.inkSecondary),
            modifier = Modifier.padding(top = spacing.s4),
        )
    }
}

@Composable
internal fun SourceFailureRow(failure: SourceFailure) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    ThreadSurface(level = ThreadSurfaceLevel.Sunken, contentPadding = spacing.s12) {
        BasicText(
            text = "${failure.sourceName} 搜索失败：${failure.message}",
            style = ThreadTheme.typography.meta.copy(color = colors.danger),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun openRow(row: SearchRow, dependencies: ThreadSearchDependencies) {
    when (row.kind) {
        SearchKind.Topic -> row.topic?.let { dependencies.onOpenTopic(row.sourceId, it) }
        SearchKind.Comment -> row.comment?.let { dependencies.onOpenComment(row.sourceId, it) }
        SearchKind.User -> row.user?.let { dependencies.onOpenUser(row.sourceId, it) }
        SearchKind.Channel -> row.channel?.let { dependencies.onOpenChannel(row.sourceId, it) }
    }
}

/**
 * One source through the endpoint it really has.
 *
 * `searchPage` is the rich route: it pages the source's own endpoint and carries the
 * grouped users/channels payload on page one. Only an explicit
 * [UnsupportedOperationException] falls through to the grouped `search` request; a real
 * transport error is returned as a failure for this source alone, never as an empty list.
 */
internal suspend fun searchSource(
    entry: SourceSearchConnector,
    sourceName: String,
    query: String,
    tab: SearchTab,
    nowMs: Long,
): Result<List<SearchRow>> {
    val spec = SearchSpec(typeFilter = tab.typeFilter)
    val request = PageRequest(
        anchor = PageAnchor.Start,
        limit = SEARCH_PAGE_SIZE,
        queryFingerprint = "thread-search:$query:${spec.fingerprint()}",
    )
    val rich = runCatching { entry.connector.searchPage(query, spec, request) }
        .getOrElse { return Result.failure(it) }
    rich.getOrNull()?.let { page ->
        return Result.success(page.toRows(entry.sourceId, sourceName, tab, nowMs))
    }
    val richError = rich.exceptionOrNull()
    if (richError !is UnsupportedOperationException) {
        return Result.failure(richError ?: IllegalStateException("搜索失败"))
    }
    val grouped = runCatching {
        entry.connector.search(
            ForumSearchRequest(query = query, page = 1, typeFilter = tab.typeFilter),
        )
    }.getOrElse { return Result.failure(it) }
    return grouped.map { result ->
        result.asHitPage().toRows(entry.sourceId, sourceName, tab, nowMs)
    }
}

/** The grouped first page has no token; lift it into the rich page shape for one mapper. */
private fun ForumSearchResult.asHitPage(): SearchHitPage = SearchHitPage(
    topics = Page(items = topics),
    posts = posts,
    users = users,
    channels = categories,
    tags = tags,
)

private fun SearchHitPage.toRows(
    sourceId: String,
    sourceName: String,
    tab: SearchTab,
    nowMs: Long,
): List<SearchRow> = when (tab) {
    SearchTab.All -> topics.items.map { topicRow(sourceId, sourceName, it, nowMs) } +
        posts.map { commentRow(sourceId, sourceName, it, nowMs) } +
        users.map { userRow(sourceId, sourceName, it) } +
        channels.map { channelRow(sourceId, sourceName, it) }

    SearchTab.Topics -> topics.items.map { topicRow(sourceId, sourceName, it, nowMs) }

    SearchTab.Users -> users.map { userRow(sourceId, sourceName, it) }

    SearchTab.Channels -> channels.map { channelRow(sourceId, sourceName, it) }
}

private fun topicRow(sourceId: String, sourceName: String, topic: Topic, nowMs: Long) = SearchRow(
    kind = SearchKind.Topic,
    sourceId = sourceId,
    key = "$sourceId:topic:${topic.id}",
    title = topic.title?.takeIf { it.isNotBlank() } ?: "（无标题）",
    excerpt = topic.summary?.plainExcerpt().orEmpty().ifBlank { topic.content.plainExcerpt() },
    meta = metaLine(
        sourceName,
        if (topic.commentCountKnown) "${compactCountLabelV2(topic.commentCount)} 回复" else null,
        relativeTimeLabelV2(nowMs, topic.createdAt.toEpochMilliseconds()),
    ),
    avatarName = topic.author.name,
    topic = topic,
)

private fun commentRow(
    sourceId: String,
    sourceName: String,
    comment: Comment,
    nowMs: Long,
) = SearchRow(
    kind = SearchKind.Comment,
    sourceId = sourceId,
    key = "$sourceId:comment:${comment.id}",
    title = comment.title?.takeIf { it.isNotBlank() } ?: "（回复）",
    excerpt = comment.content.plainExcerpt(),
    meta = metaLine(
        sourceName,
        "回复",
        relativeTimeLabelV2(nowMs, comment.createdAt.toEpochMilliseconds()),
    ),
    avatarName = comment.author.name,
    comment = comment,
)

private fun userRow(sourceId: String, sourceName: String, user: Author) = SearchRow(
    kind = SearchKind.User,
    sourceId = sourceId,
    key = "$sourceId:user:${user.id}",
    title = user.name.ifBlank { "（未命名用户）" },
    excerpt = user.intro.orEmpty().plainExcerpt(),
    meta = metaLine(sourceName, user.level?.takeIf { it > 0 }?.let { "Lv.$it" }, "用户"),
    avatarName = user.name,
    user = user,
)

private fun channelRow(sourceId: String, sourceName: String, channel: Channel) = SearchRow(
    kind = SearchKind.Channel,
    sourceId = sourceId,
    key = "$sourceId:channel:${channel.id}",
    title = channel.displayName?.takeIf { it.isNotBlank() }
        ?: channel.name.ifBlank { "（未命名板块）" },
    excerpt = (channel.descriptionText ?: channel.description).plainExcerpt(),
    meta = metaLine(
        sourceName,
        channel.topicCount?.let { "${compactCountLabelV2(it)} 个主题" },
        "板块",
    ),
    avatarName = channel.name,
    channel = channel,
)

private fun metaLine(vararg parts: String?): String =
    parts.filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")

internal fun searchFailureText(error: Throwable): String = when (error) {
    is UnsupportedOperationException -> "该来源没有可用的搜索接口"
    else -> error.message?.takeIf { it.isNotBlank() } ?: "搜索失败"
}

/** Server payloads are markup; a list excerpt is plain text with tags collapsed. */
private fun String.plainExcerpt(limit: Int = 160): String {
    val text = replace(Regex("<[^>]*>"), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace(Regex("\\s+"), " ")
        .trim()
    return if (text.length <= limit) text else text.take(limit).trimEnd() + "…"
}
