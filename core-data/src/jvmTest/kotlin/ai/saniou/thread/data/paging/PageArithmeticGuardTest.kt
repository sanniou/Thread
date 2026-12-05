package ai.saniou.thread.data.paging

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Wave 4 guard: a native page number belongs to exactly two places.
 *
 * 1. The source adapters under `data/source/`, which know their own server's base and
 *    step (`pn` zero-based for Tieba, `page` zero-based for the Discourse feed, …).
 * 2. The token primitives under `data/paging/`, which translate between a token and a
 *    native page for every adapter.
 *
 * Anywhere else, `page + 1` / `(page - 1) * size` is a bug by construction: the caller
 * cannot know the base or the step, so it silently skips or repeats a page for the
 * sources whose base is not 1. The legacy Pager still contains such arithmetic; it is
 * listed in [legacyPagerDebt] so the debt is explicit and can only shrink — adding a
 * file to that list is a review failure, not a fix.
 */
class PageArithmeticGuardTest {

    private val patterns = listOf(
        Regex("""\b(?:page|pmPage|nextPage|previousPage|pn|pageIndex|nativePage)\s*\+\s*1\b"""),
        Regex("""\b(?:page|pmPage|nextPage|previousPage|pn|pageIndex|nativePage)\s*-\s*1\b"""),
        Regex("""\(\s*(?:page|pmPage|nextPage)\s*-\s*1\s*\)\s*\*"""),
        Regex("""\bcursor\s*[?]?\s*\.\s*toIntOrNull\(\)"""),
        Regex("""\bpage\s*[?]?\s*\.\s*toIntOrNull\(\)"""),
    )

    /**
     * Legacy `--legacy-ui` Pager code that predates the token contract. Each entry is a
     * known defect, not an exemption: the file must be migrated (or deleted with the
     * legacy shell) before it can leave this list.
     */
    private val legacyPagerDebt = setOf(
        "data/repository/FeedRepositoryImpl.kt",
    )

    @Test
    fun onlyAdaptersAndTokenPrimitivesDoPageArithmetic() {
        val violations = scan { path ->
            val owned = path.startsWith("data/source/") ||
                path.startsWith("data/paging/") ||
                path in legacyPagerDebt
            !owned
        }

        assertTrue(
            violations.isEmpty(),
            "native page arithmetic outside a source adapter:\n${violations.joinToString("\n")}",
        )
    }

    @Test
    fun theLegacyPagerDebtListNeverGrows() {
        // Pinned so that deleting the legacy shell (or migrating the file) has to update this
        // test: the list shrinking is the point, and an unnoticed regrowth is a review miss.
        assertTrue(
            legacyPagerDebt.size <= 1,
            "legacy pager debt grew to ${legacyPagerDebt.size}: $legacyPagerDebt",
        )
    }

    private fun scan(isOffender: (String) -> Boolean): List<String> {
        val root = sourceRoot()
        return root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it to it.relativeTo(root).invariantSeparatorsPath }
            .filter { (_, path) -> isOffender(path) }
            .flatMap { (file, path) ->
                val code = stripCommentsAndStrings(file.readText())
                patterns.flatMap { pattern ->
                    pattern.findAll(code).map { match ->
                        val line = code.take(match.range.first).count { it == '\n' } + 1
                        "$path:$line: ${match.value.trim()}"
                    }
                }
            }
            .toList()
    }

    private fun sourceRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val candidate = File(dir, "core-data/src/commonMain/kotlin/ai/saniou/thread")
            if (candidate.isDirectory) return candidate
            dir = dir.parentFile
        }
        error("cannot locate core-data sources from ${System.getProperty("user.dir")}")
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
