package ai.saniou.thread.feature.account

import ai.saniou.coreui.components.patterns.ThreadSheetCloseButton
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.account.login.LoginScreen
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

const val AccountLoginHostTag: String = "thread-account-login-host"

/**
 * Full-size login host.
 *
 * It does not re-implement credentials or cookie capture: [LoginScreen] renders
 * the strategy-specific UI (manual fields, API fields, or the platform WebView)
 * and reports the captured inputs. The host supplies:
 * - a surface and header with a 44dp close target;
 * - a submitting dialog and a failure dialog that sit above the form, so the
 *   form stays open and the error is visible.
 *
 * The host leaves composition when the sheet closes, which disposes the WebView
 * (and its cookie manager) with it.
 */
@Composable
fun AccountLoginHost(
    state: AccountState,
    onEvent: (AccountEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(AccountLoginHostTag)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onEvent(AccountEvent.CancelLogin)
                    true
                } else {
                    false
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(start = spacing.s6, end = spacing.s3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "登录",
                        style = typography.sectionTitle,
                        color = colors.ink,
                    )
                    Text(
                        text = state.selectedSource?.name ?: "账户",
                        style = typography.meta,
                        color = colors.inkMuted,
                    )
                }
                ThreadSheetCloseButton(
                    onDismiss = { onEvent(AccountEvent.CancelLogin) },
                    contentDescription = "取消登录",
                )
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                val strategy = state.loginStrategy
                if (strategy == null) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        ThreadSpinner()
                        Text(
                            text = "正在准备登录…",
                            style = typography.meta,
                            color = colors.inkMuted,
                            modifier = Modifier.padding(top = spacing.s3),
                        )
                    }
                } else {
                    LoginScreen(
                        strategy = strategy,
                        onDismissRequest = { onEvent(AccountEvent.CancelLogin) },
                        onLoginSuccess = { inputs ->
                            onEvent(AccountEvent.SubmitLogin(inputs))
                        },
                    )
                }
            }
        }

        if (state.submitting) {
            AccountSubmittingDialog()
        }
        val error = state.errorMessage
        if (error != null) {
            AccountLoginErrorDialog(
                message = error,
                onDismiss = { onEvent(AccountEvent.DismissError) },
            )
        }
    }
}

@Composable
private fun AccountSubmittingDialog() {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(colors.scrim),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .background(
                        colors.surfaceRaised,
                        RoundedCornerShape(ThreadTheme.radii.md),
                    )
                    .padding(horizontal = spacing.s6, vertical = spacing.s4),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadSpinner()
                Text(
                    text = "正在登录…",
                    style = ThreadTheme.typography.uiBody,
                    color = colors.ink,
                )
            }
        }
    }
}

@Composable
private fun AccountLoginErrorDialog(
    message: String,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        ThreadSheetScaffold(
            title = "登录失败",
            subtitle = message,
            onDismiss = onDismiss,
            dismissContentDescription = "关闭登录失败提示",
            actions = {
                ThreadButton(
                    onClick = onDismiss,
                    text = "知道了",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            },
        ) {
            Text(
                text = "登录信息没有被保存。可修改后重新提交，或取消登录。",
                style = ThreadTheme.typography.uiBody,
                color = ThreadTheme.colors.inkSecondary,
                modifier = Modifier.padding(horizontal = ThreadTheme.spacing.s6),
            )
        }
    }
}

