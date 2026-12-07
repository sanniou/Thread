package ai.saniou.thread.v2.app

import ai.saniou.coreui.v2.theme.LocalThreadWindowGeometry
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.coreui.v2.theme.classifyThreadWindowV2
import ai.saniou.thread.v2.account.AccountEventV2
import ai.saniou.thread.v2.account.AccountLoginHostV2
import ai.saniou.thread.v2.account.AccountSheetModeV2
import ai.saniou.thread.v2.account.AccountSheetV2
import ai.saniou.thread.v2.account.AccountStateV2
import ai.saniou.thread.v2.account.AccountStoreV2
import ai.saniou.thread.v2.auth.AuthOnboardingSheetV2
import ai.saniou.thread.v2.auth.AuthOnboardingStateV2
import ai.saniou.thread.v2.auth.AuthOnboardingStoreV2
import ai.saniou.thread.v2.auth.AuthSessionExpiryBannerV2
import ai.saniou.thread.v2.auth.AuthSessionExpiryV2
import ai.saniou.thread.v2.consent.ConsentOverlayV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.inbox.InboxQuickPanelV2
import ai.saniou.thread.v2.inbox.InboxStoreV2
import ai.saniou.thread.v2.settings.SettingsAppearanceV2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import ai.saniou.thread.v2.inbox.InboxStateV2

/**
 * The app-level sheets above the shell: the account sheet, first-run onboarding, the
 * expired-credential banner and the inbox quick panel.
 *
 * All four are sheets, not routes: they leave composition when closed, and each
 * installs the window geometry so a phone-width sheet still reads correctly.
 */

@Composable
internal fun ThreadV2AppSheets(
    maxWidth: Dp,
    maxHeight: Dp,
    appearance: SettingsAppearanceV2,
    resolvedAccountStore: AccountStoreV2?,
    accountState: AccountStateV2?,
    onboardingStore: AuthOnboardingStoreV2?,
    onboardingState: AuthOnboardingStateV2?,
    inboxQuickPanelOpen: Boolean,
    inboxQuickState: InboxStateV2,
    inboxQuickStore: InboxStoreV2,
    /** 第三方服务 disclosure; null renders nothing (preview/test hosts). */
    consentRepository: ai.saniou.thread.domain.repository.ConsentRepository? = null,
    onQuickPanelClose: () -> Unit,
    onQuickPanelViewAll: () -> Unit,
    onQuickPanelOpenItem: (InboxItemV2) -> Unit,
) {
        // The sheet/login are app-level overlays, not routes: they stack above the
        // shell and disappear from composition when closed (disposing the WebView).
        val accountStoreSnapshot = resolvedAccountStore
        val accountSnapshot = accountState
        if (accountStoreSnapshot != null &&
            accountSnapshot != null &&
            accountSnapshot.mode != AccountSheetModeV2.Closed
        ) {
            val geometry = classifyThreadWindowV2(maxWidth, maxHeight, appearance.navLayout)
            CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
                ThreadThemeV2(
                    mode = appearance.themeMode,
                    density = appearance.density,
                    typeScale = appearance.fontScale,
                    reducedMotion = appearance.reducedMotion,
                ) {
                    when (accountSnapshot.mode) {
                        AccountSheetModeV2.List -> AccountSheetV2(
                            state = accountSnapshot,
                            onEvent = accountStoreSnapshot::dispatch,
                        )

                        AccountSheetModeV2.Login -> AccountLoginHostV2(
                            state = accountSnapshot,
                            onEvent = accountStoreSnapshot::dispatch,
                        )

                        AccountSheetModeV2.Closed -> Unit
                    }
                }
            }
        }

        // 第三方服务 disclosure: shows while a catalog entry has never been answered and
        // writes through the same repository the transport gate reads. It sits above the
        // shell so nothing leaves the device before the reader has seen the list.
        if (consentRepository != null) {
            val geometry = classifyThreadWindowV2(maxWidth, maxHeight, appearance.navLayout)
            CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
                ThreadThemeV2(
                    mode = appearance.themeMode,
                    density = appearance.density,
                    typeScale = appearance.fontScale,
                    reducedMotion = appearance.reducedMotion,
                ) {
                    ConsentOverlayV2(repository = consentRepository)
                }
            }
        }

        // First run: blocking until guest/login is chosen; the shell keeps composing underneath.
        if (onboardingStore != null && onboardingState?.visible == true) {
            val geometry = classifyThreadWindowV2(maxWidth, maxHeight, appearance.navLayout)
            CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
                ThreadThemeV2(
                    mode = appearance.themeMode,
                    density = appearance.density,
                    typeScale = appearance.fontScale,
                    reducedMotion = appearance.reducedMotion,
                ) {
                    AuthOnboardingSheetV2(
                        state = onboardingState,
                        onEvent = onboardingStore::dispatch,
                    )
                }
            }
        }

        // Credentials the server refused, visible without opening the overlay.
        val onboardingAccountStore = resolvedAccountStore
        val onboardingAccountState = accountState
        if (onboardingAccountStore != null &&
            onboardingAccountState != null &&
            onboardingAccountState.mode == AccountSheetModeV2.Closed &&
            onboardingAccountState.expiredAccounts.isNotEmpty()
        ) {
            val geometry = classifyThreadWindowV2(maxWidth, maxHeight, appearance.navLayout)
            CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
                ThreadThemeV2(
                    mode = appearance.themeMode,
                    density = appearance.density,
                    typeScale = appearance.fontScale,
                    reducedMotion = appearance.reducedMotion,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        AuthSessionExpiryBannerV2(
                            expiries = onboardingAccountState.expiredAccounts.mapNotNull { account ->
                                val owner = onboardingAccountState.source(account.sourceId)
                                    ?: return@mapNotNull null
                                AuthSessionExpiryV2(
                                    accountId = account.id,
                                    sourceId = account.sourceId,
                                    sourceName = owner.name,
                                    accountName = account.displayName,
                                    message = onboardingAccountState.expiryMessage(account.id),
                                )
                            },
                            onReauthenticate = {
                                onboardingAccountStore.dispatch(
                                    AccountEventV2.RequestReauthenticate(it.accountId),
                                )
                            },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }

        // The quick panel is an app-level overlay with its own focus and Esc handler,
        // so the shell never sees Esc while it is open.
        if (inboxQuickPanelOpen) {
            val geometry = classifyThreadWindowV2(maxWidth, maxHeight, appearance.navLayout)
            CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
                ThreadThemeV2(
                    mode = appearance.themeMode,
                    density = appearance.density,
                    typeScale = appearance.fontScale,
                    reducedMotion = appearance.reducedMotion,
                ) {
                    InboxQuickPanelV2(
                        state = inboxQuickState,
                        onEvent = inboxQuickStore::dispatch,
                        onDismiss = onQuickPanelClose,
                        onViewAll = onQuickPanelViewAll,
                        onOpenItem = onQuickPanelOpenItem,
                    )
                }
            }
        }
}
