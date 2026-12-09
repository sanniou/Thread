package ai.saniou.thread.feature.social

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadToastHost
import ai.saniou.coreui.components.primitives.rememberThreadToastHostState
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMediaKind
import ai.saniou.thread.feature.format.compactCountLabel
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
const val SOCIAL_DETAIL_TAG = "thread-social-detail"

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
fun SocialPostPage(
    state: SocialDetailState,
    onEvent: (SocialDetailEvent) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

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
            SocialDetailHeader(state, onEvent, onBack)
            val notice = state.notice
            if (notice != null) {
                SocialInlineBanner(
                    message = notice,
                    onRetry = { onEvent(SocialDetailEvent.OpenOriginal) },
                    onDismiss = { onEvent(SocialDetailEvent.DismissNotice) },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val post = state.post
                when {
                    state.phase == SocialDetailPhase.Loading -> Row(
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
                        onRetry = { onEvent(SocialDetailEvent.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    post == null -> SocialDetailMissing(state, onEvent)

                    else -> Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = spacing.s6, vertical = spacing.s5),
                        verticalArrangement = Arrangement.spacedBy(spacing.s4),
                    ) {
                        SocialDetailAuthor(post)
                        SocialDetailBody(post, onEvent)
                        SocialDetailInteractions(post, state, onEvent)
                        ThreadDivider()
                        SocialDetailReplies(state, onEvent)
                        if (state.parents.isNotEmpty()) {
                            ThreadDivider()
                            SocialDetailParents(state, onEvent)
                        }
                    }
                }
            }
            // The dock is pinned below the scroll area so the send button stays above the
            // IME; it renders only when the reducer holds an open, supported draft.
            SocialReplyComposerDock(state = state, onEvent = onEvent)
        }
        ThreadToastHost(state = toastHost)
    }
}

@Composable
private fun SocialDetailHeader(
    state: SocialDetailState,
    onEvent: (SocialDetailEvent) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    var menuOpen by remember { mutableStateOf(false) }
    val post = state.post

    ThreadPopoverMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false },
        items = buildList {
            if (state.canOpenOriginal) {
                add(
                    ThreadPopoverEntry.Item(
                        label = "打开原帖",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialDetailEvent.OpenOriginal)
                        },
                    ),
                )
            }
            if (state.canonicalUrl != null) {
                add(
                    ThreadPopoverEntry.Item(
                        label = "复制链接",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialDetailEvent.CopyLink)
                        },
                    ),
                )
                add(
                    ThreadPopoverEntry.Item(
                        label = "分享",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialDetailEvent.Share)
                        },
                    ),
                )
            }
        },
        anchor = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ThreadTheme.window.panes.headerHeight)
                    .padding(horizontal = spacing.s5),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                if (onBack != null) {
                    ThreadIconButton(
                        contentDescription = "返回社交动态",
                        onClick = onBack,
                        size = ThreadIconButtonSize.Compact,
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
                if (state.phase == SocialDetailPhase.Loading) ThreadSpinner(size = 16.dp)
                if (state.canOpenOriginal) {
                    ThreadIconButton(
                        contentDescription = "打开原帖",
                        onClick = { onEvent(SocialDetailEvent.OpenOriginal) },
                        size = ThreadIconButtonSize.Compact,
                    ) { Text("↗", style = typography.label) }
                }
                ThreadIconButton(
                    contentDescription = "动态操作",
                    onClick = { menuOpen = true },
                    size = ThreadIconButtonSize.Compact,
                ) { Text("⋯", style = typography.sectionTitle) }
            }
        },
    )
}

