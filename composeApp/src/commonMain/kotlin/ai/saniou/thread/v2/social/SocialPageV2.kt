package ai.saniou.thread.v2.social

import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.v2.format.compactCountLabelV2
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
const val SOCIAL_PAGE_TAG = "v2-social-page"

/**
 * T2 / 社交 — the social scope of the Feed destination.
 *
 * One flat row grammar (author · source · time, body excerpt, real interaction
 * counts), a 56dp header and a 40dp source-scope bar. Stateless: [state] comes
 * from [SocialStoreV2] and every interaction is a [SocialEventV2].
 *
 * Nothing here decides capabilities: [SocialPostV2.actions] already carries the
 * interactions the post permits *and* the repository can execute.
 */
@Composable
fun SocialPageV2(
    state: SocialStateV2,
    onEvent: (SocialEventV2) -> Unit,
    modifier: Modifier = Modifier,
    /** Pops back to the forum feed; null keeps the surface entry-free (previews). */
    onBack: (() -> Unit)? = null,
    /** Opens the "管理社交来源" sheet; null hides the entry (previews/tests). */
    onManageSources: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(SOCIAL_PAGE_TAG),
    ) {
        SocialHeaderV2(state, onEvent, onBack)
        // The scope bar is the only source picker on phone as well; hiding it
        // would leave a multi-source timeline with no way to narrow the scope.
        SocialScopeBarV2(state, onEvent, onManageSources)
        val notice = state.notice
        if (notice != null) {
            SocialNoticeV2(
                message = notice,
                onDismiss = { onEvent(SocialEventV2.DismissNotice) },
            )
        }
        if (state.showsSourceFailures) {
            SocialSourceFailuresBannerV2(state, onEvent)
        }
        val banner = state.bannerMessage
        if (banner != null) {
            SocialInlineBannerV2(
                message = banner,
                onRetry = { onEvent(SocialEventV2.Refresh) },
                onDismiss = { onEvent(SocialEventV2.DismissBanner) },
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isInitialLoading -> SocialSkeletonV2()
                state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                    title = "加载社交动态失败",
                    message = state.errorMessage,
                    onRetry = { onEvent(SocialEventV2.Retry) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                state.items.isEmpty() -> SocialEmptyV2(state, onEvent, onManageSources)
                else -> SocialListV2(state, onEvent)
            }
        }
    }
}

