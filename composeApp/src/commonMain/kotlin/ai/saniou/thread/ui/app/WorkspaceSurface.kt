package ai.saniou.thread.ui.app

/**
 * The overlay surfaces the workspace can put above its shell.
 *
 * One at a time: opening another replaces it, and closing returns to the shell. Kept out of
 * [ThreadWorkspace] so the composable reads as state plus layers rather than an enum.
 */
internal sealed interface WorkspaceSurface {
    data object Login : WorkspaceSurface
    data object Sources : WorkspaceSurface
    data object Search : WorkspaceSurface
    data object Profile : WorkspaceSurface
    data object Tag : WorkspaceSurface

    /** The in-app browser on [url]; opened from the link policy or the clipboard offer. */
    data class Browser(val url: String) : WorkspaceSurface
}
