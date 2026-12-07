package ai.saniou.coreui.v2.media

/**
 * Finds real media **URLs** inside a post/article body without rendering it.
 *
 * The reading surface parses body text with
 * [ai.saniou.coreui.v2.content.BodyMarkupV2], which drops images on purpose (the
 * media grid owns them). That parser is a text producer, so it cannot tell a
 * video from a paragraph; this extractor reads the raw markup instead and returns
 * only what a player can be attached to.
 *
 * Recognised shapes, in document order:
 * - `<video src>` / `<video poster>` / `<source src>` (Discourse cooked uploads)
 * - `<audio src>` (Discourse `[wrap=voice]` renders one, Tieba voice messages are
 *   the same shape)
 * - Markdown image/link syntax whose target is media, including Discourse's
 *   `![name|video](url)` upload form
 * - bare `http(s)` URLs and `<a href>` targets that end in a media extension
 *
 * A `<video>`/`<audio>` element is itself a kind hint — the tag says what the bytes
 * are — so a signed URL with no file extension (`/c/p/voice?voice_md5=…`, a
 * `/uploads/xyz` short link) still yields a player instead of a plain link. A URL
 * that only appears as bare text, in Markdown, or inside `<source>` gets no such
 * hint and is still required to carry a media extension: guessing there would put a
 * player on an ordinary link. Results are de-duplicated by URL, keeping the first
 * (document-order) occurrence.
 */
object MediaUrlExtractorV2 {

    /** Video + audio only; images already come from the structured attachment list. */
    val bodyKinds: Set<MediaKindV2> = setOf(MediaKindV2.Video, MediaKindV2.Audio)

    fun extract(
        markup: String,
        kinds: Set<MediaKindV2> = bodyKinds,
    ): List<MediaRefV2> {
        if (markup.isBlank()) return emptyList()
        val candidates = buildList {
            addAll(videoTagCandidates(markup))
            addAll(audioTagCandidates(markup))
            addAll(sourceTagCandidates(markup))
            addAll(markdownCandidates(markup))
            addAll(bareUrlCandidates(markup))
        }
        val seen = mutableSetOf<String>()
        return candidates
            .sortedBy { it.index }
            .map { it.ref }
            .filter { it.kind in kinds }
            .filter { seen.add(it.url) }
    }

    private data class Candidate(val index: Int, val ref: MediaRefV2)

    /**
     * `<video>` may carry `src` itself or wrap a `<source>` child; Discourse uses
     * both. When it wraps a child, the poster belongs to the same clip, so the
     * child URL is emitted from here with that poster and the later `<source>`
     * pass de-duplicates it.
     */
    private fun videoTagCandidates(markup: String): List<Candidate> =
        VIDEO_TAG.findAll(markup).mapNotNull { match ->
            val attrs = match.groupValues[1]
            val poster = attr(attrs, "poster")
            val label = attr(attrs, "title")
            val ownSrc = attr(attrs, "src")
            if (ownSrc != null) {
                candidate(
                    match.range.first,
                    ownSrc,
                    posterUrl = poster,
                    label = label,
                    kindHint = MediaKindV2.Video,
                )
            } else {
                val childSrc = innerSourceSrc(markup, match.range.last + 1, "video")
                    ?: return@mapNotNull null
                candidate(
                    match.range.first,
                    childSrc,
                    posterUrl = poster,
                    label = label,
                    kindHint = MediaKindV2.Video,
                )
            }
        }.toList()

    /** First `<source src>` between a `<video>`/`<audio>` open tag and its closing tag. */
    private fun innerSourceSrc(markup: String, from: Int, tag: String): String? {
        val close = markup.indexOf("</$tag", startIndex = from, ignoreCase = true)
        val end = if (close < 0) minOf(markup.length, from + InnerSourceWindow) else close
        val segment = markup.substring(from, end)
        val source = SOURCE_TAG.find(segment) ?: return null
        return attr(source.groupValues[1], "src")
    }

    private fun audioTagCandidates(markup: String): List<Candidate> =
        AUDIO_TAG.findAll(markup).mapNotNull { match ->
            val attrs = match.groupValues[1]
            val label = attr(attrs, "title")
            val ownSrc = attr(attrs, "src")
            val url = ownSrc
                ?: innerSourceSrc(markup, match.range.last + 1, "audio")
                ?: return@mapNotNull null
            candidate(match.range.first, url, label = label, kindHint = MediaKindV2.Audio)
        }.toList()

    /**
     * `<source>` inside a `<video>`/`<audio>`: the element itself has no `src`, so
     * the player URL only exists here. A `<source>` under a `<picture>` is an image
     * and is filtered out by [MediaTypeDetectorV2].
     */
    private fun sourceTagCandidates(markup: String): List<Candidate> =
        SOURCE_TAG.findAll(markup).mapNotNull { match ->
            val attrs = match.groupValues[1]
            val url = attr(attrs, "src") ?: return@mapNotNull null
            candidate(match.range.first, url)
        }.toList()

    private fun markdownCandidates(markup: String): List<Candidate> =
        MARKDOWN_LINK.findAll(markup).mapNotNull { match ->
            val label = match.groupValues[1].trim().takeIf { it.isNotEmpty() }
            candidate(match.range.first, match.groupValues[2], label = label)
        }.toList()

    private fun bareUrlCandidates(markup: String): List<Candidate> =
        BARE_URL.findAll(markup).mapNotNull { match ->
            candidate(match.range.first, match.value)
        }.toList()

    private fun candidate(
        index: Int,
        rawUrl: String,
        posterUrl: String? = null,
        label: String? = null,
        kindHint: MediaKindV2? = null,
    ): Candidate? {
        val url = normalize(rawUrl) ?: return null
        val kind = kindHint ?: MediaTypeDetectorV2.detect(url)
        if (kind == MediaKindV2.Other) return null
        return Candidate(
            index = index,
            ref = MediaRefV2(
                url = url,
                kind = kind,
                posterUrl = posterUrl?.let(::normalize),
                label = label,
            ),
        )
    }

    /** Decodes `&amp;`, trims whitespace and the punctuation sentences end with. */
    private fun normalize(raw: String): String? {
        val decoded = raw.trim()
            .replace("&amp;", "&")
            .replace("&#38;", "&")
        val trimmed = decoded.trimEnd('.', ',', ';', ':', '!', '?', '"', '\'')
        if (trimmed.isEmpty()) return null
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return null
        return trimmed
    }

    private fun attr(attrs: String, name: String): String? {
        val match = attrPattern(name).find(attrs) ?: return null
        val value = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: return null
        return value.takeIf { it.isNotBlank() }
    }

    private fun attrPattern(name: String): Regex =
        Regex("\\b$name\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>=]+))", RegexOption.IGNORE_CASE)

    private val VIDEO_TAG = Regex("<video\\b([^>]*)>", RegexOption.IGNORE_CASE)
    private val AUDIO_TAG = Regex("<audio\\b([^>]*)>", RegexOption.IGNORE_CASE)
    private val SOURCE_TAG = Regex("<source\\b([^>]*)>", RegexOption.IGNORE_CASE)
    private val MARKDOWN_LINK =
        Regex("!?\\[([^\\]]*)]\\(\\s*([^)\\s]+)(?:\\s+\"[^\"]*\")?\\s*\\)")
    private val BARE_URL = Regex("(?:https?:)?//[^\\s\"'<>()\\[\\]]+")

    /** How far past a `<video>` open tag a wrapped `<source>` may appear. */
    private const val InnerSourceWindow = 2_000
}
