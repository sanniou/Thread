package ai.saniou.thread.feature.update

/**
 * No in-app package opener on this platform.
 *
 * Android needs a `FileProvider` URI plus an `ACTION_VIEW` intent with a granted read
 * permission, and iOS has no user-installable package at all. `null` makes the update sheet hide
 * 打开安装包 instead of offering a button that cannot work.
 */
actual fun platformOpenFile(): (suspend (String) -> Result<String>)? = null
