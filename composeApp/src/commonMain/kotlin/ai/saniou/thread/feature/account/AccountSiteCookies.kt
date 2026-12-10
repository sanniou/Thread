package ai.saniou.thread.feature.account

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

const val ACCOUNT_SITE_COOKIES_TAG: String = "thread-account-site-cookies"

/**
 * One cookie the **site** keeps for this account.
 *
 * The value is the credential; the sheet shows only the name and the site's own id. A row
 * with a blank value is not importable because it would store an empty login.
 */
@androidx.compose.runtime.Immutable
data class SiteCookie(
    val id: String,
    val name: String,
    val value: String,
) {
    val nameLabel: String get() = name.takeIf { it.isNotBlank() } ?: "饼干 $id"
    val canImport: Boolean get() = value.isNotBlank()
}

/** State of the site-cookie import sub-sheet; its presence is exactly "it is open". */
@androidx.compose.runtime.Immutable
data class AccountSiteCookieSheet(
    val sourceId: String,
    val cookies: List<SiteCookie> = emptyList(),
    val loading: Boolean = true,
    val submittingId: String? = null,
    val error: String? = null,
)

/**
 * Reducer of the site-cookie import, kept out of `AccountReducer` so that file stays about the
 * main list. Returns null for events it does not own; the caller then follows the normal path.
 */
internal object AccountSiteCookieReducer {

    fun reduce(state: AccountState, event: AccountEvent): AccountReduction? = when (event) {
        AccountEvent.StartSiteCookieImport -> {
            val source = state.selectedSource
            if (source == null || !source.supportsSiteCookies) {
                return null
            }
            state.copy(
                siteCookies = AccountSiteCookieSheet(sourceId = source.id),
            ).reduction(AccountEffect.LoadSiteCookies(source.id))
        }

        AccountEvent.CancelSiteCookieImport -> state.copy(siteCookies = null).reduction()
        is AccountEvent.SiteCookiesLoaded -> {
            val sheet = state.siteCookies ?: return null
            if (sheet.sourceId != event.sourceId) return null
            state.copy(
                siteCookies = sheet.copy(cookies = event.cookies, loading = false, error = null),
            ).reduction()
        }

        is AccountEvent.SiteCookiesFailed -> {
            val sheet = state.siteCookies ?: return null
            state.copy(
                siteCookies = sheet.copy(loading = false, submittingId = null, error = event.message),
            ).reduction()
        }

        is AccountEvent.ImportSiteCookie -> {
            val sheet = state.siteCookies ?: return null
            if (sheet.submittingId != null) return null
            val cookie = sheet.cookies.firstOrNull { it.id == event.cookieId } ?: return null
            if (!cookie.canImport) return null
            state.copy(
                siteCookies = sheet.copy(submittingId = cookie.id, error = null),
            ).reduction(AccountEffect.SiteCookieLogin(sheet.sourceId, cookie.value))
        }

        is AccountEvent.SiteCookieLoginSucceeded -> {
            if (state.siteCookies == null) return null
            state.copy(
                siteCookies = null,
                notice = "已从站点导入饼干：${event.account.displayName}",
            ).reduction(AccountEffect.RefreshAccounts)
        }

        is AccountEvent.SiteCookieLoginFailed -> {
            val sheet = state.siteCookies ?: return null
            state.copy(
                siteCookies = sheet.copy(submittingId = null, error = event.message),
            ).reduction()
        }

        else -> null
    }
}

/**
 * 饼干管理 sheet: the site's own saved cookies, one 导入 per row.
 *
 * The list is the server's, not a local cache: a failed read says so and offers nothing to
 * import, and the import goes through the same login probe the manual form uses.
 */
@Composable
internal fun AccountSiteCookieSheetView(
    sheet: AccountSiteCookieSheet,
    onEvent: (AccountEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "站点饼干",
        subtitle = "网站为你保存的登录饼干 · 导入后会重新校验",
        onDismiss = { onEvent(AccountEvent.CancelSiteCookieImport) },
        dismissContentDescription = "关闭站点饼干",
        modifier = Modifier.testTag(ACCOUNT_SITE_COOKIES_TAG),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            when {
                sheet.loading -> ThreadSpinner()

                sheet.error != null -> BasicText(
                    text = "读取失败：${sheet.error}",
                    style = ThreadTheme.typography.uiBody.copy(color = colors.danger),
                )

                sheet.cookies.isEmpty() -> BasicText(
                    text = "站点没有返回任何饼干。",
                    style = ThreadTheme.typography.uiBody.copy(color = colors.inkMuted),
                )

                else -> sheet.cookies.forEach { cookie ->
                    ThreadListRow(
                        title = cookie.nameLabel,
                        meta = "ID ${cookie.id}",
                        onClick = {},
                        trailing = {
                            ThreadButton(
                                onClick = { onEvent(AccountEvent.ImportSiteCookie(cookie.id)) },
                                text = if (sheet.submittingId == cookie.id) "导入中" else "导入",
                                variant = ThreadButtonVariant.Secondary,
                                size = ThreadButtonSize.Compact,
                                enabled = cookie.canImport && sheet.submittingId == null,
                                loading = sheet.submittingId == cookie.id,
                                modifier = Modifier.testTag("account-site-cookie-${cookie.id}"),
                            )
                        },
                    )
                }
            }
        }
    }
}
