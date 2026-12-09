package ai.saniou.thread.feature.intake

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSurface
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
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
 * remembers the link forever (persisted, see [ClipboardIntakeReducer]).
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
    ThreadSurface(
        modifier = modifier
            .widthIn(max = 420.dp)
            .testTag(CLIPBOARD_OFFER_TAG),
        color = colors.surfaceOverlay,
        borderColor = colors.controlLine,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = ThreadTheme.spacing.s5,
                vertical = ThreadTheme.spacing.s4,
            ),
            verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s3),
        ) {
            Text(
                text = "剪贴板中有链接",
                style = ThreadTheme.typography.rowTitle,
                color = colors.ink,
            )
            Text(
                text = offer.url,
                style = ThreadTheme.typography.code,
                color = colors.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadButton(
                    onClick = onOpen,
                    text = "打开",
                    variant = ThreadButtonVariant.Primary,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag(CLIPBOARD_OFFER_OPEN_TAG),
                )
                ThreadButton(
                    onClick = onDismiss,
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag(CLIPBOARD_OFFER_DISMISS_TAG),
                )
                ThreadButton(
                    onClick = onSuppress,
                    text = "不再提示",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag(CLIPBOARD_OFFER_SUPPRESS_TAG),
                )
            }
        }
    }
}
