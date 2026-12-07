package ai.saniou.thread.v2.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The phrase library's edit rules and its on-disk form.
 *
 * Built-ins are code, so only custom phrases are stored; these tests pin that, the
 * duplicate/blank rejection, drag-move semantics and reset.
 */
class ComposerPhrasesV2Test {

    private class MemoryFile(var content: String? = null) : ComposerPhraseFileV2 {
        var writes: Int = 0

        override fun read(): String? = content

        override fun write(json: String?) {
            content = json
            writes += 1
        }
    }

    @Test
    fun addTrimsRejectsBlanksAndExactDuplicates() {
        val base = ComposerPhraseLibraryV2.Default

        val added = base.add("  晚上好  ")
        assertEquals("晚上好", added.custom.single().text)

        assertEquals(added, added.add("晚上好"))
        assertEquals(added, added.add("   "))
    }

    @Test
    fun updateToBlankRemovesThePhraseAndResetRestoresOnlyBuiltIns() {
        val added = ComposerPhraseLibraryV2.Default.add("A").add("B")
        val id = added.custom.first().id

        val blanked = added.update(id, "  ")
        assertEquals(listOf("B"), blanked.custom.map { it.text })

        val reset = blanked.reset()
        assertTrue(reset.custom.isEmpty())
        assertEquals(ComposerPhraseLibraryV2.defaultPhrases(), reset.phrases)
    }

    @Test
    fun moveReordersWithoutLosingTheEditedIdentity() {
        val added = ComposerPhraseLibraryV2.Default.add("A").add("B").add("C")
        val firstCustom = added.phrases.indexOfFirst { it.custom }

        val moved = added.move(firstCustom + 2, firstCustom)

        assertEquals(listOf("C", "A", "B"), moved.custom.map { it.text })
        assertEquals("C", moved.custom.first().text)
    }

    @Test
    fun saveWritesOnlyCustomPhrasesAndLoadPutsThemAfterBuiltIns() {
        val file = MemoryFile()
        val store = FileComposerPhraseStoreV2(file)
        val library = ComposerPhraseLibraryV2.Default.add("自定义一")

        store.save(library)

        val raw = file.content
        assertNotNull(raw)
        assertTrue(raw.contains("自定义一"), raw)
        assertFalse(raw.contains(ComposerPhraseLibraryV2.defaultPhrases().first().text), raw)

        val loaded = store.load()
        assertEquals(ComposerPhraseLibraryV2.defaultPhrases().size + 1, loaded.phrases.size)
        assertEquals("自定义一", loaded.custom.single().text)
        assertEquals(ComposerPhraseLibraryV2.defaultPhrases(), loaded.phrases.dropLast(1))
    }

    @Test
    fun anEmptyLibraryClearsTheStoredFileAndMalformedJsonKeepsBuiltIns() {
        val file = MemoryFile("[\"旧\"]")
        val store = FileComposerPhraseStoreV2(file)

        store.save(ComposerPhraseLibraryV2.Default)
        assertEquals(null, file.content)

        file.content = "{not json"
        val loaded = store.load()
        assertTrue(loaded.custom.isEmpty(), "a corrupt file must not crash or invent phrases")
        assertEquals(ComposerPhraseLibraryV2.defaultPhrases(), loaded.phrases)
    }

    @Test
    fun aTargetWithoutAFileKeepsTheLibraryInMemoryOnly() {
        val store = FileComposerPhraseStoreV2(file = null)

        store.save(ComposerPhraseLibraryV2.Default.add("X"))

        assertEquals(ComposerPhraseLibraryV2.defaultPhrases(), store.load().phrases)
    }
}
