package ai.saniou.forum.ui.components

import ai.saniou.coreui.atoms.ThreadAvatar
import ai.saniou.coreui.atoms.ThreadAvatarSize
import ai.saniou.coreui.foundation.spacing
import ai.saniou.thread.domain.model.forum.Author
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.label_anonymous

/**
 * Author row shared by hero cards, replies and sub-comments.
 *
 * Uses [ThreadAvatar] so every surface renders the same avatar scale and
 * fallback, and exposes the name as a single click target.
 */
@Composable
fun ThreadAuthor(
    author: Author,
    threadTime: String,
    isPo: Boolean = false,
    avatarUrl: String? = null,
    onClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    badges: @Composable (() -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    val anonymous = stringResource(Res.string.label_anonymous)
    val displayName = remember(author.name, author.id, anonymous) {
        author.name.takeIf { it.isNotBlank() && it != anonymous } ?: author.id.ifBlank { anonymous }
    }
    val clickModifier = if (onClick != null) {
        Modifier.clickable(role = Role.Button) { onClick(author.id) }
    } else {
        Modifier
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        ThreadAvatar(
            contentDescription = displayName,
            modifier = clickModifier.then(Modifier.minimumInteractiveComponentSize()),
            url = avatarUrl,
            name = displayName,
            size = ThreadAvatarSize.Md,
        )

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .then(clickModifier),
                )
                if (isPo) {
                    PoTag(isPo = true)
                }
                badges?.invoke()
            }

            Text(
                text = threadTime,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
