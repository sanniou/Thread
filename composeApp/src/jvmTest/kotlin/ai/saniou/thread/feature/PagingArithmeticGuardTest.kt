package ai.saniou.thread.feature

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Guard for the paging contract: the feature surfaces pass opaque tokens and never rebuild a page number
 * from a cursor or offset. Comments and string literals are stripped before matching so prose and
 * notices that mention "page + 1" do not trip the guard.
 */
class PagingArithmeticGuardTest {

    private val patterns = listOf(
        Regex("""\b(?:page|pmPage|nextPage|previousPage)\s*\+\s*1\b"""),
        Regex("""\b(?:page|pmPage|nextPage|previousPage)\s*-\s*1\b"""),
        Regex("""\bcursor\.toInt\(\)"""),
        Regex("""\bcursor\.toIntOrNull\(\)"""),
        Regex("""\bpage\.toIntOrNull\(\)"""),
        Regex("""\bnextCursor\s*[?]?\s*\.\s*toIntOrNull\(\)"""),
    )

    @Test
    fun surfacesDoNotRebuildPageNumbersFromTokensOrCursors() {
        val root = sourceRoot()
        val violations = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it to it.relativeTo(root).invariantSeparatorsPath }
            .flatMap { (file, path) ->
                val code = stripCommentsAndStrings(file.readText())
                patterns.flatMap { pattern ->
                    pattern.findAll(code).map { match ->
                        val line = code.take(match.range.first).count { it == '\n' } + 1
                        "$path:$line: ${match.value}"
                    }
                }
            }
            .toList()

        assertTrue(
            violations.isEmpty(),
            "page arithmetic outside the allow-list:\n${violations.joinToString("\n")}",
        )
    }

    /**
     * Library / Inbox / Reader are keyset surfaces after Wave 3 and Social is a
     * cursor/keyset surface after the social token migration: their reducers and
     * stores must not name an offset at all, not even as a local variable, because
     * `offset + items.size` is exactly the arithmetic that skipped or duplicated
     * rows. Profile/chat are separate connector-token surfaces and have their own
     * guard below.
     */
    private val keysetSurfaces = listOf("library", "inbox", "reader", "social", "history", "readlater")

    private val offsetPatterns = listOf(
        Regex("""\b\w*[Oo]ffset\w*\b"""),
    )

    @Test
    fun keysetSurfacesDoNotUseOffsets() {
        val root = sourceRoot()
        val violations = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it to it.relativeTo(root).invariantSeparatorsPath }
            .filter { (_, path) -> keysetSurfaces.any { path.startsWith("$it/") } }
            .flatMap { (file, path) ->
                val code = stripCommentsAndStrings(file.readText())
                offsetPatterns.flatMap { pattern ->
                    pattern.findAll(code).map { match ->
                        val line = code.take(match.range.first).count { it == '\n' } + 1
                        "$path:$line: ${match.value}"
                    }
                }
            }
            .toList()

        assertTrue(
            violations.isEmpty(),
            "offset arithmetic in a local keyset surface:\n${violations.joinToString("\n")}",
        )
    }

    /**
     * Profile follow/activity and the PM mailbox are token surfaces after the connector
     * migration: none of them may name a connector page/offset number again. The
     * connector pages are adapter-local values, never state.
     */
    @Test
    fun connectorSurfacesDoNotOwnPageOrOffsetNumbers() {
        val root = sourceRoot()
        val forbidden = listOf(
            Regex("""\bpmPage\b"""),
            Regex("""\bnextPage\b"""),
            Regex("""\bnextOffset\b"""),
        )
        val violations = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it to it.relativeTo(root).invariantSeparatorsPath }
            .filter { (_, path) ->
                path.startsWith("profile/") || path.startsWith("chat/")
            }
            .flatMap { (file, path) ->
                val code = stripCommentsAndStrings(file.readText())
                forbidden.flatMap { pattern ->
                    pattern.findAll(code).map { match ->
                        val line = code.take(match.range.first).count { it == '\n' } + 1
                        "$path:$line: ${match.value}"
                    }
                }
            }
            .toList()

        assertTrue(
            violations.isEmpty(),
            "connector page numbers returned to a token surface:\n${violations.joinToString("\n")}",
        )
    }

    private fun sourceRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val candidate = File(dir, "composeApp/src/commonMain/kotlin/ai/saniou/thread/feature")
            if (candidate.isDirectory) return candidate
            dir = dir.parentFile
        }
        error("cannot locate composeApp feature sources from ${System.getProperty("user.dir")}")
    }

    private fun stripCommentsAndStrings(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        var lineComment = false
        var blockComment = false
        var string = false
        var tripleString = false
        while (i < text.length) {
            val c = text[i]
            val next = text.getOrNull(i + 1)
            when {
                lineComment -> {
                    if (c == '\n') {
                        lineComment = false
                        out.append(c)
                    }
                    i++
                }

                blockComment -> {
                    if (c == '*' && next == '/') {
                        blockComment = false
                        i += 2
                    } else {
                        if (c == '\n') out.append(c)
                        i++
                    }
                }

                tripleString -> {
                    if (c == '"' && text.startsWith("\"\"\"", i)) {
                        tripleString = false
                        i += 3
                    } else {
                        if (c == '\n') out.append(c)
                        i++
                    }
                }

                string -> {
                    when {
                        c == '\\' -> i += 2
                        c == '"' -> {
                            string = false
                            i++
                        }

                        else -> {
                            if (c == '\n') out.append(c)
                            i++
                        }
                    }
                }

                c == '/' && next == '/' -> {
                    lineComment = true
                    i += 2
                }

                c == '/' && next == '*' -> {
                    blockComment = true
                    i += 2
                }

                c == '"' && text.startsWith("\"\"\"", i) -> {
                    tripleString = true
                    i += 3
                }

                c == '"' -> {
                    string = true
                    i++
                }

                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }
}
