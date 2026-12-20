package ai.saniou.thread.ui.pages.inbox

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadRowVariant
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxKind
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

/**
 * The title marker Tieba's agree feed writes (`TiebaInboxSync`, `kindLabel = "赞了"`).
 *
 * The 点赞 tab no longer needs it: likes are a real [InboxKind.LIKE] now. It stays as a
 * read-only compatibility marker for rows stored before that kind existed — those rows
 * kept [InboxKind.SYSTEM], and their sentence must still say "赞了你的帖子" instead of
 * the raw title. No new row depends on it.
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
 * Splits the loaded inbox window into calendar-day runs.
 *
 * Display-only reorder first: the repository pages in
 * `priority DESC, occurredAt DESC, id ASC` (that triple is also the keyset token), so a
 * high-priority older row can sit between two rows of the same day and split 今天 into
 * two headers. The page therefore sorts the window it loaded by `occurredAt DESC`
 * (`id ASC` tie-break) and groups the result by calendar day; the stored order, the
 * queries and the page tokens are untouched, so priority still decides which rows arrive
 * first. A header is emitted once per contiguous day run, which — after this sort — is
 * exactly one header per calendar day.
 */
internal fun inboxSections(
    events: List<InboxEvent>,
    nowMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): List<InboxSection> {
    val ordered = events.sortedWith(
        compareByDescending<InboxEvent> { it.occurredAt }.thenBy { it.id },
    )
    val sections = mutableListOf<InboxSection>()
    var bucket: InboxDayBucket? = null
    val current = mutableListOf<InboxEvent>()
    ordered.forEach { event ->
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

/**
 * Local wall clock for one row: `今天 14:20` / `昨天 09:10` / `12月3日 14:20`.
 *
 * The day word comes from [inboxDayBucket], i.e. the same time zone and the same
 * "today" the header above the row uses, so a row can never say 今天 under a 昨天
 * header. This is an absolute label: "3 分钟前" is a duration, not a time.
 */
internal fun inboxClockLabel(
    nowEpochMs: Long,
    thenEpochMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String {
    val then = Instant.fromEpochMilliseconds(thenEpochMs).toLocalDateTime(timeZone)
    val day = when (inboxDayBucket(nowEpochMs, thenEpochMs, timeZone)) {
        InboxDayBucket.Today -> "今天"
        InboxDayBucket.Yesterday -> "昨天"
        InboxDayBucket.Earlier -> "${then.month.number}月${then.day}日"
    }
    val hour = then.hour.toString().padStart(2, '0')
    val minute = then.minute.toString().padStart(2, '0')
    return "$day $hour:$minute"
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
 * One inbox row: 40dp avatar, the sentence the event means, the row's local day+time
 * under that sentence, and the unread dot.
 *
 * The time moved out of the trailing column on purpose: a relative "N 分钟前" cannot be
 * grouped into 今天/昨天 headers, and the same row is read under four different boards.
 * The trailing slot now only carries the 已静音 badge, which is also the control that
 * clears the mute.
 *
 * The sentence is built from [InboxEvent.kind] and [InboxEvent.actorName]; a kind the
 * model cannot phrase falls back to the stored [InboxEvent.title]. The raw `sourceId` is
 * never printed.
 */
@Composable
internal fun InboxRow(
    event: InboxEvent,
    nowMs: Long,
    onClick: () -> Unit,
    onUnmuteClick: (() -> Unit)? = null,
    selected: Boolean = false,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val unread = event.readAt == null
    val sentence = inboxSentence(event)
    val summary = event.summary.takeIf { it.isNotBlank() && it != sentence }
    val clock = inboxClockLabel(nowMs, event.occurredAt.toEpochMilliseconds())
    // ThreadRow renders one subline: the row's own clock first, then the stored summary.
    val subline = listOfNotNull(clock, summary).joinToString(" · ")
    val avatarName = event.actorName?.takeIf { it.isNotBlank() } ?: event.title

    ThreadRow(
        title = sentence,
        variant = ThreadRowVariant.Notification,
        description = subline,
        unread = unread,
        // The wide layout's detail column is fed by this row; the selection plate is
        // the only affordance that says which event the third column is showing.
        selected = selected,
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
            if (event.muted) {
                InboxMutedBadge(onClick = onUnmuteClick)
            }
        },
        onClick = onClick,
    )
}

/**
 * The 已静音 label. Tapping it asks the page to clear the mute of this row's source
 * (`InboxRepository.setSourceMuted`), so the label is both the state and the way out of
 * it. Without a callback it still renders, but is not clickable.
 */
@Composable
private fun InboxMutedBadge(onClick: (() -> Unit)?) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Box(
        modifier = Modifier
            // The badge's hit area is a full 44dp target; the glyph stays a 6dp label.
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = "已静音",
            style = typography.label.copy(
                color = if (onClick != null) colors.inkSecondary else colors.inkMuted,
            ),
            maxLines = 1,
        )
    }
}

/**
 * What the event means, in one sentence.
 *
 * A reply/mention/like row names the real actor when the writer stored one; otherwise
 * the stored title is shown as-is. No branch invents an actor.
 */
internal fun inboxSentence(event: InboxEvent): String {
    val actor = event.actorName?.trim()?.takeIf { it.isNotEmpty() }
    return when (event.kind) {
        InboxKind.REPLY -> actor?.let { "$it 回复了你的帖子" } ?: event.title
        InboxKind.MENTION -> actor?.let { "$it 在帖子中提到了你" } ?: event.title
        InboxKind.LIKE -> actor?.let { "$it 赞了你的帖子" } ?: event.title
        InboxKind.REACTION -> actor?.let { "$it 用表情回应了你的帖子" } ?: event.title
        InboxKind.BOOST -> actor?.let { "$it Boost 了你的帖子" } ?: event.title
        InboxKind.CHAT -> actor?.let { "$it 发来聊天消息" } ?: event.title
        InboxKind.SYSTEM -> when {
            // Rows synced before InboxKind.LIKE existed kept SYSTEM; their title is the
            // only evidence left, so it is read as a like instead of printed raw.
            INBOX_LIKE_MARKER in event.title ->
                actor?.let { "$it 赞了你的帖子" } ?: event.title

            else -> event.title
        }

        InboxKind.ANNOUNCEMENT,
        InboxKind.BOOKMARK_REMINDER,
        InboxKind.SUBSCRIPTION_UPDATE,
        InboxKind.READER_UPDATE,
        -> event.title
    }
}
