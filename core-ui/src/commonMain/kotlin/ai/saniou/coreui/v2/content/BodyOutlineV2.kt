package ai.saniou.coreui.v2.content

/**
 * Heading outline of one body, shared by the reading page's TOC panel and the composer
 * preview's outline (both need the same answer to "what is in this post").
 *
 * DiscoTOC semantics are mirrored rather than guessed (CFluxDo
 * `lib/pages/topic_detail_page/controllers/topic_toc_controller.dart:22-45`):
 *
 * - only the **first post** is scanned; the page decides that, this object just parses one body;
 * - a body that carries the theme component's `data-theme-toc="true"` marker is a TOC even with
 *   one heading (the author asked for it explicitly);
 * - without the marker, at least [MIN_HEADINGS] headings are required, which is the component's
 *   own `TOC_min_heading` default;
 * - headings inside a collapsed `<details>` spoiler are not part of the visible outline.
 */
object BodyOutlineV2 {

    /** DiscoTOC's "insert TOC" marker in the cooked HTML. */
    const val TOC_MARKER: String = "data-theme-toc=\"true\""

    /** DiscoTOC's `TOC_min_heading` default. */
    const val MIN_HEADINGS: Int = 3

    private val HTML_TAG = Regex("<\\s*/?\\s*[a-zA-Z][a-zA-Z0-9]*[^>]*>")
    private val HEADING = Regex(
        "<h([1-6])\\b[^>]*>(.*?)</h\\1\\s*>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val INNER_TAG = Regex("<[^>]+>")
    private val ENTITY = Regex("&([#a-zA-Z0-9]+);")
    private val WHITESPACE = Regex("[ \\t\\r\\n]+")
    private val MARKDOWN_HEADING = Regex("^(#{1,6})[ \\t]+(.+?)[ \\t]*#*[ \\t]*$")

    /** Headings in document order, level 1..6. */
    fun outline(source: String): List<ThreadOutlineEntryV2> {
        val visible = summaryOnlySourceV2(source.trim())
        if (visible.isBlank()) return emptyList()
        return if (HTML_TAG.containsMatchIn(visible)) {
            HEADING.findAll(visible).mapNotNull { match ->
                val text = match.groupValues[2].toHeadingText()
                if (text.isEmpty()) null else ThreadOutlineEntryV2(
                    level = match.groupValues[1].toIntOrNull() ?: 3,
                    text = text,
                )
            }.toList()
        } else {
            visible.lineSequence().mapNotNull { line ->
                val match = MARKDOWN_HEADING.matchEntire(line) ?: return@mapNotNull null
                val text = match.groupValues[2].trim()
                if (text.isEmpty()) null else ThreadOutlineEntryV2(
                    level = match.groupValues[1].length,
                    text = text,
                )
            }.toList()
        }
    }

    /**
     * Whether [source] is worth a TOC, following DiscoTOC's own two rules.
     *
     * The marker check looks at the raw body because [summaryOnlySourceV2] strips attributes
     * from the wrapper it rewrites; the marker is the author's declaration, not a rendering
     * detail.
     */
    fun hasToc(source: String): Boolean {
        val entries = outline(source)
        if (entries.isEmpty()) return false
        return source.contains(TOC_MARKER, ignoreCase = true) || entries.size >= MIN_HEADINGS
    }

    private fun String.toHeadingText(): String =
        replace(INNER_TAG, " ")
            .decodeBodyEntitiesV2()
            .replace(WHITESPACE, " ")
            .trim()

    private fun String.decodeBodyEntitiesV2(): String {
        if ('&' !in this) return this
        return ENTITY.replace(this) { match ->
            when (val entity = match.groupValues[1]) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos", "#39" -> "'"
                "nbsp", "#160" -> " "
                "mdash", "#8212" -> "—"
                "ndash", "#8211" -> "–"
                "hellip", "#8230" -> "…"
                else -> when {
                    entity.startsWith("#x") || entity.startsWith("#X") ->
                        entity.drop(2).toIntOrNull(16)
                            ?.takeIf { it in 0..0x10FFFF }
                            ?.let { code -> code.toChar().toString() }
                            ?: match.value

                    entity.startsWith("#") ->
                        entity.drop(1).toIntOrNull()
                            ?.takeIf { it in 0..0x10FFFF }
                            ?.let { code -> code.toChar().toString() }
                            ?: match.value

                    else -> match.value
                }
            }
        }
    }
}

/** One heading of a body. */
data class ThreadOutlineEntryV2(
    val level: Int,
    val text: String,
)
