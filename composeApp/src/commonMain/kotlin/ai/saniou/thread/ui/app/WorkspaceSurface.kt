package ai.saniou.thread.ui.app

/**
 * The overlay surfaces the workspace can put above its shell.
 *
 * One at a time: opening another replaces it, and closing returns to the shell. Kept out of
 * [ThreadWorkspace] so the composable reads as state plus layers rather than an enum.
 */
internal enum class WorkspaceSurface { Login, Sources, Search, Profile, Tag }
