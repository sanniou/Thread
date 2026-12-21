package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.LocalThreadReadingWidth
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.threadReadingMeasure
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.feature.dialect.PostIdentity
import ai.saniou.thread.feature.thread.OpenExternalUrl
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.feed.LocalThreadTagOpener
import ai.saniou.thread.feature.feed.ThreadTagTarget
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/** Test tag of the topic's cover band, so a test can prove an image-less topic draws none. */
const val ThreadReaderCoverTag: String = "thread-reader-cover"

/** Board hero band height: wide enough to read as a cover, short of a second viewport. */
private val ReaderCoverHeight = 180.dp

/**
 * Title block of contract §7.2: 32 above, 24 below, body gutter 16. The byline is the real
 * avatar + author + the original floor's own relative time, plus the thread's post total when
 * the payload reported one — never a computed "N 分钟前".
 */
@Composable
internal fun ReaderTitleBlock(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    onOpenProfile: ((String, String) -> Unit)? = null,
    onOpenSummary: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val header = state.header ?: return
    // The persisted 阅读宽度, when set; the 68-character ceiling is the fallback inside
    // `threadReadingMeasure`, so a preview or a host without preferences is unchanged.
    val measure = threadReadingMeasure(width = LocalThreadReadingWidth.current)
    val original = state.posts.firstOrNull { it.kind == PostKind.Original }
    val bylineTime = original?.timeLabel?.takeIf { it.isNotBlank() }
        ?: header.lastReplyLabel.orEmpty()
    // `totalItems` is the source's reply count on a page-slice source. NMB has no floors,
    // so the total must not be printed as a floor count (and never as the topic id).
    val floorTotal = state.totalItems
    val totalUnit = if (state.identity == PostIdentity.ThreadNo) "回复" else "楼"
    val authorProfileClick: (() -> Unit)? = if (
        header.authorId.isNotBlank() && onOpenProfile != null
    ) {
        { onOpenProfile(header.sourceId, header.authorId) }
    } else {
        null
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Board hero: a three-stop wash fading into the surface, never a band with a
            // hard cut. Dark themes drop it entirely so Graphite stays flat.
            .then(
                if (colors.mode.isDark) {
                    Modifier.background(colors.surface)
                } else {
                    Modifier.background(
                        Brush.verticalGradient(
                            0f to colors.accentSoft.copy(alpha = 0.70f),
                            0.55f to colors.accentSoft.copy(alpha = 0.26f),
                            1f to colors.surface,
                        ),
                    )
                },
            )
            .padding(start = spacing.s24, end = spacing.s24, top = spacing.s24, bottom = spacing.s16),
        verticalArrangement = Arrangement.spacedBy(spacing.s16),
    ) {
        // Board cover band: only a real `Topic.images.first()` reaches [ThreadHeader.coverUrl],
        // so an image-less topic keeps the column's own accent wash and paints no rectangle.
        // The lower edge fades into that wash instead of a hard cut, so the title below keeps
        // token colours in Paper, Graphite and AMOLED rather than sitting on the photo.
        if (header.coverUrl.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ReaderCoverHeight)
                    .clip(RoundedCornerShape(ThreadTheme.radius.panel))
                    .testTag(ThreadReaderCoverTag),
            ) {
                ThreadRemoteImage(
                    url = header.coverUrl,
                    contentDescription = null,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0.62f to Color.Transparent,
                                1f to colors.surface,
                            ),
                        ),
                )
            }
        }
        // A placeholder title (NMB 无标题) maps to empty; printing a stand-in would be a
        // fabricated title the source did not send.
        val titleText = header.title.ifBlank {
            if (state.dialect.usesPlaceholderSentinels) null else "无标题主题"
        }
        if (titleText != null) {
            BasicText(
                text = titleText,
                style = typography.display.copy(color = colors.ink),
                modifier = Modifier.widthIn(max = measure),
            )
        }
        // Byline row: real avatar, name, the source's own time, then the action capsules on
        // the right — the board keeps the counts next to the author, not next to the title.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s12),
        ) {
            if (state.dialect.supportsAuthorAvatars) {
                ThreadAvatar(
                    name = header.authorName,
                    size = ThreadLayout.avatarMedium,
                    url = header.authorAvatarUrl,
                    modifier = if (authorProfileClick != null) {
                        Modifier
                            .clip(RoundedCornerShape(ThreadTheme.radius.full))
                            .clickable(role = Role.Button, onClick = authorProfileClick)
                            .semantics { contentDescription = "打开 ${header.authorName} 的用户主页" }
                    } else {
                        Modifier
                    },
                )
            } else {
                // Keep the byline on the same gutter where the absent portrait sits.
                Spacer(modifier = Modifier.width(ThreadLayout.avatarMedium))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                BasicText(
                    text = header.authorName.ifBlank { "匿名" },
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (authorProfileClick != null) {
                        Modifier
                            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                            .clickable(role = Role.Button, onClick = authorProfileClick)
                            .semantics {
                                contentDescription = "打开 ${header.authorName} 的用户主页"
                            }
                    } else {
                        Modifier
                    },
                )
                val meta = buildList {
                    if (bylineTime.isNotBlank()) add(bylineTime)
                    if (header.channelName.isNotBlank()) add("来自 ${header.channelName}")
                    if (floorTotal != null) add("共 $floorTotal $totalUnit")
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    BasicText(
                        text = meta,
                        style = typography.meta.copy(
                            color = colors.inkMuted,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (header.replyCount > 0) {
                TitleMetric(
                    icon = ThreadIconName.Comment,
                    value = compactCountThread(header.replyCount),
                    description = "回复 ${header.replyCount}",
                )
            }
            header.viewCount?.let { views ->
                TitleMetric(
                    icon = ThreadIconName.Visibility,
                    value = compactCountThread(views),
                    description = "浏览 $views",
                )
            }
            TitleMenu(
                state = state,
                original = original,
                onEvent = onEvent,
                onOpenSummary = onOpenSummary,
            )
        }
        // 只看楼主 / 倒序: real server-side filters. Each chip exists only for a source that
        // declared the capability; pressing it dispatches the reducer's own toggle, which
        // re-reads the topic with the flag instead of re-sorting the loaded rows.
        if (state.dialect.supportsPoOnly || state.dialect.supportsReverse) {
            Row(
                modifier = Modifier.widthIn(max = measure),
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.dialect.supportsPoOnly) {
                    ThreadChip(
                        label = "只看楼主",
                        variant = ThreadChipVariant.Filter,
                        selected = state.poOnly,
                        onClick = { onEvent(ThreadEvent.TogglePoOnly) },
                        modifier = Modifier.testTag(ThreadPoOnlyTag),
                    )
                }
                if (state.dialect.supportsReverse) {
                    ThreadChip(
                        label = "倒序",
                        variant = ThreadChipVariant.Filter,
                        selected = state.reverse,
                        onClick = { onEvent(ThreadEvent.ToggleReverse) },
                        modifier = Modifier.testTag(ThreadReverseTag),
                    )
                }
            }
        }
        if (header.tags.isNotEmpty()) {
            val openTag = LocalThreadTagOpener.current
            Row(
                modifier = Modifier.widthIn(max = measure),
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
            ) {
                header.tags.take(4).forEach { tag ->
                    ThreadChip(
                        label = "#$tag",
                        variant = ThreadChipVariant.Tag,
                        // No opener (preview/test) keeps the chip a label, never a dead button.
                        onClick = openTag?.let { open ->
                            { open(ThreadTagTarget(header.sourceId, tag)) }
                        },
                    )
                }
            }
        }
    }
}

/** Icon + real count: the board's title meta pair, never a decorative pill. */
@Composable
private fun TitleMetric(
    icon: ThreadIconName,
    value: String,
    description: String,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .semantics { contentDescription = description }
            .padding(horizontal = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        ThreadIcon(name = icon, size = ThreadLayout.iconSmall, tint = colors.inkMuted)
        BasicText(
            text = value,
            style = typography.meta.copy(
                color = colors.inkSecondary,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}

/**
 * Title-level ⋯ menu: every topic-level action the reader already ships, each gated on the
 * source capability or server payload that makes it real. Hidden when none applies, so it is
 * never a dead glyph.
 */
@Composable
private fun TitleMenu(
    state: ThreadState,
    original: ThreadPost?,
    onEvent: (ThreadEvent) -> Unit,
    onOpenSummary: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val canJump = state.dialect.supportsJump &&
        state.jumpCapability?.accuracy != JumpAccuracy.UNSUPPORTED
    val canReport = state.dialect.supportsReport && original?.canReport == true
    val canSave = state.dialect.supportsSave && original != null
    val canReadLater = state.header?.topicId?.isNotBlank() == true
    val hasLink = state.header?.link?.isNotBlank() == true
    val assignment = state.header?.assignment?.takeIf { it.canAssign }
    val canNested = state.dialect.showsNestedReplies
    val canTracking = state.dialect.supportsTracking && state.header != null
    val hasUnread = state.firstUnreadPostId != null
    val canSummary = state.dialect.supportsTopicSummary && onOpenSummary != null
    if (!canJump && !canReport && !canSave && !canReadLater && !hasLink && state.subscribed == null &&
        !hasUnread && assignment == null && !canNested && !canTracking && !canSummary
    ) {
        return
    }
    var open by remember { mutableStateOf(false) }
    Box {
        ThreadIconButton(
            contentDescription = "主题更多操作",
            onClick = { open = true },
            variant = ThreadIconButtonVariant.Plain,
            size = ThreadIconButtonSize.Small,
            modifier = Modifier.testTag(ThreadTitleMenuTag),
        ) {
            ThreadIcon(name = ThreadIconName.More, tint = colors.inkMuted)
        }
        if (open) {
            Popup(
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                ThreadSurface(
                    modifier = Modifier.width(188.dp),
                    level = ThreadSurfaceLevel.Raised,
                    contentPadding = spacing.s6,
                ) {
                    if (hasUnread) {
                        TitleMenuRow("跳到首条未读") {
                            open = false
                            onEvent(ThreadEvent.JumpToFirstUnread)
                        }
                    }
                    if (hasLink) {
                        TitleMenuRow("分享主题") {
                            open = false
                            onEvent(ThreadEvent.ShareThread)
                        }
                        TitleMenuRow("复制链接") {
                            open = false
                            onEvent(ThreadEvent.CopyThreadLink)
                        }
                        TitleMenuRow("在浏览器打开") {
                            open = false
                            // Only a link the source really delivered; a blank URL is refused
                            // by the reducer instead of opening an empty tab.
                            onEvent(OpenExternalUrl(state.header?.link.orEmpty()))
                        }
                    }
                    if (canJump) {
                        TitleMenuRow(
                            if (state.jumpCapability?.target == JumpTarget.PAGE) {
                                "跳转页码"
                            } else {
                                "跳转楼层"
                            },
                        ) {
                            open = false
                            onEvent(ThreadEvent.OpenJumpDialog)
                        }
                    }
                    if (canReport && original != null) {
                        TitleMenuRow("举报主题") {
                            open = false
                            onEvent(ThreadEvent.ReportPost(original.id))
                        }
                    }
                    if (canSave && original != null) {
                        TitleMenuRow(if (original.saved) "取消收藏" else "收藏主题") {
                            open = false
                            onEvent(ThreadEvent.ToggleSaved(original.id))
                        }
                    }
                    if (canReadLater) {
                        TitleMenuRow("稍后读") {
                            open = false
                            onEvent(ThreadEvent.SaveReadLater)
                        }
                    }
                    // 订阅 is the NMB cloud set, not the local bookmark: it only exists after
                    // the store actually read a membership, so an unbound graph shows no row.
                    state.subscribed?.let { subscribed ->
                        TitleMenuRow(if (subscribed) "取消订阅" else "订阅主题") {
                            open = false
                            onEvent(ThreadEvent.ToggleSubscription)
                        }
                    }
                    assignment?.let { current ->
                        TitleMenuRow(if (current.isAssigned) "取消指派" else "认领此话题") {
                            open = false
                            onEvent(
                                if (current.isAssigned) {
                                    ThreadEvent.ReleaseTopic
                                } else {
                                    ThreadEvent.ClaimTopic
                                },
                            )
                        }
                    }
                    if (canNested) {
                        TitleMenuRow(if (state.nestedVisible) "隐藏楼中楼" else "显示楼中楼") {
                            open = false
                            onEvent(ThreadEvent.ToggleNestedVisible)
                        }
                    }
                    if (canTracking) {
                        TitleMenuRow("关注级别：${state.header?.watchLevel?.label ?: "常规"}") {
                            open = false
                            onEvent(ThreadEvent.OpenWatchSheet)
                        }
                        TitleMenuRow("标记为未读") {
                            open = false
                            onEvent(ThreadEvent.MarkTopicUnread)
                        }
                    }
                    if (canSummary) {
                        TitleMenuRow("AI 摘要") {
                            open = false
                            onOpenSummary?.invoke()
                        }
                    }
                    TitleMenuRow(if (state.sourceMode) "退出源码模式" else "源码模式") {
                        open = false
                        onEvent(ThreadEvent.ToggleSourceMode)
                    }
                }
            }
        }
    }
}

@Composable
private fun TitleMenuRow(label: String, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadLayout.minTouchTarget)
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.s12, vertical = spacing.s8),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            text = label,
            style = typography.body.copy(color = colors.ink),
        )
    }
}

/** Tag for the title-level ⋯ control, so a test can prove it anchors the real actions. */
const val ThreadTitleMenuTag: String = "thread-title-menu"

/** Tags of the two reader filter chips; each exists only where the source declared it. */
const val ThreadPoOnlyTag: String = "thread-reader-po-only"
const val ThreadReverseTag: String = "thread-reader-reverse"

/**
 * 1.2k style shortening; the value is real, only the formatting is compact.
 *
 * Written with integer arithmetic instead of `String.format`: this file is `commonMain`,
 * and `String.format` only exists on the JVM — it compiled on desktop and would fail the
 * Android/iOS targets. Round-half-up to one decimal matches the old `%.1fk` output.
 */
internal fun compactCountThread(value: Long): String = when {
    value >= 10_000 -> "${value / 1000}k"
    value >= 1_000 -> {
        val tenths = (value * 10 + 500) / 1000
        val whole = tenths / 10
        val fraction = tenths % 10
        if (fraction == 0L) "${whole}k" else "$whole.${fraction}k"
    }
    else -> value.toString()
}
