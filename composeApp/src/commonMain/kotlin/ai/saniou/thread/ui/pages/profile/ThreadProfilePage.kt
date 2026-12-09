package ai.saniou.thread.ui.pages.profile

import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.primitives.threadHovered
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import kotlin.time.Clock

/**
 * What the profile page needs. The host has already loaded the profile and its lists;
 * this page never issues a request and never fabricates a stat or a row.
 *
 * [favorites] is the real bookmark list (`BookmarkConnector.getUserBookmarks`) the host
 * chose to show under 收藏; an empty list is an honest empty tab. [onEditProfile] is only
 * supplied for the signed-in user's own profile. [onFollow] and [onMessage] are supplied
 * for another user; each button is hidden when its callback is absent, and 关注 is also
 * hidden when the server says the reader may not follow (`canFollow == false`). A null
 * [profile] is the signed-out / no-profile state unless [isLoading] or [errorMessage] says
 * that the read is still running or failed; [onRetry] is then the honest way forward.
 */
data class ThreadProfileDependencies(
    val profile: UserProfile? = null,
    val topics: List<Topic> = emptyList(),
    val replies: List<Comment> = emptyList(),
    val favorites: List<BookmarkEntry> = emptyList(),
    val sourceName: String = "",
    /** True while the host is still reading the profile; paints a loading line, not an empty state. */
    val isLoading: Boolean = false,
    /** Load failure text. Rendered instead of the empty state; never a fake profile. */
    val errorMessage: String? = null,
    /**
     * What a follow toggle would send, when the loader could prove it. Only supplied for a
     * profile that is **not** the signed-in account and only when the follow state is known;
     * null keeps the button hidden rather than guessing `关注`/`已关注`.
     */
    val followTarget: ThreadProfileFollowTarget? = null,
    val followBusy: Boolean = false,
    val followError: String? = null,
    val onEditProfile: (() -> Unit)? = null,
    val onFollow: (() -> Unit)? = null,
    val onMessage: (() -> Unit)? = null,
    val onRetry: (() -> Unit)? = null,
    val onOpenTopic: (Topic) -> Unit = {},
    val onOpenReply: (Comment) -> Unit = {},
    val onOpenFavorite: (BookmarkEntry) -> Unit = {},
    val onLogin: (() -> Unit)? = null,
    val onClose: (() -> Unit)? = null,
)

/** One follow toggle: the source, the identity its connector resolves, and the known state. */
data class ThreadProfileFollowTarget(
    val sourceId: String,
    val userId: String,
    val isFollowing: Boolean,
)

private enum class ProfileTab(val id: String, val label: String) {
    Topics("topics", "主题"),
    Replies("replies", "回复"),
    Favorites("favorites", "收藏"),
}

/**
 * 用户主页：封面 + 重叠头像 + 资料 + 主题 / 回复 / 收藏。
 *
 * The header reads only [UserProfile] fields the source returned; a nullable statistic
 * is absent, never `0` or `—`. With no profile the page shows the signed-out state
 * instead of a card full of placeholders.
 */
@Composable
fun ThreadProfilePage(
    dependencies: ThreadProfileDependencies,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val profile = dependencies.profile

    Box(modifier = modifier.fillMaxSize()) {
        when {
            dependencies.isLoading -> Box(
                modifier = Modifier.fillMaxSize().padding(spacing.s24),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = "正在读取资料…",
                    style = ThreadTheme.typography.meta.copy(
                        color = ThreadTheme.colors.inkSecondary,
                    ),
                )
            }

            profile == null -> {
                val error = dependencies.errorMessage
                val retry = dependencies.onRetry
                val login = dependencies.onLogin
                Box(
                    modifier = Modifier.fillMaxSize().padding(spacing.s24),
                    contentAlignment = Alignment.Center,
                ) {
                    ThreadEmpty(
                        title = if (error != null) "读取资料失败" else "未登录或没有资料",
                        message = error
                            ?: "还没有读取到用户资料。登录后再打开个人主页。",
                        kind = if (error != null) ThreadEmptyKind.Error else ThreadEmptyKind.Empty,
                        actionLabel = if (error != null) {
                            retry?.let { "重试" }
                        } else {
                            login?.let { "去登录" }
                        },
                        onAction = if (error != null) retry else login,
                    )
                }
            }

            else -> ProfileBody(profile = profile, dependencies = dependencies)
        }
        dependencies.onClose?.let { close ->
            ai.saniou.coreui.design.primitives.ThreadIconButton(
                contentDescription = "关闭个人主页",
                onClick = close,
                variant = ai.saniou.coreui.design.primitives.ThreadIconButtonVariant.Plain,
                size = ai.saniou.coreui.design.primitives.ThreadIconButtonSize.Small,
                modifier = Modifier.align(Alignment.TopEnd).padding(spacing.s8),
            ) {
                ai.saniou.coreui.design.primitives.ThreadIcon(
                    name = ai.saniou.coreui.design.primitives.ThreadIconName.Close,
                )
            }
        }
    }
}

/** The loaded profile: hero, tabs and the static lists the loader copied out of the pagers. */
@Composable
private fun ProfileBody(
    profile: UserProfile,
    dependencies: ThreadProfileDependencies,
) {
    val spacing = ThreadTheme.spacing
    var tab by remember(profile.id) { mutableStateOf(ProfileTab.Topics) }
    val nowMs = remember(profile.id) { Clock.System.now().toEpochMilliseconds() }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = spacing.s24)) {
        ProfileHeader(
            profile = profile,
            dependencies = dependencies,
            modifier = Modifier.padding(top = spacing.s16),
        )
        ThreadTabs(
            items = ProfileTab.entries.map { ThreadTabItem(it.id, it.label) },
            selectedId = tab.id,
            onSelect = { id -> tab = ProfileTab.entries.first { it.id == id } },
            stretch = false,
            modifier = Modifier.padding(top = spacing.s8),
        )
        ProfileTabContent(
            tab = tab,
            dependencies = dependencies,
            nowMs = nowMs,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ProfileTabContent(
    tab: ProfileTab,
    dependencies: ThreadProfileDependencies,
    nowMs: Long,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val empty = when (tab) {
        ProfileTab.Topics -> dependencies.topics.isEmpty()
        ProfileTab.Replies -> dependencies.replies.isEmpty()
        ProfileTab.Favorites -> dependencies.favorites.isEmpty()
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = spacing.s8),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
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
