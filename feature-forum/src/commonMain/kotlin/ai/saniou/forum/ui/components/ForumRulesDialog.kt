package ai.saniou.forum.ui.components

import ai.saniou.coreui.widgets.SaniouTextButton
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.topic_loading_rules
import thread.feature_forum.generated.resources.topic_rules_close
import thread.feature_forum.generated.resources.topic_rules_dialog_title
import thread.feature_forum.generated.resources.topic_rules_empty

/**
 * Read-only forum rules dialog shared by the forum list header and forum profile.
 * Rendering is intentionally plain text: rules arrive as protobuf blocks, not HTML.
 */
@Composable
fun ForumRulesDialog(
    rules: ForumRuleDetail?,
    isLoading: Boolean,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = rules?.title?.takeIf { it.isNotBlank() }
                    ?: stringResource(Res.string.topic_rules_dialog_title),
            )
        },
        text = {
            Text(
                text = rulesBody(rules, isLoading),
                modifier = Modifier.verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            SaniouTextButton(
                onClick = onDismiss,
                text = stringResource(Res.string.topic_rules_close),
            )
        },
    )
}

@Composable
internal fun rulesBody(rules: ForumRuleDetail?, isLoading: Boolean): String {
    val loading = stringResource(Res.string.topic_loading_rules)
    val empty = stringResource(Res.string.topic_rules_empty)
    return buildString {
        if (isLoading) {
            append(loading)
        } else if (rules == null) {
            append(empty)
        } else {
            if (rules.preface.isNotBlank()) {
                append(rules.preface.trim())
                append("\n\n")
            }
            if (rules.rules.isEmpty()) {
                append(empty)
            } else {
                rules.rules.forEachIndexed { index, item ->
                    if (index > 0) append("\n\n")
                    if (item.title.isNotBlank()) {
                        append(item.title.trim())
                        append('\n')
                    }
                    if (item.content.isNotBlank()) {
                        append(item.content.trim())
                    }
                }
            }
            if (rules.publishTime.isNotBlank()) {
                append("\n\n")
                append(rules.publishTime)
            }
        }
    }
}
