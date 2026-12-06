package ai.saniou.thread.data.source.discourse.remote.dto

import kotlin.time.Instant

/**
 * Discourse 的时间戳是 UTC ISO-8601，但不带时区后缀；`Instant.parse` 要求 `Z`。
 *
 * 返回 `null` 表示负载缺字段或格式不认识——调用方必须如实显示"未知"，
 * 不能拿当前时间顶替。
 */
internal fun String?.parseDiscourseInstant(): Instant? {
    val raw = this?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching {
        Instant.parse(if (raw.endsWith("Z") || raw.contains('+')) raw else "${raw}Z")
    }.getOrNull()
}
