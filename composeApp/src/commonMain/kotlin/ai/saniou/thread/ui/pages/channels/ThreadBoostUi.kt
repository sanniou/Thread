package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.thread.BoostComposer
import ai.saniou.thread.feature.thread.BoostRef
import ai.saniou.thread.feature.thread.ThreadBoost
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

internal const val BOOST_BLOCK_TAG = "boost-block"
internal const val BOOST_ADD_TAG = "boost-add"
internal const val BOOST_COMPOSER_TAG = "boost-composer"
internal const val BOOST_FLAG_TAG = "boost-flag-sheet"

/**
 * The Boost strip under a floor.
 *
 * Renders nothing when the floor has no boosts: an empty bordered box would claim the plugin
 * exists and nobody used it. Each row renders the server's cooked body through the same body
 * grammar as a post; delete/flag appear only when that row's own server flags allow them.
 */
@Composable
internal fun BoostBlock(
    post: ThreadPost,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (post.boosts.isEmpty()) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(BOOST_BLOCK_TAG)
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .background(colors.surfaceSunken)
            .padding(horizontal = spacing.s12, vertical = spacing.s8),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = "Boost",
                style = typography.label.copy(color = colors.inkMuted),
            )
            BasicText(
                text = post.boosts.size.toString(),
                style = typography.label.copy(color = colors.inkMuted),
            )
        }
        post.boosts.forEach { boost ->
            BoostRow(
                boost = boost,
                postId = post.id,
                deleting = boost.id in state.boostDeleting,
                menuOpen = state.boostMenuId == boost.id,
                onEvent = onEvent,
            )
        }
    }
}

@Composable
private fun BoostRow(
    boost: ThreadBoost,
    postId: String,
    deleting: Boolean,
    menuOpen: Boolean,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val ref = remember(postId, boost.id) { BoostRef(postId = postId, boostId = boost.id) }
    var expanded by remember(boost.id) { mutableStateOf(false) }
    val longBody = boost.body.length > 160
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(colors.accentSoft),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                ThreadAvatar(
                    name = boost.authorName,
                    size = 24.dp,
                    url = boost.avatarUrl.orEmpty(),
                )
                BasicText(
                    text = boost.authorName,
                    style = typography.label.copy(color = colors.inkSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (boost.alreadyFlagged) {
                    ThreadChip(
                        label = "已举报",
                        variant = ThreadChipVariant.Tag,
                    )
                }
                Box(Modifier.weight(1f))
                if (deleting) {
                    BasicText(
                        text = "删除中…",
                        style = typography.label.copy(color = colors.inkMuted),
                        maxLines = 1,
                    )
                } else if (boost.hasActions) {
                    Box {
                        ThreadIconButton(
                            contentDescription = "Boost 操作",
                            onClick = { onEvent(ThreadEvent.OpenBoostMenu(ref)) },
                            variant = ThreadIconButtonVariant.Plain,
                            size = ThreadIconButtonSize.Small,
                        ) {
                            ThreadIcon(name = ThreadIconName.More, size = ThreadLayout.iconSmall)
                        }
                        if (menuOpen) {
                            Popup(
                                onDismissRequest = { onEvent(ThreadEvent.DismissBoostMenu) },
                                properties = PopupProperties(focusable = true),
                            ) {
                                ThreadSurface(
                                    modifier = Modifier.width(168.dp),
                                    level = ThreadSurfaceLevel.Raised,
                                    contentPadding = spacing.s6,
                                ) {
                                    if (boost.canFlag && !boost.alreadyFlagged) {
                                        SimpleMenuRow("举报") {
                                            onEvent(ThreadEvent.DismissBoostMenu)
                                            onEvent(ThreadEvent.OpenBoostFlag(ref))
                                        }
                                    }
                                    if (boost.canDelete) {
                                        SimpleMenuRow("删除") {
                                            onEvent(ThreadEvent.RequestDeleteBoost(ref))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (boost.body.isNotBlank()) {
                ThreadRichBody(
                    source = boost.body,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = if (longBody && !expanded) 3 else Int.MAX_VALUE,
                    overflow = if (longBody && !expanded) TextOverflow.Ellipsis else TextOverflow.Clip,
                )
            }
            if (longBody) {
                ThreadButton(
                    text = if (expanded) "收起" else "展开",
                    onClick = { expanded = !expanded },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
            }
        }
    }
}

@Composable
internal fun SimpleMenuRow(label: String, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadLayout.minTouchTarget)
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.s12, vertical = spacing.s8),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            text = label,
            style = typography.body.copy(color = colors.ink),
        )
    }
}

@Composable
internal fun BoostComposerDialog(
    composer: BoostComposer,
    post: ThreadPost?,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    ThreadDialog(
        visible = true,
        onDismiss = { onEvent(ThreadEvent.DismissBoostComposer) },
        title = "发送 Boost",
        dismissContentDescription = "关闭 Boost 编辑",
        actions = {
            ThreadButton(
                text = "取消",
                onClick = { onEvent(ThreadEvent.DismissBoostComposer) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = !composer.sending,
            )
            ThreadButton(
                text = "发布",
                onClick = { onEvent(ThreadEvent.SubmitBoost) },
                size = ThreadButtonSize.Small,
                loading = composer.sending,
                enabled = composer.canSubmit,
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().testTag(BOOST_COMPOSER_TAG),
            verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            BasicText(
                text = post?.let { "${it.authorName} · #${it.floor ?: 1}" } ?: "推荐这条回复",
                style = typography.meta.copy(color = colors.inkMuted),
            )
            ThreadField(
                value = composer.text,
                onValueChange = { onEvent(ThreadEvent.BoostTextChanged(it)) },
                modifier = Modifier.fillMaxWidth(),
                type = ThreadFieldType.Multiline,
                label = "Boost 内容",
                placeholder = "一句话推荐这条回复（支持 Markdown / HTML）",
                helper = "发布后会显示在这条回复下方，所有人可见。",
                errorMessage = composer.error,
                enabled = !composer.sending,
                fieldContentDescription = "Boost 内容",
            )
        }
    }
}

@Composable
internal fun BoostFlagDialog(
    boost: ThreadBoost?,
    reasons: List<ai.saniou.thread.feature.thread.ReportReason>,
    loading: Boolean,
    error: String?,
    onEvent: (ThreadEvent) -> Unit,
    ref: BoostRef,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    var selectedId by remember(reasons) { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf("") }
    val selected = reasons.firstOrNull { it.id == selectedId }
    val messageMissing = selected?.requiresMessage == true && message.isBlank()
    ThreadDialog(
        visible = true,
        onDismiss = { if (!loading) onEvent(ThreadEvent.DismissBoostFlag) },
        title = "举报 Boost",
        dismissContentDescription = "关闭 Boost 举报",
        actions = {
            ThreadButton(
                text = "取消",
                onClick = { onEvent(ThreadEvent.DismissBoostFlag) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = !loading,
            )
            ThreadButton(
                text = "提交举报",
                onClick = {
                    selectedId?.let { id ->
                        onEvent(
                            ThreadEvent.SubmitBoostFlag(
                                ref = ref,
                                flagTypeId = id,
                                message = message.trim().takeIf(String::isNotBlank),
                            ),
                        )
                    }
                },
                size = ThreadButtonSize.Small,
                loading = loading,
                enabled = selectedId != null && !messageMissing && !loading,
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().testTag(BOOST_FLAG_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = boost?.let { "来自 ${it.authorName}" } ?: "这条 Boost",
                style = typography.meta.copy(color = colors.inkMuted),
            )
            if (reasons.isEmpty()) {
                BasicText(
                    text = if (loading) {
                        "正在加载举报理由…"
                    } else {
                        "没有可用的举报理由，暂时无法举报这条 Boost。"
                    },
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            } else {
                reasons.forEach { reason ->
                    ThreadChip(
                        label = reason.label,
                        selected = selectedId == reason.id,
                        onClick = { selectedId = reason.id },
                        enabled = !loading,
                    )
                }
            }
            ThreadField(
                value = message,
                onValueChange = { message = it },
                modifier = Modifier.fillMaxWidth(),
                type = ThreadFieldType.Multiline,
                label = if (selected?.requiresMessage == true) "补充说明" else "补充说明（可选）",
                placeholder = "说明举报原因",
                helper = if (selected?.requiresMessage == true) "该理由需要补充说明" else null,
                enabled = !loading,
            )
            error?.let { text ->
                BasicText(
                    text = text,
                    style = typography.meta.copy(color = colors.danger),
                )
            }
        }
    }
}

@Composable
internal fun BoostDeleteDialog(
    boost: ThreadBoost?,
    ref: BoostRef,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    ThreadDialog(
        visible = true,
        onDismiss = { onEvent(ThreadEvent.DismissDeleteBoost) },
        title = "删除这条 Boost？",
        dismissContentDescription = "关闭删除 Boost",
        actions = {
            ThreadButton(
                text = "取消",
                onClick = { onEvent(ThreadEvent.DismissDeleteBoost) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
            ThreadButton(
                text = "删除",
                onClick = { onEvent(ThreadEvent.ConfirmDeleteBoost(ref)) },
                variant = ThreadButtonVariant.Danger,
                size = ThreadButtonSize.Small,
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            ThreadHairline()
            BasicText(
                text = boost?.let { "来自 ${it.authorName}" } ?: "这条 Boost",
                style = ThreadTheme.typography.body.copy(color = colors.inkSecondary),
            )
        }
    }
}
