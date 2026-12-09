package ai.saniou.thread.feature.thread

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf

/**
 * Reader defaults for the nested-tree surface (Settings -> 阅读 -> 树形话题).
 *
 * These are composition defaults, not tree state: [NestedTreeState] still owns
 * which nodes are expanded right now. [defaultExpanded] seeds the first roots page;
 * [autoLoadChildren] decides whether expanding a node immediately asks the server
 * for its first child page or waits for the reader's explicit "读取回复" tap.
 *
 * The default matches the pre-setting behaviour (collapsed, expanding loads), so a
 * host that does not provide the local -- previews and most tests -- is unchanged.
 */
@Immutable
data class NestedTreePreferences(
    val defaultExpanded: Boolean = false,
    val autoLoadChildren: Boolean = true,
)

val LocalNestedTreePreferences = compositionLocalOf { NestedTreePreferences() }
