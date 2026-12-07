package ai.saniou.thread.v2.auth

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

const val AuthOnboardingTagV2: String = "v2-auth-onboarding"

/**
 * Blocking first-run surface: guest or login, with the login sources the catalog actually has.
 *
 * It offers exactly two outcomes, and both are real: 先随便逛逛 keeps the app usable
 * anonymously (every read path is anonymous, `auth.anonymousRead`), 登录账户 hands over to the
 * account overlay, which owns credentials and the server probe. There is no "skip" that
 * silently records consent, and no fake "network setup" step — sources and networks live in
 * 设置, which the footer points at instead of pretending to configure them here.
 */
@Composable
fun AuthOnboardingSheetV2(
    state: AuthOnboardingStateV2,
    onEvent: (AuthOnboardingEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.visible) return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    // A real modal, not a full-size Box: the surface has no dismiss gesture and must swallow
    // both pointer input and shell chords, otherwise a click under the overlay (or ⌘K) would
    // drive a screen the reader cannot see.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                // Swallow keys the shell would otherwise interpret (chords, search, back). Tab
                // and Enter stay unconsumed so the sheet's own buttons remain keyboard-reachable.
                val isTab = event.key == Key.Tab || event.key == Key.Enter ||
                    event.key == Key.DirectionUp || event.key == Key.DirectionDown
                isTab || event.type != KeyEventType.KeyDown
            }
            .testTag(AuthOnboardingTagV2),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .padding(horizontal = spacing.s6, vertical = spacing.s6)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Text(text = "Thread", style = typography.pageTitle, color = colors.ink)
            Text(
                text = "把论坛读成一条时间线。",
                style = typography.uiBody,
                color = colors.inkSecondary,
            )

            Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
                OnboardingPointV2("1", "无需账户也能阅读、搜索和关注板块。")
                OnboardingPointV2("2", "登录只用于发帖、回复和读取需要身份的内容。")
                OnboardingPointV2("3", "凭据只保存在这台设备上，可随时切换或退出。")
            }

            val error = state.error
            if (error != null) {
                Text(
                    text = error,
                    style = typography.meta,
                    color = colors.danger,
                    modifier = Modifier.testTag("onboarding-error"),
                )
            }

            when (state.step) {
                AuthOnboardingStepV2.Welcome -> {
                    ThreadButton(
                        onClick = { onEvent(AuthOnboardingEventV2.ContinueToSources) },
                        text = "登录账户",
                        variant = ThreadButtonVariant.Primary,
                        size = ThreadButtonSize.Regular,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding-login"),
                    )
                    ThreadButton(
                        onClick = { onEvent(AuthOnboardingEventV2.ContinueAsGuest) },
                        text = "先随便逛逛",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Regular,
                        enabled = !state.submitting,
                        loading = state.submitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding-guest"),
                    )
                }

                AuthOnboardingStepV2.Sources -> {
                    Text(
                        text = "选择要登录的来源",
                        style = typography.sectionTitle,
                        color = colors.ink,
                    )
                    if (state.loginSources.isEmpty()) {
                        Text(
                            text = "还没有可登录的来源。可以先去设置里添加，再回来登录。",
                            style = typography.meta,
                            color = colors.inkMuted,
                            modifier = Modifier.testTag("onboarding-no-sources"),
                        )
                    } else {
                        state.loginSources.forEach { source ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                            ) {
                                ThreadChip(
                                    label = source.name,
                                    selected = false,
                                    onClick = {
                                        onEvent(AuthOnboardingEventV2.LoginWith(source.id))
                                    },
                                    modifier = Modifier.testTag("onboarding-source-${source.id}"),
                                )
                            }
                        }
                    }
                    ThreadButton(
                        onClick = { onEvent(AuthOnboardingEventV2.ContinueAsGuest) },
                        text = "先随便逛逛",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Regular,
                        enabled = !state.submitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding-guest"),
                    )
                    ThreadButton(
                        onClick = { onEvent(AuthOnboardingEventV2.Back) },
                        text = "返回",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }

            Spacer(Modifier.height(spacing.s2))
            Text(
                text = "网络、来源和 CDN 可以在「设置」里随时修改。",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
    }
}

@Composable
private fun OnboardingPointV2(index: String, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        Text(
            text = index,
            style = ThreadThemeV2.typography.micro,
            color = ThreadThemeV2.colors.accent,
        )
        Text(
            text = text,
            style = ThreadThemeV2.typography.uiBody,
            color = ThreadThemeV2.colors.inkSecondary,
        )
    }
}
