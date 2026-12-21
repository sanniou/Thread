package ai.saniou.thread.ui.pages.profile

import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.bookmark.BookmarkEntry
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserProfile
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlin.time.Clock

/**
 * What the profile page needs. The host has already loaded the profile and its lists;
 * this page never issues a request and never fabricates a stat or a row.
 *
 * [activity] is the real user-actions stream (`UserProfileConnector.getActions`) the host
 * read for 动态; [showsActivityTab] is false only when the source registers no activity
 * connector, and then the tab is absent instead of an empty one. [favorites] is the real
 * bookmark list (`BookmarkConnector.getUserBookmarks`) the host chose to show under 收藏; an
 * empty list is an honest empty tab. [onEditProfile] is only supplied for the signed-in
 * user's own profile. [onFollow] and [onMessage] are supplied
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
    /** The real `/user_actions.json` rows; empty is an honest empty 动态 tab. */
    val activity: List<UserActionItem> = emptyList(),
    /**
     * False only when this source has no activity connector at all. The 动态 tab is then
     * absent — never an empty tab that pretends the stream exists and is empty.
     */
    val showsActivityTab: Boolean = true,
    val sourceName: String = "",
    /**
     * The source's own declarations, resolved at the loader boundary.
     *
     * The page never inspects a source id: an A岛 row prints the author hash, hides the
     * 无名氏/无标题 sentinels and keeps its honest （无标题）/（回复） fallback from these flags.
     */
    val capabilities: SourceCapabilities = SourceCapabilities.Default,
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
    /**
     * The real profile writer for the signed-in account, or null when the source declares no
     * `supportsProfileEdit` / registers no `updateProfile`. Non-null is what makes 编辑资料
     * appear; the sheet then saves through [ThreadProfileEditSupport.save] and the host
     * re-reads the profile so the header shows the server's own values.
     */
    val editSupport: ThreadProfileEditSupport? = null,
    /**
     * The site's own preferences page for the signed-in account, when the source has one.
     *
     * Discourse exposes only this page (no `updateProfile`); the profile shows
     * 在站点中编辑 and opens it in the existing in-app WebView instead of a dead
     * native sheet.
     */
    val sitePreferencesUrl: String? = null,
    /** Called with the server's success message after a save, so the host can refresh. */
    val onProfileSaved: (String) -> Unit = {},
    val onEditProfile: (() -> Unit)? = null,
    /** Opens [sitePreferencesUrl] in the in-app WebView; null hides 在站点中编辑. */
    val onOpenSitePreferences: (() -> Unit)? = null,
    val onFollow: (() -> Unit)? = null,
    val onMessage: (() -> Unit)? = null,
    val onRetry: (() -> Unit)? = null,
    val onOpenTopic: (Topic) -> Unit = {},
    val onOpenReply: (Comment) -> Unit = {},
    val onOpenFavorite: (BookmarkEntry) -> Unit = {},
    val onOpenActivity: (UserActionItem) -> Unit = {},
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
    Activity("activity", "动态"),
    Topics("topics", "帖子"),
    Replies("replies", "回复"),
    Favorites("favorites", "收藏"),
    Media("media", "媒体"),
}

/**
 * 用户主页：封面 + 重叠头像 + 资料 + 动态 / 帖子 / 回复 / 收藏。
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
    var editing by remember(profile?.id) { mutableStateOf(false) }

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

            else -> ProfileBody(
                profile = profile,
                dependencies = if (dependencies.editSupport == null) {
                    dependencies
                } else {
                    dependencies.copy(onEditProfile = { editing = true })
                },
            )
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
        if (editing) {
            ThreadProfileEditSheet(
                support = dependencies.editSupport,
                onDismiss = { editing = false },
                onSaved = { message ->
                    editing = false
                    dependencies.onProfileSaved(message)
                },
            )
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
    // Only the tabs this source can really fill: a missing activity connector removes 动态
    // instead of showing an empty list that looks like "this user did nothing".
    val tabs = remember(dependencies.showsActivityTab) {
        ProfileTab.entries.filter { it != ProfileTab.Activity || dependencies.showsActivityTab }
    }
    var tab by remember(profile.id, dependencies.showsActivityTab) {
        mutableStateOf(tabs.first())
    }
    val nowMs = remember(profile.id) { Clock.System.now().toEpochMilliseconds() }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = spacing.s24)) {
        ProfileHeader(
            profile = profile,
            dependencies = dependencies,
            modifier = Modifier.padding(top = spacing.s16),
        )
        ThreadTabs(
            items = tabs.map { ThreadTabItem(it.id, it.label) },
            selectedId = tab.id,
            onSelect = { id -> tab = tabs.first { it.id == id } },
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
        ProfileTab.Activity -> dependencies.activity.isEmpty()
        ProfileTab.Topics -> dependencies.topics.isEmpty()
        ProfileTab.Replies -> dependencies.replies.isEmpty()
        ProfileTab.Favorites -> dependencies.favorites.isEmpty()
        ProfileTab.Media -> profileMediaItems(dependencies).isEmpty()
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
                            ProfileTab.Activity -> "还没有动态"
                            ProfileTab.Topics -> "还没有帖子"
                            ProfileTab.Replies -> "还没有回复"
                            ProfileTab.Favorites -> "还没有收藏"
                            ProfileTab.Media -> "还没有媒体"
                        },
                        message = "这个账号暂时没有可显示的${tab.label}。",
                    )
                }
            }
        } else {
            when (tab) {
                ProfileTab.Activity -> items(
                    dependencies.activity,
                    key = { "activity:${it.topicId}:${it.postNumber}:${it.postId.orEmpty()}" },
                ) { action ->
                    ProfileRow(
                        title = actionTitle(action),
                        excerpt = action.excerpt.plainExcerpt().takeIf { it.isNotBlank() },
                        meta = actionMeta(action, dependencies.sourceName, nowMs),
                        onClick = { dependencies.onOpenActivity(action) },
                    )
                }

                ProfileTab.Topics -> items(
                    dependencies.topics,
                    key = { "${it.sourceId}:${it.id}" },
                ) { topic ->
                    val heading = profileTopicHeading(topic, dependencies.capabilities)
                    ProfileRow(
                        title = heading?.text.orEmpty(),
                        excerpt = if (heading?.fromBody == true) {
                            null
                        } else {
                            topic.summary?.plainExcerpt().orEmpty()
                                .ifBlank { topic.content.plainExcerpt() }
                                .takeIf { it.isNotBlank() }
                        },
                        meta = topicMeta(topic, dependencies.sourceName, nowMs),
                        onClick = { dependencies.onOpenTopic(topic) },
                    )
                }

                ProfileTab.Replies -> items(
                    dependencies.replies,
                    key = { "${it.sourceId.orEmpty()}:${it.id}" },
                ) { reply ->
                    ProfileRow(
                        title = profileReplyTitle(reply, dependencies.capabilities),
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

                ProfileTab.Media -> {
                    val media = profileMediaItems(dependencies)
                    item(key = "profile-media-grid") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = spacing.s8),
                            verticalArrangement = Arrangement.spacedBy(spacing.s8),
                        ) {
                            media.chunked(3).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                                ) {
                                    row.forEach { image ->
                                        ThreadRemoteImage(
                                            url = image.thumbnailUrl.takeIf { it.isNotBlank() }
                                                ?: image.originalUrl,
                                            contentDescription = image.name,
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(ThreadTheme.radius.md)),
                                        )
                                    }
                                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Real images the loaded topics and replies carry; never a separate media endpoint claim. */
private fun profileMediaItems(dependencies: ThreadProfileDependencies): List<ai.saniou.thread.domain.model.forum.Image> {
    val fromTopics = dependencies.topics.flatMap { it.images }
    val fromReplies = dependencies.replies.flatMap { it.images }
    return (fromTopics + fromReplies).filter {
        it.originalUrl.isNotBlank() || it.thumbnailUrl.isNotBlank()
    }
}
