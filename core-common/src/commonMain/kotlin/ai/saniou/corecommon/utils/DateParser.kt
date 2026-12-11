package ai.saniou.corecommon.utils

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

object DateParser {
    /**
     * 从 NMB 的 now 字段解析日期。
     * 常见格式：
     * - 2023-12-24(日)00:15:22
     * - 2023-12-24 00:15:22
     *
     * 目前简单取前 10 位作为日期字符串进行解析。
     */
    fun parseDateFromNowString(now: String): LocalDate? {
        if (now.length < 10) return null
        return try {
            val datePart = now.take(10)
            LocalDate.parse(datePart)
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * Parse an NMB timestamp without ever throwing.
 *
 * Real `now` values are `2022-06-18(六)05:10:29` (lightdao `time_parse.dart`), but the
 * reference HTML also carries plain text, and cached/legacy rows can carry ISO or a
 * relative label. A row with an unreadable timestamp must still render its body, so this
 * returns `null` instead of failing the whole page or reference.
 */
@OptIn(ExperimentalTime::class)
fun String.toTimeOrNull(): Instant? {
    var input = trim()
    if (input.isBlank()) return null

    // 1. ISO-8601 instant (the API's own JSON fields).
    try {
        return Instant.parse(input)
    } catch (_: Exception) {
        // continue
    }

    // 2. HTML text: strip tags/entities and collapse whitespace.
    input = input
        .replace(Regex("<[^>]*>"), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace(Regex("\\s+"), " ")
        .trim()
    if (input.isBlank()) return null

    // 3. `yyyy-MM-dd(周)HH:mm:ss`: the weekday is a display suffix, not part of the value.
    //    Replacing it with a space is what lightdao does; removing it entirely produces
    //    `2022-06-1805:10:29`, which is not a valid timestamp.
    input = input.replace(Regex("\\([^)]*\\)"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    // 4. Relative labels used by forum clients.
    relativeTime(input)?.let { return it }

    // 5. Date only.
    if (Regex("""\d{4}-\d{1,2}-\d{1,2}""").matches(input)) {
        return runCatching {
            LocalDate.parse(input).atStartOfDayIn(TimeZone.currentSystemDefault())
        }.getOrNull()
    }

    // 6. Local date-time, with the seconds optional.
    val normalized = input.replace(' ', 'T')
    val withSeconds = if (Regex("""\d{4}-\d{1,2}-\d{1,2}T\d{1,2}:\d{2}$""").matches(normalized)) {
        "$normalized:00"
    } else {
        normalized
    }
    return runCatching {
        LocalDateTime.parse(withSeconds).toInstant(TimeZone.currentSystemDefault())
    }.getOrNull()
}

@OptIn(ExperimentalTime::class)
private fun relativeTime(input: String): Instant? {
    val now = Clock.System.now()
    val zone = TimeZone.currentSystemDefault()
    Regex("""^(\d+)\s*(秒|分钟|小时|天)前$""").find(input)?.let { match ->
        val amount = match.groupValues[1].toLongOrNull() ?: return@let
        return when (match.groupValues[2]) {
            "秒" -> now - amount.seconds
            "分钟" -> now - amount.minutes
            "小时" -> now - amount.hours
            else -> now - amount.days
        }
    }
    if (input == "刚刚") return now
    val dayOffset = when {
        input.startsWith("今天") -> 0
        input.startsWith("昨天") -> -1
        input.startsWith("前天") -> -2
        else -> null
    }
    if (dayOffset != null) {
        val time = input.substringAfter(' ', "").trim()
        val parsed = runCatching {
            if (Regex("""\d{1,2}:\d{2}""").matches(time)) {
                LocalTime.parse(if (time.length == 4) "0$time:00" else "$time:00")
            } else {
                LocalTime.parse(time)
            }
        }.getOrNull() ?: return null
        val date = now.toLocalDateTime(zone).date.plusDays(dayOffset)
        return LocalDateTime(date, parsed).toInstant(zone)
    }
    return null
}

private fun LocalDate.plusDays(days: Int): LocalDate = LocalDate.fromEpochDays(toEpochDays() + days)

fun String.toTime(): Instant =
    toTimeOrNull() ?: throw IllegalArgumentException("Failed to parse time string: $this")
