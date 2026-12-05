package ai.saniou.thread.v2.social

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadToastHost
import ai.saniou.coreui.v2.primitives.rememberThreadToastHostState
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMediaKind
import ai.saniou.thread.v2.format.compactCountLabelV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Test tag of the social post reading pane. */
const val SOCIAL_DETAIL_TAG = "v2-social-detail"

/**
 * T4 / 社交 — one social post in the reading pane (`social/{source}/{id}`).
 *
 * The post, its "in reply to" chain and its replies come from the repository: the
 * cached read renders immediately, then the real conversation call
 * (`statuses/{id}/context` for ActivityPub) refines the reply list. A reply row
 * opens its own route, a parent row opens the cached parent route, and the
 * server's reply count stays a metric instead of standing in for the list.
 */
@Composable
fun SocialPostPageV2(
    state: SocialDetailStateV2,
    onEvent: (SocialDetailEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    // C19: a published reply confirms itself once. The host is presentational; the
    // toast itself is state (with its own sequence), so a re-render never replays it.
    val toastHost = rememberThreadToastHostState()
    val replyToast = state.replyToast
    LaunchedEffect(replyToast?.id) {
        if (replyToast != null) toastHost.show(replyToast.message)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .testTag(SOCIAL_DETAIL_TAG),
        ) {
            SocialDetailHeaderV2(state, onEvent, onBack)
            val notice = state.notice
            if (notice != null) {
                SocialInlineBannerV2(
                    message = notice,
                    onRetry = { onEvent(SocialDetailEventV2.OpenOriginal) },
                    onDismiss = { onEvent(SocialDetailEventV2.DismissNotice) },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val post = state.post
                when {
                    state.phase == SocialDetailPhaseV2.Loading -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.s5),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                    ) {
                        ThreadSpinner(size = 16.dp)
                        Text("正在读取动态…", style = typography.meta, color = colors.inkMuted)
                    }

                    state.errorMessage != null && post == null -> ThreadErrorState(
                        title = "加载动态失败",
                        message = state.errorMessage,
                        onRetry = { onEvent(SocialDetailEventV2.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    post == null -> SocialDetailMissingV2(state, onEvent)

                    else -> Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = spacing.s6, vertical = spacing.s5),
                        verticalArrangement = Arrangement.spacedBy(spacing.s4),
                    ) {
                        SocialDetailAuthorV2(post)
                        SocialDetailBodyV2(post, onEvent)
                        SocialDetailInteractionsV2(post, state, onEvent)
                        ThreadDivider()
                        SocialDetailRepliesV2(state, onEvent)
                        if (state.parents.isNotEmpty()) {
                            ThreadDivider()
                            SocialDetailParentsV2(state, onEvent)
                        }
                    }
                }
            }
            // The dock is pinned below the scroll area so the send button stays above the
            // IME; it renders only when the reducer holds an open, supported draft.
            SocialReplyComposerDockV2(state = state, onEvent = onEvent)
        }
        ThreadToastHost(state = toastHost)
    }
}

@Composable
private fun SocialDetailHeaderV2(
    state: SocialDetailStateV2,
    onEvent: (SocialDetailEventV2) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    var menuOpen by remember { mutableStateOf(false) }
    val post = state.post

    ThreadPopoverMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false },
        items = buildList {
            if (state.canOpenOriginal) {
                add(
                    ThreadPopoverEntryV2.Item(
                        label = "打开原帖",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialDetailEventV2.OpenOriginal)
                        },
                    ),
                )
            }
            if (state.canonicalUrl != null) {
                add(
                    ThreadPopoverEntryV2.Item(
                        label = "复制链接",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialDetailEventV2.CopyLink)
                        },
                    ),
                )
                add(
                    ThreadPopoverEntryV2.Item(
                        label = "分享",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialDetailEventV2.Share)
                        },
                    ),
                )
            }
        },
        anchor = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ThreadThemeV2.window.panes.headerHeight)
                    .padding(horizontal = spacing.s5),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                if (onBack != null) {
                    ThreadIconButton(
                        contentDescription = "返回社交动态",
                        onClick = onBack,
                        size = ThreadIconButtonSizeV2.Compact,
                    ) { Text("‹", style = typography.sectionTitle) }
                }
                Text(
                    text = post?.sourceName ?: "社交动态",
                    style = typography.sectionTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.weight(1f))
                if (state.phase == SocialDetailPhaseV2.Loading) ThreadSpinner(size = 16.dp)
                if (state.canOpenOriginal) {
                    ThreadIconButton(
                        contentDescription = "打开原帖",
                        onClick = { onEvent(SocialDetailEventV2.OpenOriginal) },
                        size = ThreadIconButtonSizeV2.Compact,
                    ) { Text("↗", style = typography.label) }
                }
                ThreadIconButton(
                    contentDescription = "动态操作",
                    onClick = { menuOpen = true },
                    size = ThreadIconButtonSizeV2.Compact,
                ) { Text("⋯", style = typography.sectionTitle) }
            }
        },
    )
}

