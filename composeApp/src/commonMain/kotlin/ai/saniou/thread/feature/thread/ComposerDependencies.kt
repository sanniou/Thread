package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.feature.compose.ComposerPerson
import ai.saniou.thread.feature.compose.ComposerPhraseLibrary

/**
 * Composer extras the reply dock needs beyond the thread read/write port.
 *
 * Defaults keep existing hosts compiling: media falls back to the image picker, phrases are
 * the in-memory built-ins, and an autocomplete query answers empty rather than failing.
 */
interface ComposerDependencies {
    /** Audio/video picker; single-image sources keep the image picker. */
    suspend fun pickMedia(): PostAttachment?

    /** Local phrase library; the default keeps the built-ins only. */
    suspend fun loadComposerPhrases(): ComposerPhraseLibrary = ComposerPhraseLibrary.Default

    suspend fun saveComposerPhrases(library: ComposerPhraseLibrary) = Unit

    /** `@` autocomplete through the source's search connector; none means no suggestions. */
    suspend fun searchComposerPeople(
        sourceId: String,
        query: String,
    ): Result<List<ComposerPerson>> = Result.success(emptyList())

    /** `#` autocomplete through the source's tag endpoint. */
    suspend fun searchComposerTags(
        sourceId: String,
        query: String,
    ): Result<List<String>> = Result.success(emptyList())
}
