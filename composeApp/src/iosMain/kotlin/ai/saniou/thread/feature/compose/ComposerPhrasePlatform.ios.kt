package ai.saniou.thread.feature.compose

/**
 * iOS has no writable app directory handle in this slice; the library stays session-scoped
 * instead of claiming a save that did not happen.
 */
actual fun platformComposerPhraseFile(): ComposerPhraseFile? = null
