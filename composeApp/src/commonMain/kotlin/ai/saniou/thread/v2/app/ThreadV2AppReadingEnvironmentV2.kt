package ai.saniou.thread.v2.app

import ai.saniou.coreui.v2.content.BodyDisplayV2
import ai.saniou.coreui.v2.content.LocalBodyDisplayV2
import ai.saniou.thread.v2.settings.SettingsAppearanceV2
import ai.saniou.thread.v2.thread.LocalNestedTreePreferencesV2
import ai.saniou.thread.v2.thread.NestedTreePreferencesV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * Installs the reader's post-body and nested-tree preferences above every page.
 *
 * Both are composition locals rather than page parameters: the body renderer is
 * shared by the thread floor, the nested tree, the composer preview, search hits
 * and the article body, and the tree defaults are read by the tree surface only.
 * Providing them once where the shell composes its pages keeps every entry point
 * consistent with the Settings page that writes them.
 */
@Composable
fun ThreadV2AppReadingEnvironmentV2(
    appearance: SettingsAppearanceV2,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalBodyDisplayV2 provides BodyDisplayV2(
            panguSpacing = appearance.panguSpacing,
            showLinkPreviews = appearance.showLinkPreviews,
            emojiSize = appearance.emojiSize,
            showImages = appearance.showImages,
            showVideo = appearance.showVideo,
        ),
        LocalNestedTreePreferencesV2 provides NestedTreePreferencesV2(
            defaultExpanded = appearance.nestedTreeDefaultExpanded,
            autoLoadChildren = appearance.nestedTreeAutoLoad,
        ),
    ) {
        content()
    }
}
