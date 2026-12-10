package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.channels.ChannelGroup
import ai.saniou.thread.feature.channels.ChannelItem
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/**
 * Chrome of the 版块目录 modal: the category rail, the 我的关注 / 推荐 rows and the artwork
 * banner.
 *
 * Split out of [ThreadChannelDirectoryContent] so the modal's content stays about grouping
 * and this file owns the three pieces of chrome the board draws above and beside the list.
 * Every label here is a real `Channel.groupName`, a real follow state or a real `bannerUrl`.
 */

/** Catalog groups as the board's left rail; every label is a real `Channel.groupName`. */
@Composable
internal fun CategoryRail(
    groups: List<ChannelGroup>,
    selectedGroupId: String?,
    onSelectGroup: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier.heightIn(max = ThreadLayout.listRowHeight * 6)) {
        item(key = "all") {
            CategoryItem(
                label = "全部",
                selected = selectedGroupId == null,
                onClick = { onSelectGroup(null) },
            )
        }
        items(items = groups, key = { group -> group.id }) { group ->
            CategoryItem(
                label = group.name,
                selected = group.id == selectedGroupId,
                onClick = { onSelectGroup(group.id) },
            )
        }
    }
}

@Composable
private fun CategoryItem(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val background by animateColorAsState(
        targetValue = when {
            selected -> colors.accentSoft
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        },
        animationSpec = ThreadTheme.motion.tweenSpec(
            ThreadTheme.motion.feedbackMs,
            ThreadTheme.motion.easeOut,
        ),
        label = "thread-directory-category-background",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadLayout.minTouchTarget)
            .padding(vertical = spacing.s2)
            .clip(RoundedCornerShape(radii.md))
            .background(background)
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = spacing.s12, vertical = spacing.s8)
            .semantics { if (selected) this.selected = true },
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            text = label,
            style = (if (selected) typography.bodyStrong else typography.body).copy(
                color = if (selected) colors.accent else colors.inkSecondary,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 我的关注 / 推荐 as the board's two filter rows above the directory list.
 *
 * The rows are only composed when the catalog really reports follow state (see
 * [ThreadChannelDirectoryContent]); each row is a real scope of the same catalog, so 关注 can
 * only ever show boards whose `isFollowed` is true.
 */
@Composable
internal fun ChannelScopeRows(
    scope: ThreadChannelScope,
    onScopeChange: (ThreadChannelScope) -> Unit,
    followedCount: Int,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    Row(
        modifier = Modifier.fillMaxWidth().testTag(ThreadChannelsTestTags.DirectoryScope),
        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            ThreadChannelScope.Followed to "我的关注",
            ThreadChannelScope.Recommended to "推荐",
        ).forEach { (value, label) ->
            val selected = value == scope
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(radii.md))
                    .background(if (selected) colors.accentSoft else Color.Transparent)
                    .clickable(role = Role.Tab) { onScopeChange(value) }
                    .padding(horizontal = spacing.s12, vertical = spacing.s6)
                    .semantics { if (selected) this.selected = true }
                    .testTag(ThreadChannelsTestTags.directoryScopeRow(value.id)),
            ) {
                BasicText(
                    text = label,
                    style = (if (selected) typography.bodyStrong else typography.body).copy(
                        color = if (selected) colors.accent else colors.inkSecondary,
                    ),
                )
            }
        }
        if (followedCount >= 0 && scope == ThreadChannelScope.Followed) {
            BasicText(
                text = "$followedCount 个板块",
                style = typography.label.copy(color = colors.inkMuted),
            )
        }
    }
}

/**
 * The board's 发现更多板块 banner: one real `bannerUrl` behind the channel's own name.
 *
 * A channel without artwork never reaches this composable (the caller filters on
 * `bannerUrl`), so there is no gradient-only variant that would look like a picture.
 */
@Composable
internal fun DirectoryBanner(channel: ChannelItem, onOpen: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ThreadLayout.channelBannerHeight)
            .clip(RoundedCornerShape(radii.lg))
            .clickable(role = Role.Button, onClick = onOpen)
            .testTag(ThreadChannelsTestTags.DirectoryBanner),
    ) {
        ThreadRemoteImage(
            url = channel.bannerUrl,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(colors.scrim.copy(alpha = 0.72f), Color.Transparent),
                    ),
                ),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(spacing.s16),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            BasicText(
                text = channel.title,
                style = typography.heading.copy(color = colors.onAccent),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = "发现更多板块 · 打开板块",
                style = typography.meta.copy(color = colors.onAccent.copy(alpha = 0.86f)),
                maxLines = 1,
            )
        }
    }
}
