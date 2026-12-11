package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.components.content.BodyMarkup
import ai.saniou.thread.domain.model.SourceCapabilities

/**
 * The title line a list row may draw.
 *
 * A source that writes 无标题 for "the author left the title blank" (NMB) has no title to
 * show. The reference (`lightdao/lib/ui/widget/reply_item.dart:190-204`) renders the body
 * instead of a placeholder, so [text] is a plain one-line body excerpt and [fromBody] tells
 * the row not to repeat it as the excerpt line. A source with genuinely blank titles keeps
 * its existing （无标题） fallback.
 */
internal data class ListHeading(
    val text: String,
    val fromBody: Boolean,
)

internal fun listHeading(
    title: String?,
    body: String?,
    capabilities: SourceCapabilities,
    limit: Int = 80,
): ListHeading? = listHeading(title, body, capabilities.usesPlaceholderSentinels, limit)

internal fun listHeading(
    title: String?,
    body: String?,
    usesPlaceholderSentinels: Boolean,
    limit: Int = 80,
): ListHeading? {
    val normalizedTitle = title.orEmpty().trim()
    if (normalizedTitle.isNotEmpty() &&
        !(usesPlaceholderSentinels && normalizedTitle == "无标题")
    ) {
        return ListHeading(normalizedTitle, fromBody = false)
    }
    if (usesPlaceholderSentinels) {
        val excerpt = body.listExcerpt(limit)
        return excerpt.takeIf { it.isNotBlank() }
            ?.let { ListHeading(it, fromBody = true) }
    }
    return ListHeading("（无标题）", fromBody = false)
}

/** Plain, single-line list copy: markup stripped, whitespace collapsed, ellipsized. */
internal fun String?.listExcerpt(limit: Int = 80): String {
    val text = BodyMarkup.toPlainText(orEmpty())
        .replace(Regex("\\s+"), " ")
        .trim()
    if (text.length <= limit) return text
    return text.take(limit).trimEnd() + "…"
}
