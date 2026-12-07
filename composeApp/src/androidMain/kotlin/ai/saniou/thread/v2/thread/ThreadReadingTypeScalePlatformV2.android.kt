package ai.saniou.thread.v2.thread

/**
 * Android has no app-private directory handle in this slice, exactly like the composer phrase
 * file. Returning null keeps the in-thread size usable for the session; the control still
 * shows the live value, it just cannot promise it survives a restart.
 */
internal actual fun platformThreadReadingTypeScaleFileV2(): ThreadReadingTypeScaleFileV2? = null
