package ai.saniou.forum.ui.components

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadChipVariant
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadTextStyles
import ai.saniou.coreui.widgets.AdaptiveModal
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.action_cancel
import thread.feature_forum.generated.resources.report_reason_abuse
import thread.feature_forum.generated.resources.report_reason_ad
import thread.feature_forum.generated.resources.report_reason_illegal
import thread.feature_forum.generated.resources.report_reason_other
import thread.feature_forum.generated.resources.report_reason_porn
import thread.feature_forum.generated.resources.report_submit
import thread.feature_forum.generated.resources.report_subtitle
import thread.feature_forum.generated.resources.report_title

/** Local report reasons. Sources may ignore the id; Tieba only uses it as guidance. */
enum class ReportReason(val id: String, val labelRes: StringResource) {
    AD("ad", Res.string.report_reason_ad),
    PORN("porn", Res.string.report_reason_porn),
    ILLEGAL("illegal", Res.string.report_reason_illegal),
    ABUSE("abuse", Res.string.report_reason_abuse),
    OTHER("other", Res.string.report_reason_other),
}

/**
 * Reason chooser shown before a non-admin report request.
 *
 * For Tieba the reason is guidance only: `checkjubao` returns the official report
 * page, where the final reason is submitted. Other sources may carry the id
 * through [ai.saniou.thread.domain.source.ReportTarget.reasonId].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportReasonDialog(
    isSubmitting: Boolean = false,
    onDismiss: () -> Unit,
    onSubmit: (ReportReason) -> Unit,
) {
    var selected by remember { mutableStateOf(ReportReason.AD) }
    val spacing = MaterialTheme.spacing
    AdaptiveModal(onDismissRequest = onDismiss, paneTitle = stringResource(Res.string.report_title)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Text(
                text = stringResource(Res.string.report_title),
                style = MaterialTheme.threadTextStyles.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(Res.string.report_subtitle),
                style = MaterialTheme.threadTextStyles.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                ReportReason.entries.forEach { reason ->
                    ThreadChip(
                        label = stringResource(reason.labelRes),
                        onClick = { selected = reason },
                        variant = ThreadChipVariant.Filter,
                        selected = selected == reason,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadButton(
                    onClick = onDismiss,
                    text = stringResource(Res.string.action_cancel),
                    variant = ThreadButtonVariant.Ghost,
                    enabled = !isSubmitting,
                )
                ThreadButton(
                    onClick = { onSubmit(selected) },
                    text = stringResource(Res.string.report_submit),
                    variant = ThreadButtonVariant.Primary,
                    loading = isSubmitting,
                    enabled = !isSubmitting,
                )
            }
        }
    }
}
