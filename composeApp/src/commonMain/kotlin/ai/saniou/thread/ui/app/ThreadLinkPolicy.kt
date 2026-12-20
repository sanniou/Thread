package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSheet
import ai.saniou.coreui.design.primitives.ThreadSheetSide
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.links.LinkOpenChoice
import ai.saniou.thread.feature.links.LinkOpenPreference
import ai.saniou.thread.feature.links.LinkPolicyController
import ai.saniou.thread.feature.links.LinkRisk
import ai.saniou.thread.feature.links.linkHost
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

internal const val LINK_CONFIRM_SHEET_TAG = "thread-link-confirm-sheet"
internal const val LINK_CONFIRM_OPEN_IN_APP_TAG = "thread-link-confirm-in-app"
internal const val LINK_CONFIRM_OPEN_SYSTEM_TAG = "thread-link-confirm-system"
internal const val LINK_CONFIRM_REMEMBER_TAG = "thread-link-confirm-remember"
internal const val LINK_BLOCKED_SHEET_TAG = "thread-link-blocked-sheet"

/**
 * The outbound-link confirm (spec: an external link must never leave the app by
 * accident).
 *
 * Both buttons name a real destination; [onOpenSystem] is the OS handler, not a
 * copy. A [LinkRisk.Blocked] link renders the blocked copy instead, where the
 * only action is 取消 — there is no button that opens it.
 */
@Composable
internal fun LinkConfirmSheet(
    url: String,
    risk: LinkRisk,
    onOpenInApp: () -> Unit,
    onOpenSystem: () -> Unit,
    onRemember: (LinkOpenPreference) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val blocked = risk == LinkRisk.Blocked
    val host = linkHost(url).orEmpty()
    ThreadSheet(
        visible = true,
        onDismiss = onDismiss,
        title = if (blocked) "已阻止此链接" else "打开外部链接？",
        subtitle = host.ifBlank { url },
        side = ThreadSheetSide.Bottom,
        dismissContentDescription = "取消打开链接",
        modifier = Modifier.testTag(if (blocked) LINK_BLOCKED_SHEET_TAG else LINK_CONFIRM_SHEET_TAG),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s12)) {
            BasicText(
                text = when (risk) {
                    LinkRisk.Blocked ->
                        "该链接匹配了阻止规则，Thread 不会打开它。要允许它，请在设置中删除对应规则。"

                    LinkRisk.Dangerous ->
                        "该链接匹配了高风险规则，可能试图冒充登录页。除非你确认来源，否则不要继续。"

                    LinkRisk.Risky ->
                        "该链接指向本机或内网地址，只有在你信任该地址时才继续。"

                    LinkRisk.Trusted, LinkRisk.Normal ->
                        "此链接不属于当前来源，将离开 Thread。"
                },
                style = typography.body.copy(color = colors.inkSecondary),
            )
            if (!blocked) {
                BasicText(
                    text = url,
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }
            // The remembered default is only offered for a plain external link: a
            // risky/dangerous page must keep asking, so "以后都这样" would be a lie.
            if (risk == LinkRisk.Normal || risk == LinkRisk.Trusted) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ThreadButton(
                        onClick = { onRemember(LinkOpenPreference.InApp) },
                        text = "以后都在应用内打开",
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                        modifier = Modifier.testTag(LINK_CONFIRM_REMEMBER_TAG),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadButton(
                    onClick = onDismiss,
                    text = "取消",
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
                if (!blocked) {
                    ThreadButton(
                        onClick = onOpenSystem,
                        text = "用系统浏览器",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Small,
                        modifier = Modifier.testTag(LINK_CONFIRM_OPEN_SYSTEM_TAG),
                    )
                    ThreadButton(
                        onClick = onOpenInApp,
                        text = "在应用内打开",
                        variant = ThreadButtonVariant.Primary,
                        size = ThreadButtonSize.Small,
                        modifier = Modifier.testTag(LINK_CONFIRM_OPEN_IN_APP_TAG),
                    )
                }
            }
        }
    }
}

/**
 * Renders the link-policy overlays for a controller.
 *
 * While no link is pending it renders nothing at all, and when one is, it renders
 * the confirm sheet wired to the controller's three real outcomes (open in app,
 * open in the OS handler, remember).
 */
@Composable
internal fun ThreadLinkPolicyHost(
    controller: LinkPolicyController?,
) {
    val active = controller ?: return
    val state by active.state.collectAsState()
    val pending = state.pending ?: return
    LinkConfirmSheet(
        url = pending.url,
        risk = pending.risk,
        onOpenInApp = { active.resolve(LinkOpenChoice.InApp) },
        onOpenSystem = { active.resolve(LinkOpenChoice.System) },
        onRemember = active::rememberAndResolve,
        onDismiss = active::cancel,
    )
}
