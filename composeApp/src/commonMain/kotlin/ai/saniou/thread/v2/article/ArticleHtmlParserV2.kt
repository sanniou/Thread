package ai.saniou.thread.v2.article

/**
 * Dependency-free block parser for reader article bodies.
 *
 * Why this exists: `Article.content` is sanitized HTML (Ksoup relaxed safelist)
 * produced by the RSS/HTML/JSON parsers, while imported plain-text notes carry no
 * tags. The legacy `core-ui` `RichText` only understands inline tags and
 * `feature-forum`'s rich-text strategy is forum-dialect specific (references,
 * `/t/` links), so reusing either would reverse the reader's presentation model.
 * This parser keeps a deliberately small subset:
 *
 * - HTML: `p`, `div`, `section`, `article`, `h1..h6`, `blockquote`, `ul`, `ol`,
 *   `li`, `pre`, `br`, inline tags (text kept, formatting dropped), entities.
 * - Plain text: blank-line paragraphs plus markdown-lite `#` headings, `>`
 *   quotes, `-`/`*`/`1.` lists and ``` fences.
 *
 * Images are intentionally not emitted as blocks: the v2 page only reserves the
 * hero box driven by `Article.imageUrl` and never fabricates inline images.
 */
object ArticleHtmlParserV2 {

    fun parse(source: String): List<ArticleBlockV2> {
        val text = source.trim()
        if (text.isEmpty()) return emptyList()
        return if (HTML_TAG_MARKER.containsMatchIn(text)) {
            parseHtml(text)
        } else {
            parsePlainText(text)
        }
    }

    /** Flattened text used for reading-time estimates and previews. */
    fun toPlainText(source: String): String =
        parse(source).joinToString("\n\n") { it.text }

    private val HTML_TAG_MARKER = Regex("<[a-zA-Z!/]")
    private val TAG = Regex("<\\s*(/?)\\s*([a-zA-Z][a-zA-Z0-9]*)([^>]*)>")
    private val ORDERED_ITEM = Regex("^(\\d{1,3})[.)]\\s+(.*)$")

    private val CONTAINER_TAGS = setOf(
        "div", "section", "article", "header", "footer", "main", "figure",
        "figcaption", "table", "thead", "tbody", "tfoot", "tr",
    )
    private val PARAGRAPH_TAGS = setOf("p", "td", "th", "dt", "dd")
    private val SKIP_TAGS = setOf("script", "style")

    private data class Scope(
        val tag: String,
        val kind: ArticleBlockKindV2?,
        val level: Int = 0,
        val marker: String? = null,
    )

    private fun parseHtml(html: String): List<ArticleBlockV2> {
        val blocks = mutableListOf<ArticleBlockV2>()
        val scopes = ArrayList<Scope>()
        val listStack = ArrayList<Pair<String, Int>>()
        val text = StringBuilder()
        var skipDepth = 0
        var ignoredParagraphs = 0

        fun currentScope(): Scope? = scopes.asReversed().firstOrNull { it.kind != null }

        fun flush() {
            val raw = text.toString()
            text.clear()
            if (raw.isBlank()) return
            val scope = currentScope()
            val kind = scope?.kind ?: ArticleBlockKindV2.Paragraph
            val body = if (kind == ArticleBlockKindV2.Code) {
                raw.trim('\n').trimEnd()
            } else {
                // Collapse source whitespace first, then restore explicit `<br>` breaks.
                raw.replace(Regex("[ \\t\\r\\n]+"), " ")
                    .replace("\u0000", "\n")
                    .replace(Regex(" *\\n *"), "\n")
                    .trim()
            }
            if (body.isBlank()) return
            blocks += ArticleBlockV2(
                kind = kind,
                text = body,
                level = scope?.level ?: 0,
                marker = scope?.marker,
            )
        }

        fun push(scope: Scope) {
            scopes.add(scope)
        }

        fun popMatching(tag: String) {
            val top = scopes.lastOrNull() ?: return
            if (top.tag == tag) {
                flush()
                scopes.removeAt(scopes.lastIndex)
            }
        }

        var cursor = 0
        for (match in TAG.findAll(html)) {
            if (match.range.first > cursor && skipDepth == 0) {
                text.append(decodeEntities(html.substring(cursor, match.range.first)))
            }
            cursor = match.range.last + 1
            val closing = match.groupValues[1] == "/"
            val tag = match.groupValues[2].lowercase()
            val selfClosing = match.groupValues[3].trimEnd().endsWith("/")

            if (tag in SKIP_TAGS) {
                if (closing) {
                    if (skipDepth > 0) skipDepth -= 1
                } else if (!selfClosing) {
                    skipDepth += 1
                }
                continue
            }
            if (skipDepth > 0) continue

            if (!closing && tag == "br") {
                text.append('\u0000')
                continue
            }
            if (!closing && (tag == "img" || tag == "hr")) continue

            if (closing) {
                when (tag) {
                    "ul", "ol" -> {
                        popMatching(tag)
                        if (listStack.isNotEmpty()) listStack.removeAt(listStack.lastIndex)
                    }

                    in PARAGRAPH_TAGS -> {
                        val top = scopes.lastOrNull()
                        if (top?.tag == tag) {
                            popMatching(tag)
                        } else if (ignoredParagraphs > 0) {
                            // `<p>` inside a quote/list keeps that block; flush at `</p>`
                            // so each paragraph is its own quote/list block.
                            flush()
                            ignoredParagraphs -= 1
                        }
                    }

                    in CONTAINER_TAGS, "blockquote", "pre",
                    "li", "h1", "h2", "h3", "h4", "h5", "h6" -> popMatching(tag)

                    else -> Unit
                }
                continue
            }

            when {
                tag == "ul" || tag == "ol" -> {
                    flush()
                    push(Scope(tag, null))
                    listStack.add(tag to 0)
                }

                tag == "li" -> {
                    flush()
                    val list = listStack.lastOrNull()
                    val ordered = list?.first == "ol"
                    val marker = if (ordered) {
                        val next = (list.second + 1)
                        listStack[listStack.lastIndex] = "ol" to next
                        "$next. "
                    } else {
                        "• "
                    }
                    push(
                        Scope(
                            tag = tag,
                            kind = if (ordered) {
                                ArticleBlockKindV2.Numbered
                            } else {
                                ArticleBlockKindV2.Bullet
                            },
                            marker = marker,
                        ),
                    )
                }

                tag.length == 2 && tag[0] == 'h' && tag[1] in '1'..'6' -> {
                    flush()
                    push(Scope(tag, ArticleBlockKindV2.Heading, level = tag[1] - '0'))
                }

                tag == "blockquote" -> {
                    flush()
                    push(Scope(tag, ArticleBlockKindV2.Quote))
                }

                tag == "pre" -> {
                    flush()
                    push(Scope(tag, ArticleBlockKindV2.Code))
                }

                tag in PARAGRAPH_TAGS -> {
                    // A `<p>` inside a quote/list/heading/code is the same block; do not
                    // downgrade it to a paragraph, otherwise list markers disappear.
                    val leaf = currentScope()?.kind
                    if (leaf == null || leaf == ArticleBlockKindV2.Paragraph) {
                        flush()
                        push(Scope(tag, ArticleBlockKindV2.Paragraph))
                    } else {
                        ignoredParagraphs += 1
                    }
                }

                tag in CONTAINER_TAGS -> {
                    flush()
                    push(Scope(tag, null))
                }

                else -> Unit // inline tag: drop the tag, keep its text
            }
        }
        if (cursor < html.length && skipDepth == 0) {
            text.append(decodeEntities(html.substring(cursor)))
        }
        flush()
        return blocks
    }

    private fun parsePlainText(source: String): List<ArticleBlockV2> {
        val blocks = mutableListOf<ArticleBlockV2>()
        val paragraph = StringBuilder()
        val quote = StringBuilder()
        var code: StringBuilder? = null
        var codeFence = ""

        fun flushParagraph() {
            val body = paragraph.toString().trim()
            paragraph.clear()
            if (body.isNotEmpty()) {
                blocks += ArticleBlockV2(ArticleBlockKindV2.Paragraph, body)
            }
        }

        fun flushQuote() {
            val body = quote.toString().trim()
            quote.clear()
            if (body.isNotEmpty()) {
                blocks += ArticleBlockV2(ArticleBlockKindV2.Quote, body)
            }
        }

        fun flushAll() {
            flushParagraph()
            flushQuote()
        }

        source.lines().forEach { rawLine ->
            val line = rawLine.trimEnd()
            val trimmed = line.trim()
            val openCode = code
            if (openCode != null) {
                if (trimmed.startsWith("```")) {
                    val body = openCode.toString().trim('\n')
                    code = null
                    codeFence = ""
                    if (body.isNotBlank()) {
                        blocks += ArticleBlockV2(ArticleBlockKindV2.Code, body)
                    }
                } else {
                    openCode.append(line).append('\n')
                }
                return@forEach
            }
            when {
                trimmed.startsWith("```") -> {
                    flushAll()
                    code = StringBuilder()
                    codeFence = trimmed.takeWhile { it == '`' }
                }

                trimmed.isEmpty() -> flushAll()

                trimmed.startsWith("#") -> {
                    flushAll()
                    val level = trimmed.takeWhile { it == '#' }.length
                    val body = trimmed.drop(level).trim()
                    if (body.isNotEmpty()) {
                        blocks += ArticleBlockV2(
                            kind = ArticleBlockKindV2.Heading,
                            text = body,
                            level = level.coerceIn(1, 6),
                        )
                    }
                }

                trimmed == ">" || trimmed.startsWith("> ") -> {
                    flushParagraph()
                    quote.append(trimmed.removePrefix(">").trim()).append(' ')
                }

                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    flushAll()
                    val body = trimmed.drop(2).trim()
                    if (body.isNotEmpty()) {
                        blocks += ArticleBlockV2(
                            kind = ArticleBlockKindV2.Bullet,
                            text = body,
                            marker = "• ",
                        )
                    }
                }

                ORDERED_ITEM.matches(trimmed) -> {
                    flushAll()
                    val match = ORDERED_ITEM.find(trimmed)!!
                    val body = match.groupValues[2].trim()
                    if (body.isNotEmpty()) {
                        blocks += ArticleBlockV2(
                            kind = ArticleBlockKindV2.Numbered,
                            text = body,
                            marker = "${match.groupValues[1]}. ",
                        )
                    }
                }

                else -> {
                    flushQuote()
                    if (paragraph.isNotEmpty()) paragraph.append('\n')
                    paragraph.append(trimmed)
                }
            }
        }
        val danglingCode = code
        if (danglingCode != null) {
            val body = danglingCode.toString().trim('\n')
            if (body.isNotBlank()) {
                blocks += ArticleBlockV2(ArticleBlockKindV2.Code, body)
            }
        }
        flushAll()
        return blocks
    }

    private val NAMED_ENTITIES = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "hellip" to "…",
        "mdash" to "—",
        "ndash" to "–",
        "lsquo" to "‘",
        "rsquo" to "’",
        "ldquo" to "“",
        "rdquo" to "”",
        "middot" to "·",
        "bull" to "•",
        "copy" to "©",
        "reg" to "®",
        "trade" to "™",
        "deg" to "°",
        "times" to "×",
        "divide" to "÷",
        "laquo" to "«",
        "raquo" to "»",
    )

    private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")

    internal fun decodeEntities(source: String): String {
        if (!source.contains('&')) return source
        return ENTITY.replace(source) { match ->
            val entity = match.groupValues[1]
            when {
                entity.startsWith("#x") || entity.startsWith("#X") ->
                    entity.drop(2).toIntOrNull(16)?.asEntityChar() ?: match.value

                entity.startsWith("#") ->
                    entity.drop(1).toIntOrNull()?.asEntityChar() ?: match.value

                else -> NAMED_ENTITIES[entity.lowercase()] ?: match.value
            }
        }
    }

    private fun Int.asEntityChar(): String? =
        if (this in 1..0xFFFF) toChar().toString() else null
}
