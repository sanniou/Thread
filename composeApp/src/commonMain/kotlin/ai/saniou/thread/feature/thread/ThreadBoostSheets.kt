package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

internal const val BOOST_COMPOSER_TAG = "boost-composer"
internal const val BOOST_FLAG_TAG = "boost-flag-sheet"

/**
 * Boost composer sheet.
 *
 * The text field is the only control; the server's own limit is enforced by the connector, not
 * guessed here (the reference client's "16 visible chars" is a *local* hint that turns a boost
 * into a reply draft, not a server rule, so it is deliberately not reproduced). A server error
 * is printed inside the sheet and the draft is kept: the reader retries instead of retyping.
 */
@Composable
internal fun BoostComposerSheet(
    composer: BoostComposer,
    post: ThreadPost?,
    onTextChanged: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    ThreadSheetScaffold(
        title = "发送 Boost",
        subtitle = post?.let { it.authorName + (it.floor?.let { floor -> " · #$floor" } ?: "") }
            ?: "推荐这条回复",
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !composer.sending,
            )
            ThreadButton(
                onClick = onSubmit,
                text = "发布",
                size = ThreadButtonSize.Compact,
                loading = composer.sending,
                enabled = composer.canSubmit,
            )
        },
    ) {
        ThreadTextField(
            value = composer.text,
            onValueChange = onTextChanged,
            label = "Boost 内容",
            placeholder = "一句话推荐这条回复（支持 Markdown / HTML）",
            helper = "发布后会显示在这条回复下方，所有人可见。",
            error = composer.error,
            singleLine = false,
            enabled = !composer.sending,
            imeAction = ImeAction.Send,
            appearance = ThreadTextFieldAppearance.Boxed,
            modifier = Modifier
                .padding(top = spacing.s3)
                .testTag(BOOST_COMPOSER_TAG),
        )
    }
}

/**
 * Boost flag sheet.
 *
 * [reasons] are the site's own post-action types (`post_action_types.json`) filtered to flags,
 * which is exactly what `flag_type_id` refers to; the sheet never invents a reason id. When the
 * list is empty the sheet says so and keeps submit disabled — sending a guessed id would flag
 * the boost for a reason the reader never chose.
 *
 * The boost id is not editable and not shown: it is the target, not a choice.
 */
@Composable
internal fun BoostFlagSheet(
    boost: ThreadBoost?,
    reasons: List<ReportReason>,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (flagTypeId: Int, message: String?) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    // No default selection: a pre-selected reason turns a stray tap on submit into a report
    // the reader never chose.
    var selectedId by remember(reasons) { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf("") }
    val selected = reasons.firstOrNull { it.id == selectedId }
    val messageMissing = selected?.requiresMessage == true && message.isBlank()

    ThreadSheetScaffold(
        title = "举报 Boost",
        subtitle = boost?.let { "来自 ${it.authorName}" } ?: "这条 Boost",
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !loading,
            )
            ThreadButton(
                onClick = {
                    val id = selectedId
                    if (id != null) onSubmit(id, message.trim().takeIf(String::isNotBlank))
                },
                text = "提交举报",
                size = ThreadButtonSize.Compact,
                loading = loading,
                enabled = selectedId != null && !messageMissing && !loading,
            )
        },
    ) {
        Row(Modifier.padding(top = spacing.s3).testTag(BOOST_FLAG_TAG)) {
            Text(text = "举报理由", style = typography.uiBody, color = colors.inkSecondary)
        }
        if (reasons.isEmpty()) {
            Text(
                text = if (loading) {
                    "正在加载举报理由…"
                } else {
                    "没有可用的举报理由，暂时无法举报这条 Boost。"
                },
                style = typography.meta,
                color = colors.inkMuted,
                modifier = Modifier.padding(vertical = spacing.s2),
            )
        } else {
            reasons.forEach { reason ->
                ThreadChip(
                    label = reason.label,
                    onClick = { selectedId = reason.id },
                    selected = selectedId == reason.id,
                    enabled = !loading,
                    modifier = Modifier.padding(vertical = spacing.s1),
                )
            }
        }
        ThreadTextField(
            value = message,
            onValueChange = { message = it },
            label = if (selected?.requiresMessage == true) "补充说明" else "补充说明（可选）",
            placeholder = "说明举报原因",
            helper = if (selected?.requiresMessage == true) "该理由需要补充说明" else null,
            singleLine = false,
            enabled = !loading,
            maxLength = 500,
            appearance = ThreadTextFieldAppearance.Boxed,
            modifier = Modifier.padding(top = spacing.s3),
        )
        error?.let { text ->
            Text(
                text = text,
                style = typography.meta,
                color = colors.danger,
                modifier = Modifier.padding(top = spacing.s2),
            )
        }
    }
}

/**
 * Delete confirmation for one boost.
 *
 * A sheet rather than an immediate delete: the reference client confirms too, and a boost is
 * user-written content that a stray tap should not destroy.
 */
@Composable
internal fun BoostDeleteDialog(
    boost: ThreadBoost?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "删除这条 Boost？",
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = onConfirm,
                text = "删除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Row(
            modifier = Modifier.padding(vertical = spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = boost?.let { "来自 ${it.authorName}" } ?: "这条 Boost",
                style = ThreadTheme.typography.uiBody,
                color = colors.inkSecondary,
            )
        }
    }
}
