package ai.saniou.thread.ui.pages.browser

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.browser.BrowserEvent
import ai.saniou.thread.feature.browser.BrowserReducer
import ai.saniou.thread.feature.browser.BrowserState
import ai.saniou.thread.feature.browser.InAppBrowserSurface
import ai.saniou.thread.feature.browser.normalizeBrowserAddress
import ai.saniou.thread.feature.browser.rememberInAppBrowserSupported
import ai.saniou.thread.feature.links.linkHost
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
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
 * them is implemented: `compose-webview` on desktop exposes no download API and
 * this page keeps no persisted history, so those buttons would do nothing.
 *
 * [surface] is a slot so tests can render the page's own contract on a fake
 * platform surface; production keeps the real [InAppBrowserSurface].
 */
@Composable
fun ThreadBrowserPage(
    initialUrl: String,
    onOpenExternal: (String) -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    supported: Boolean = rememberInAppBrowserSupported(),
    surface: @Composable (url: String, onOpenExternal: (String) -> Unit) -> Unit = { url, onFailed ->
        InAppBrowserSurface(
            url = url,
            modifier = Modifier.fillMaxSize(),
            onOpenExternal = onFailed,
        )
    },
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s12, vertical = spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (onClose != null) {
                ThreadIconButton(
                    contentDescription = "关闭浏览器",
                    onClick = onClose,
                    variant = ThreadIconButtonVariant.Plain,
                    size = ThreadIconButtonSize.Medium,
                ) {
                    ThreadIcon(
                        name = ThreadIconName.Close,
                        tint = colors.inkSecondary,
                    )
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                ThreadField(
                    value = state.draft,
                    onValueChange = { state = BrowserReducer.reduce(state, BrowserEvent.EditAddress(it)) },
                    modifier = Modifier.fillMaxWidth(),
                    // The tag goes on the editable field itself, so a test drives the real
                    // input instead of the decorative container around it.
                    fieldModifier = Modifier.testTag(BROWSER_ADDRESS_TAG),
                    placeholder = "输入网址",
                    type = ThreadFieldType.Search,
                    fieldContentDescription = "地址栏",
                    onSearch = { state = BrowserReducer.reduce(state, BrowserEvent.SubmitAddress) },
                )
            }
            BasicText(
                text = linkHost(state.url).orEmpty(),
                style = typography.meta.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = spacing.s2),
            )
            ThreadIconButton(
                contentDescription = "重新加载",
                onClick = { reloadToken += 1 },
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Medium,
            ) {
                ThreadIcon(
                    name = ThreadIconName.Refresh,
                    tint = colors.inkSecondary,
                )
            }
            ThreadIconButton(
                contentDescription = "在浏览器中打开",
                onClick = { onOpenExternal(visibleAddress) },
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Medium,
                modifier = Modifier.testTag(BROWSER_OPEN_SYSTEM_TAG),
            ) {
                ThreadIcon(
                    name = ThreadIconName.OpenInNew,
                    tint = colors.inkSecondary,
                )
            }
        }
        ThreadHairline()
        if (!supported) {
            ThreadEmpty(
                title = "此版本没有内置浏览器",
                message = "当前平台没有可用的内置网页视图，链接会在系统浏览器中打开。",
                modifier = Modifier.testTag(BROWSER_UNSUPPORTED_TAG),
                actionLabel = "在浏览器中打开",
                onAction = { onOpenExternal(visibleAddress) },
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                // Keyed on the reload token so 重新加载 really recreates the engine:
                // `rememberWebViewState` is remembered per composition slot, so
                // without the key the button would be a no-op.
                key(reloadToken) {
                    surface(state.url) { failedUrl ->
                        state = BrowserReducer.reduce(state, BrowserEvent.LoadFailed(failedUrl))
                        onOpenExternal(failedUrl)
                    }
                }
            }
        }
    }
}
