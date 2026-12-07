package ai.saniou.thread.v2.compose

import ai.saniou.coreui.v2.content.ThreadEmoticonDataV2
import androidx.compose.runtime.Immutable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * One text snippet in the composer's phrase library.
 *
 * [custom] entries are the reader's own; built-ins come from the app's kaomoji set and can be
 * edited/deleted locally with one tap on 重置 restoring them. [id] is stable so a reorder can
 * move a phrase without losing which one was edited.
 */
@Immutable
data class ComposerPhraseV2(
    val id: String,
    val text: String,
    val custom: Boolean = false,
)

/**
 * The phrase library: built-ins plus the reader's snippets.
 *
 * Persistence is the machine's, not the server's: a phrase is a local editor convenience and
 * no supported source has a snippet endpoint. The store is honest about a target without a
 * writable file (mobile returns null) — the library then lasts for the session only and the
 * panel says so instead of claiming a save.
 */
@Immutable
data class ComposerPhraseLibraryV2(
    val phrases: List<ComposerPhraseV2> = defaultPhrases(),
) {
    val custom: List<ComposerPhraseV2> get() = phrases.filter { it.custom }

    val isEmpty: Boolean get() = phrases.isEmpty()

    /** Adds a snippet (rejecting blanks and exact duplicates) and returns the new library. */
    fun add(text: String): ComposerPhraseLibraryV2 {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || phrases.any { it.text == trimmed }) return this
        val id = "custom-${nextCustomId()}"
        return copy(phrases = phrases + ComposerPhraseV2(id = id, text = trimmed, custom = true))
    }

    fun update(id: String, text: String): ComposerPhraseLibraryV2 {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return remove(id)
        return copy(
            phrases = phrases.map { if (it.id == id) it.copy(text = trimmed) else it },
        )
    }

    fun remove(id: String): ComposerPhraseLibraryV2 =
        copy(phrases = phrases.filterNot { it.id == id })

    /** Moves one phrase to [to]; both indices are clamped into the list. */
    fun move(from: Int, to: Int): ComposerPhraseLibraryV2 {
        if (from !in phrases.indices || to !in phrases.indices || from == to) return this
        val mutable = phrases.toMutableList()
        val moved = mutable.removeAt(from)
        mutable.add(to, moved)
        return copy(phrases = mutable)
    }

    /** Drops every custom phrase and restores the built-in set (lightdao's long-press reset). */
    fun reset(): ComposerPhraseLibraryV2 = copy(phrases = defaultPhrases())

    private fun nextCustomId(): Long = (custom.maxOfOrNull { it.id.substringAfterLast('-').toLongOrNull() ?: 0L } ?: 0L) + 1

    companion object {
        val Default: ComposerPhraseLibraryV2 = ComposerPhraseLibraryV2()

        /** Built-ins are the app's own kaomoji set, not a copy of another client's content. */
        fun defaultPhrases(): List<ComposerPhraseV2> = ThreadEmoticonDataV2.kaomoji
            .mapIndexed { index, text -> ComposerPhraseV2(id = "builtin-$index", text = text) }
    }
}

/** Local persistence of the reader's own phrases; null file means "session only". */
interface ComposerPhraseFileV2 {
    fun read(): String?

    fun write(json: String?)
}

/**
 * Turns the phrase library into its stored form and back.
 *
 * Only custom phrases are stored: the built-in set is code, so an app update can improve it
 * without a stored copy shadowing the new list. A malformed file is ignored (never crashes the
 * composer) and keeps the built-ins.
 */
class FileComposerPhraseStoreV2(
    private val file: ComposerPhraseFileV2? = platformComposerPhraseFileV2(),
) {
    fun load(): ComposerPhraseLibraryV2 {
        val raw = runCatching { file?.read() }.getOrNull()
        val texts = raw?.let(::decode).orEmpty()
        val custom = texts.mapIndexed { index, text ->
            ComposerPhraseV2(id = "custom-$index", text = text, custom = true)
        }
        return ComposerPhraseLibraryV2(
            phrases = ComposerPhraseLibraryV2.defaultPhrases() + custom,
        )
    }

    fun save(library: ComposerPhraseLibraryV2) {
        val target = file ?: return
        runCatching {
            val texts = library.custom.map { it.text }
            target.write(if (texts.isEmpty()) null else encode(texts))
        }
    }

    private fun decode(raw: String): List<String> = runCatching {
        JSON.decodeFromString(ListSerializer(String.serializer()), raw)
    }.getOrDefault(emptyList())

    private fun encode(texts: List<String>): String =
        JSON.encodeToString(ListSerializer(String.serializer()), texts)

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true }
    }
}

/** The platform file, or null on a target with no writable app directory. */
expect fun platformComposerPhraseFileV2(): ComposerPhraseFileV2?
