package ai.saniou.thread.v2.account

import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.layout.ThreadWindowHeightClass
import ai.saniou.coreui.layout.ThreadWindowInfo
import ai.saniou.coreui.layout.ThreadWindowWidthClass
import ai.saniou.coreui.v2.patterns.ThreadSheetCloseButton
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadColorsV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.coreui.v2.theme.ThreadWindowGeometryV2
import ai.saniou.coreui.v2.theme.ThreadWidthClassV2
import ai.saniou.forum.ui.login.LoginScreen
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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

const val AccountLoginHostTagV2: String = "v2-account-login-host"

/**
 * Full-size login host.
 *
 * It does not re-implement credentials or cookie capture: the real
 * [LoginScreen] from `feature-forum` renders the strategy-specific UI (manual
 * fields, API fields, or the platform WebView) and reports the captured inputs.
 * The host supplies:
 * - a v2 surface and header with a 44dp close target;
 * - the legacy window classification so [LoginScreen]'s adaptive modal picks the
 *   phone/desktop presentation (phone: bottom sheet, desktop: centered dialog);
 * - a Material3 scheme derived from the v2 palette (the legacy screen still reads
 *   `MaterialTheme`);
 * - a submitting dialog and a failure dialog that sit above the form, so the
 *   form stays open and the error is visible.
 *
 * The host leaves composition when the sheet closes, which disposes the WebView
 * (and its cookie manager) with it.
 */
@Composable
fun AccountLoginHostV2(
    state: AccountStateV2,
    onEvent: (AccountEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(AccountLoginHostTagV2)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onEvent(AccountEventV2.CancelLogin)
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
                    onDismiss = { onEvent(AccountEventV2.CancelLogin) },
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
                    AccountMaterialTheme {
                        CompositionLocalProvider(
                            LocalThreadWindowInfo provides legacyWindowInfo(window),
                        ) {
                            LoginScreen(
                                strategy = strategy,
                                onDismissRequest = { onEvent(AccountEventV2.CancelLogin) },
                                onLoginSuccess = { inputs ->
                                    onEvent(AccountEventV2.SubmitLogin(inputs))
                                },
                            )
                        }
                    }
                }
            }
        }

        if (state.submitting) {
            AccountSubmittingDialogV2()
        }
        val error = state.errorMessage
        if (error != null) {
            AccountLoginErrorDialogV2(
                message = error,
                onDismiss = { onEvent(AccountEventV2.DismissError) },
            )
        }
    }
}

@Composable
private fun AccountSubmittingDialogV2() {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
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
                        RoundedCornerShape(ThreadThemeV2.radii.md),
                    )
                    .padding(horizontal = spacing.s6, vertical = spacing.s4),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadSpinner()
                Text(
                    text = "正在登录…",
                    style = ThreadThemeV2.typography.uiBody,
                    color = colors.ink,
                )
            }
        }
    }
}

@Composable
private fun AccountLoginErrorDialogV2(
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
                style = ThreadThemeV2.typography.uiBody,
                color = ThreadThemeV2.colors.inkSecondary,
                modifier = Modifier.padding(horizontal = ThreadThemeV2.spacing.s6),
            )
        }
    }
}

@Composable
private fun AccountMaterialTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = materialColorSchemeV2(ThreadThemeV2.colors), content = content)
}

private fun materialColorSchemeV2(colors: ThreadColorsV2) = if (colors.isDark) {
    darkColorScheme(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        background = colors.canvas,
        onBackground = colors.ink,
        surface = colors.surfaceRaised,
        onSurface = colors.ink,
        surfaceVariant = colors.surfaceSunken,
        onSurfaceVariant = colors.inkSecondary,
        outline = colors.lineStrong,
        error = colors.danger,
        onError = colors.onAccent,
    )
} else {
    lightColorScheme(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        background = colors.canvas,
        onBackground = colors.ink,
        surface = colors.surfaceRaised,
        onSurface = colors.ink,
        surfaceVariant = colors.surfaceSunken,
        onSurfaceVariant = colors.inkSecondary,
        outline = colors.lineStrong,
        error = colors.danger,
        onError = colors.onAccent,
    )
}

/** Maps the v2 classification to the legacy modal classification LoginScreen reads. */
private fun legacyWindowInfo(window: ThreadWindowGeometryV2): ThreadWindowInfo = ThreadWindowInfo(
    width = window.width,
    height = window.height,
    widthClass = when (window.widthClass) {
        ThreadWidthClassV2.Phone -> ThreadWindowWidthClass.Compact
        ThreadWidthClassV2.Tablet -> ThreadWindowWidthClass.Medium
        ThreadWidthClassV2.Desktop -> ThreadWindowWidthClass.Expanded
        ThreadWidthClassV2.Studio -> ThreadWindowWidthClass.Large
    },
    heightClass = if (window.isShort) {
        ThreadWindowHeightClass.Compact
    } else {
        ThreadWindowHeightClass.Regular
    },
)
