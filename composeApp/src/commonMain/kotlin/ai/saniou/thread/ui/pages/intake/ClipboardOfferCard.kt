package ai.saniou.thread.ui.pages.intake

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.intake.ClipboardOffer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val CLIPBOARD_OFFER_TAG = "thread-clipboard-offer"
internal const val CLIPBOARD_OFFER_OPEN_TAG = "thread-clipboard-offer-open"
internal const val CLIPBOARD_OFFER_DISMISS_TAG = "thread-clipboard-offer-dismiss"
internal const val CLIPBOARD_OFFER_SUPPRESS_TAG = "thread-clipboard-offer-suppress"

/**
 * The non-blocking clipboard offer.
 *
 * It is an overlay card, not a sheet: the user did not ask for it, so it must not
 * steal focus or cover content. Three actions, each with a distinct consequence:
 * 打开 opens the link, 取消 closes the card for this session, 不再提示 also
 * remembers the link forever (persisted, see the intake reducer).
 */
@Composable
fun ClipboardOfferCard(
    offer: ClipboardOffer,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    onSuppress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadSurface(
        modifier = modifier
            .widthIn(max = 420.dp)
            .testTag(CLIPBOARD_OFFER_TAG),
        level = ThreadSurfaceLevel.Raised,
        contentPadding = spacing.s12,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = "剪贴板中有链接",
                style = typography.bodyStrong.copy(color = colors.ink),
            )
            BasicText(
                text = offer.url,
                style = typography.meta.copy(color = colors.inkSecondary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.s4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadButton(
                    onClick = onOpen,
                    text = "打开",
                    variant = ThreadButtonVariant.Primary,
                    size = ThreadButtonSize.Small,
                    modifier = Modifier.testTag(CLIPBOARD_OFFER_OPEN_TAG),
                )
                ThreadButton(
                    onClick = onDismiss,
                    text = "取消",
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    modifier = Modifier.testTag(CLIPBOARD_OFFER_DISMISS_TAG),
                )
                ThreadButton(
                    onClick = onSuppress,
                    text = "不再提示",
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    modifier = Modifier.testTag(CLIPBOARD_OFFER_SUPPRESS_TAG),
                )
            }
        }
    }
}
