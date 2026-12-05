package ai.saniou.coreui.v2.content

/**
 * One renderable chunk of a body.
 *
 * A body is a list of segments rather than one `AnnotatedString` because a spoiler
 * (`<details><summary>…</summary>…</details>`) must be **collapsed** in the reading surface:
 * its body cannot be part of the same text run, or it would be visible (and selectable)
 * before the reader expands it.
 */
sealed interface BodySegmentV2 {

    /** Ordinary markup: everything outside a spoiler, and the spoiler summary itself. */
    data class Text(val text: String) : BodySegmentV2

    /**
     * A Discourse spoiler: [summary] is always visible, [body] only after the reader
     * expands it. [body] is a segment list so a spoiler inside a spoiler keeps working.
     */
    data class Spoiler(
        val summary: String,
        val body: List<BodySegmentV2>,
    ) : BodySegmentV2

    /**
     * A `<details>` block with no `<summary>`.
     *
     * Discourse always writes a summary, so this is the defensive case: the body is kept but
     * labelled generically rather than silently dropped (which would hide content the server
     * really sent).
     */
    data class UntitledSpoiler(val body: List<BodySegmentV2>) : BodySegmentV2
}

/** Label shown while the spoiler body is hidden. */
const val SPOILER_EXPAND_LABEL: String = "剧透，点击展开"

/** Label shown while the spoiler body is visible. */
const val SPOILER_COLLAPSE_LABEL: String = "收起剧透"

/** Prefix the plain-text projection puts in front of a spoiler summary. */
private const val SPOILER_PLAIN_PREFIX = "[剧透] "

/** Fallback label of a `<details>` block that carries no `<summary>`. */
internal const val SPOILER_FALLBACK_SUMMARY: String = "剧透内容"

private val DETAILS_BLOCK = Regex(
    """<details\b[^>]*>(.*?)</details\s*>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val SUMMARY_BLOCK = Regex(
    """<summary\b[^>]*>(.*?)</summary\s*>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)

/**
 * Rewrites every `<details>` block down to its summary, so a single-text-run render (and the
 * plain-text projection) can never show a hidden spoiler body.
 *
 * The summary text is kept verbatim (minus its own tags) and marked with [SPOILER_PLAIN_PREFIX];
 * a spoiler without a `<summary>` contributes nothing at all.
 */
internal fun summaryOnlySourceV2(source: String): String {
    if (!source.contains("<details", ignoreCase = true)) return source
    return DETAILS_BLOCK.replace(source) { match ->
        val summary = SUMMARY_BLOCK.find(match.groupValues[1])?.groupValues?.get(1)
        val label = summary?.trim()?.takeIf(String::isNotBlank) ?: SPOILER_FALLBACK_SUMMARY
        "\n\n$SPOILER_PLAIN_PREFIX$label\n\n"
    }
}

/**
 * Splits a body into text and spoiler segments.
 *
 * Only `<details>` is special; everything else stays inside [BodySegmentV2.Text] and is
 * parsed by the ordinary [BodyMarkupV2] grammar, so no existing block rendering changes.
 */
internal fun splitBodySegmentsV2(source: String): List<BodySegmentV2> {
    val segments = mutableListOf<BodySegmentV2>()
    var cursor = 0
    DETAILS_BLOCK.findAll(source).forEach { match ->
        val before = source.substring(cursor, match.range.first)
        if (before.isNotBlank()) segments += BodySegmentV2.Text(before)
        val inner = match.groupValues[1]
        val summaryMatch = SUMMARY_BLOCK.find(inner)
        val body = if (summaryMatch == null) {
            inner
        } else {
            inner.removeRange(summaryMatch.range)
        }
        val summary = summaryMatch?.groupValues?.get(1).orEmpty()
        segments += if (summary.isBlank()) {
            BodySegmentV2.UntitledSpoiler(body = splitBodySegmentsV2(body))
        } else {
            BodySegmentV2.Spoiler(summary = summary, body = splitBodySegmentsV2(body))
        }
        cursor = match.range.last + 1
    }
    val tail = source.substring(cursor)
    if (tail.isNotBlank()) segments += BodySegmentV2.Text(tail)
    if (segments.isEmpty()) segments += BodySegmentV2.Text(source)
    return segments
}

/**
 * Plain-text projection of one segment list.
 *
 * A spoiler contributes `[剧透] <summary>` and **nothing else**: the hidden body must not
 * leak into a search preview or a quote, because those surfaces have no way to expand it.
 */
internal fun List<BodySegmentV2>.toPlainTextV2(): String = buildString {
    this@toPlainTextV2.forEach { segment ->
        when (segment) {
            is BodySegmentV2.Text -> append(BodyMarkupV2.parse(segment.text).text)

            is BodySegmentV2.Spoiler -> {
                val label = BodyMarkupV2.parse(segment.summary).text
                if (isNotEmpty()) append("\n\n")
                append(SPOILER_PLAIN_PREFIX)
                append(label)
            }

            is BodySegmentV2.UntitledSpoiler -> {
                if (isNotEmpty()) append("\n\n")
                append(SPOILER_PLAIN_PREFIX)
                append(SPOILER_FALLBACK_SUMMARY)
            }
        }
    }
}
