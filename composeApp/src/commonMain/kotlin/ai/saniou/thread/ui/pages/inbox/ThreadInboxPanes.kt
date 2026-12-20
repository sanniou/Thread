package ai.saniou.thread.ui.pages.inbox

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxKind
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Test tags of the three-pane inbox: rail, list and detail pane. */
object ThreadInboxTestTags {
    const val Rail = "thread-inbox-rail"
    const val List = "thread-inbox-list"
    const val Detail = "thread-inbox-detail"
    const val DetailOpen = "thread-inbox-detail-open"

    fun railRow(id: String): String = "thread-inbox-rail-$id"
}

/**
 * The inbox kind rail, each row a real repository filter.
 *
 * 回复 / 点赞 / 提及 are [InboxKind] reads. 系统 asks for the two kinds the UI groups as
 * system ([InboxKind.SYSTEM] + [InboxKind.ANNOUNCEMENT]) through
 * [InboxFilter.systemOnly], which the inbox SQL applies. 私信 is deliberately absent:
 * no inbox writer produces a direct-message kind (chat is its own surface with its own
 * connectors), so a 私信 row would be a dead filter over zero rows.
 *
 * No counts are painted: the repository reports totals for 全部 / 提及 / 系统 only, and a
 * number on three of five rows would read as "0" on the other two.
 */
internal enum class InboxTab(
    val id: String,
    val label: String,
    val icon: ThreadIconName,
    val filter: InboxFilter,
) {
    All("all", "全部", ThreadIconName.Inbox, InboxFilter(includeMuted = true)),
    Replies("replies", "回复", ThreadIconName.Reply, InboxFilter(kind = InboxKind.REPLY, includeMuted = true)),
    Likes("likes", "点赞", ThreadIconName.ThumbUp, InboxFilter(kind = InboxKind.LIKE, includeMuted = true)),
    Mentions("mentions", "提及", ThreadIconName.Mention, InboxFilter(kind = InboxKind.MENTION, includeMuted = true)),
    System("system", "系统", ThreadIconName.Settings, InboxFilter(systemOnly = true, includeMuted = true)),
}

/** The kind rail; the selected row is a real filter, not a client-side row mask. */
@Composable
internal fun InboxKindRail(
    selected: InboxTab,
    onSelect: (InboxTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = modifier
            .testTag(ThreadInboxTestTags.Rail)
            .width(200.dp)
            .fillMaxHeight()
            .padding(spacing.s12),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BasicText(
            "消息",
            style = typography.title.copy(color = colors.ink),
            modifier = Modifier.padding(horizontal = spacing.s12, vertical = spacing.s12),
        )
        InboxTab.entries.forEach { tab ->
            val isSelected = tab == selected
            val interaction = remember { MutableInteractionSource() }
            val hovered = interaction.threadHovered()
            val background by animateColorAsState(
                targetValue = when {
                    isSelected -> colors.accentSoft
                    hovered -> colors.surfaceSunken
                    else -> Color.Transparent
                },
                animationSpec = ThreadTheme.motion.tweenSpec(
                    ThreadTheme.motion.feedbackMs,
                    ThreadTheme.motion.easeOut,
                ),
                label = "inbox-rail-background",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 44dp touch target: the 8dp vertical padding alone gave a 36dp row.
                    .heightIn(min = ThreadLayout.minTouchTarget)
                    .clip(RoundedCornerShape(ThreadTheme.radius.md))
                    .background(background)
                    .testTag(ThreadInboxTestTags.railRow(tab.id))
                    .hoverable(interactionSource = interaction)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(tab) },
                    )
                    .semantics { this.selected = isSelected }
                    .padding(horizontal = spacing.s12, vertical = spacing.s8),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s12),
            ) {
                ThreadIcon(
                    name = tab.icon,
                    size = 18.dp,
                    tint = if (isSelected) colors.accent else colors.inkSecondary,
                )
                BasicText(
                    tab.label,
                    style = typography.body.copy(
                        color = if (isSelected) colors.accent else colors.ink,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                )
            }
        }
    }
}

/**
 * What the detail pane may honestly print about one event.
 *
 * The stored model has no body column (`InboxEventEntity` carries title + summary), so
 * [body] is the stored summary when it says something the row sentence does not, and null
 * otherwise. A null body is never filled with prose: the pane prints an explicit "no body
 * stored" line and the action keeps the board's 打开原帖, because it opens the same source
 * either way — the missing body is the sentence's job, not a longer button label's.
 */
internal data class InboxDetailModel(
    val sentence: String,
    val title: String?,
    val body: String?,
    val actorName: String?,
    val timeLabel: String,
    val sourceName: String?,
    val canOpen: Boolean,
) {
    val hasBody: Boolean get() = !body.isNullOrBlank()

    /**
     * The pane's one action. It always leaves for the original post, so the board's short
     * 打开原帖 is the whole truth; a longer 打开原帖查看 implied a different action it never had.
     */
    val actionLabel: String get() = "打开原帖"
}

internal fun inboxDetailModel(
    event: InboxEvent,
    nowMs: Long,
    sourceName: String?,
): InboxDetailModel {
    val sentence = inboxSentence(event)
    val summary = event.summary.trim()
    return InboxDetailModel(
        sentence = sentence,
        title = event.title.takeIf { it.isNotBlank() && it != sentence },
        body = summary.takeIf { it.isNotEmpty() && it != sentence },
        actorName = event.actorName?.trim()?.takeIf { it.isNotEmpty() },
        timeLabel = inboxClockLabel(nowMs, event.occurredAt.toEpochMilliseconds()),
        sourceName = sourceName?.takeIf { it.isNotBlank() },
        canOpen = inboxCanOpen(event),
    )
}

/** True only for reference kinds the host can really route (see `inboxPendingTarget`). */
internal fun inboxCanOpen(event: InboxEvent): Boolean = when (event.reference?.kind) {
    ContentReferenceKind.TOPIC,
    ContentReferenceKind.COMMENT,
    ContentReferenceKind.ARTICLE,
    -> true

    else -> false
}

/**
 * The third column: the selected event's real fields plus the one action it supports.
 *
 * Every line comes from the event or from the host's source label; nothing is synthesized.
 * A null selection is the pane's own empty state, not a placeholder row.
 */
@Composable
internal fun InboxDetailPane(
    event: InboxEvent?,
    nowMs: Long,
    sourceName: String?,
    onOpen: (() -> Unit)?,
    onUnmuteClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = modifier
            .testTag(ThreadInboxTestTags.Detail)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.s20, vertical = spacing.s16),
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        if (event == null) {
            BasicText(
                text = "选择一条消息",
                style = typography.bodyStrong.copy(color = colors.ink),
            )
            BasicText(
                text = "左侧列表里的消息会在这里展开；没有存正文的消息只提供打开原帖。",
                style = typography.meta.copy(color = colors.inkSecondary),
            )
            return@Column
        }
        val detail = inboxDetailModel(event, nowMs, sourceName)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            ThreadAvatar(name = detail.actorName ?: detail.sentence, size = ThreadLayout.avatarMedium)
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = detail.sentence,
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = detail.timeLabel,
                    style = typography.label.copy(color = colors.inkMuted),
                )
            }
        }
        detail.actorName?.let { actor ->
            DetailMetaLine(label = "作者", value = actor)
        }
        detail.sourceName?.let { source ->
            DetailMetaLine(label = "来源", value = source)
        }
        detail.title?.let { title ->
            DetailMetaLine(label = "标题", value = title)
        }
        if (detail.hasBody) {
            // A body keeps the reader's measure instead of stretching across the pane.
            ThreadSurface(
                modifier = Modifier.widthIn(max = 640.dp),
                level = ThreadSurfaceLevel.Sunken,
                contentPadding = spacing.s12,
            ) {
                BasicText(
                    text = detail.body.orEmpty(),
                    style = typography.body.copy(color = colors.ink),
                )
            }
        } else {
            BasicText(
                text = "这条消息没有存正文，打开原帖查看完整内容。",
                style = typography.meta.copy(color = colors.inkSecondary),
            )
        }
        if (event.muted) {
            ThreadButton(
                text = "已静音 · 取消静音",
                onClick = { onUnmuteClick?.invoke() },
                enabled = onUnmuteClick != null,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }
        if (detail.canOpen && onOpen != null) {
            ThreadButton(
                text = detail.actionLabel,
                onClick = onOpen,
                modifier = Modifier.testTag(ThreadInboxTestTags.DetailOpen),
                variant = ThreadButtonVariant.Primary,
                size = ThreadButtonSize.Small,
            )
        } else {
            // Two different reasons, two different sentences: the event may carry no
            // routable reference at all, or this host may simply not have wired the route.
            BasicText(
                text = if (detail.canOpen) {
                    "当前宿主没有配置打开原帖的路由。"
                } else {
                    "这条消息没有可打开的原帖。"
                },
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}

@Composable
private fun DetailMetaLine(label: String, value: String) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        verticalAlignment = Alignment.Top,
    ) {
        BasicText(
            text = label,
            style = typography.label.copy(color = colors.inkMuted),
            modifier = Modifier.width(40.dp),
        )
        BasicText(
            text = value,
            style = typography.meta.copy(color = colors.inkSecondary),
            modifier = Modifier.weight(1f),
        )
    }
}
