package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.theme.ThreadSourceV2

/**
 * Canonical public URL of one board, or `null` when the source does not address it.
 *
 * The two forum families address a board differently, so the rule is chosen by the
 * source's *family* ([ThreadSourceV2]) and never by the shape of the id:
 *
 * - **Tieba** — the web forum is keyed by the forum name (`kw`), which the catalog carries
 *   as `Channel.name` (`TiebaMapper.kt:60` maps `forum_name`). The public host is the same
 *   one the source already hardcodes for topics (`TiebaSource.topicUrl`), so this is not a
 *   guess: `https://tieba.baidu.com/f?kw={name}`.
 * - **Discourse** — the catalog carries the category slug (`DiscourseCategory.toDomainTree`
 *   keeps `slug`, `ChannelMapper.kt`) and the instance declares its public web root in
 *   `Source.publicBaseUrl` (`DiscourseSource.kt` returns the configured base URL), so the
 *   board lives at `{baseUrl}/c/{slug}/{id}`.
 * - Everything else (NMB, feed sources, a source that declares no public root) answers
 *   `null`: the page hides the share entry instead of inventing a link, and the reducer
 *   refuses to emit a share effect for it.
 *
 * Sub-categories: Discourse also accepts `/c/{parent}/{slug}/{id}`, but the parent slug is
 * not part of the catalog payload this page holds, so the documented two-segment form is
 * used; Discourse resolves it by slug+id.
 */
internal fun channelShareUrlV2(
    family: ThreadSourceV2?,
    channelId: String,
    channelName: String,
    slug: String?,
    publicBaseUrl: String,
): String? = when (family) {
    ThreadSourceV2.Tieba -> {
        val kw = channelName.trim()
        if (kw.isEmpty()) {
            null
        } else {
            "https://tieba.baidu.com/f?kw=${kw.percentEncodeQueryValueV2()}"
        }
    }

    ThreadSourceV2.Discourse -> {
        val base = publicBaseUrl.trim().trimEnd('/')
        val categorySlug = slug?.trim().orEmpty()
        val id = channelId.trim()
        if (base.isEmpty() || categorySlug.isEmpty() || id.isEmpty()) {
            null
        } else {
            "$base/c/$categorySlug/$id"
        }
    }

    ThreadSourceV2.Nmbxd,
    ThreadSourceV2.Feed,
    ThreadSourceV2.Social,
    null,
    -> null
}

/** RFC 3986 unreserved characters stay literal; every other UTF-8 byte is `%XX`. */
private fun String.percentEncodeQueryValueV2(): String {
    val hex = "0123456789ABCDEF"
    return buildString {
        for (byte in this@percentEncodeQueryValueV2.encodeToByteArray()) {
            val value = byte.toInt() and 0xFF
            val char = value.toChar()
            val unreserved = char in 'A'..'Z' || char in 'a'..'z' || char in '0'..'9' ||
                char == '-' || char == '_' || char == '.' || char == '~'
            if (unreserved) {
                append(char)
            } else {
                append('%')
                append(hex[value shr 4])
                append(hex[value and 0x0F])
            }
        }
    }
}
