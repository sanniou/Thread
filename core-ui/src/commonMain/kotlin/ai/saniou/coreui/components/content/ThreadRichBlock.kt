package ai.saniou.coreui.components.content

import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Renders the block payloads [BodyRichContent] lifted out of a body.
 *
 * Each branch is a real render, not a label: a onebox becomes a tappable card, a mermaid
 * block becomes the diagram image served by mermaid.ink (the same server-side rendering the
 * reference uses, `CFluxDo/lib/utils/fluxdo_render_callbacks.dart:1780`), and math is drawn
 * by [ThreadMath]. The mermaid source stays one tap away, so a diagram the service cannot
 * render is still readable.
 */
@Composable
fun ThreadRichBlock(
    block: BodyRichBlock,
    modifier: Modifier = Modifier,
    /** 链接预览: a card when true, one compact link row when the reader turned previews off. */
    linkPreviews: Boolean = true,
) {
    when (block) {
        is BodyRichBlock.Onebox ->
            if (linkPreviews) OneboxCard(block, modifier) else OneboxLinkRow(block, modifier)
        is BodyRichBlock.Mermaid -> MermaidBlock(block, modifier)
        is BodyRichBlock.Math -> ThreadMath(
            tex = block.tex,
            display = block.display,
            modifier = modifier,
        )
    }
}

/**
 * The same onebox with previews off: the host and title stay reachable as one
 * accent link, so hiding the card never silently drops the URL the author posted.
 */
@Composable
private fun OneboxLinkRow(block: BodyRichBlock.Onebox, modifier: Modifier = Modifier) {
    val colors = ThreadTheme.colors
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { uriHandler.openUri(block.url) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
    ) {
        Text(
            text = "↗",
            style = ThreadTheme.typography.meta,
            color = colors.accent,
        )
        Text(
            text = block.title.ifBlank { block.host },
            style = ThreadTheme.typography.uiBody,
            color = colors.accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = block.host,
            style = ThreadTheme.typography.meta,
            color = colors.inkMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun OneboxCard(block: BodyRichBlock.Onebox, modifier: Modifier = Modifier) {
    val colors = ThreadTheme.colors
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceSunken)
            .clickable { uriHandler.openUri(block.url) }
            .padding(ThreadTheme.spacing.s3),
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!block.imageUrl.isNullOrBlank()) {
            ThreadImage(
                url = block.imageUrl,
                contentDescription = null,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(6.dp)),
                contentScale = ContentScale.Crop,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = block.title,
                style = ThreadTheme.typography.rowTitle,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = block.host,
                style = ThreadTheme.typography.meta,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!block.description.isNullOrBlank()) {
                Text(
                    text = block.description,
                    style = ThreadTheme.typography.uiBody,
                    color = colors.inkSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MermaidBlock(block: BodyRichBlock.Mermaid, modifier: Modifier = Modifier) {
    val colors = ThreadTheme.colors
    var showSource by remember(block.code) { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceSunken)
            .padding(ThreadTheme.spacing.s3),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Mermaid 图表",
                style = ThreadTheme.typography.meta,
                color = colors.inkSecondary,
            )
            TextButton(onClick = { showSource = !showSource }) {
                Text(if (showSource) "图表" else "源码")
            }
        }
        if (showSource) {
            Box(modifier = Modifier.fillMaxWidth().padding(2.dp)) {
                Text(
                    text = block.code,
                    style = ThreadTheme.typography.code,
                    color = colors.ink,
                    fontFamily = FontFamily.Monospace,
                )
            }
        } else {
            ThreadImage(
                url = mermaidImageUrl(block.code),
                contentDescription = "Mermaid 图表",
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

/**
 * mermaid.ink renders the diagram from base64url(utf8(code)); the same expression the
 * reference builds in `CFluxDo/lib/utils/fluxdo_render_callbacks.dart:1795`. Extracted so a
 * test can assert the exact URL without composing the block.
 */
@OptIn(ExperimentalEncodingApi::class)
internal fun mermaidImageUrl(code: String): String =
    "https://mermaid.ink/img/" + Base64.UrlSafe.encode(code.encodeToByteArray()) + "?theme=default"
