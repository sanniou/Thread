package ai.saniou.thread.feature.account.login

import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.user.LoginStrategy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.multiplatform.webview.web.LoadingState
import com.multiplatform.webview.web.WebView
import com.multiplatform.webview.web.rememberWebViewNavigator
import com.multiplatform.webview.web.rememberWebViewState

/**
 * Platform WebView login with cookie capture.
 *
 * Relocated from the deleted `feature-forum` module. The capture rule is
 * unchanged: the first finished load hands back every cookie as a name/value map
 * plus the raw `cookie` header, once every key in `targetCookieKeys` is present.
 */
@Composable
fun LoginWebView(
    strategy: LoginStrategy.WebView,
    onDismissRequest: () -> Unit,
    onCookieCaptured: (Map<String, String>) -> Unit,
    /** Header title; 在站点中编辑 reuses this surface without claiming to be a login. */
    title: String = "网页登录",
) {
    val state = rememberWebViewState(url = strategy.url)
    val navigator = rememberWebViewNavigator()
    var captured by remember { mutableStateOf(false) }

    LaunchedEffect(state.loadingState) {
        if (!captured && state.loadingState is LoadingState.Finished) {
            val cookies = state.cookieManager.getCookies(strategy.cookieDomain ?: strategy.url)
            val values = cookies.associate { it.name to it.value }
            if (strategy.targetCookieKeys.all(values::containsKey)) {
                captured = true
                onCookieCaptured(
                    values + ("cookie" to cookies.joinToString("; ") { "${it.name}=${it.value}" })
                )
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LoginWebViewHeader(
            strategy = strategy,
            title = title,
            onDismissRequest = onDismissRequest,
        )
        WebView(
            state = state,
            navigator = navigator,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }
}

@Composable
private fun LoginWebViewHeader(
    strategy: LoginStrategy.WebView,
    title: String,
    onDismissRequest: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.s3, end = spacing.s3, top = spacing.s3, bottom = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThreadIconButton(
            contentDescription = "返回",
            onClick = onDismissRequest,
            size = ThreadIconButtonSize.Compact,
            icon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = null,
                )
            },
        )
        Column(modifier = Modifier.padding(start = spacing.s2)) {
            Text(
                text = title,
                style = typography.sectionTitle,
                color = colors.ink,
            )
            Text(
                text = strategy.url,
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}
