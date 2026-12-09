package ai.saniou.thread.feature.format

import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

/**
 * Absolute local date-time label for detail surfaces: `2026-12-04 08:56`.
 *
 * List rows keep the relative label; a detail sheet has space for the real
 * timestamp, and "3 小时前" is not a timestamp. The time zone is a parameter so
 * tests and previews are deterministic.
 */
fun absoluteDateTimeLabel(
    epochMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String {
    val local = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(timeZone)
    val month = local.month.number.toString().padStart(2, '0')
    val day = local.day.toString().padStart(2, '0')
    val hour = local.hour.toString().padStart(2, '0')
    val minute = local.minute.toString().padStart(2, '0')
    return "${local.year}-$month-$day $hour:$minute"
}
