package ai.saniou.thread.ui.pilot

import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * E11 drift index: one table of every board PNG this checkout produces, with its pixel size.
 *
 * The boards are written by different tests into the same directory, so a silently missing or
 * silently resized board is otherwise only noticed by whoever opens the folder. This test reads
 * the directory, prints a stable `name  WxH` line per file and fails when a required board is
 * absent, unreadable or zero-sized. Sizes are not pinned: a panel legitimately grows when a
 * section gains a row, and pinning them would make every honest layout fix a test edit. What is
 * pinned is presence and decodability.
 */
class WorkspaceBoardIndexTest {

    @Test
    fun everyWorkspaceBoardIsPresentAndReadable() {
        val directory = File("build/reports/workspace")
        assertTrue(directory.isDirectory, "no workspace report directory at ${directory.absolutePath}")
        val boards = directory.listFiles { file -> file.isFile && file.extension == "png" }
            .orEmpty()
            .sortedBy { it.name }
        assertTrue(boards.isNotEmpty(), "the workspace report directory holds no PNGs")

        val rows = boards.map { file ->
            val image = runCatching { ImageIO.read(file) }.getOrNull()
                ?: error("${file.name} is not a readable PNG")
            assertTrue(image.width > 0 && image.height > 0, "${file.name} is empty")
            "${file.name}  ${image.width}x${image.height}"
        }

        println("workspace boards: ${rows.size}")
        rows.forEach { println("  $it") }

        // The E11 boards this slice promises, one per region. The check is all-or-nothing on
        // purpose: a full `:composeApp:jvmTest` runs these classes in whatever order Gradle
        // picks, so the index must not depend on having already been preceded by them. When
        // *none* of the twelve is on disk this run did not include the E11 screenshot classes
        // and the check is skipped with a note; when *some* are there, the rest are drift and
        // the build fails with their names.
        val required = listOf(
            "design-login.png",
            "design-sources.png",
            "design-account-security.png",
            "design-settings-notifications.png",
            "design-extensions.png",
            "design-search-results.png",
            "design-directory.png",
            "design-compose-rich.png",
            "design-settings-panels.png",
            "design-library-history.png",
            "design-library-drafts.png",
            "design-theme-shanhai.png",
        )
        val present = boards.map { it.name }.toSet()
        val found = required.filter { it in present }
        when {
            found.isEmpty() -> println(
                "E11 boards absent from this run; skipping the required-set check " +
                    "(run the E11*ScreenshotTest classes to produce them)",
            )

            else -> {
                val missing = required.filterNot { it in present }
                assertTrue(missing.isEmpty(), "missing boards: ${missing.joinToString()}")
            }
        }
    }
}
