package ai.saniou.thread.feature.browser

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.links.linkHost
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val BROWSER_PAGE_TAG = "thread-browser-page"
internal const val BROWSER_ADDRESS_TAG = "thread-browser-address"
internal const val BROWSER_OPEN_SYSTEM_TAG = "thread-browser-open-system"
internal const val BROWSER_UNSUPPORTED_TAG = "thread-browser-unsupported"

/**
 * The in-app browser destination.
 *
 * A real page, not an overlay: Back returns to what the user was reading. It owns
 * an address field (typing a host navigates, a `javascript:`/`file:` address is
 * refused), a reload, and one honest escape hatch — 在浏览器中打开 hands the
 * current URL to the OS handler.
 *
 * There is no bookmark, history or download affordance because nothing behind
 * them is implemented: `compose-webview` 2.0.3 on desktop exposes no download API
 * and this page keeps no persisted history, so those buttons would do nothing.
 */
@Composable
fun BrowserPage(
    initialUrl: String,
    onOpenExternal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val supported = rememberInAppBrowserSupported()
    var state by remember(initialUrl) {
        mutableStateOf(
            BrowserState(
                url = normalizeBrowserAddress(initialUrl) ?: initialUrl,
            ),
        )
    }
    // Bumped by 重新加载 so the platform surface is recreated with a fresh engine.
    var reloadToken by remember { mutableStateOf(0) }

    // What 在浏览器中打开 hands over: the address the user is looking at. While the
    // field is being edited that is the draft, but only when it normalizes — an
    // uncommitted `javascript:` never leaves the app.
    val visibleAddress = if (state.editing) {
        normalizeBrowserAddress(state.draft) ?: state.url
    } else {
        state.url
    }

    Column(modifier = modifier.fillMaxSize().testTag(BROWSER_PAGE_TAG)) {
        BrowserAddressBar(
            state = state,
            onEvent = { event -> state = BrowserReducer.reduce(state, event) },
            onReload = { reloadToken += 1 },
            onOpenExternal = { onOpenExternal(visibleAddress) },
        )
        ThreadDivider()
        if (!supported) {
            ThreadEmptyState(
                reason = ThreadEmptyReason.NoContent,
                title = "此版本没有内置浏览器",
                body = "当前平台没有可用的内置网页视图，链接会在系统浏览器中打开。",
                modifier = Modifier.testTag(BROWSER_UNSUPPORTED_TAG),
                primaryAction = {
                    ThreadButton(
                        onClick = { onOpenExternal(visibleAddress) },
                        text = "在浏览器中打开",
                        variant = ThreadButtonVariant.Primary,
                        size = ThreadButtonSize.Regular,
                    )
                },
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                // Keyed on the reload token so 重新加载 really recreates the engine:
                // `rememberWebViewState` is remembered per composition slot, so
                // without the key the button would be a no-op.
                key(reloadToken) {
                    InAppBrowserSurface(
                        url = state.url,
                        modifier = Modifier.fillMaxSize(),
                        onOpenExternal = { failedUrl ->
                            state = BrowserReducer.reduce(
                                state,
                                BrowserEvent.LoadFailed(failedUrl),
                            )
                            onOpenExternal(failedUrl)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowserAddressBar(
    state: BrowserState,
    onEvent: (BrowserEvent) -> Unit,
    onReload: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    val colors = ThreadTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = ThreadTheme.spacing.s5,
                vertical = ThreadTheme.spacing.s3,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s3),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            ThreadTextField(
                value = state.draft,
                onValueChange = { onEvent(BrowserEvent.EditAddress(it)) },
                modifier = Modifier.fillMaxWidth(),
                // The tag goes on the editable field itself, so a test drives the real
                // input instead of the decorative container around it.
                fieldModifier = Modifier.testTag(BROWSER_ADDRESS_TAG),
                placeholder = "输入网址",
                appearance = ThreadTextFieldAppearance.Search,
                singleLine = true,
                imeAction = androidx.compose.ui.text.input.ImeAction.Go,
                onImeAction = { onEvent(BrowserEvent.SubmitAddress) },
                contentDescription = "地址栏",
            )
        }
        Text(
            text = linkHost(state.url).orEmpty(),
            style = ThreadTheme.typography.meta,
            color = colors.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = ThreadTheme.spacing.s2),
        )
        ThreadIconButton(
            contentDescription = "重新加载",
            onClick = onReload,
            size = ThreadIconButtonSize.Compact,
        ) {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = null,
                tint = colors.inkSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
        ThreadIconButton(
            contentDescription = "在浏览器中打开",
            onClick = onOpenExternal,
            size = ThreadIconButtonSize.Compact,
            modifier = Modifier.testTag(BROWSER_OPEN_SYSTEM_TAG),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                tint = colors.inkSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
