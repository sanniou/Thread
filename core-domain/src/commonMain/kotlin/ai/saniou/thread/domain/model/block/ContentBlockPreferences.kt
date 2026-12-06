package ai.saniou.thread.domain.model.block

import kotlinx.serialization.Serializable

/**
 * How a blocked row is presented (TiebaLite `hideBlockedContent`).
 *
 * - [Tip]: the row keeps its place and prints a 已屏蔽 strip with the rule that matched, plus a
 *   显示 button. This is the default because a floor that vanishes leaves the reader wondering
 *   whether the page broke.
 * - [Hidden]: the row is not laid out at all; the surface still reports how many it hid.
 *
 * Both modes never render the hidden body — the placeholder only ever carries the rule label.
 */
@Serializable
enum class BlockHideMode {
    TIP,
    HIDDEN,
}

/** Persisted block presentation settings; one object, one settings key. */
@Serializable
data class ContentBlockPreferences(
    val hideMode: BlockHideMode = BlockHideMode.TIP,
) {
    companion object {
        const val SETTINGS_KEY = "content_block_preferences_v1"
        val Default: ContentBlockPreferences = ContentBlockPreferences()
    }
}
