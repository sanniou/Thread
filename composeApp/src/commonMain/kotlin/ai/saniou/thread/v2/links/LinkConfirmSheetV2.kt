package ai.saniou.thread.v2.links

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val LINK_CONFIRM_SHEET_TAG = "v2-link-confirm-sheet"
internal const val LINK_CONFIRM_OPEN_IN_APP_TAG = "v2-link-confirm-in-app"
internal const val LINK_CONFIRM_OPEN_SYSTEM_TAG = "v2-link-confirm-system"
internal const val LINK_CONFIRM_REMEMBER_TAG = "v2-link-confirm-remember"
internal const val LINK_BLOCKED_SHEET_TAG = "v2-link-blocked-sheet"

/**
 * The outbound-link confirm (spec: an external link must never leave the app by
 * accident).
 *
 * Both buttons name a real destination; [onOpenSystem] is the OS handler, not a
 * copy. A [LinkRiskV2.Blocked] link renders the blocked copy instead, where the
 * only action is 取消 — there is no button that opens it.
 */
@Composable
internal fun LinkConfirmSheetV2(
    url: String,
    risk: LinkRiskV2,
    onOpenInApp: () -> Unit,
    onOpenSystem: () -> Unit,
    onRemember: (LinkOpenPreferenceV2) -> Unit,
    onDismiss: () -> Unit,
) {
    val blocked = risk == LinkRiskV2.Blocked
    val host = linkHostV2(url).orEmpty()
    ThreadSheetScaffold(
        title = if (blocked) "已阻止此链接" else "打开外部链接？",
        subtitle = host.ifBlank { url },
        onDismiss = onDismiss,
        dismissContentDescription = "取消打开链接",
        modifier = Modifier.testTag(if (blocked) LINK_BLOCKED_SHEET_TAG else LINK_CONFIRM_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            if (!blocked) {
                ThreadButton(
                    onClick = onOpenSystem,
                    text = "用系统浏览器",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag(LINK_CONFIRM_OPEN_SYSTEM_TAG),
                )
                ThreadButton(
                    onClick = onOpenInApp,
                    text = "在应用内打开",
                    variant = ThreadButtonVariant.Primary,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag(LINK_CONFIRM_OPEN_IN_APP_TAG),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = ThreadThemeV2.spacing.s6,
                vertical = ThreadThemeV2.spacing.s4,
            ),
        ) {
            Text(
                text = when (risk) {
                    LinkRiskV2.Blocked ->
                        "该链接匹配了阻止规则，Thread 不会打开它。要允许它，请在设置中删除对应规则。"

                    LinkRiskV2.Dangerous ->
                        "该链接匹配了高风险规则，可能试图冒充登录页。除非你确认来源，否则不要继续。"

                    LinkRiskV2.Risky ->
                        "该链接指向本机或内网地址，只有在你信任该地址时才继续。"

                    LinkRiskV2.Trusted, LinkRiskV2.Normal ->
                        "此链接不属于当前来源，将离开 Thread。"
                },
                style = ThreadThemeV2.typography.uiBody,
                color = ThreadThemeV2.colors.inkSecondary,
            )
            if (!blocked) {
                Text(
                    text = url,
                    style = ThreadThemeV2.typography.code,
                    color = ThreadThemeV2.colors.inkMuted,
                    modifier = Modifier.padding(top = ThreadThemeV2.spacing.s3),
                )
            }
            // The remembered default is only offered for a plain external link: a
            // risky/dangerous page must keep asking, so "以后都这样" would be a lie.
            if (risk == LinkRiskV2.Normal || risk == LinkRiskV2.Trusted) {
                Row(
                    modifier = Modifier.padding(top = ThreadThemeV2.spacing.s4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ThreadButton(
                        onClick = { onRemember(LinkOpenPreferenceV2.InApp) },
                        text = "以后都在应用内打开",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag(LINK_CONFIRM_REMEMBER_TAG),
                    )
                }
            }
        }
    }
}
