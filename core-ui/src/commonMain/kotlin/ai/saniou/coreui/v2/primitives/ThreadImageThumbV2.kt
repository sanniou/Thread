package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * Thumbnail that opens a [ThreadImageViewerV2].
 *
 * The image itself is decorative (`contentDescription = null`); the clickable
 * container carries the single description and button role, so accessibility
 * sees one actionable node instead of an image nested inside a click target.
 */
@Composable
fun ThreadImageThumbV2(
    item: ThreadMediaItemV2,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val colors = ThreadThemeV2.colors
    val radii = ThreadThemeV2.radii
    val description = contentDescription ?: item.description ?: "Open image"
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .sizeIn(
                minWidth = ThreadMinTouchTargetV2,
                minHeight = ThreadMinTouchTargetV2,
            )
            .clip(RoundedCornerShape(radii.sm))
            .background(colors.surfaceSunken)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClickLabel = "Open image",
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = description },
    ) {
        ThreadImageV2(
            url = item.thumbnailUrl ?: item.url,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}
