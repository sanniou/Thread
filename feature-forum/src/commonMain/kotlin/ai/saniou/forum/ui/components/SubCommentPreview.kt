package ai.saniou.forum.ui.components

import ai.saniou.coreui.theme.Dimens
import ai.saniou.thread.domain.model.forum.Comment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.view_more_replies

/**
 * 主帖每楼部分楼中楼预览（对标原贴吧 / TiebaLite）。
 * 有 preview 时展示前 N 条；仅有 count 时展示入口条。
 */
@Composable
fun SubCommentPreview(
    subComments: List<Comment>,
    totalCount: Int,
    onViewMoreClick: () -> Unit,
    onCommentClick: (Comment) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (subComments.isEmpty() && totalCount <= 0) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onViewMoreClick),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Spacer(
                modifier = Modifier
                    .width(3.dp)
                    .height(
                        when {
                            subComments.isEmpty() -> 28.dp
                            else -> ((subComments.size.coerceAtMost(3) * 22) + 28).dp
                        },
                    )
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                subComments.take(3).forEach { comment ->
                    SubCommentItem(
                        comment = comment,
                        onClick = { onCommentClick(comment) },
                    )
                }

                val displayCount = totalCount.coerceAtLeast(subComments.size)
                if (displayCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clickable(onClick = onViewMoreClick)
                            .padding(vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.height(14.dp).width(14.dp),
                        )
                        Text(
                            text = if (subComments.isEmpty()) {
                                stringResource(Res.string.view_more_replies)
                            } else if (displayCount > subComments.size) {
                                stringResource(Res.string.view_more_replies) + " · $displayCount"
                            } else {
                                stringResource(Res.string.view_more_replies)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubCommentItem(
    comment: Comment,
    onClick: () -> Unit,
) {
    Text(
        text = buildAnnotatedString {
            withStyle(
                style = SpanStyle(
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                val name = comment.author.name.ifBlank { comment.author.id }
                append(name)
                if (comment.isPo) {
                    append(" · PO")
                }
                append("  ")
            }
            withStyle(
                style = SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant),
            ) {
                // 预览行去掉简单 HTML 标签，避免楼中楼预览出现 <img>/<a>
                val plain = comment.content
                    .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                append(plain)
            }
        },
        style = MaterialTheme.typography.bodySmall,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 1.dp),
    )
}
