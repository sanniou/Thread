package ai.saniou.thread.feature.compose

/**
 * Android has no app-private directory handle in this slice.
 *
 * Returning null keeps the phrase library usable for the session and makes the panel say
 * "仅本次运行" instead of pretending a save that never happened. Wiring a real file needs an
 * application Context, which this module does not hold.
 */
actual fun platformComposerPhraseFile(): ComposerPhraseFile? = null
