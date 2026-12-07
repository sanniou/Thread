package ai.saniou.coreui.v2.content

import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
 * Renders the block payloads [BodyRichContentV2] lifted out of a body.
 *
 * Each branch is a real render, not a label: a onebox becomes a tappable card, a mermaid
 * block becomes the diagram image served by mermaid.ink (the same server-side rendering the
 * reference uses, `CFluxDo/lib/utils/fluxdo_render_callbacks.dart:1780`), and math is drawn
 * by [ThreadMathV2]. The mermaid source stays one tap away, so a diagram the service cannot
 * render is still readable.
 */
@Composable
fun ThreadRichBlockV2(
    block: BodyRichBlockV2,
    modifier: Modifier = Modifier,
    /** 链接预览: a card when true, one compact link row when the reader turned previews off. */
    linkPreviews: Boolean = true,
) {
    when (block) {
        is BodyRichBlockV2.OneboxV2 ->
            if (linkPreviews) OneboxCardV2(block, modifier) else OneboxLinkRowV2(block, modifier)
        is BodyRichBlockV2.MermaidV2 -> MermaidBlockV2(block, modifier)
        is BodyRichBlockV2.MathV2 -> ThreadMathV2(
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
private fun OneboxLinkRowV2(block: BodyRichBlockV2.OneboxV2, modifier: Modifier = Modifier) {
    val colors = ThreadThemeV2.colors
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { uriHandler.openUri(block.url) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        Text(
            text = "↗",
            style = ThreadThemeV2.typography.meta,
            color = colors.accent,
        )
        Text(
            text = block.title.ifBlank { block.host },
            style = ThreadThemeV2.typography.uiBody,
            color = colors.accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = block.host,
            style = ThreadThemeV2.typography.meta,
            color = colors.inkMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun OneboxCardV2(block: BodyRichBlockV2.OneboxV2, modifier: Modifier = Modifier) {
    val colors = ThreadThemeV2.colors
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceSunken)
            .clickable { uriHandler.openUri(block.url) }
            .padding(ThreadThemeV2.spacing.s3),
        horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!block.imageUrl.isNullOrBlank()) {
            ThreadImageV2(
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
                style = ThreadThemeV2.typography.rowTitle,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = block.host,
                style = ThreadThemeV2.typography.meta,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!block.description.isNullOrBlank()) {
                Text(
                    text = block.description,
                    style = ThreadThemeV2.typography.uiBody,
                    color = colors.inkSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MermaidBlockV2(block: BodyRichBlockV2.MermaidV2, modifier: Modifier = Modifier) {
    val colors = ThreadThemeV2.colors
    var showSource by remember(block.code) { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceSunken)
            .padding(ThreadThemeV2.spacing.s3),
        verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Mermaid 图表",
                style = ThreadThemeV2.typography.meta,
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
                    style = ThreadThemeV2.typography.code,
                    color = colors.ink,
                    fontFamily = FontFamily.Monospace,
                )
            }
        } else {
            ThreadImageV2(
                url = mermaidImageUrlV2(block.code),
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
internal fun mermaidImageUrlV2(code: String): String =
    "https://mermaid.ink/img/" + Base64.UrlSafe.encode(code.encodeToByteArray()) + "?theme=default"
