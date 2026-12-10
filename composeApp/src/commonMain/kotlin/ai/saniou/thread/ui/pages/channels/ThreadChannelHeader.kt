package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.design.primitives.ThreadPaneHeader
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.source.ChannelClassify
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.feature.channels.ChannelEvent
import ai.saniou.thread.feature.channels.ChannelForumEvent
import ai.saniou.thread.feature.channels.ChannelState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/**
 * 发帖 offered by the workspace for the selected board.
 *
 * The header is rendered by the topic-list pane; the workspace installing an ambient
 * affordance keeps one header implementation instead of a second, drifting copy of the
 * channel band. `null` means "this host or this board cannot be posted to", and the action
 * is then absent rather than disabled.
 */
internal class ChannelComposeAffordance(val onClick: () -> Unit)

/** Ambient side of [ChannelComposeAffordance]; see the type for why it is ambient. */
internal val LocalChannelComposeAffordance =
    compositionLocalOf<ChannelComposeAffordance?> { null }

/**
 * Middle-pane channel header of the m28171 board: a 12dp `accentSoft` panel that opens the
 * topic list. Its first band is exactly [ThreadLayout.toolbarHeight] tall, so the channel
 * name sits on the same line as the list and reader pane headers; the counts and the
 * description follow underneath.
 *
 * The source tag/dropdown is gone from this band: source switching belongs to the 版块目录
 * modal header, so a board header never advertises a second, fixed scope. 发帖 is the only
 * primary action here, and the 版块 button opens the same directory modal as the list
 * header (tagged [ThreadChannelsTestTags.ReaderDirectory] on this side).
 *
 * Every number is a real catalog field (`topicCount` / `postCount`, or the loaded topic
 * total when the catalog omitted a count). There is no invented cover, gradient or daily
 * counter. The sort row is rendered only for a connector that honours a topic order.
 */
@Composable
internal fun ChannelHeader(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    onBack: (() -> Unit)?,
    onOpenDirectory: (() -> Unit)? = null,
    /** Reveals/focuses the in-forum search field; only offered where the source really has it. */
    onOpenSearch: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val channel = state.selectedChannel
    val source = state.selectedSource

    if (channel == null) {
        ThreadPaneHeader(
            title = "主题",
            onBack = onBack,
            backContentDescription = "返回频道列表",
            actions = {
                SearchAction(state, onOpenSearch)
                DirectoryAction(onOpenDirectory)
                RefreshTopicsAction(onEvent)
            },
        )
        return
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ThreadLayout.channelHeaderHeight)
                .clip(
                    RoundedCornerShape(
                        bottomStart = radii.panel,
                        bottomEnd = radii.panel,
                    ),
                )
                .background(colors.accentSoft),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ThreadLayout.toolbarHeight)
                        .padding(
                            start = if (onBack == null) spacing.s16 else spacing.s4,
                            end = spacing.s8,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    if (onBack != null) {
                        ThreadIconButton(
                            contentDescription = "返回频道列表",
                            onClick = onBack,
                            variant = ThreadIconButtonVariant.Plain,
                            size = ThreadIconButtonSize.Medium,
                        ) {
                            BasicText(
                                text = "←",
                                style = typography.heading.copy(color = colors.ink),
                            )
                        }
                    }
                    BasicText(
                        text = channel.title,
                        style = typography.title.copy(color = colors.ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    DirectoryAction(onOpenDirectory)
                    RefreshTopicsAction(onEvent)
                    // 吧内搜索 lives in the header: it focuses the source's own searchChannelPage
                    // field below. Absent when the connector has no in-forum endpoint.
                    SearchAction(state, onOpenSearch)
                    BoardMoreAction(state = state, channel = channel, onEvent = onEvent)
                    // 44dp accent CTA: the primary action of this band. The 56dp toolbar
                    // row leaves it 6dp of breathing room on each side.
                    LocalChannelComposeAffordance.current?.let { affordance ->
                        ThreadButton(
                            text = "发帖",
                            onClick = affordance.onClick,
                            modifier = Modifier.testTag(ThreadChannelsTestTags.ComposeAction),
                            variant = ThreadButtonVariant.Primary,
                            size = ThreadButtonSize.Large,
                        )
                    }
                }
                Column(
                    modifier = Modifier.padding(
                        start = spacing.s16,
                        end = spacing.s16,
                        bottom = spacing.s12,
                    ),
                ) {
                    val topics = channel.topicCount ?: state.totalItems
                    val meta = listOfNotNull(
                        topics?.let { "$it 主题" },
                        channel.postCount?.let { "$it 回复" },
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        BasicText(
                            text = meta,
                            style = typography.meta.copy(
                                color = colors.inkSecondary,
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (channel.description.isNotBlank()) {
                        BasicText(
                            text = channel.description,
                            style = typography.body.copy(color = colors.inkSecondary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = spacing.s2),
                        )
                    }
                }
            }
            // Real banner from the catalog; a blank URL keeps the flat `accentSoft` band.
            if (!channel.bannerUrl.isNullOrBlank()) {
                ThreadRemoteImage(
                    url = channel.bannerUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(ThreadLayout.channelBannerWidth)
                        .testTag(ThreadChannelsTestTags.ChannelBanner),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        if (source?.supportsChannelSort == true) {
            SortRow(
                sort = state.forums.sort,
                classifies = state.forums.classifies,
                classifyId = state.forums.classifyId,
                onSelectSort = { sort -> onEvent(ChannelForumEvent.SetSort(sort)) },
                onSelectClassify = { id -> onEvent(ChannelForumEvent.SetClassify(id)) },
            )
        }
        if (source?.supportsChannelSign == true) {
            SignRow(state = state, onEvent = onEvent)
        }
    }
}

/**
 * 签到 / 一键签到 / 每日自动签到.
 *
 * The chip's label is the server's own sign state (`signedIn`, streak) reported by the
 * forum page; a source that reported nothing keeps the neutral 「签到」 instead of
 * pretending the reader has not signed. The auto-sign toggle writes the same setting the
 * background worker reads, so turning it off really stops tomorrow's request.
 */
@Composable
private fun SignRow(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val signed = state.forums.signedIn == true
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s16, vertical = spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
        ThreadChip(
            label = when {
                state.forums.signPhase == ai.saniou.thread.feature.channels.ChannelSignPhase.Signing -> "签到中…"
                signed -> state.forums.signStreakDays?.let { "已签 $it 天" } ?: "已签到"
                else -> "签到"
            },
            selected = signed,
            onClick = { onEvent(ChannelForumEvent.SignChannel) },
            enabled = !signed &&
                state.forums.signPhase != ai.saniou.thread.feature.channels.ChannelSignPhase.Signing,
        )
        ThreadChip(
            label = "一键签到",
            variant = ThreadChipVariant.Filter,
            selected = false,
            onClick = { onEvent(ChannelForumEvent.OpenBatchSign) },
        )
        ThreadChip(
            label = if (state.forums.autoSignEnabled) "自动签到 · 开" else "自动签到",
            selected = state.forums.autoSignEnabled,
            onClick = { onEvent(ChannelForumEvent.ToggleAutoSign) },
        )
    }
}

/**
 * 板块详情 / 版规 / 吧务名单, each gated on the connector the catalog really registered.
 *
 * The actions are grouped in one overflow instead of five header buttons: the header has
 * one primary action (发帖), and a board without a rules or roster payload must show no
 * entry at all instead of a disabled one.
 */
@Composable
private fun BoardMoreAction(
    state: ChannelState,
    channel: ai.saniou.thread.feature.channels.ChannelItem,
    onEvent: (ChannelEvent) -> Unit,
) {
    val source = state.selectedSource ?: return
    var expanded by remember(channel.id) { mutableStateOf(false) }
    val colors = ThreadTheme.colors
    val items = buildList {
        if (source.supportsForumDetail) {
            add(
                ThreadPopoverEntry.Item(
                    label = "板块详情",
                    onClick = {
                        expanded = false
                        onEvent(ChannelEvent.OpenChannelDetail(channel.id))
                    },
                ),
            )
        }
        if (source.supportsForumRules) {
            add(
                ThreadPopoverEntry.Item(
                    label = "吧规",
                    onClick = {
                        expanded = false
                        onEvent(ChannelForumEvent.OpenRules)
                    },
                ),
            )
        }
        if (source.supportsChannelRoster) {
            add(
                ThreadPopoverEntry.Item(
                    label = "吧务名单",
                    onClick = {
                        expanded = false
                        onEvent(ChannelForumEvent.OpenRoster)
                    },
                ),
            )
        }
    }
    if (items.isEmpty()) return
    ThreadPopoverMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        items = items,
        anchor = {
            ThreadIconButton(
                contentDescription = "板块信息",
                onClick = { expanded = true },
                modifier = Modifier.testTag(ThreadChannelsTestTags.ChannelMore),
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Small,
            ) {
                BasicText(
                    text = "⋯",
                    style = typographyForMore(),
                )
            }
        },
    )
}

@Composable
private fun typographyForMore() = ThreadTheme.typography.title.copy(color = ThreadTheme.colors.inkMuted)

@Composable
private fun SearchAction(state: ChannelState, onOpenSearch: (() -> Unit)?) {
    if (onOpenSearch == null || !state.supportsSearch || state.selectedChannel == null) return
    val colors = ThreadTheme.colors
    ThreadIconButton(
        contentDescription = "吧内搜索",
        onClick = onOpenSearch,
        modifier = Modifier.testTag(ThreadChannelsTestTags.ChannelSearch),
        variant = ThreadIconButtonVariant.Plain,
        size = ThreadIconButtonSize.Small,
    ) {
        ThreadIcon(name = ThreadIconName.Search, tint = colors.inkMuted)
    }
}

@Composable
private fun DirectoryAction(onOpenDirectory: (() -> Unit)?) {
    if (onOpenDirectory == null) return
    ThreadIconButton(
        contentDescription = "版块目录",
        onClick = onOpenDirectory,
        modifier = Modifier.testTag(ThreadChannelsTestTags.ReaderDirectory),
        variant = ThreadIconButtonVariant.Plain,
        size = ThreadIconButtonSize.Small,
    ) {
        ThreadIcon(name = ThreadIconName.Channels)
    }
}

@Composable
private fun RefreshTopicsAction(onEvent: (ChannelEvent) -> Unit) {
    val colors = ThreadTheme.colors
    ThreadIconButton(
        contentDescription = "刷新主题列表",
        onClick = { onEvent(ChannelEvent.RefreshTopics) },
        variant = ThreadIconButtonVariant.Plain,
        size = ThreadIconButtonSize.Small,
    ) {
        ThreadIcon(name = ThreadIconName.Refresh)
    }
}

/**
 * The board's channel tab row: the source's own orderings as underline tabs, plus the
 * classify buckets the source's first page actually reported (精华/分类). A source that
 * declares no ordering and reports no classify renders nothing — the row is not decoration.
 */
@Composable
private fun SortRow(
    sort: ChannelTopicSort,
    classifies: List<ChannelClassify>,
    classifyId: String?,
    onSelectSort: (ChannelTopicSort) -> Unit,
    onSelectClassify: (String?) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(modifier = Modifier.fillMaxWidth()) {
        ThreadTabs(
            items = ChannelTopicSort.entries.map { option ->
                ThreadTabItem(id = option.name, label = option.label)
            },
            selectedId = sort.name,
            onSelect = { id ->
                ChannelTopicSort.entries.firstOrNull { it.name == id }?.let(onSelectSort)
            },
            modifier = Modifier.padding(horizontal = spacing.s16),
            stretch = false,
        )
        if (classifies.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s16, vertical = spacing.s8),
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadChip(
                    label = "全部",
                    variant = ThreadChipVariant.Filter,
                    selected = classifyId == null,
                    onClick = { onSelectClassify(null) },
                )
                classifies.forEach { classify ->
                    ThreadChip(
                        label = classify.name,
                        variant = ThreadChipVariant.Filter,
                        selected = classify.id == classifyId,
                        onClick = { onSelectClassify(classify.id) },
                    )
                }
            }
        } else {
            BasicText(
                text = "",
                style = typography.label.copy(color = colors.inkMuted),
                modifier = Modifier.padding(top = spacing.s2),
            )
        }
    }
}
