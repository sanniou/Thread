package ai.saniou.coreui.patterns

import ai.saniou.coreui.atoms.ThreadDivider
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadTextStyles
import ai.saniou.coreui.interaction.ThreadShortcut
import ai.saniou.coreui.interaction.threadShortcutHost
import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.layout.ThreadWindowWidthClass
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.core_ui.generated.resources.Res
import thread.core_ui.generated.resources.action_back
import thread.core_ui.generated.resources.state_open_navigation

/**
 * The single page skeleton.
 *
 * Owns: optional back/menu affordance, eyebrow/title/subtitle/meta block,
 * trailing actions, bottom bar, Escape-to-back, page padding and the content
 * max width derived from [LocalThreadWindowInfo] plus `MaterialTheme.spacing`.
 * Feature pages must not build their own header rows.
 *
 * [content] receives the page padding (horizontal/vertical) so a `LazyColumn`
 * inside the page can apply it as content padding instead of per-item padding.
 */
@Composable
fun ThreadScreenScaffold(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    subtitle: String? = null,
    meta: String? = null,
    onBack: (() -> Unit)? = null,
    onMenu: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    contentMaxWidth: Dp? = null,
    contentPadding: PaddingValues? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val window = LocalThreadWindowInfo.current
    val pagePadding = contentPadding ?: PaddingValues(
        horizontal = spacing.pageHorizontal,
        vertical = spacing.pageVertical,
    )
    val maxWidth = contentMaxWidth ?: when (window.widthClass) {
        ThreadWindowWidthClass.Compact -> Dp.Unspecified
        ThreadWindowWidthClass.Medium -> 960.dp
        ThreadWindowWidthClass.Expanded -> 1120.dp
        ThreadWindowWidthClass.Large -> 1200.dp
    }
    val escapeModifier = if (onBack != null) {
        Modifier.threadShortcutHost(ThreadShortcut(Key.Escape, command = false, action = onBack))
    } else {
        Modifier
    }

    Scaffold(
        modifier = modifier.then(escapeModifier),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ThreadScreenHeader(
                title = title,
                eyebrow = eyebrow,
                subtitle = subtitle,
                meta = meta,
                onBack = onBack,
                onMenu = onMenu,
                actions = actions,
            )
        },
        bottomBar = bottomBar,
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier
                    .then(if (maxWidth == Dp.Unspecified) Modifier.fillMaxWidth() else Modifier.widthIn(max = maxWidth))
                    .fillMaxWidth(),
            ) {
                content(pagePadding)
            }
        }
    }
}

@Composable
private fun ThreadScreenHeader(
    title: String,
    eyebrow: String?,
    subtitle: String?,
    meta: String?,
    onBack: (() -> Unit)?,
    onMenu: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val textStyles = MaterialTheme.threadTextStyles
    val backLabel = stringResource(Res.string.action_back)
    val menuLabel = stringResource(Res.string.state_open_navigation)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .semantics { paneTitle = title },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.pageHorizontal, vertical = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            if (onBack != null) {
                ThreadIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = backLabel,
                    onClick = onBack,
                    variant = ThreadIconButtonVariant.Ghost,
                )
            }
            if (onMenu != null) {
                ThreadIconButton(
                    icon = Icons.Filled.Menu,
                    contentDescription = menuLabel,
                    onClick = onMenu,
                    variant = ThreadIconButtonVariant.Ghost,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                if (eyebrow != null) {
                    Text(
                        text = eyebrow,
                        style = textStyles.caption,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = title,
                    style = textStyles.pageTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = textStyles.body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (meta != null) {
                    Text(
                        text = meta,
                        style = textStyles.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                content = actions,
            )
        }
        ThreadDivider()
    }
}
