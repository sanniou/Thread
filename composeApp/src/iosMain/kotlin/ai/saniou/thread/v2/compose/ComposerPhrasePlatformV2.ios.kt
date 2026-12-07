package ai.saniou.thread.v2.compose

/**
 * iOS has no writable app directory handle in this slice; the library stays session-scoped
 * instead of claiming a save that did not happen.
 */
actual fun platformComposerPhraseFileV2(): ComposerPhraseFileV2? = null
