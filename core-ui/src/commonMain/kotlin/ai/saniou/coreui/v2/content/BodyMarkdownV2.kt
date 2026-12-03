package ai.saniou.coreui.v2.content

/**
 * Markdown-lite branch of [BodyMarkupV2]: composer raw, Tieba plain posts and any
 * source text without HTML tags. Fenced code, headings, quotes, lists and inline
 * formatting all stay real spans instead of literal markup.
 */
internal fun BodyBuilderV2.appendMarkdown(source: String) {
    val lines = source.split('\n')
    var index = 0
    while (index < lines.size) {
        val line = lines[index]
        if (line.trimStart().startsWith("```")) {
            index += 1
            val code = mutableListOf<String>()
            while (index < lines.size && !lines[index].trimStart().startsWith("```")) {
                code += lines[index]
                index += 1
            }
            if (code.isNotEmpty()) {
                blockBreak()
                preformatted += 1
                val start = output.length
                code.forEachIndexed { lineIndex, codeLine ->
                    if (lineIndex > 0) appendRaw("\n")
                    appendRaw(codeLine)
                }
                spans += SpanRunV2(start, output.length, codeStyleV2())
                preformatted = (preformatted - 1).coerceAtLeast(0)
                blockBreak()
            }
            index += 1
            continue
        }

        when {
            line.isBlank() -> blockBreak()

            HEADING.matches(line) -> {
                blockBreak()
                val level = line.takeWhile { it == '#' }.length.coerceIn(1, 6)
                val content = line.drop(level).trimStart()
                val start = output.length
                appendMarkdownInline(content)
                spans += SpanRunV2(start, output.length, headingStyleV2(level))
                blockBreak()
            }

            line.trimStart().startsWith(">") -> {
                blockBreak()
                val content = line.trimStart().drop(1).trimStart()
                val start = output.length
                linePrefix = "│ "
                appendMarkdownInline(content)
                linePrefix = ""
                spans += SpanRunV2(start, output.length, italicStyleV2())
                blockBreak()
            }

            BULLET_ITEM.matches(line) -> {
                if (!atLineStart) newline()
                appendRaw("• ")
                appendMarkdownInline(line.trimStart().drop(2))
                newline()
            }

            ORDERED_ITEM.matches(line) -> {
                if (!atLineStart) newline()
                val match = ORDERED_ITEM.find(line)!!
                appendRaw("${match.groupValues[1]}. ")
                appendMarkdownInline(match.groupValues[2])
                newline()
            }

            else -> {
                if (!atLineStart && !endsWithNewline()) newline()
                appendMarkdownInline(line.trim())
                newline()
            }
        }
        index += 1
    }
    blockBreak()
}

private fun BodyBuilderV2.appendMarkdownInline(text: String, depth: Int = 0) {
    if (text.isEmpty()) return
    if (depth > 4) {
        appendText(text)
        return
    }
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("![", i) -> {
                // Inline images are owned by the media slot, never duplicated here.
                val labelEnd = text.indexOf("](", i + 2)
                val end = if (labelEnd >= 0) text.indexOf(')', labelEnd + 2) else -1
                i = if (end > 0) end + 1 else i + 2
            }

            text.startsWith("**", i) || text.startsWith("__", i) -> {
                val marker = text.substring(i, i + 2)
                val close = text.indexOf(marker, i + 2)
                i = if (close > i + 2) {
                    val start = output.length
                    appendMarkdownInline(text.substring(i + 2, close), depth + 1)
                    spans += SpanRunV2(start, output.length, boldStyleV2())
                    close + 2
                } else {
                    appendText(marker)
                    i + 2
                }
            }

            text[i] == '`' -> {
                val close = text.indexOf('`', i + 1)
                if (close > i + 1) {
                    val start = output.length
                    appendRaw(text.substring(i + 1, close))
                    spans += SpanRunV2(start, output.length, codeStyleV2())
                    i = close + 1
                } else {
                    appendText("`")
                    i += 1
                }
            }

            text.startsWith("~~", i) -> {
                val close = text.indexOf("~~", i + 2)
                if (close > i + 2) {
                    val start = output.length
                    appendMarkdownInline(text.substring(i + 2, close), depth + 1)
                    spans += SpanRunV2(start, output.length, strikeStyleV2())
                    i = close + 2
                } else {
                    appendText("~~")
                    i += 2
                }
            }

            text[i] == '*' || text[i] == '_' -> {
                val marker = text[i].toString()
                val close = text.indexOf(marker, i + 1)
                if (close > i + 1) {
                    val start = output.length
                    appendMarkdownInline(text.substring(i + 1, close), depth + 1)
                    spans += SpanRunV2(start, output.length, italicStyleV2())
                    i = close + 1
                } else {
                    appendText(marker)
                    i += 1
                }
            }

            text[i] == '[' -> {
                val labelEnd = text.indexOf("](", i + 1)
                val urlEnd = if (labelEnd >= 0) text.indexOf(')', labelEnd + 2) else -1
                if (labelEnd > i && urlEnd > labelEnd) {
                    val label = text.substring(i + 1, labelEnd)
                    val url = text.substring(labelEnd + 2, urlEnd).trim()
                    val start = output.length
                    appendMarkdownInline(label, depth + 1)
                    if (url.isNotBlank()) {
                        links += LinkRunV2(start, output.length, url)
                    }
                    i = urlEnd + 1
                } else {
                    appendText("[")
                    i += 1
                }
            }

            else -> {
                val next = indexOfFirstSpecial(text, i + 1)
                appendText(text.substring(i, next))
                i = next
            }
        }
    }
}

private fun indexOfFirstSpecial(text: String, from: Int): Int {
    var i = from
    while (i < text.length) {
        val c = text[i]
        if (c == '*' || c == '_' || c == '`' || c == '~' || c == '[' || c == '!') return i
        i += 1
    }
    return text.length
}

private val HEADING = Regex("^#{1,6}\\s+.*")
private val BULLET_ITEM = Regex("^\\s*[-*+]\\s+.*")
private val ORDERED_ITEM = Regex("^\\s*(\\d{1,3})[.)]\\s+(.*)$")
