package ai.saniou.thread.feature.social

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeDot
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.feature.format.compactCountLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Test tag of the social timeline surface. */
const val SOCIAL_PAGE_TAG = "thread-social-page"

/**
 * T2 / 社交 — the social scope of the Feed destination.
 *
 * One flat row grammar (author · source · time, body excerpt, real interaction
 * counts), a 56dp header and a 40dp source-scope bar. Stateless: [state] comes
 * from [SocialStore] and every interaction is a [SocialEvent].
 *
 * Nothing here decides capabilities: [SocialPost.actions] already carries the
 * interactions the post permits *and* the repository can execute.
 */
@Composable
fun SocialPage(
    state: SocialState,
    onEvent: (SocialEvent) -> Unit,
    modifier: Modifier = Modifier,
    /** Pops back to the forum feed; null keeps the surface entry-free (previews). */
    onBack: (() -> Unit)? = null,
    /** Opens the "管理社交来源" sheet; null hides the entry (previews/tests). */
    onManageSources: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(SOCIAL_PAGE_TAG),
    ) {
        SocialHeader(state, onEvent, onBack)
        // The scope bar is the only source picker on phone as well; hiding it
        // would leave a multi-source timeline with no way to narrow the scope.
        SocialScopeBar(state, onEvent, onManageSources)
        val notice = state.notice
        if (notice != null) {
            SocialNotice(
                message = notice,
                onDismiss = { onEvent(SocialEvent.DismissNotice) },
            )
        }
        if (state.showsSourceFailures) {
            SocialSourceFailuresBanner(state, onEvent)
        }
        val banner = state.bannerMessage
        if (banner != null) {
            SocialInlineBanner(
                message = banner,
                onRetry = { onEvent(SocialEvent.Refresh) },
                onDismiss = { onEvent(SocialEvent.DismissBanner) },
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isInitialLoading -> SocialSkeleton()
                state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                    title = "加载社交动态失败",
                    message = state.errorMessage,
                    onRetry = { onEvent(SocialEvent.Retry) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                state.items.isEmpty() -> SocialEmpty(state, onEvent, onManageSources)
                else -> SocialList(state, onEvent)
            }
        }
    }
}

