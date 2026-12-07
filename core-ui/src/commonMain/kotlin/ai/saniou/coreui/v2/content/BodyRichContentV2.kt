package ai.saniou.coreui.v2.content

/**
 * Rich content that Discourse and Tieba embed in a post body but that plain text cannot
 * express: inline emoticon images, onebox link cards, mermaid diagrams and TeX math.
 *
 * The parser is separate from [BodyMarkupV2] on purpose. [BodyMarkupV2] turns inline markup
 * into spans; these payloads need a different renderer (an image span, a card, a diagram),
 * so they are lifted out of the source first and handed to [ThreadRichBodyV2] as a
 * [PreparedBodyV2]. Keeping the extraction here — and not in the composable — is what lets a
 * test assert the exact body text the reading surface will show.
 *
 * Nothing is dropped silently: an emoticon whose URL cannot be resolved (a relative
 * Discourse emoji without a base URL) is left in the text as its alt label, and an unknown
 * `#(name)` token stays verbatim.
 */
data class BodyInlineEmojiV2(
    val id: String,
    val url: String,
    val label: String,
)

/** Block-level payload lifted out of a body and rendered under the text. */
sealed interface BodyRichBlockV2 {

    /** A Discourse `aside.onebox` link preview. */
    data class OneboxV2(
        val title: String,
        val url: String,
        val host: String,
        val description: String?,
        val imageUrl: String?,
    ) : BodyRichBlockV2

    /** A fenced ```` ```mermaid ```` block, rendered by the mermaid.ink image service. */
    data class MermaidV2(val code: String) : BodyRichBlockV2

    /** A Discourse math span (`<span class="math">\(…\)</span>`). */
    data class MathV2(val tex: String, val display: Boolean) : BodyRichBlockV2
}

/**
 * [source] with the rich payloads removed, plus the payloads themselves in document order.
 * [emoji] ids are stable (`emoji-0`, `emoji-1`, …) and match the `\uFFFC` placeholders that
 * remain in [source], in the same order.
 */
data class PreparedBodyV2(
    val source: String,
    val emoji: List<BodyInlineEmojiV2>,
    val blocks: List<BodyRichBlockV2>,
)

object BodyRichContentV2 {

    /** Tag used by `Text(inlineContent = …)` for every emoticon placeholder. */
    const val INLINE_CONTENT_TAG: String = "thread-body-emoji"

    /** Object replacement character: one per inline emoticon in the cleaned source. */
    const val PLACEHOLDER: Char = '\uFFFC'

    private val ONEOBOX = Regex(
        """<aside\s+class\s*=\s*["'][^"']*\bonebox\b[^"']*["'][^>]*>(.*?)</aside>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val MERMAID_PRE = Regex(
        """<pre[^>]*>\s*<code[^>]*class\s*=\s*["'][^"']*\blang-mermaid\b[^"']*["'][^>]*>(.*?)</code>\s*</pre>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val MERMAID_DIV = Regex(
        """<div[^>]*class\s*=\s*["'][^"']*\bmermaid\b[^"']*["'][^>]*>(.*?)</div>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val MATH_SPAN = Regex(
        """<span[^>]*class\s*=\s*["'][^"']*\bmath\b[^"']*["'][^>]*>(.*?)</span>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val MATH_DIV = Regex(
        """<div[^>]*class\s*=\s*["'][^"']*\bmath\b[^"']*["'][^>]*>(.*?)</div>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val DISCOURSE_EMOJI = Regex(
        """<img\b[^>]*>""",
        RegexOption.IGNORE_CASE,
    )
    private val TIEBA_EMOTICON = Regex("""#\(([^()\r\n]{1,12})\)""")
    private val HREF = Regex("""href\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val SRC = Regex("""src\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val ALT = Regex("""alt\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val CLASS = Regex("""class\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val H3 = Regex("""<h3[^>]*>(.*?)</h3>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val P = Regex("""<p[^>]*>(.*?)</p>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val TAG = Regex("""<[^>]+>""")
    private val BLANK_LINES = Regex("""\n{3,}""")

    /**
     * @param baseUrl absolute prefix for relative emoji sources; when null a relative
     *   `/images/emoji/...` source is kept as its `alt` text instead of being guessed.
     * @param extractBlocks false for a spoiler body, whose segments are rendered inside a
     *   collapsed block and therefore cannot host a card or a diagram.
     */
    fun prepare(
        source: String,
        baseUrl: String? = null,
        extractBlocks: Boolean = true,
    ): PreparedBodyV2 {
        var text = source
        val blocks = mutableListOf<BodyRichBlockV2>()
        if (extractBlocks) {
            text = ONEOBOX.replace(text) { match ->
                onebox(match.groupValues[1])?.let { blocks += it }
                ""
            }
            text = MERMAID_PRE.replace(text) { match ->
                blocks += BodyRichBlockV2.MermaidV2(unescape(match.groupValues[1]).trim())
                ""
            }
            text = MERMAID_DIV.replace(text) { match ->
                blocks += BodyRichBlockV2.MermaidV2(unescape(match.groupValues[1]).trim())
                ""
            }
            text = MATH_DIV.replace(text) { match ->
                blocks += BodyRichBlockV2.MathV2(mathBody(match.groupValues[1]), display = true)
                ""
            }
            text = MATH_SPAN.replace(text) { match ->
                blocks += BodyRichBlockV2.MathV2(mathBody(match.groupValues[1]), display = false)
                ""
            }
        }
        val emoji = mutableListOf<BodyInlineEmojiV2>()
        text = DISCOURSE_EMOJI.replace(text) { match ->
            val tag = match.value
            val classes = CLASS.find(tag)?.groupValues?.get(1).orEmpty()
            if (!classes.split(' ', '\t').any { it.equals("emoji", ignoreCase = true) }) {
                return@replace tag
            }
            val src = SRC.find(tag)?.groupValues?.get(1).orEmpty()
            val label = ALT.find(tag)?.groupValues?.get(1) ?: ":emoji:"
            val url = resolve(src, baseUrl)
            if (url == null) {
                label
            } else {
                emoji += BodyInlineEmojiV2("emoji-${emoji.size}", url, label)
                PLACEHOLDER.toString()
            }
        }
        text = TIEBA_EMOTICON.replace(text) { match ->
            val name = match.groupValues[1]
            val url = ThreadEmoticonDataV2.tiebaEmoticonUrl(name) ?: return@replace match.value
            emoji += BodyInlineEmojiV2("emoji-${emoji.size}", url, name)
            PLACEHOLDER.toString()
        }
        return PreparedBodyV2(
            source = BLANK_LINES.replace(text, "\n\n").trim(),
            emoji = emoji,
            blocks = blocks,
        )
    }

    private fun onebox(inner: String): BodyRichBlockV2.OneboxV2? {
        val url = HREF.find(inner)?.groupValues?.get(1).orEmpty()
        if (url.isBlank()) return null
        val title = H3.find(inner)?.groupValues?.get(1)?.let(::plain)
            ?: plain(inner).take(120)
        if (title.isBlank()) return null
        val description = P.find(inner)?.groupValues?.get(1)?.let(::plain)?.takeIf { it.isNotBlank() }
        val image = SRC.find(inner)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
        return BodyRichBlockV2.OneboxV2(
            title = title,
            url = url,
            host = url.substringAfter("://", url).substringBefore('/'),
            description = description,
            imageUrl = image,
        )
    }

    /** `\(x\)`, `\[x\]` and `$x$` wrappers are stripped; the renderer only sees TeX. */
    private fun mathBody(raw: String): String {
        val body = unescape(raw).trim()
        return when {
            body.startsWith("\\(") && body.endsWith("\\)") -> body.substring(2, body.length - 2)
            body.startsWith("\\[") && body.endsWith("\\]") -> body.substring(2, body.length - 2)
            body.startsWith("\$\$") && body.endsWith("\$\$") -> body.substring(2, body.length - 2)
            body.startsWith("\$") && body.endsWith("\$") -> body.substring(1, body.length - 1)
            else -> body
        }.trim()
    }

    private fun plain(html: String): String = unescape(TAG.replace(html, " "))
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun resolve(src: String, baseUrl: String?): String? = when {
        src.isBlank() -> null
        src.startsWith("http://", true) || src.startsWith("https://", true) -> src
        baseUrl == null -> null
        src.startsWith("/") -> baseUrl.trimEnd('/') + src
        else -> baseUrl.trimEnd('/') + "/" + src
    }

    private fun unescape(text: String): String = text
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
}
