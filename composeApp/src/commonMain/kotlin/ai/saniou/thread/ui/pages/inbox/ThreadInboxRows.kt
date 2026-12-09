package ai.saniou.thread.ui.pages.inbox

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadRowVariant
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * The title marker Tieba writes for its "agree-me" feed (`TiebaInboxSync`).
 *
 * It is the only storage-level evidence of a like notification: `InboxKind` has no
 * `LIKE` member, and the notification sync deliberately leaves Discourse's like
 * types in [InboxKind.SYSTEM]. The 点赞 tab uses this marker as a real SQL title
 * predicate instead of pretending a kind exists.
 */
internal const val INBOX_LIKE_MARKER = "赞了"

/** Calendar bucket computed from the row's real `occurredAt`, never from a list index. */
internal enum class InboxDayBucket(val label: String) {
    Today("今天"),
    Yesterday("昨天"),
    Earlier("更早"),
}

/** One contiguous day run: a real header plus the rows that follow it. */
internal data class InboxSection(
    val bucket: InboxDayBucket,
    val events: List<InboxEvent>,
)

/**
 * Splits an already ordered inbox page into calendar runs.
 *
 * The repository order is `priority DESC, occurredAt DESC, id ASC`, so a
 * high-priority older row can interrupt a day; a header is emitted whenever the
 * bucket changes rather than moving rows into a prettier order.
 */
internal fun inboxSections(
    events: List<InboxEvent>,
    nowMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): List<InboxSection> {
    val sections = mutableListOf<InboxSection>()
    var bucket: InboxDayBucket? = null
    val current = mutableListOf<InboxEvent>()
    events.forEach { event ->
        val eventBucket = inboxDayBucket(nowMs, event.occurredAt.toEpochMilliseconds(), timeZone)
        val currentBucket = bucket
        if (currentBucket != eventBucket) {
            if (currentBucket != null) sections += InboxSection(currentBucket, current.toList())
            current.clear()
            bucket = eventBucket
        }
        current += event
    }
    bucket?.let { sections += InboxSection(it, current.toList()) }
    return sections
}

/**
 * Today / yesterday / earlier in the device time zone.
 *
 * A future timestamp (clock skew) counts as today instead of a fake "更早".
 */
internal fun inboxDayBucket(
    nowEpochMs: Long,
    thenEpochMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): InboxDayBucket {
    val nowDate = Instant.fromEpochMilliseconds(nowEpochMs).toLocalDateTime(timeZone).date
    val thenDate = Instant.fromEpochMilliseconds(thenEpochMs).toLocalDateTime(timeZone).date
    val days = (nowDate.toEpochDays() - thenDate.toEpochDays()).coerceAtLeast(0L)
    return when (days) {
        0L -> InboxDayBucket.Today
        1L -> InboxDayBucket.Yesterday
        else -> InboxDayBucket.Earlier
    }
}

/** One real day label; it sits above the rows it describes, never inside them. */
@Composable
internal fun InboxDayHeader(bucket: InboxDayBucket) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    BasicText(
        text = bucket.label,
        style = typography.label.copy(color = colors.inkMuted),
        maxLines = 1,
        modifier = Modifier.padding(
            start = ThreadTheme.density.rowPaddingHorizontal,
            top = spacing.s16,
            bottom = spacing.s4,
        ),
    )
}

/**
 * One inbox row: 40dp avatar, the sentence the event means, a one-line summary,
 * the relative time, and the unread dot.
 *
 * The sentence is built from [InboxEvent.kind] and [InboxEvent.actorName]; a kind
 * the model cannot phrase falls back to the stored [InboxEvent.title]. The raw
 * `sourceId` is never printed.
 */
@Composable
internal fun InboxRow(
    event: InboxEvent,
    nowMs: Long,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val unread = event.readAt == null
    val sentence = inboxSentence(event)
    val summary = event.summary.takeIf { it.isNotBlank() && it != sentence }
    val time = relativeTimeLabelV2(nowMs, event.occurredAt.toEpochMilliseconds())
    val avatarName = event.actorName?.takeIf { it.isNotBlank() } ?: event.title

    ThreadRow(
        title = sentence,
        variant = ThreadRowVariant.Notification,
        description = summary,
        unread = unread,
        leading = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                Box(modifier = Modifier.size(ThreadLayout.unreadDot)) {
                    if (unread) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(colors.unread),
                        )
                    }
                }
                ThreadAvatar(name = avatarName, size = ThreadLayout.avatarMedium)
            }
        },
        trailing = {
            BasicText(
                text = time,
                style = typography.label.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (event.muted) {
                BasicText(
                    text = "已静音",
                    style = typography.label.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
            }
        },
        onClick = onClick,
    )
}

/**
 * What the event means, in one sentence.
 *
 * A reply/mention/system-like row names the real actor when the writer stored one;
 * otherwise the stored title is shown as-is. No branch invents an actor.
 */
internal fun inboxSentence(event: InboxEvent): String {
    val actor = event.actorName?.trim()?.takeIf { it.isNotEmpty() }
    return when (event.kind) {
        InboxKind.REPLY -> actor?.let { "$it 回复了你的帖子" } ?: event.title
        InboxKind.MENTION -> actor?.let { "$it 在帖子中提到了你" } ?: event.title
        InboxKind.SYSTEM -> when {
            INBOX_LIKE_MARKER in event.title ->
                actor?.let { "$it 赞了你的帖子" } ?: event.title

            else -> event.title
        }

        InboxKind.ANNOUNCEMENT,
        InboxKind.SUBSCRIPTION_UPDATE,
        InboxKind.READER_UPDATE,
        -> event.title
    }
}
