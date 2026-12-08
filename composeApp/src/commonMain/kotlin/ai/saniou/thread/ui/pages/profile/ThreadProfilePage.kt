package ai.saniou.thread.ui.pages.profile

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.bookmark.BookmarkEntry
import ai.saniou.thread.domain.model.bookmark.BookmarkableType
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.v2.format.compactCountLabelV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Clock

/**
 * What the profile page needs. The host has already loaded the profile and its lists;
 * this page never issues a request and never fabricates a stat or a row.
 *
 * [favorites] is the real bookmark list (`BookmarkConnector.getUserBookmarks`) the host
 * chose to show under 收藏; an empty list is an honest empty tab. [onEditProfile] is only
 * supplied for the signed-in user's own profile: without it the 编辑资料 button stays
 * disabled rather than pretending a write route exists. A null [profile] is the
 * signed-out / no-profile state.
 */
class ThreadProfileDependencies(
    val profile: UserProfile? = null,
    val topics: List<Topic> = emptyList(),
    val replies: List<Comment> = emptyList(),
    val favorites: List<BookmarkEntry> = emptyList(),
    val sourceName: String = "",
    val onEditProfile: (() -> Unit)? = null,
    val onOpenTopic: (Topic) -> Unit = {},
    val onOpenReply: (Comment) -> Unit = {},
    val onOpenFavorite: (BookmarkEntry) -> Unit = {},
    val onLogin: (() -> Unit)? = null,
)

private enum class ProfileTab(val id: String, val label: String) {
    Topics("topics", "主题"),
    Replies("replies", "回复"),
    Favorites("favorites", "收藏"),
}

/**
 * 用户主页：左侧 280dp 资料卡 + 右侧 主题 / 回复 / 收藏。
 *
 * All statistics come from [UserProfile]; a field the server omitted renders as `—`,
 * never as `0`. With no profile the page shows the signed-out state instead of a card
 * full of placeholders.
 */
@Composable
fun ThreadProfilePage(
    dependencies: ThreadProfileDependencies,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val profile = dependencies.profile

    if (profile == null) {
        Box(
            modifier = modifier.fillMaxSize().padding(spacing.s24),
            contentAlignment = Alignment.Center,
        ) {
            ThreadEmpty(
                title = "未登录或没有资料",
                message = "还没有读取到用户资料。登录后再打开个人主页。",
                actionLabel = if (dependencies.onLogin != null) "去登录" else null,
                onAction = dependencies.onLogin,
            )
        }
        return
    }

    var tab by remember(profile.id) { mutableStateOf(ProfileTab.Topics) }
    val nowMs = remember(profile.id) { Clock.System.now().toEpochMilliseconds() }

    Row(
        modifier = modifier.fillMaxSize().padding(spacing.s24),
        horizontalArrangement = Arrangement.spacedBy(spacing.s24),
    ) {
        Column(
            modifier = Modifier
                .width(280.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
        ) {
            ProfileCard(profile = profile, dependencies = dependencies)
        }

        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            ThreadTabs(
                items = ProfileTab.entries.map { ThreadTabItem(it.id, it.label) },
                selectedId = tab.id,
                onSelect = { id -> tab = ProfileTab.entries.first { it.id == id } },
                stretch = false,
            )
            ProfileTabContent(
                tab = tab,
                dependencies = dependencies,
                nowMs = nowMs,
            )
        }
    }
}

@Composable
private fun ProfileCard(
    profile: UserProfile,
    dependencies: ThreadProfileDependencies,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val displayName = profile.name?.takeIf { it.isNotBlank() }
        ?: profile.username.ifBlank { "未命名用户" }
    val handle = profile.username.takeIf { it.isNotBlank() }?.let { "@$it" }
    val bio = (profile.bio ?: profile.bioExcerpt)?.takeIf { it.isNotBlank() }
    val onEditProfile = dependencies.onEditProfile

    ThreadSurface(
        modifier = Modifier.fillMaxWidth(),
        level = ThreadSurfaceLevel.Raised,
        contentPadding = spacing.s20,
    ) {
        ThreadAvatar(name = displayName, size = 88.dp)
        BasicText(
            text = displayName,
            style = typography.title.copy(color = colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = spacing.s16),
        )
        if (handle != null) {
            BasicText(
                text = handle,
                style = typography.meta.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = spacing.s2),
            )
        }
        if (bio != null) {
            BasicText(
                text = bio,
                style = typography.body.copy(color = colors.inkSecondary),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = spacing.s12),
            )
        }

        Box(modifier = Modifier.padding(vertical = spacing.s16)) {
            ThreadHairline()
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            ProfileStat(profile.topicCount, "主题", Modifier.weight(1f))
            ProfileStat(profile.postCount, "回复", Modifier.weight(1f))
            ProfileStat(profile.likesReceived, "获赞", Modifier.weight(1f))
        }

        ThreadButton(
            text = "编辑资料",
            onClick = { onEditProfile?.invoke() },
            enabled = onEditProfile != null,
            variant = ThreadButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth().padding(top = spacing.s16),
        )
    }
}

@Composable
private fun ProfileStat(
    value: Int?,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        BasicText(
            text = value?.let { compactCountLabelV2(it.toLong()) } ?: "—",
            style = typography.tabular(typography.heading).copy(color = colors.ink),
            maxLines = 1,
        )
        BasicText(
            text = label,
            style = typography.label.copy(color = colors.inkMuted),
            maxLines = 1,
        )
    }
}

@Composable
private fun ProfileTabContent(
    tab: ProfileTab,
    dependencies: ThreadProfileDependencies,
    nowMs: Long,
) {
    val spacing = ThreadTheme.spacing
    val empty = when (tab) {
        ProfileTab.Topics -> dependencies.topics.isEmpty()
        ProfileTab.Replies -> dependencies.replies.isEmpty()
        ProfileTab.Favorites -> dependencies.favorites.isEmpty()
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = spacing.s16),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        if (empty) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = spacing.s24),
                    contentAlignment = Alignment.Center,
                ) {
                    ThreadEmpty(
                        title = when (tab) {
                            ProfileTab.Topics -> "还没有主题"
                            ProfileTab.Replies -> "还没有回复"
                            ProfileTab.Favorites -> "还没有收藏"
                        },
                        message = "这个账号暂时没有可显示的${tab.label}。",
                    )
                }
            }
        } else {
            when (tab) {
                ProfileTab.Topics -> items(
                    dependencies.topics,
                    key = { "${it.sourceId}:${it.id}" },
                ) { topic ->
                    ProfileRow(
                        title = topic.title?.takeIf { it.isNotBlank() } ?: "（无标题）",
                        excerpt = topic.summary?.plainExcerpt().orEmpty()
                            .ifBlank { topic.content.plainExcerpt() }
                            .takeIf { it.isNotBlank() },
                        meta = topicMeta(topic, dependencies.sourceName, nowMs),
                        onClick = { dependencies.onOpenTopic(topic) },
                    )
                }

                ProfileTab.Replies -> items(
                    dependencies.replies,
                    key = { "${it.sourceId.orEmpty()}:${it.id}" },
                ) { reply ->
                    ProfileRow(
                        title = reply.title?.takeIf { it.isNotBlank() }
                            ?: replyTitle(reply),
                        excerpt = reply.content.plainExcerpt().takeIf { it.isNotBlank() },
                        meta = replyMeta(reply, dependencies.sourceName, nowMs),
                        onClick = { dependencies.onOpenReply(reply) },
                    )
                }

                ProfileTab.Favorites -> items(
                    dependencies.favorites,
                    key = { "${it.type}:${it.id}" },
                ) { entry ->
                    ProfileRow(
                        title = bookmarkTitle(entry),
                        excerpt = entry.excerpt?.plainExcerpt()?.takeIf { it.isNotBlank() },
                        meta = bookmarkMeta(entry, dependencies.sourceName, nowMs),
                        onClick = { dependencies.onOpenFavorite(entry) },
                    )
                }
            }
        }
    }
}

/** Title, one-line excerpt, meta — the same three-line rhythm as the search rows. */
@Composable
private fun ProfileRow(
    title: String,
    excerpt: String?,
    meta: String,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val density = ThreadTheme.density
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    Column(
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
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        BasicText(
            text = title,
            style = typography.bodyStrong.copy(color = colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (excerpt != null) {
            BasicText(
                text = excerpt,
                style = typography.meta.copy(color = colors.inkSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicText(
            text = meta,
            style = typography.label.copy(color = colors.inkMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun topicMeta(topic: Topic, sourceName: String, nowMs: Long): String = metaLine(
    sourceName,
    if (topic.commentCountKnown) "${compactCountLabelV2(topic.commentCount)} 回复" else null,
    relativeTimeLabelV2(nowMs, topic.createdAt.toEpochMilliseconds()),
)

private fun replyMeta(reply: Comment, sourceName: String, nowMs: Long): String = metaLine(
    sourceName,
    "回复",
    relativeTimeLabelV2(nowMs, reply.createdAt.toEpochMilliseconds()),
)

private fun replyTitle(reply: Comment): String =
    if (reply.floor > 0) "回复 #${reply.floor}" else "（回复）"

private fun bookmarkTitle(entry: BookmarkEntry): String =
    entry.title?.takeIf { it.isNotBlank() }
        ?: entry.name?.takeIf { it.isNotBlank() }
        ?: "（收藏）"

private fun bookmarkMeta(entry: BookmarkEntry, sourceName: String, nowMs: Long): String {
    val kind = when (entry.type) {
        BookmarkableType.TOPIC -> "主题"
        BookmarkableType.POST -> "回复"
        BookmarkableType.CHAT_MESSAGE -> "聊天"
    }
    val time = entry.createdAt?.let {
        relativeTimeLabelV2(nowMs, it.toEpochMilliseconds())
    }
    return metaLine(sourceName, kind, time)
}

private fun metaLine(vararg parts: String?): String =
    parts.filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")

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
