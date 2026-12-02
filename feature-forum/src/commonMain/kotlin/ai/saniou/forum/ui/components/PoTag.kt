package ai.saniou.forum.ui.components

import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * OP marker; keeps the holiday glyph but renders through [ThreadTag].
 *
 * [now] is the injection seam for the clock: production call sites take the system default and
 * tests pass a fixed instant. The glyph itself comes from the pure [holidayEmojiFor] mapping.
 */
@OptIn(ExperimentalTime::class)
@Composable
fun PoTag(
    isPo: Boolean,
    now: Instant = Clock.System.now(),
) {
    if (!isPo) return
    val holidayEmoji = remember(now) { holidayEmojiFor(now) }
    ThreadTag(
        text = holidayEmoji ?: "PO",
        tone = ThreadTone.Brand,
    )
}

/**
 * Maps [now], read in [timeZone], to the holiday glyph shown instead of "PO"; null on ordinary
 * days. Pure so the calendar rule is testable without a clock.
 */
@OptIn(ExperimentalTime::class)
internal fun holidayEmojiFor(
    now: Instant,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String? {
    val local = now.toLocalDateTime(timeZone)
    return when {
        local.month.number == 12 && local.day == 25 -> "🎄"
        local.month.number == 1 && local.day == 1 -> "🎉"
        local.month.number == 10 && local.day == 1 -> "🇨🇳"
        else -> null
    }
}
