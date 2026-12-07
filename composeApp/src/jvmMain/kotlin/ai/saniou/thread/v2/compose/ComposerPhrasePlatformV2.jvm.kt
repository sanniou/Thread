package ai.saniou.thread.v2.compose

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Desktop phrase file: `~/.thread/composer-phrases.json`.
 *
 * A dedicated file (not the database) keeps the composer library independent of the schema
 * and lets a reader inspect/back it up. Writes go through a temp file + atomic move so a
 * crash mid-write never truncates the existing library; every IO error is swallowed by the
 * store, which then behaves as "session only" rather than failing the composer.
 */
actual fun platformComposerPhraseFileV2(): ComposerPhraseFileV2? {
    val directory = File(System.getProperty("user.home") ?: return null, ".thread")
    return DesktopComposerPhraseFileV2(
        file = File(directory, "composer-phrases.json"),
    )
}

internal class DesktopComposerPhraseFileV2(private val file: File) : ComposerPhraseFileV2 {
    override fun read(): String? {
        if (!file.isFile) return null
        val text = file.readText()
        return text.takeIf { it.isNotBlank() }
    }

    override fun write(json: String?) {
        if (json == null) {
            file.delete()
            return
        }
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(json)
        Files.move(
            temp.toPath(),
            file.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    }
}
