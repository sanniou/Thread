package ai.saniou.thread.ui.pages.search

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.paging.LocalPageRequests
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.feature.format.compactCountLabel
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.wiring.displayAuthorName
import ai.saniou.thread.feature.wiring.displayTitle
import ai.saniou.thread.feature.wiring.listHeading
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal enum class SearchKind { Topic, Comment, User, Channel, Tag }

/** Test tags of the search surface: one for the empty-state history block. */
object ThreadSearchTestTags {
    const val RecentQueries = "thread-search-recent-queries"
    const val RelatedChannels = "thread-search-related-channels"
}

/** One right-aligned count column (replies / likes / topics); null when the source did not send one. */
internal data class SearchStat(val value: String, val label: String)

/** One display row. Only [kind]'s matching entity is non-null; the rest stay null. */
internal data class SearchRow(
    val kind: SearchKind,
    val sourceId: String,
    val key: String,
    val title: String,
    val excerpt: String,
    val meta: String,
    val avatarName: String?,
    /** Real avatar URL the source reported for this row's entity, or null. */
    val avatarUrl: String? = null,
    /**
     * False for a source that sends no portrait (A岛/NMB): the row keeps the avatar slot for
     * alignment but paints no initials disc, which would stand in for a missing image.
     */
    val showAuthorAvatar: Boolean = true,
    val topic: Topic? = null,
    val comment: Comment? = null,
    val user: Author? = null,
    val channel: Channel? = null,
    /** The tag name for [SearchKind.Tag]; the other kinds keep it null. */
    val tag: String? = null,
    /** Topic cover thumbnail when the source returned an image; null keeps no thumbnail. */
    val coverUrl: String? = null,
    /** Right-hand count column; null when the source carried no count. */
    val stat: SearchStat? = null,
)

internal data class SourceFailure(
    val sourceId: String,
    val sourceName: String,
    val message: String,
)

/**
 * What one source answered: its display rows plus the per-tab counts that answer can
 * honestly support.
 *
 * The counts are sizes of the groups the endpoint really returned, never a projection of
 * the visible rows and never an invented total: `SearchHitPage` carries a server total for
 * topics only, and a filtered request only enumerates its own kind. [counts] therefore holds
 * just the tabs this response can speak for, and the page leaves the rest uncounted.
 */
internal data class SourceHits(
    val rows: List<SearchRow>,
    val counts: Map<SearchTab, Int>,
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
        if (row.showAuthorAvatar) {
            ThreadAvatar(
                name = row.avatarName ?: row.title,
                size = ThreadLayout.avatarMedium,
                url = row.avatarUrl,
            )
        } else {
            // Keep the text column's left edge where it is on portrait rows.
            Spacer(Modifier.size(ThreadLayout.avatarMedium))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            if (row.title.isNotBlank()) {
                BasicText(
                    text = row.title,
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
        row.coverUrl?.let { url ->
            ThreadRemoteImage(
                url = url,
                contentDescription = null,
                modifier = Modifier
                    .size(width = 56.dp, height = 40.dp)
                    .clip(RoundedCornerShape(ThreadTheme.radius.sm)),
                contentScale = ContentScale.Crop,
            )
        }
        row.stat?.let { stat ->
            Column(
                modifier = Modifier.width(44.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                BasicText(
                    text = stat.value,
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                )
                BasicText(
                    text = stat.label,
                    style = typography.label.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Pre-search prompt.
 *
 * [recentQueries] is the device's own search log (`SearchHistoryRepository`), newest first.
 * When it is empty the 热门搜索 block is not painted at all: the app persists no other query
 * signal, and a hot list assembled from anything else would be fabricated. The block is not
 * labelled "热门" from server trends — it is this device's recent queries, and the header says so.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchPrompt(
    sources: List<String>,
    recentQueries: List<String> = emptyList(),
    onPickRecent: ((String) -> Unit)? = null,
    relatedChannels: List<Channel> = emptyList(),
    onOpenChannel: ((String, Channel) -> Unit)? = null,
) {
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
        if (relatedChannels.isNotEmpty()) {
            BasicText(
                text = "相关版块",
                style = typography.label.copy(color = colors.inkMuted),
                modifier = Modifier.padding(top = spacing.s12),
            )
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ThreadSearchTestTags.RelatedChannels)
                    .padding(top = spacing.s6),
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                verticalArrangement = Arrangement.spacedBy(spacing.s6),
            ) {
                relatedChannels.forEach { channel ->
                    ThreadChip(
                        label = channel.displayName?.takeIf { it.isNotBlank() } ?: channel.name,
                        variant = ThreadChipVariant.Tag,
                        onClick = onOpenChannel?.let { open -> { open(channel.sourceId, channel) } },
                    )
                }
            }
        }
        if (recentQueries.isNotEmpty()) {
            BasicText(
                text = "热门搜索",
                style = typography.label.copy(color = colors.inkMuted),
                modifier = Modifier.padding(top = spacing.s12),
            )
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ThreadSearchTestTags.RecentQueries)
                    .padding(top = spacing.s6),
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                verticalArrangement = Arrangement.spacedBy(spacing.s6),
            ) {
                recentQueries.forEach { term ->
                    ThreadChip(
                        label = term,
                        variant = ThreadChipVariant.Tag,
                        onClick = onPickRecent?.let { pick -> { pick(term) } },
                    )
                }
            }
        }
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
        // A tag has a real page now: the chip and this row open the same surface.
        SearchKind.Tag -> row.tag?.let { dependencies.onOpenTag(row.sourceId, it) }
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
    capabilities: SourceCapabilities = SourceCapabilities.Default,
    query: String,
    tab: SearchTab,
    nowMs: Long,
): Result<SourceHits> {
    val spec = SearchSpec(typeFilter = tab.typeFilter)
    val request = LocalPageRequests.search(
        query = query,
        spec = spec,
        limit = SEARCH_PAGE_SIZE,
    )
    val rich = runCatching { entry.connector.searchPage(query, spec, request) }
        .getOrElse { return Result.failure(it) }
    rich.getOrNull()?.let { page ->
        return Result.success(page.toHits(entry.sourceId, sourceName, capabilities, tab, nowMs))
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
        result.asHitPage().toHits(entry.sourceId, sourceName, capabilities, tab, nowMs)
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

private fun SearchHitPage.toHits(
    sourceId: String,
    sourceName: String,
    capabilities: SourceCapabilities,
    tab: SearchTab,
    nowMs: Long,
): SourceHits {
    val topicsRows = topics.items.map { topicRow(sourceId, sourceName, it, nowMs, capabilities) }
    val postsRows = posts.map { commentRow(sourceId, sourceName, it, nowMs, capabilities) }
    val usersRows = users.map { userRow(sourceId, sourceName, it) }
    val channelsRows = channels.map { channelRow(sourceId, sourceName, it) }
    val tagRows = tags.map { tagRow(sourceId, sourceName, it) }
    val rows = when (tab) {
        SearchTab.All -> topicsRows + postsRows + usersRows + channelsRows + tagRows
        SearchTab.Topics -> topicsRows
        SearchTab.Users -> usersRows
        SearchTab.Channels -> channelsRows
        SearchTab.Tags -> tagRows
    }
    // A filtered request only enumerates its own kind, so the other tabs stay unknown
    // rather than being counted as zero. An unfiltered (全部) answer does carry every
    // group, and that is the only case where all five tabs can be counted honestly.
    val counts = if (tab == SearchTab.All) {
        mapOf(
            SearchTab.All to rows.size,
            SearchTab.Topics to topicsRows.size,
            SearchTab.Users to usersRows.size,
            SearchTab.Channels to channelsRows.size,
            SearchTab.Tags to tagRows.size,
        )
    } else {
        mapOf(tab to rows.size)
    }
    return SourceHits(rows = rows, counts = counts)
}

private fun topicRow(
    sourceId: String,
    sourceName: String,
    topic: Topic,
    nowMs: Long,
    capabilities: SourceCapabilities,
): SearchRow {
    val body = topic.summary?.takeIf { it.isNotBlank() } ?: topic.content
    val heading = listHeading(topic.title, body, capabilities)
    return SearchRow(
        kind = SearchKind.Topic,
        sourceId = sourceId,
        key = "$sourceId:topic:${topic.id}",
        title = heading?.text.orEmpty(),
        excerpt = if (heading?.fromBody == true) {
            ""
        } else {
            topic.summary?.plainExcerpt().orEmpty().ifBlank { topic.content.plainExcerpt() }
        },
        meta = metaLine(
            // A row with no portrait has no other place to name its author.
            topic.author.displayAuthorName(capabilities)
                .takeIf { !capabilities.supportsAuthorAvatars },
            sourceName,
            // 点赞数只在来源真的带了 agreeCount 时才出现；null 不是 0。
            topic.agreeCount?.takeIf { it > 0 }?.let { "${compactCountLabel(it)} 赞" },
            relativeTimeLabel(nowMs, topic.createdAt.toEpochMilliseconds()),
        ),
        avatarName = topic.author.displayAuthorName(capabilities),
        avatarUrl = topic.author.avatar,
        showAuthorAvatar = capabilities.supportsAuthorAvatars,
        topic = topic,
        coverUrl = topic.images.firstOrNull()?.let { it.thumbnailUrl ?: it.originalUrl },
        stat = if (topic.commentCountKnown) {
            SearchStat(compactCountLabel(topic.commentCount), "回复")
        } else {
            null
        },
    )
}

private fun commentRow(
    sourceId: String,
    sourceName: String,
    comment: Comment,
    nowMs: Long,
    capabilities: SourceCapabilities,
) = SearchRow(
    kind = SearchKind.Comment,
    sourceId = sourceId,
    key = "$sourceId:comment:${comment.id}",
    title = comment.title.displayTitle(capabilities).ifBlank { "（回复）" },
    excerpt = comment.content.plainExcerpt(),
    meta = metaLine(
        // A row with no portrait has no other place to name its author.
        comment.author.displayAuthorName(capabilities)
            .takeIf { !capabilities.supportsAuthorAvatars },
        sourceName,
        "回复",
        // 楼层的赞数同样只在来源给出 agreeCount 时打印。
        comment.agreeCount?.takeIf { it > 0 }?.let { "${compactCountLabel(it)} 赞" },
        relativeTimeLabel(nowMs, comment.createdAt.toEpochMilliseconds()),
    ),
    avatarName = comment.author.displayAuthorName(capabilities),
    avatarUrl = comment.author.avatar,
    showAuthorAvatar = capabilities.supportsAuthorAvatars,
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
    avatarUrl = user.avatar,
    user = user,
)

private fun channelRow(sourceId: String, sourceName: String, channel: Channel) = SearchRow(
    kind = SearchKind.Channel,
    sourceId = sourceId,
    key = "$sourceId:channel:${channel.id}",
    title = channel.displayName?.takeIf { it.isNotBlank() }
        ?: channel.name.ifBlank { "（未命名板块）" },
    excerpt = (channel.descriptionText ?: channel.description).plainExcerpt(),
    meta = metaLine(sourceName, "板块"),
    avatarName = channel.name,
    // `Channel` has no avatar field: its own artwork is `logoUrl`, which is what the
    // directory draws too. A channel without one keeps its initials.
    avatarUrl = channel.logoUrl,
    channel = channel,
    stat = channel.topicCount?.let { SearchStat(compactCountLabel(it), "主题") },
)

private fun tagRow(sourceId: String, sourceName: String, tag: String) = SearchRow(
    kind = SearchKind.Tag,
    sourceId = sourceId,
    key = "$sourceId:tag:$tag",
    title = "#$tag",
    excerpt = "",
    meta = metaLine(sourceName, "标签"),
    avatarName = tag,
    tag = tag,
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
