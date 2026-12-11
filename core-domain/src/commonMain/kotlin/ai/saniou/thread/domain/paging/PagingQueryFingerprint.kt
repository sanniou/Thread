package ai.saniou.thread.domain.paging

import ai.saniou.thread.domain.paging.PageRequest

/**
 * 构造稳定的查询指纹（query fingerprint）。
 *
 * 分页令牌绑定查询：任何影响分页内容或顺序的输入（filter / sort / keyword / po /
 * reverse / tags / category / period ...）都必须进入指纹。查询变化后旧令牌即过期，
 * 由令牌编解码层以 `StalePageToken` 拒绝，surface 重新从首页开始。
 *
 * 规则（确定性，与调用顺序无关）：
 * - 组件按键名字母序排序；
 * - `null`、空白字符串被省略；
 * - [Boolean] 编码为 `1` / `0`（与令牌示例 `po:0;rev:0` 一致）；
 * - [Iterable] 逐项编码后以 `,` 连接，保留调用方给定的顺序（tags 的顺序可能有序语义）；
 * - `%`、`&`、`=`、`,`、空格按百分号转义，避免组件之间产生歧义；
 * - 没有任何组件时返回 `all`（`PageRequest` 要求指纹非空）。
 */
fun pagingQueryFingerprint(vararg components: Pair<String, Any?>): String {
    val encoded = components.mapNotNull { (key, value) ->
        encodeValue(value)?.let { escape(key) to it }
    }
    if (encoded.isEmpty()) return "all"
    return encoded
        .sortedBy { it.first }
        .joinToString(separator = "&") { (key, value) -> "$key=$value" }
}

/**
 * 把调用方的指纹限定到一个 surface 实例上（channel / thread / 搜索词 / po / reverse ...）。
 *
 * 只靠调用方指纹无法区分同一 surface 的两个实例：`channel A` 的令牌会被 `channel B`
 * 接受并当成自己的页码。适配器因此必须把实例输入也折进指纹，让跨实例的令牌成为
 * `StalePageToken`。
 *
 * 约定的实例键（适配器与测试共用，属于令牌契约的一部分）：
 * `channel`、`thread`、`po`、`reverse`、`keyword`、`type`、`filter`。
 */
fun pagingQueryFingerprint(request: PageRequest, vararg scope: Pair<String, Any?>): String =
    pagingQueryFingerprint(*scope, "request" to request.queryFingerprint)

private fun encodeValue(value: Any?): String? = when (value) {
    null -> null
    is Boolean -> if (value) "1" else "0"
    is Iterable<*> -> value
        .mapNotNull(::encodeValue)
        .takeIf { it.isNotEmpty() }
        ?.joinToString(separator = ",") { escape(it) }
    is String -> value.takeIf { it.isNotBlank() }?.let(::escape)
    else -> escape(value.toString())
}

private fun escape(raw: String): String = buildString {
    for (char in raw) {
        when (char) {
            '%', '&', '=', ',', ' ' -> {
                append('%')
                append(char.code.toString(16).uppercase().padStart(2, '0'))
            }

            else -> append(char)
        }
    }
}
